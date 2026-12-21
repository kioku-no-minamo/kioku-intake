package com.kiokunominamo.intake

import com.kiokunominamo.design.*

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.content.Context
import android.view.animation.LinearInterpolator
import kotlin.math.abs
import kotlin.math.max

/**
 * M3 Expressive motion（3.57 起）：**物理弹簧**，不再用 cubic-bezier + 固定 duration。
 *
 * 曲线与 token 在纯 Kotlin 的 [Spring.kt] / [M3ESpring]。这里只做 Android 适配：
 * - [SpringInterpolator] 把 `SpringCurve` 包成 framework `TimeInterpolator`；
 * - [MotionSpec] 提供 expessive 方案的 spatial / effects 弹簧（fast / default / slow）；
 * - [MotionSpec.runSprings] 同时驱动两种弹簧（位置/大小走 spatial，透明度/颜色走 effects），
 *   这是 M3E 和旧实现最大的差别：同一次过渡里 alpha 与 scale 不再共用一条曲线。
 *
 * 约定：
 * - **spatial** 用于 translation / scale / rotation / corner radius / 形状；允许过冲；
 * - **effects** 用于 alpha / color / elevation；ζ=1，永不过冲；
 * - 减少动态效果（系统 animator scale = 0）时 [runSprings] 直接落到终态；简单 `animate()`
 *   调用点在调用前用 [Motion.enabled] 或把 duration 设为 0。
 */
object Motion {

    /** 无障碍 / 开发者选项里关掉动画后，所有过渡退化为瞬切。 */
    fun enabled(ctx: Context): Boolean = try {
        ValueAnimator.areAnimatorsEnabled()
    } catch (e: Exception) {
        true
    }

    /**
     * 调试用慢放系数。排查动效时临时改成 8~10f 慢慢看，
     * 正常发布必须是 1f。
     */
    const val DEBUG_SLOWMO = 1f

    /**
     * 不乘系统动画倍率：framework 的 ValueAnimator / ViewPropertyAnimator 自己会应用
     * `animator_duration_scale`；这里再乘一次会变成双重缩放（0.5x 系统 → 实际 0.25x）。
     * 只在调试慢放时乘 [DEBUG_SLOWMO]。
     */
    fun scaled(ctx: Context, duration: Long): Long =
        (duration * DEBUG_SLOWMO).toLong().coerceAtLeast(1L)
}

/** 把 [SpringCurve] 的 0..1 归一化时间映射成真实弹簧进度（可 >1，仅 spatial）。 */
class SpringInterpolator(private val curve: SpringCurve) : TimeInterpolator {
    override fun getInterpolation(input: Float): Float = curve.at(input)
}

/**
 * M3E 的语义入口。页面里只允许用这里的 spring / helper，不再写裸 `300L`、
 * `DecelerateInterpolator` 或 `PathInterpolator`。
 */
object MotionSpec {

    private val interpolators = HashMap<SpringSpec, TimeInterpolator>()

    fun spring(spec: SpringSpec): TimeInterpolator = synchronized(interpolators) {
        interpolators.getOrPut(spec) { SpringInterpolator(SpringCurves.of(spec)) }
    }

    fun duration(ctx: Context, spec: SpringSpec): Long = Motion.scaled(ctx, spec.settleMs)

    // ---- 预置的 M3E 弹簧 ----
    val fastSpatial: TimeInterpolator = spring(M3ESpring.expressiveFastSpatial)
    val defaultSpatial: TimeInterpolator = spring(M3ESpring.expressiveDefaultSpatial)
    val slowSpatial: TimeInterpolator = spring(M3ESpring.expressiveSlowSpatial)
    val fastEffects: TimeInterpolator = spring(M3ESpring.expressiveFastEffects)
    val defaultEffects: TimeInterpolator = spring(M3ESpring.expressiveDefaultEffects)
    val slowEffects: TimeInterpolator = spring(M3ESpring.expressiveSlowEffects)

    fun fastSpatialMs(ctx: Context): Long = duration(ctx, M3ESpring.expressiveFastSpatial)
    fun defaultSpatialMs(ctx: Context): Long = duration(ctx, M3ESpring.expressiveDefaultSpatial)
    fun slowSpatialMs(ctx: Context): Long = duration(ctx, M3ESpring.expressiveSlowSpatial)
    fun fastEffectsMs(ctx: Context): Long = duration(ctx, M3ESpring.expressiveFastEffects)
    fun defaultEffectsMs(ctx: Context): Long = duration(ctx, M3ESpring.expressiveDefaultEffects)
    fun slowEffectsMs(ctx: Context): Long = duration(ctx, M3ESpring.expressiveSlowEffects)

