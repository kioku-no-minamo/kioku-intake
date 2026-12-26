# kioku-intake · 架构

## 技术基线

- 纯 Android framework：`Activity` + 手写 View，Kotlin，无 AndroidX、Compose、Material Components。
- 无 Gradle：`build.ps1` / `build.sh` 直接用 aapt2 → javac(R) → kotlinc → d8 → zipalign → apksigner。
- `shared/` 是 `kioku-design` git submodule（v0.1.1）。App 只消费共享 token/颜色/弹簧，不修改共享仓库。
- minSdk 26，targetSdk 36，compileSdk android-37.0；包名 `com.kiokunominamo.intake`，版本 `0.10.0`，versionCode 12。
- 无 `INTERNET` 权限、`allowBackup=false`。
- v0.4.0 内置 RapidOcrAndroidOnnx 1.3.0（Apache-2.0）离线 OCR + ZXing core 3.5.3（Apache-2.0，纯Java）条码：AAR在`third_party/ocr/`，ZXing JAR在`third_party/barcode/`，二者编入同一DEX；四ABI `libonnxruntime.so`+`libRapidOcr.so`、PP-OCRv3 det/rec与v2 cls模型、字典从AAR打进APK。OCR只在私有`:ocr` provider进程运行。v0.2 Tesseract已移除。除OCR/条码依赖外仍无第三方运行库。

## 源码地图

| 文件 | 责任 |
| --- | --- |
| `IntakeDomain.kt` | 纯 Kotlin 模型 `Meal/Nutrition/Food/IntakeEntry/DailyPlan/FoodUnit/FoodBarcode/MealTemplate/BodyLog`、`IntakeRules`、`IntakeMath` |
| `SeedFoods.kt` | 24 个内置食物的稳定 key、中文 fallback 与每份参考营养值 |
| `L.kt` | 中 / 英文运行时文案与内置食物本地化；`COPY_STYLE` 约束 |
| `IntakeStore.kt` | `SQLiteOpenHelper` 持久化、自定义食物 CRUD、摄入 upsert、计划、`IntakeSettings` |
| `AiImport.kt` | 纯Kotlin AI摄入协议：严格JSON、宽松信封、逐字段校验/编辑重验、对账/重复、双语Prompt builder |
| `AiImportPage.kt` | Settings AI区块、Prompt上下文弹窗、AI草稿预览/选择/编辑/补全/确认与事务入库 |
| `BarcodePage.kt` | 纯ZXing条码页：命中/未命中/失败三态、食物绑定搜索、多条码增删、直达已选食物编辑器 |
| `Backup.kt` | 纯Kotlin完整JSON备份编解码与CSV分析表（逐日汇总+逐条合计） |
| `BackupPage.kt` | Settings数据区块、SAF JSON导出/导入、CSV导出、恢复确认/回滚提示 |
| `TemplatesPage.kt` | 本地组合餐模板列表/编辑：原料选食物、目标g/ml调整、整体或展开写入 |
| `Trends.kt` | 纯Kotlin趋势聚合：7/30日序列、有记录日均值、宏量能量占比、体重序列/变化、饮水均值 |
| `TrendCharts.kt` | 原生Canvas热量柱状图（目标虚线）、宏量堆叠占比条、体重折线 |
| `TrendsPage.kt` | Trends页面：7/30切换、hero、宏量/钠卡、体重饮水记录与保存 |
| `OcrConversions.kt` | 纯Kotlin OCR换算：kJ↔kcal、每100g/mL↔每份、GB28050 NRV辅助回算、Review降级 |
| `AppTheme.kt` | 共享 `ThemeResolver` 的 Android 桥；API 31+ 读取 system Dynamic Color |
| `Motion.kt`、`SpringValue.kt` | 从 Ledger 适配的薄 Android 动效层；曲线/token 全部来自 `shared` |
| `UiKit.kt` | `txt`（TypeRole）、字体回退链、形状/ripple/corner helpers、`BarView`、`ToggleView`、M3E 按钮 / chip / connected group / section header / full-round field |
| `MainActivity.kt` | 单 Activity 宿主、屏幕状态、外观刷新、底部导航、FAB、页面弹簧入场、系统栏 insets、AI分享/文件Intent |
| `TodayPage.kt` | Home品牌大标题+副标题、tonal日期切换、能量hero、三项计划进度+钠总量、四餐分组与记录行 |
| `EditorPage.kt` | 新建/编辑摄入：餐次、可搜索食物列表、已选食物详情、份量步进/输入、实时 hero、保存/删除 |
| `FoodsPage.kt` | 食物总数 hero、自定义食物列表（编辑/删除）、内置食物只读列表 |
| `PlanPage.kt` | 每日能量 hero、三大营养素目标、计划编辑与就地校验 |
| `SettingsPage.kt` | 当前外观 hero、7 个主题、颜色模式、Dynamic Color、AMOLED、语言、AI摄入导入、关于 |
| `Dialogs.kt` | M3E `MdDialog`、通用错误映射、自定义食物表单、删除确认 |
| `OcrEngine.kt` | 图片解码/EXIF/额外旋转、灰度+自动对比度、7MP/12MP/3.6MP栅格预算、RapidOCR ONNX识别与文字框提取 |
| `OcrWorker.kt` | 私有`:ocr` ContentProvider与阻塞客户端；每轮识别后回收进程；方向/备用栅格重试编排 |
| `RapidOcrRows.kt` | 纯Kotlin：按标签列簇与表边界重组碎片框，拆分竖排矿物合并框，检测多表、零克混淆与最低分置信度 |
| `OcrLineRepair.kt` | 纯Kotlin：受限OCR字符/单位修复，改动行强制<65并标通知 |
| `OcrValueRecovery.kt` | 纯Kotlin：安全的相邻行第二克值恢复，仅非多表+带值饱和脂肪行，标推断通知 |
| `OcrResultPolicy.kt` | 纯Kotlin：显式名称才保留、多表全部Review、旋转/修复通知、方向数字证据 |
| `BarcodeScanner.kt` | ZXing纯Java解码EAN/UPC/Code128、4方向，返回`BarcodeResult` |
| `CaptureFileProvider.kt` | 私有缓存JPEG的受限ContentProvider；相机单次写授权、路径校验、OpenableColumns |
| `OcrParser.kt` | 纯 Kotlin 营养标签解析为保守的 `OcrDraft`（含钠mg），不依赖 Android |
| `ScanPage.kt` | OCR三态页面、原图（旋转后正向）预览、通知卡、商品条码卡、可编辑草稿、识别原文 |

