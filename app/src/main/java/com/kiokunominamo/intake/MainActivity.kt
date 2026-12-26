package com.kiokunominamo.intake

import android.animation.ValueAnimator
import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import com.kiokunominamo.design.AppearanceRules
import com.kiokunominamo.design.ColorMode
import com.kiokunominamo.design.Colors
import com.kiokunominamo.design.M3ESpring
import com.kiokunominamo.design.Shape
import com.kiokunominamo.design.Size
import com.kiokunominamo.design.Space
import com.kiokunominamo.design.StateLayer
import com.kiokunominamo.design.TypeRole
import com.kiokunominamo.design.withAlpha
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

internal enum class Screen { TODAY, EDITOR, PLAN, TRENDS, FOODS, TEMPLATES, SETTINGS, SCAN, AI_IMPORT, BARCODE }

internal sealed class ScanStatus {
    data object Idle : ScanStatus()
    data object Processing : ScanStatus()
    data class Ready(
        val draft: OcrDraft,
        val rawText: String,
        val meanConfidence: Int,
        val barcode: BarcodeResult? = null
    ) : ScanStatus()
    data class Failed(val error: OcrError) : ScanStatus()
}

class MainActivity : Activity() {

    internal lateinit var store: IntakeStore
    internal lateinit var settings: IntakeSettings
    internal lateinit var c: Colors

    internal lateinit var contentHost: FrameLayout
    internal lateinit var nav: LinearLayout
    internal lateinit var fab: ImageView

    internal var screen: Screen = Screen.TODAY
    internal var selectedEpochDay: Long = LocalDate.now().toEpochDay()
    internal var todayEpochDay: Long = LocalDate.now().toEpochDay()
    internal var statusInset: Int = 0
    internal var navInset: Int = 0

    // Editor draft survives meal/food choice rebuilds. Text fields keep their own live text.
    internal var editorEntryId: Long? = null
    internal var editorMeal: Meal = Meal.BREAKFAST
    internal var editorFood: Food? = null
    internal var editorSelectingFood: Boolean = true
    internal var editorQuery: String = ""
    internal var editorQuantity: String = "1"
    /** Library link kept only for provenance; never used to reload snapshot values. */
    internal var editorSourceFoodId: Long? = null
    internal var editorSodiumKnown: Boolean = true
    internal var editorNote: String = ""
    internal var editorEatenMinute: String = ""
    internal var editorEstimated: Boolean = false

    internal var aiImportSession: AiImportSession? = null
    internal var trendRangeDays: Int = 7

    // Meal-template draft survives picker/edit dialog rebuilds.
    internal var templateEditorActive: Boolean = false
    internal var templatePickingFood: Boolean = false
    internal var templateEditingId: Long? = null
    internal var templateNameDraft: String = ""
    internal val templateItemsDraft: MutableList<MealTemplateItem> = mutableListOf()