    /**
     * 同时驱动 spatial 与 effects 两套弹簧。raw fraction 是线性时钟；
     * callback 里 `sp` / `ef` 各自按自己的曲线计算，所以 alpha 可以更早收尾，
     * scale / translation 仍带 spatial 的轻微过冲。
     *
     * 只传 spatial 时 `ef` 固定 1；只传 effects 时 `sp` 固定 1。
     * 动画被取消时不触发 [onEnd]；减少动态效果时立即 update(1,1) 并 onEnd。
     */
    fun runSprings(
        ctx: Context,
        spatial: SpringSpec? = null,
        effects: SpringSpec? = null,
        startDelayMs: Long = 0L,
        onEnd: (() -> Unit)? = null,
        update: (sp: Float, ef: Float) -> Unit
    ): ValueAnimator? {
        if (!Motion.enabled(ctx) || (spatial == null && effects == null)) {
            update(1f, 1f)
            onEnd?.invoke()
            return null
        }
        // B：统一走实时弹簧解算（不再是预采样曲线 + 固定时长）。单动画句柄同时推 spatial /
        // effects 两个状态，取消能同时停；初速度 0（需要 retarget 保留速度的调用点用 SpringValue）。
        val anim = ValueAnimator.ofFloat(0f, 1f)
        anim.duration = 30000L
        anim.startDelay = if (startDelayMs > 0L) Motion.scaled(ctx, startDelayMs) else 0L
        anim.interpolator = LinearInterpolator()
        var finished = false
        var spDone = spatial == null
        var efDone = effects == null
        fun settled(spec: SpringSpec, x: Float, v: Float): Boolean {
            // 与 SpringValue 在 0→1、v0=0 时的阈值一致（0.12% / 1.2%/s）。
            return abs(x - 1f) <= 0.0012f && abs(v) <= 0.012f
        }
        anim.addUpdateListener { a ->
            if (finished) return@addUpdateListener
            val seconds = (a.animatedValue as Float).coerceIn(0f, 1f) * 30f
            var sp = 1f
            var ef = 1f
            if (spatial != null) {
                val (x, v) = springSolve(spatial, 0f, 1f, 0f, seconds)
                sp = x
                if (!spDone && settled(spatial, x, v)) spDone = true
            }
            if (effects != null) {
                val (x, v) = springSolve(effects, 0f, 1f, 0f, seconds)
                ef = x
                if (!efDone && settled(effects, x, v)) efDone = true
            }
            update(sp, ef)
            if (spDone && efDone) {
                finished = true
                a.cancel()
                update(1f, 1f)
                onEnd?.invoke()
            }
        }
        anim.addListener(object : AnimatorListenerAdapter() {
            private var cancelled = false
            override fun onAnimationCancel(animation: Animator) {
                cancelled = true
            }

            override fun onAnimationEnd(animation: Animator) {
                if (!cancelled && !finished) {
                    finished = true
                    update(1f, 1f)
                    onEnd?.invoke()
                }
            }
        })
        anim.start()
        return anim
    }

    /** 只跑一条 spatial 弹簧（位置 / 大小 / 旋转 / 圆角）。 */
    fun spatial(
        ctx: Context,
        spec: SpringSpec = M3ESpring.expressiveDefaultSpatial,
        startDelayMs: Long = 0L,
        onEnd: (() -> Unit)? = null,
        update: (Float) -> Unit
    ): ValueAnimator? = runSprings(ctx, spatial = spec, startDelayMs = startDelayMs, onEnd = onEnd) { p, _ ->
        update(p)
    }

    /** 只跑一条 effects 弹簧（alpha / 颜色）。 */
    fun effects(
        ctx: Context,
        spec: SpringSpec = M3ESpring.expressiveDefaultEffects,
        startDelayMs: Long = 0L,
        onEnd: (() -> Unit)? = null,
        update: (Float) -> Unit
    ): ValueAnimator? = runSprings(ctx, effects = spec, startDelayMs = startDelayMs, onEnd = onEnd) { _, p ->
        update(p)
    }
}