## 离线 AI 摄入导入（v0.7.0）

**v0.10 扩展**：Prompt 模式新增 `ESTIMATE`（外食/堂食，输出 schema_version 2）与既有 `LABEL`（schema_version 1，严格抄录）；`AiImport.parse` 接受1/2。v2可选`sodium_mg`（absent/null → `sodiumKnown=false`）、`estimated`（v2缺省true）、`confidence`（low/medium/high）、`note`（≤280）、`time`（HH:mm→eatenMinute）；非法metadata逐字段进reasons。`recordFromText`新增schemaVersion参数并保留metadata。低置信估算行在预览默认不勾选；valid卡片展示估算/置信度/时间/备注/未知钠；`toEntry`把metadata写入快照。v1字段/语义保持不变。

- App不内置/调用AI：`Settings → AI摄入导入`只提供Prompt复制、剪贴板/SAF文件导入及`ACTION_SEND text/plain`接收；无AI SDK、无HTTP客户端、无新权限。Manifest仅增加`launchMode=singleTop`与`SEND text/plain` intent-filter，仍无`INTERNET`。`MainActivity.onNewIntent`复用同一`AiImportPage.startFromText`，分享文本不写日志。
- `AiImport.parse`：先宽松定位JSON对象（整段/代码围栏/配对花括号/BOM），再用手写RFC8259严格parser；`schema_version`必须是整数1；`records`非空。逐行同时收集`MISSING/INVALID/UNSUPPORTED_MEAL/NOT_OBJECT`；数值通过`IntakeRules.validateCustomFood`单字段探测与`parseQuantity`校验，与原手动规则一致。未知键只进`ignored`。
- `AiRecord`保留原始文本与已解析类型值，合法行`toEntry()`成`IntakeEntry`快照（foodId/foodKey=null）。`recordFromText`编辑重验；`expected_kcal`合计含可解析的拒绝行、差>0.01仅警告；重复按日期/餐次/NFKC归一食物名/servings/kcal/份与`store.allEntries`匹配。
- `AiImportPage`：Prompt弹窗三上下文开关；唯一hero计数；可导入默认all selected、逐行ToggleView/全选/清空；待补全逐条原因与同一编辑表单；`MdDialog`支持内容显式高度，使10字段编辑表单在固定高度ScrollView内可滚动、Save/Cancel固定。确认后`IntakeStore.insertEntries`在单事务逐条插入，失败回滚；成功清草稿回Home（优先今天，否则首日）并弹条数。无自动备份/导入历史；session仅Activity内存。
- `AiPrompt`按`L.lang`生成中/英文提示词，只注入用户选的当前日期、24条内置参考与可选自定义食物名称/每份营养；枚举食物营养为估算，提示词禁止编造日期/餐次并要求不确定填null。完整协议与隐私边界见 [AI_IMPORT.md](AI_IMPORT.md)。

