package com.kiokunominamo.intake

import com.kiokunominamo.design.*

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.view.animation.LinearInterpolator
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sqrt

/**
 * 带 **value + velocity** 的可中断弹簧（B 阶段的实时解算器）。
 *
 * 和 [MotionSpec.runSprings] 最大的区别：
 * - `runSprings` 先把物理响应当成 0→1 的曲线预采样，再塞进一个固定时长的 ValueAnimator；
 *   中断 = cancel 后从零速度重开，本质是「弹簧形状的 tween」。
 * - `SpringValue` 保存真实当前值和速度；再次 [animateTo] 会以当前 value + velocity 为初值
 *   重解阻尼弹簧（retarget 保留速度），并在位移 / 速度都低于阈值时结束，不依赖固定时间表。
 *   这对应 M3 Expressive 文档强调的 interruptible / velocity-aware springs。
 *
 * 时间基准仍是 framework ValueAnimator（会尊重系统 animator duration scale），但在一个
 * 60s 的线性钟里只是取 `elapsed`，物理状态由闭式解实时算出；settle 靠阈值，不靠时长。
 */
class SpringValue(initial: Float = 0f) {

    /** 当前值（由 [onUpdate] 同步给 View 属性）。 */
    var value: Float = initial
        private set

    /** 当前速度（单位 / 秒）。 */
    var velocity: Float = 0f
        private set

    private var animator: ValueAnimator? = null

    val isRunning: Boolean
        get() = animator?.isRunning == true

    /** 直接跳到某个值并清掉速度（复位 / 非动画写入属性时用）。 */
    fun snap(v: Float) {
        animator?.cancel()
        animator = null
        value = v
        velocity = 0f
    }

    /**
     * 朝 [target] 跑一条真正的阻尼弹簧。再次调用会从当前 value + velocity 重定向；
     * 也可以在第一次启动时用 [initialVelocity] 注入一个初速度。
     */
    fun animateTo(
        ctx: Context,
        spec: SpringSpec,
        target: Float,
        initialVelocity: Float = velocity,
        startDelayMs: Long = 0L,
        onUpdate: (Float) -> Unit,
        onEnd: (() -> Unit)? = null
    ): ValueAnimator? {
        animator?.cancel()
        animator = null
        if (!Motion.enabled(ctx)) {
            value = target
            velocity = 0f
            onUpdate(target)
            onEnd?.invoke()
            return null
        }
        val x0 = value
        val v0 = initialVelocity
        val amplitude = abs(target - x0) + abs(v0) / sqrt(spec.stiffness)
        // 阈值随振幅缩放：平移 200px 时约 0.25px / 2.5px/s；scale 0.06 时约 0.0004 / 0.004。
        val restDelta = max(0.0004f, amplitude * 0.0012f)
        val restSpeed = max(0.004f, amplitude * 0.012f)
        if (abs(target - x0) <= restDelta && abs(v0) <= restSpeed) {
            value = target
            velocity = 0f
            onUpdate(target)
            onEnd?.invoke()
            return null
        }
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = 30000L
        if (startDelayMs > 0L) a.startDelay = Motion.scaled(ctx, startDelayMs)
        a.interpolator = LinearInterpolator()
        var finished = false
        a.addUpdateListener { anim ->
            if (finished) return@addUpdateListener
            val seconds = (anim.animatedValue as Float) * 30f
            val (x, v) = springSolve(spec, x0, target, v0, seconds)
            value = x
            velocity = v
            onUpdate(x)
            if (abs(x - target) <= restDelta && abs(v) <= restSpeed) {
                finished = true
                anim.cancel()
                if (animator === anim) animator = null
                value = target
                velocity = 0f
                onUpdate(target)
                onEnd?.invoke()
            }
        }
        a.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationCancel(animation: Animator) {
                if (animator === animation) animator = null
            }
        })
        animator = a
        a.start()
        return a
    }

}

/** 带初速度的阻尼弹簧闭式解：返回 (value, velocity)。 */
internal fun springSolve(
    spec: SpringSpec,
    x0: Float,
    target: Float,
    v0: Float,
    seconds: Float
): Pair<Float, Float> {
    val t = seconds.toDouble()
    val z = spec.damping.toDouble()
    val w0 = sqrt(spec.stiffness.toDouble())
    val y0 = (x0 - target).toDouble()
    val u0 = v0.toDouble()
    if (abs(z - 1.0) < 1e-4) {
        // 临界阻尼：y = e^-w t (y0 + (u0 + w y0) t)
        val e = exp(-w0 * t)
        val c = u0 + w0 * y0
        val y = e * (y0 + c * t)
        val v = e * (c - w0 * (y0 + c * t))
        return (target + y).toFloat() to v.toFloat()
    }
    if (z < 1.0) {
        val wd = w0 * sqrt(1.0 - z * z)
        val e = exp(-z * w0 * t)
        val a = y0
        val b = (u0 + z * w0 * y0) / wd
        val c = cos(wd * t)
        val s = kotlin.math.sin(wd * t)
        val y = e * (a * c + b * s)
        val v = e * ((-z * w0) * (a * c + b * s) + wd * (-a * s + b * c))
        return (target + y).toFloat() to v.toFloat()
    }
    // 过阻尼（当前 token 未用，保留完整性）
    val q = w0 * sqrt(z * z - 1.0)
    val r1 = -z * w0 + q
    val r2 = -z * w0 - q
    val c2 = (u0 - r1 * y0) / (r2 - r1)
    val c1 = y0 - c2
    val y = c1 * exp(r1 * t) + c2 * exp(r2 * t)
    val v = c1 * r1 * exp(r1 * t) + c2 * r2 * exp(r2 * t)
    return (target + y).toFloat() to v.toFloat()
}