    internal var scanImage: Bitmap? = null
    internal var scanStatus: ScanStatus = ScanStatus.Idle
    internal var barcodeImage: Bitmap? = null
    internal var barcodeStatus: BarcodeStatus? = null
    internal var barcodeTargetFoodId: Long? = null
    internal var barcodeBindingCode: String? = null
    internal var barcodeBindingFormat: String = ""
    private var captureFile: File? = null
    private var scanGeneration: Int = 0
    private val ocrExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    internal var barcodeGeneration: Int = 0
    private val barcodeExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    private var pageMotion: ValueAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        captureFile = savedInstanceState?.getString(KEY_CAPTURE_FILE)?.let { name ->
            File(CaptureFileProvider.directory(this), name).takeIf { it.isFile }
        }
        cleanupCaptureFiles(keep = captureFile)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)

        settings = IntakeSettings(this)
        settings.resolveLanguage(Locale.getDefault().toLanguageTag())
        store = IntakeStore(applicationContext)
        todayEpochDay = LocalDate.now().toEpochDay()
        selectedEpochDay = todayEpochDay
        resolveColors()

        val root = FrameLayout(this).apply { setBackgroundColor(c.surface) }
        contentHost = FrameLayout(this)
        root.addView(contentHost, FrameLayout.LayoutParams(MATCH, MATCH))

        nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(c.surfaceContainer)
        }
        root.addView(
            nav,
            FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM).apply { gravity = Gravity.BOTTOM }
        )

        fab = ImageView(this).apply {
            setImageResource(R.drawable.ic_add)
            setColorFilter(c.onPrimaryContainer)
            scaleType = ImageView.ScaleType.CENTER
            val pad = dp(16f)
            setPadding(pad, pad, pad, pad)
            background = rippleBg(
                c.primaryContainer, Shape.L, withAlpha(c.onPrimaryContainer, StateLayer.PRESSED)
            )
            contentDescription = L.t("a11y_new_intake")
            isClickable = true
            isFocusable = true
            setOnClickListener { openNewIntake() }
            pressMorph(dpf(Shape.L), dpf(Shape.LPlus))
        }
        root.addView(fab, FrameLayout.LayoutParams(dp(Size.fab), dp(Size.fab), Gravity.END or Gravity.BOTTOM))
        setContentView(root)
        applySystemBars()

        root.setOnApplyWindowInsetsListener { _, insets ->
            val top: Int
            val bottom: Int
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bars = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                )
                top = bars.top
                bottom = bars.bottom
            } else {
                @Suppress("DEPRECATION")
                top = insets.systemWindowInsetTop
                @Suppress("DEPRECATION")
                bottom = insets.systemWindowInsetBottom
            }
            if (top != statusInset || bottom != navInset) {
                statusInset = top
                navInset = bottom
                contentHost.setPadding(0, top, 0, 0)
                render(false)
            }
            insets
        }
        if (!handleAiShareIntent(intent)) render(false)
        root.post { root.requestApplyInsets() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAiShareIntent(intent)
    }

    /** Consume ACTION_SEND text without logging it; the same strict parser is used for all sources. */
    private fun handleAiShareIntent(intent: Intent?): Boolean {
        if (intent?.action != Intent.ACTION_SEND) return false
        val type = intent.type.orEmpty()
        if (!type.startsWith("text/")) return false
        scanGeneration++
        cleanupCaptureFiles()
        @Suppress("DEPRECATION")
        val raw = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() ?: ""
        AiImportPage.startFromText(this, raw, "share")
        return true
    }

    override fun onDestroy() {
        pageMotion?.cancel()
        scanGeneration++
        barcodeGeneration++
        ocrExecutor.shutdownNow()
        barcodeExecutor.shutdownNow()
        barcodeImage?.recycle()
        barcodeImage = null
        cleanupCaptureFiles()
        store.close()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        captureFile?.let { outState.putString(KEY_CAPTURE_FILE, it.name) }
        super.onSaveInstanceState(outState)
    }

    /** Resolve shared colors from preferences. Safe before the content view is installed. */
    internal fun resolveColors() {
        val night = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val dark = AppearanceRules.darkFor(settings.colorMode, night)
        val dynamicActive = AppearanceRules.dynamicActive(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S, settings.dynamicEnabled)
        val amoled = AppearanceRules.amoledFor(dark, settings.amoled)
        c = AppTheme.of(this, dark, settings.themeId, dynamicActive, amoled)
    }

    /** Update edge-to-edge system bar icon polarity after the window has a decor view. */
    internal fun applySystemBars() {
        val transparent = Color.TRANSPARENT
        window.statusBarColor = transparent
        window.navigationBarColor = transparent
        val decor = window.decorView
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            decor.windowInsetsController?.setSystemBarsAppearance(if (c.dark) 0 else mask, mask)
        } else {
            @Suppress("DEPRECATION")
            var flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            if (!c.dark) {
                flags = flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            }
            @Suppress("DEPRECATION")
            decor.systemUiVisibility = flags
        }
    }

    internal fun rebuildAfterAppearanceChange() {
        resolveColors()
        applySystemBars()
        window.decorView.setBackgroundColor(c.surface)
        contentHost.setBackgroundColor(c.surface)
        render(false)
    }

    /**
     * Rebuild the active screen. Transitions use shared expressive spatial + effects springs;
     * with animations disabled the new page is placed directly in its final state.
     */
    internal fun render(animate: Boolean) {
        pageMotion?.cancel()
        pageMotion = null
        contentHost.removeAllViews()
        val page = when (screen) {
            Screen.TODAY -> buildTodayPage()
            Screen.EDITOR -> buildEditorPage()
            Screen.PLAN -> buildPlanPage()
            Screen.TRENDS -> buildTrendsPage()
            Screen.FOODS -> buildFoodsPage()
            Screen.TEMPLATES -> buildTemplatesPage()
            Screen.SETTINGS -> buildSettingsPage()
            Screen.SCAN -> buildScanPage()
            Screen.AI_IMPORT -> buildAiImportPage()
            Screen.BARCODE -> buildBarcodePage()
        }
        page.setBackgroundColor(c.surface)
        contentHost.addView(page, FrameLayout.LayoutParams(MATCH, MATCH))
        contentHost.setBackgroundColor(c.surface)
        updateChrome()
        if (animate && Motion.enabled(this)) {
            page.alpha = 0f
            page.scaleX = 0.92f
            page.scaleY = 0.92f
            pageMotion = MotionSpec.runSprings(
                this,
                spatial = M3ESpring.expressiveDefaultSpatial,
                effects = M3ESpring.expressiveDefaultEffects
            ) { sp, ef ->
                page.alpha = ef.coerceIn(0f, 1f)
                page.scaleX = 0.92f + 0.08f * sp
                page.scaleY = 0.92f + 0.08f * sp
            }
            page.postDelayed({
                if (page.alpha < 1f && pageMotion == null) {
                    page.alpha = 1f
                    page.scaleX = 1f
                    page.scaleY = 1f
                }
            }, 700)
        }
    }

    private fun updateChrome() {
        nav.removeAllViews()
        val showNav = screen != Screen.EDITOR && screen != Screen.SCAN &&
            screen != Screen.AI_IMPORT && screen != Screen.BARCODE && screen != Screen.TEMPLATES
        nav.visibility = if (showNav) View.VISIBLE else View.GONE
        nav.setBackgroundColor(c.surfaceContainer)
        nav.setPadding(0, 0, 0, navInset)
        if (showNav) {
            val items = listOf(
                Triple(Screen.TODAY, R.drawable.ic_today, R.drawable.ic_today_fill),
                Triple(Screen.PLAN, R.drawable.ic_plan, R.drawable.ic_plan_fill),
                Triple(Screen.TRENDS, R.drawable.ic_trends, R.drawable.ic_trends_fill),
                Triple(Screen.FOODS, R.drawable.ic_foods, R.drawable.ic_foods_fill),
                Triple(Screen.SETTINGS, R.drawable.ic_settings, R.drawable.ic_settings_fill)
            )
            for ((target, outline, filled) in items) {
                val active = screen == target
                val label = L.t(
                    when (target) {
                        Screen.TODAY -> "tab_today"
                        Screen.PLAN -> "tab_plan"
                        Screen.TRENDS -> "tab_trends"
                        Screen.FOODS -> "tab_foods"
                        else -> "tab_settings"
                    }
                )
                val tint = if (active) c.onSecondaryContainer else c.onSurfaceVariant
                val item = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    isClickable = true
                    isFocusable = true
                    contentDescription = label
                    isSelected = active
                    a11yState(if (active) L.t("a11y_selected") else L.t("a11y_not_selected"))
                    background = rippleBg(Color.TRANSPARENT, Shape.XL, withAlpha(c.onSurface, StateLayer.PRESSED))
                    pressScale(0.96f)
                    setOnClickListener {
                        if (screen == target) {
                            contentHost.getChildAt(0)?.let { if (it is android.widget.ScrollView) it.smoothScrollTo(0, 0) }
                        } else {
                            screen = target
                            render(true)
                        }
                    }
                }
                val indicator = FrameLayout(this).apply {
                    background = if (active) roundBg(c.secondaryContainer, Shape.FULL) else null
                }
                indicator.addView(
                    ImageView(this).apply {
                        setImageResource(if (active) filled else outline)
                        setColorFilter(tint)
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    },
                    FrameLayout.LayoutParams(dp(Size.icon), dp(Size.icon), Gravity.CENTER)
                )
                item.addView(
                    indicator,
                    LinearLayout.LayoutParams(dp(Size.navIndicatorW), dp(Size.navIndicatorH))
                )
                item.addView(
                    txt(label, TypeRole.LabelMedium.size, if (active) c.secondary else c.onSurfaceVariant, heavy = true),
                    LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(Size.navLabelGap) }
                )
                nav.addView(item, LinearLayout.LayoutParams(0, dp(Size.navBar), 1f))
            }
        }
        fab.visibility = if (screen == Screen.TODAY) View.VISIBLE else View.GONE
        fab.contentDescription = L.t("a11y_new_intake")
        fab.setColorFilter(c.onPrimaryContainer)
        fab.background = rippleBg(
            c.primaryContainer, Shape.L, withAlpha(c.onPrimaryContainer, StateLayer.PRESSED)
        )
        fab.pressMorph(dpf(Shape.L), dpf(Shape.LPlus))
        (fab.layoutParams as FrameLayout.LayoutParams).apply {
            gravity = Gravity.END or Gravity.BOTTOM
            marginEnd = dp(Space.page)
            bottomMargin = dp(Size.fabBottomMargin) + navInset
        }
        fab.requestLayout()
        fab.bringToFront()
    }

    internal fun switchTab(target: Screen) {
        screen = target
        render(true)
    }

    internal fun openNewIntake(meal: Meal? = null) {
        cleanupCaptureFiles()
        screen = Screen.TODAY
        editorEntryId = null
        editorMeal = meal ?: defaultMealForNow()
        editorFood = null
        editorSelectingFood = true
        editorQuery = ""
        editorQuantity = "1"
        editorSourceFoodId = null
        editorSodiumKnown = true
        editorNote = ""
        editorEatenMinute = ""
        editorEstimated = false
        screen = Screen.EDITOR
        render(true)
    }

    internal fun openEditIntake(id: Long) {
        val entry = store.entryById(id) ?: return
        editorEntryId = entry.id
        editorMeal = entry.meal
        // Snapshot is authoritative. A library edit must never rewrite an old record when it
        // is opened here; foodId stays only as a provenance/reuse link.
        editorFood = Food(id = 0L, builtInKey = entry.foodKey, name = entry.foodName, serving = entry.serving, unit = entry.unit)
        editorSourceFoodId = entry.foodId
        editorSodiumKnown = entry.sodiumKnown
        editorNote = entry.note
        editorEatenMinute = entry.eatenMinute?.let { IntakeRules.formatEatenMinute(it) }.orEmpty()
        editorEstimated = entry.estimated
        editorSelectingFood = false
        editorQuery = ""
        editorQuantity = formatQuantity(entry.quantity)
        selectedEpochDay = entry.epochDay
        screen = Screen.EDITOR
        render(true)
    }

    internal fun defaultMealForNow(): Meal = when (LocalTime.now().hour) {
        in 5..9 -> Meal.BREAKFAST
        in 10..14 -> Meal.LUNCH
        in 15..20 -> Meal.DINNER
        else -> Meal.SNACK
    }

    internal fun openEditorWithRecognizedFood(food: Food) {
        cleanupCaptureFiles()
        editorEntryId = null
        editorMeal = defaultMealForNow()
        editorFood = food
        editorSourceFoodId = food.id.takeIf { it > 0L }
        editorSodiumKnown = true
        editorNote = ""
        editorEatenMinute = ""
        editorEstimated = false
        editorSelectingFood = false
        editorQuery = ""
        editorQuantity = "1"
        screen = Screen.EDITOR
        render(true)
    }

    internal fun leaveOcr() {
        scanGeneration++
        cleanupCaptureFiles()
        screen = Screen.TODAY
        render(true)
    }

    internal fun startAiFilePicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(
                Intent.EXTRA_MIME_TYPES,
                arrayOf("application/json", "text/plain", "text/*")
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQUEST_AI_FILE)
        } catch (e: Exception) {
            toast(L.t("ai_file_read_fail"))
        }
    }

    internal fun startBackupExport() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, "kioku-intake-backup-${LocalDate.now()}.json")
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQUEST_BACKUP_EXPORT)
        } catch (e: Exception) {
            toast(L.t("backup_export_failed"))
        }
    }

    internal fun startBackupImport() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/plain", "text/*"))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQUEST_BACKUP_IMPORT)
        } catch (e: Exception) {
            toast(L.t("backup_import_error_title"))
        }
    }

    internal fun startCsvExport() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/csv"
            putExtra(Intent.EXTRA_TITLE, "kioku-intake-analysis-${LocalDate.now()}.csv")
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQUEST_BACKUP_CSV)
        } catch (e: Exception) {
            toast(L.t("backup_export_failed"))
        }
    }

    /** Launch the system document picker; no storage or camera permission is requested. */
    internal fun startOcrPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQUEST_OCR_IMAGE)
        } catch (e: Exception) {
            toast(L.t("ocr_no_picker"))
        }
    }

    /**
     * Launch the system camera app for a full-resolution still into a private cache file.
     * The camera receives a temporary write grant for exactly that content URI; no CAMERA or
     * storage runtime permission is needed by Kioku Intake itself.
     */
    internal fun startCameraCapture() {
        val dir = try {
            CaptureFileProvider.directory(this)
        } catch (e: Exception) {
            toast(L.t("ocr_no_camera"))
            return
        }
        cleanupCaptureFiles()
        val file = try {
            File.createTempFile("capture_", ".jpg", dir)
        } catch (e: Exception) {
            toast(L.t("ocr_no_camera"))
            return
        }
        captureFile = file
        val output = CaptureFileProvider.uriFor(file)
        val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
            putExtra(MediaStore.EXTRA_OUTPUT, output)
            clipData = ClipData.newRawUri("kioku-label-capture", output)
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQUEST_OCR_CAMERA)
        } catch (e: Exception) {
            file.delete()
            captureFile = null
            toast(L.t("ocr_no_camera"))
        }
    }

    /** Barcode-only capture path; it never routes through the OCR worker or ONNX models. */
    internal fun startBarcodeCapture(targetFoodId: Long? = null) {
        barcodeTargetFoodId = targetFoodId
        barcodeBindingCode = null
        val dir = try {
            CaptureFileProvider.directory(this)
        } catch (e: Exception) {
            toast(L.t("barcode_no_camera"))
            return
        }
        cleanupCaptureFiles()
        val file = try {
            File.createTempFile("barcode_", ".jpg", dir)
        } catch (e: Exception) {
            toast(L.t("barcode_no_camera"))
            return
        }
        captureFile = file
        val output = CaptureFileProvider.uriFor(file)
        val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
            putExtra(MediaStore.EXTRA_OUTPUT, output)
            clipData = ClipData.newRawUri("kioku-barcode-capture", output)
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQUEST_BARCODE_CAMERA)
        } catch (e: Exception) {
            file.delete()
            captureFile = null
            toast(L.t("barcode_no_camera"))
        }
    }

    internal fun startBarcodePicker(targetFoodId: Long? = null) {
        barcodeTargetFoodId = targetFoodId
        barcodeBindingCode = null
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQUEST_BARCODE_IMAGE)
        } catch (e: Exception) {
            toast(L.t("ocr_no_picker"))
        }
    }

    internal fun leaveBarcode() {
        barcodeGeneration++
        barcodeImage?.let { if (!it.isRecycled) it.recycle() }
        barcodeImage = null
        barcodeStatus = null
        barcodeTargetFoodId = null
        barcodeBindingCode = null
        barcodeBindingFormat = ""
        cleanupCaptureFiles()
        screen = Screen.TODAY
        render(true)
    }

    /** Delete only the app's own OCR capture cache; never touches picked document images. */
    private fun cleanupCaptureFiles(keep: File? = null) {
        try {
            val dir = CaptureFileProvider.directory(this)
            dir.listFiles()?.forEach { if (it.isFile && it != keep) it.delete() }
        } catch (_: Exception) {
            // Cache cleanup is best-effort and must never block navigation/teardown.
        }
        captureFile = keep?.takeIf { it.isFile }
    }

    @Deprecated("Framework activity result API for minSdk 26")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_OCR_IMAGE && resultCode == RESULT_OK) {
            data?.data?.let {
                cleanupCaptureFiles()
                startOcr(it)
            }
        } else if (requestCode == REQUEST_OCR_CAMERA) {
            if (resultCode == RESULT_OK) {
                val captured = captureFile
                if (captured != null && captured.isFile) {
                    startOcr(CaptureFileProvider.uriFor(captured))
                } else {
                    toast(L.t("ocr_no_camera"))
                }
            } else {
                cleanupCaptureFiles()
            }
        } else if (requestCode == REQUEST_AI_FILE && resultCode == RESULT_OK) {
            data?.data?.let { AiImportPage.importFromUri(this, it) }
        } else if (requestCode == REQUEST_BARCODE_CAMERA) {
            if (resultCode == RESULT_OK) {
                val captured = captureFile
                if (captured != null && captured.isFile) {
                    startBarcodeDecode(CaptureFileProvider.uriFor(captured))
                } else {
                    barcodeTargetFoodId = null
                    toast(L.t("barcode_no_camera"))
                }
            } else {
                barcodeTargetFoodId = null
                cleanupCaptureFiles()
            }
        } else if (requestCode == REQUEST_BARCODE_IMAGE) {
            if (resultCode == RESULT_OK) {
                data?.data?.let { startBarcodeDecode(it) }
            } else {
                barcodeTargetFoodId = null
            }
        } else if (requestCode == REQUEST_BACKUP_EXPORT && resultCode == RESULT_OK) {
            data?.data?.let { BackupPage.exportJson(this, it) }
        } else if (requestCode == REQUEST_BACKUP_CSV && resultCode == RESULT_OK) {
            data?.data?.let { BackupPage.exportCsv(this, it) }
        } else if (requestCode == REQUEST_BACKUP_IMPORT && resultCode == RESULT_OK) {
            data?.data?.let { BackupPage.importJson(this, it) }
        }
    }

    /** Pure-Java ZXing decode in the UI process; no OCR worker/ONNX process is started. */
    internal fun startBarcodeDecode(uri: Uri) {
        val generation = ++barcodeGeneration
        barcodeImage?.let { if (!it.isRecycled) it.recycle() }
        barcodeImage = null
        barcodeBindingCode = null
        barcodeBindingFormat = ""
        barcodeStatus = BarcodeStatus.Decoding
        screen = Screen.BARCODE
        render(true)
        val appContext = applicationContext
        val targetId = barcodeTargetFoodId
        barcodeExecutor.submit {
            try {
                val bitmap = OcrImages.loadPreview(appContext, uri, maxDim = 1800)
                val decoded = BarcodeScanner.scan(bitmap)
                runOnUiThread {
                    if (generation != barcodeGeneration || isDestroyed) {
                        bitmap.recycle()
                        return@runOnUiThread
                    }
                    barcodeImage = bitmap
                    if (decoded == null) {
                        barcodeStatus = BarcodeStatus.Failed
                        render(false)
                        return@runOnUiThread
                    }
                    val code = decoded.value
                    val format = decoded.displayFormat
                    val target = targetId?.let { store.foodById(it) }
                    if (target != null) {
                        when (val bound = store.bindBarcode(target.id, code, format)) {
                            is BarcodeBindResult.Bound, is BarcodeBindResult.AlreadyOnFood -> {
                                barcodeTargetFoodId = null
                                barcodeStatus = BarcodeStatus.Matched(code, format, target)
                                toast(L.t("barcode_linked"))
                            }
                            is BarcodeBindResult.Conflict -> {
                                barcodeTargetFoodId = null
                                barcodeStatus = BarcodeStatus.Unmatched(code, format, bound.existingFoodName)
                            }
                            BarcodeBindResult.FoodMissing -> {
                                barcodeTargetFoodId = null
                                barcodeStatus = BarcodeStatus.Unmatched(code, format, null)
                            }
                        }
                    } else {
                        val food = store.foodForBarcode(code)
                        barcodeStatus = if (food != null) BarcodeStatus.Matched(code, format, food)
                        else BarcodeStatus.Unmatched(code, format, null)
                    }
                    render(false)
                }
            } catch (e: Throwable) {
                runOnUiThread {
                    if (generation == barcodeGeneration && !isDestroyed) {
                        barcodeStatus = BarcodeStatus.Failed
                        render(false)
                    }
                }
            }
        }
    }

    /** Decode and recognize on one background worker; results are generation-guarded. */
    internal fun startOcr(uri: Uri) {
        val generation = ++scanGeneration
        scanStatus = ScanStatus.Processing
        screen = Screen.SCAN
        render(true)
        val appContext = applicationContext
        ocrExecutor.submit {
            try {
                val bitmap = OcrImages.loadPreview(appContext, uri)
                if (generation != scanGeneration || isDestroyed) {
                    bitmap.recycle()
                    return@submit
                }
                runOnUiThread {
                    if (generation == scanGeneration && !isDestroyed) {
                        if (scanImage !== bitmap) scanImage?.recycle()
                        scanImage = bitmap
                        render(false)
                    } else if (generation != scanGeneration) {
                        bitmap.recycle()
                    }
                }
                val recognition = OcrWorkerClient.recognizeBest(appContext, uri)
                val rawParsed = OcrParser.parse(recognition.lines)
                val repaired = OcrLineRepair.apply(recognition.lines)
                val parsed = OcrParser.parse(repaired.lines)
                var draft = OcrResultPolicy.apply(
                    parsed, recognition.ambiguousTables, recognition.orientationDegrees
                )
                draft = OcrValueRecovery.apply(draft, repaired.lines)
                val repairAffected = repaired.changed && (
                    rawParsed.kcal != parsed.kcal || rawParsed.protein != parsed.protein ||
                        rawParsed.carbs != parsed.carbs || rawParsed.fat != parsed.fat ||
                        rawParsed.nameConfidence != parsed.nameConfidence ||
                        rawParsed.servingConfidence != parsed.servingConfidence ||
                        rawParsed.kcalConfidence != parsed.kcalConfidence ||
                        rawParsed.proteinConfidence != parsed.proteinConfidence ||
                        rawParsed.carbsConfidence != parsed.carbsConfidence ||
                        rawParsed.fatConfidence != parsed.fatConfidence
                    )
                if (repairAffected) draft = draft.copy(notices = draft.notices + OcrNotice.TEXT_REPAIRED)
                val uprightPreview = if (recognition.orientationDegrees != 0) {
                    OcrImages.loadPreview(appContext, uri, rotationDegrees = recognition.orientationDegrees)
                } else null
                runOnUiThread {
                    if (generation == scanGeneration && !isDestroyed) {
                        if (uprightPreview != null) {
                            val previous = scanImage
                            scanImage = uprightPreview
                            if (previous !== uprightPreview) previous?.recycle()
                        }
                        scanStatus = ScanStatus.Ready(
                            draft, recognition.text, recognition.meanConfidence, recognition.barcode
                        )
                        render(false)
                    } else {
                        uprightPreview?.let { if (!it.isRecycled) it.recycle() }
                    }
                }
            } catch (e: Throwable) {
                val code = (e as? OcrException)?.code ?: OcrError.RECOGNITION_FAILED
                android.util.Log.e("KiokuOcr", "OCR failed: $code", e)
                runOnUiThread {
                    if (generation == scanGeneration && !isDestroyed) {
                        scanStatus = ScanStatus.Failed(code)
                        render(false)
                    }
                }
            }
        }
    }

    internal fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    @Deprecated("Framework back callback for minSdk 26")
    override fun onBackPressed() {
        when (screen) {
            Screen.TODAY -> @Suppress("DEPRECATION") super.onBackPressed()
            Screen.EDITOR -> {
                screen = Screen.TODAY
                render(true)
            }
            Screen.SCAN -> {
                leaveOcr()
            }
            Screen.AI_IMPORT -> {
                leaveAiImport()
            }
            Screen.BARCODE -> {
                if (barcodeBindingCode != null) {
                    barcodeBindingCode = null
                    barcodeBindingFormat = ""
                    render(false)
                } else {
                    leaveBarcode()
                }
            }
            Screen.TEMPLATES -> leaveTemplates()
            else -> {
                screen = Screen.TODAY
                render(true)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Date rollover while the app is backgrounded keeps the visible day truthful.
        val nowDay = LocalDate.now().toEpochDay()
        if (nowDay != todayEpochDay) {
            todayEpochDay = nowDay
            if (screen == Screen.TODAY && selectedEpochDay != nowDay) selectedEpochDay = nowDay
            render(false)
        }
    }

    private companion object {
        const val REQUEST_OCR_IMAGE = 4201
        const val REQUEST_OCR_CAMERA = 4202
        const val REQUEST_AI_FILE = 4203
        const val REQUEST_BARCODE_CAMERA = 4204
        const val REQUEST_BARCODE_IMAGE = 4205
        const val REQUEST_BACKUP_EXPORT = 4210
        const val REQUEST_BACKUP_CSV = 4211
        const val REQUEST_BACKUP_IMPORT = 4212
        const val KEY_CAPTURE_FILE = "ocr_capture_file"
    }
}

internal fun formatQuantity(q: Double): String {
    val rounded = Math.round(q * 10_000.0) / 10_000.0
    return if (Math.abs(rounded - Math.round(rounded)) < 0.0001) Math.round(rounded).toString()
    else String.format(Locale.US, "%.4f", rounded).trimEnd('0').trimEnd('.')
}