## 数据模型与 SQLite（schema 5）

`kioku-intake.db`：

- `foods(id, built_in_key, name, serving, kcal, protein, carbs, fat, sodium, archived)`：v0.8新增`archived`；自定义食物删除变为软归档（`archived=1`），`foods()`默认过滤但历史/备份保留。
- `food_barcodes(id, food_id, code UNIQUE, format, created_at)`：一食物多条码、一条码仅一个有效食物；`food_units(id, food_id, label, amount, unit, sort_order)`：常用换算单位，unit仅g/ml。
- `entries(..., unit_fat, unit_sodium, created_at)`：v0.6新增 `unit_sodium` mg快照。`Nutrition` 新增 `sodiumMg:Double=0`，`scaled/plus/minus/summarize/totalsByMeal/isZero` 都包含钠。`IntakeEntry.total = unit × quantity` 仍不落库。
- v0.10 `entries` 追加 `note`, `eaten_minute`, `estimated`, `sodium_known`（默认 `''`, NULL, 0, 1）；`IntakeEntry` 对应 `note/eatenMinute/estimated/sodiumKnown`。`summaryTotal`在未知钠时把钠置0，`summarize/totalsByMeal`使用它；`unknownSodiumCount`供Home/Trends提示。`eatenMinute`是本地 wall-clock 分钟，故意不用`createdAt`代替进食时间。
- `DB_VERSION=5`；`onUpgrade` 逐级纯增量迁移：v0.6加钠列并回填内置钠（旧快照钠为0），v0.8加`archived/sodium_mg`与新表，v0.9加模板与身体记录表，v0.10加entries元数据列。均不删数据；模拟器实测v0.7.1 schema2→v0.8 schema3保留134kcal/旧钠，v0.8 schema3→v0.9 schema4保留条码/单位/钠上限/摄入，v0.9 schema4→v0.10 schema5保留748kcal/模板/体重。
- `plan(id=1, kcal, protein, carbs, fat, sodium_mg)`：v0.8新增可空`sodium_mg`；`DailyPlan.sodiumLimitMg=null`沿用一般成人2,000mg参考，填写1–50000mg则Home Sodium采用个人上限。
- `meal_templates(id, name, created_at, updated_at)` + `meal_template_items(id, template_id, food_id, quantity, sort_order)`：v0.9；模板项只存 foodId+quantity（0.01–50），实时按当前食物营养汇总；删除/编辑模板不影响已写入的摄入。
- `body_logs(epoch_day PRIMARY KEY, weight_kg, water_ml)`：v0.9；同一天一行、两值均可空；趋势页只编辑今天、按周期查询历史。

写入约束：

- 摄入份量 `IntakeRules.parseQuantity`：0.01–50，最多四位小数，折叠全角数字/句点/符号；`quantityForAmount`用于目标g/ml反算，`scaledServingAmount`解析每份打印量，`validateFoodUnit`校验常用单位。
- 自定义食物：name 1–60、serving 1–30 字符；kcal 0–5000；每个宏量 0–1000 g；kcal/宏量最多两位小数。
- 计划：kcal 整数 1–20000；宏量 0–2000 g，最多一位小数。
- `deleteCustomFood(id)` 只作用于 `built_in_key IS NULL` 的自定义食物，不级联删除摄入；因此快照保留。
- v0.8 `deleteCustomFood` 实现为自定义食物软归档；`IntakeStore.replaceAll(payload)`在单事务内替换 foods/barcodes/units/entries/plan/templates/body_logs，失败回滚。JSON备份v1为向后兼容扩展：`templates`/`body_logs`、entry metadata缺失时按空/null/false/true导入。
- **快照权威（v0.10）**：`openEditIntake`只从`entry.*`构造编辑快照，`foodId`仅保留为来源链接；不会用当前`foodById`覆盖。`EditorPage`的「改食物信息」编辑当前快照（名称/份量/每份营养/可选钠），不写Foods；「保存并加入食物库」显式创建custom food并回写`foodId`。New Intake picker的「手动录入未收录食物」生成`foodId=null`快照。`copyPreviousMeal`清空note/eatenMinute，保留estimated/sodiumKnown。
- 输入在领域层校验；UI 映射 `IntakeError` 为事实型本地化错误，不写入非法值。

偏好单独存 `SharedPreferences("kioku-intake")`：`theme_preset`、`dynamic_color`（默认 true）、`color_mode`（默认 system）、`amoled_dark`（默认 false）、`language`（system/zh/en）。不进入摄入数据。

## 界面与设计约束

- 每屏（Home / Editor / Foods / Plan / Settings等等）恰好一个 `primaryContainer` hero；`tools/check_m3e.py` 静态计数。
- Home：模仿Kioku Ledger大标题——DisplaySmall heavy `Kioku Intake` + TitleMedium onSurfaceVariant副标题；下方surfaceContainerHigh tonal全圆日期切换条；hero非对称`[XXL, XXL, L, XXL]`；同一行两个等权、铺满到卡片边缘的TONAL快捷按钮（相机「拍照」`ic_camera` / 相册`ic_gallery`「从相册导入」）；两者等权，FAB与hero保持唯一高权重。营养卡为`secondaryContainer`+`XLPlus 32`：三项计划进度用`fmtOneDecimal`（值/目标都固定一位小数），末项Sodium在计划未设上限时显示`Upper limit`+2,000mg参考，设置后显示`Daily limit`并采用`plan.sodium_mg`；有独立进度条与说明，超上限进度条用`c.error`。Meals标题行提供「扫条码记一顿」与计数。餐次为`surfaceContainerLow`+`XL 28`：空餐次为单行卡（图标+餐名+No entries+复制上一次+餐次`+`），非空卡头也有复制/餐次`+`；内嵌`surfaceContainerHigh`+`L 16`分段行。记录行把`IntakeRules.scaledServingAmount(serving,quantity)`的最终g/ml（如35g）用onSurface medium前置，`×0.35`为BodySmall次要信息；无法解析g/ml时回退原份量文案。底部5个标签为Home/Plan/Trends/Foods/Settings。
- 计划：hero 能量目标；`tertiaryContainer` 宏量目标卡；计划编辑用 `surfaceContainerLow` 分组 + full-round fields。
- 食物库：hero 总数；自定义 / 内置分组；内置行无点击反馈，自定义行可点编辑并带独立删除按钮。
- 设置：hero 当前外观；主题 chip 选中 FULL + check + secondaryContainer；connected group 用于互斥颜色模式/语言；AMOLED 只经共享 `AppearanceRules/ThemeResolver` 生效。
- 字体：`Font.of` 构建 Roboto → Noto Sans SC → Noto Sans JP fallback（API 29+ `CustomFallbackBuilder`）。`txt` 统一将字号吸附到 `TypeRole`，`heavy` 用共享 `emphasizedWeight()`。
- 颜色：页面只使用 `c.*` 角色或对其 `withAlpha` / `mix`；不定义营养平行色板。框架常量只允许透明（UiKit 的 Toggle 混色也仅对传入的角色色做通道插值）。
- 动作：`m3Button` 视觉 40dp、外部 48dp 触达；FAB 56dp、L16 → L20 `pressMorph`；`iconButton` 48dp + contentDescription；按压 0.97 fast spatial。
- 动效：页面/FAB/按钮全部共享 `M3ESpring`；`MotionSpec.runSprings` 同时驱动 spatial（scale）与 effects（alpha），系统关闭动画时落终态；`SpringValue` 为可中断 value+velocity 弹簧。没有 cubic-bezier / 固定主过渡时长 / DynamicAnimation。

## 组合餐模板、趋势与体重/饮水（v0.9.0）

- 模板：`MealTemplate.totalNutrition(foodById)`逐项`food.unit.scaled(quantity)`求和；模板合计实时反映食物营养修改。`validateTemplate`要求名称1–60、至少1项、每项份量0.01–50；`saveTemplate`单事务写入模板并重写items。录入两种模式：`asOne=true`生成一条`foodId=null`、名称=模板名、serving=「1份（组合餐）」、unit=模板合计的快照；`asOne=false`按当前food逐项生成`IntakeEntry`（保留foodId/foodKey/serving/quantity/unit快照），随后可在Editor单条调整。两者均不写回模板。
- 趋势：`TrendMath.build(entries,today,days)`生成从`today-days+1`到today的连续日点（无记录日=0且`logged=false`）；hero的日均只除以有记录天数，并在副标题明确`x of y days logged`；钠均值同样按有记录日均值。宏量占比用能量4/4/9 kcal/g归一；`MacroShareBarView`仅用现有`c.primary/c.tertiary/c.secondary`角色，不新增营养平行色板。`CalorieBarChartView`用`c.primary`画圆角柱、目标虚线用`withAlpha(c.onSurface,.55)`、`fmtKcal`尺度；无数据日仍保留完整轴与虚线。`WeightLineChartView`仅绘制有体重记录的日，单点也能绘制圆点。全部为原生`Canvas`，无图表库。
- 体重/饮水：`validateBodyLog(epochDay,weight,water)`可选字段；非空体重20–300kg、饮水1–10000ml、最多两位小数；两项都空=删除该日记录（UI提示已清除）。`bodyLogs(from,to)`按日升序；模板与body_logs都进入JSON备份，旧v1备份缺省为空。

## 离线 OCR、钠、拍摄与条码（v0.6.0）

- Today 有 FILLED「拍摄标签」`startCameraCapture()` 与 TONAL「识别营养标签」`startOcrPicker()`。相机：`ACTION_IMAGE_CAPTURE` + `EXTRA_OUTPUT` 指向 `CaptureFileProvider` 的私有缓存空JPEG URI，读/写URI grant + ClipData只给该文件；无CAMERA/存储权限/新依赖。相册：`ACTION_OPEN_DOCUMENT image/*`。Ready/Failed页提供Retake photo与从相册重选。
- 拍摄文件在`cacheDir/ocr-captures/capture_*.jpg`：相机拍完全分辨率JPEG并Done后`onActivityResult(4202)`进入同一`startOcr(contentUri)`；取消删除。`onSaveInstanceState`保存当前缓存文件名，`onCreate`清理孤儿，重新拍摄/相册选图/返回/保存/手动新建/onDestroy删除。Provider exported=false、grantUriPermissions=true，仅打开规范路径下的cache文件，防路径穿越；外部相册文档不复制。
- `startOcr(uri)` 在单一后台 executor：先`OcrImages.loadPreview`给UI显示轻量RGB预览；`OcrWorkerClient.recognizeBest`经Binder调用私有`:ocr` worker（`exported=false`）。worker完成`OcrImages.load`→`OcrEngine.recognize`（RapidOCR+`BarcodeScanner`）→`RapidOcrRows.analyze`；每次返回后客户端shutdown并等子进程消失。**native引擎绝不进UI进程**：实测每次native RSS增加0.2–1.9GB且不回落；现在106次连续扫描父进程RSS126–143MB。`scanGeneration`使旧任务结果失效；OCR文本/条码不落DB/cache/log，不写调试日志；拍摄临时JPEG按上述生命周期清理。
- 方向：首遍0°数字证据为0才试90/270/180°（独立worker）；识别成功则预览也重载为正向并加`ROTATED_FOR_OCR`。栅格：默认7MP/3200px；四宏量证据<4时再试detail12MP/4000px与compact3.6MP/2600px（独立worker），以修复后数字字段最多为优。备用/大图遍失败保留已有结果；OOM/worker死亡映射`WORKER_FAILED`可见错误。
- RapidOCR检测框是碎片。`RapidOcrRows`只把框首营养标签作锚，并按左缘聚类列；数值片段只归同列簇且位于锚点右侧的最近标签。重复主营养素锚点⇒多表：只选最左表解析，`allLines`保留全部；`OcrResultPolicy`将可见字段全部压到<65并加`MULTIPLE_TABLES`。行置信度取锚点+附件最低分，防止低分数字被高分标签掩盖。`bo/b0/Og/0`等零克混淆只对宏量锚点规范`0g`。
- `OcrLineRepair`修复有证据的字符/单位（4.69→4.6g、08→0g、手焦→千焦、OkJ→0kJ、碳水花合物等），任何改动行强制≤64。`OcrParser`在宏量段内尝试后续数字候选。`OcrValueRecovery`仅在非多表、脂肪缺失、蛋白行含两个克值、另有带值饱和脂肪行时取第二克值作脂肪并标`INFERRED_FROM_ROW`/≤64；不根据能量或NRV猜值。
- 名称：解析器优先显式食品名称/产品名称并截断后续元数据；UI只保留 `nameExplicit=true` 且≥65的名称，启发式标题/品牌/配料清空为Review。
- `OcrDraft.notices`驱动ScanPage提示卡。`ScanStatus.Processing/Ready/Failed`仍单hero（失败`errorContainer`）；字段`confidence<65`或空显示Review。Ready新增`barcode: BarcodeResult?`，独立卡片显示可选择数字+格式/未检测到提示；条码不写DB，不联网查询。
- `OcrDraft`新增`sodiumMg/sodiumConfidence`，由`extractSodium`只读mg/毫克/㎎单位；present/review共七字段。`OcrResultPolicy`对多表钠置信度同样cap<65。保存走`validateCustomFood(...,sodiumText)`→`Food/Nutrition.sodiumMg`→DB schema2。
- `OcrDraft` 只预填可验证的打印值；保存继续走 `IntakeRules.validateCustomFood` → `IntakeStore.saveCustomFood` → 既有 Editor（自动选中 OCR 食物）→ Home。
- 构建注意：Windows aapt2 `-A`会给资产子目录写反斜杠，故`build.ps1/sh`从App assets与OCR AAR assets手动写zip entry；ZXing core JAR加入kotlinc/d8；原生库写`lib/<abi>/*.so`且manifest `extractNativeLibs=true`。详见 [OCR.md](OCR.md)。

## 已知边界

- 使用单 Activity 手写页面；没有 ViewModel / 状态恢复；进程被系统回收后重新进入默认 Today（数据仍持久化），OCR 中间状态不恢复。屏幕旋转 / 尺寸变化由 `configChanges` 避免重建。
- 单日记录数未做分页 / 虚拟列表；v0.1 面向日常个位数到几十条记录。
- 内建营养值为估算参考；不含个性化推荐或医疗承诺。
- 计划为全局单份，不随日期变化。
- 页面级滚动隐藏顶栏 / 容器变换转场未纳入 v0.1；已有页面淡入-through 弹簧、FAB/按钮/输入/dismiss 的 M3E 基础动效。
