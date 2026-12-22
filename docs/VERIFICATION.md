# kioku-intake · 验证记录

环境：Windows，android-37.0 / build-tools 36.0.0，kotlinc 2.4.21，JRE 25；模拟器 Medium_Phone_API_37.0（Android 17 / API 37，1080×2400，420dpi）。

## v0.2.0 · 离线 OCR

最终产物：`KiokuIntake-0.2.0.apk`，**27,706,603 bytes**，SHA-256 `9691EA5133A05C91764D0A3700A9D7819D6CBF51C5303A4CC6A7C46E2E630530`。`apksigner verify` v2/v3 通过；`aapt2 dump permissions` 只有 package 行，无任何 uses-permission；`versionCode=2 / versionName=0.2.0 / minSdk=26 / targetSdk=36`。

### 自动检查

| 检查 | 结果 |
| --- | --- |
| kioku-design | 29 passed，0 failed |
| Intake domain | 49 passed，0 failed |
| OCR parser（`tools/test_ocr_parser.ps1`） | **325 passed，0 failed**；含中文 kJ→kcal、英文 FDA 子行跳过、低置信度、表头单位、OCR 干焦/干卡形近字等 |
| `check_i18n.py` | UI 161/161 key、食物 24/24 key 对齐；占位符一致；无第二人称/感叹号/emoji；Noto SC 覆盖全部 L.kt 非 ASCII |
| `check_m3e.py` | 18 个 Kotlin 文件；每页唯一 hero（含 ScanPage）；无 AndroidX/Compose/Gradle；39 个 Rounded `ic_*.xml`（36 个生成 + 3 launcher）；manifest 无 permission |
| `fetch_material_icons.py --check` | 36 个生成图标合法；新增 scan=`document_scanner`、gallery=`photo_library`、refresh=`refresh` |
| `fetch_ocr_artifacts.py --check` | AAR SHA-256 `BCE5…CB2A`；eng SHA-256 `7D43…70B2`；chi_sim `A5FC…F730`；许可证存在 |
| `build.ps1` | 23 个 Kotlin 源文件（18 App + 5 shared），104 个 class；AAR Java API 合入 DEX |
| APK packaging | 16 个 native `.so`（arm64-v8a / armeabi-v7a / x86 / x86_64 各 4 个）；assets 两项 `assets/tessdata/*.traineddata` 路径全为正斜杠，无 backslash asset entry；`extractNativeLibs=true` |
| 升级安装 | v0.1.0 数据上的 `adb install -r` v0.2.0 成功，OCR 保存的 OriginalOats 摄入仍为 387.2 kcal / 1 entry，重启无崩溃 |

### 真机级模拟器实测

在 Android API 37 x86_64 模拟器上通过 `ACTION_OPEN_DOCUMENT` 系统文档选择器选取 `Download` 下的合成营养标签 PNG，Tesseract 本地 native 库成功加载并返回结果：

**中文标签**（`原味燕麦片`，每100克）：识别原文含 `能量 1620干焦 19%`、`蛋白质 12.5克 21%`、`脂肪 8.0克 13%`、`碳水化合物 65.0克`、`钠 50毫克 3%`（NRV 列有 OCR 误读但不参与字段）。解析器把 OCR `干焦` 容错为 kJ，并换算能量：

- Hero：**5 fields found, 1 need review，Mean confidence 87%**。
- 自动填入：Serving `100 g`、Energy `387.19`、Protein `12.5`、Carbs `65`、Fat `8`。
- Name 留空 + `Review` pill（粗体商品名未被 Tesseract 识别）；不编造名称。手动输入 `OriginalOats` → Save and log intake → Editor 已选中该自定义食物，预览 387.2 kcal；Save intake → Today 总 387.2 kcal / 1,612.8 remaining / 1 entry，宏量 12.5 g / 65 g / 8 g 正确进入进度。

**英文营养标签**（`Crunchy Granola`，Serving size 1/2 cup (60g)，Calories 280，Total Fat 9g，Saturated Fat 1.5g，Trans Fat 0g，Total Carbohydrate 42g，Dietary Fiber 5g，Total Sugars 12g，Protein 8g）：

- Hero：**6 fields found, 0 need review，Mean confidence 95%**。
- 草稿：Name `Crunchy Granola`、Serving `Serving size 1/2 cup (60g)`、Energy `280`、Protein `8`、Carbs `42`、Fat `9`。
- 实测确认 Total Fat / Total Carbohydrate 取的是合计而非子行；字段顺序对应 UI Protein / Carbs / Fat。

OCR 过程中 `adb logcat -s AndroidRuntime:E libc:F` 无崩溃、无 native 崩溃；图片预览、需确认 pills、原图预览、重新选择与取消按钮均由 UI Automation 验证可见。

### OCR 明确限制

- 只测了两张合成清晰图 + x86_64 模拟器；未在真实手机或真实包装照片上做准确率评估。中文大标题漏识是已观察到的限制，名称需手填。
- 仅支持离线 label 草稿；不解析钠/维生素/配料，不做拍摄、裁剪编辑或条码。
- 没有保存 OCR 原图/识别文本；识别文本不进日志。仅模型文件复制到 app 私有 `files/ocr-engine/tessdata` 以加载 native 引擎。

## v0.1.0 · 自动检查（历史）

| 检查 | 结果 |
| --- | --- |
| `shared/tools/test_design.ps1` | 29 passed，0 failed |
| `tools/test_intake.ps1`（纯 JVM） | 49 passed，0 failed；validator bounds 与 PRODUCT.md 一致 |
| `python tools/check_i18n.py` | 134/134 UI key 对齐；24/24 食物 key 对齐；占位符一致；无第二人称 / 感叹号 / emoji；Noto SC 覆盖 L.kt 全部非 ASCII 字符 |
| `python tools/check_m3e.py` | 15 个 Kotlin 文件；每页一个 hero；无 AndroidX/Compose/Gradle；36 个 `ic_*.xml` 中含 33 个生成的 Rounded 图标；manifest 无 permission |
| `python tools/fetch_material_icons.py --check` | 33 个 XML，960 viewport / translateY / 非空 pathData 全部通过 |
| `build.ps1` | 20 个 Kotlin 源文件（15 App + 5 shared）；80 个 class；APK 生成成功 |
| `apksigner verify --verbose --print-certs` | Verifies；APK Signature Scheme v2/v3 |
| `aapt2 dump badging` / `dump permissions` | package `com.kiokunominamo.intake`，versionName 0.1.0，targetSdk 36，launchable MainActivity；无 uses-permission（含 INTERNET） |

## 模拟器手工 / UI Automation 证据

实际通过 adb + uiautomator 操作，并保留 `shots/`（本地、gitignore）：

1. **全新安装（AC-01）**：首页英文默认 Today，合计 0 kcal，目标 2,000 kcal，四餐均为空，导航 4 项，FAB 可点；无 AndroidRuntime 崩溃。
2. **新建（AC-02）**：FAB → New intake → 选择晚餐 Egg → 份量 +0.5 两次，预览由 70 变 140 kcal / 宏量同步；返回后重开选择 Cooked rice → 选 Lunch → 份量 1.5 → 保存。首页 261 kcal、1,739 remaining、1 entry、Lunch 261 kcal；行显示 Cooked rice、×1.5、261 kcal。
3. **重启持久化（AC-03）**：force-stop + 重新启动，261 kcal 摄入仍在；后续验证 plan 1800、中文、Sakura Dark + AMOLED 设置同样跨重启保留。
4. **编辑 / 删除（AC-04）**：自建食物 TestBowl 320 kcal 录入后，点行进入 Edit intake，改 Breakfast、份量 1 → 0.5，预览 160 kcal，保存后总 421 kcal、该行进入早餐组；再次进入删除（先 Cancel 确认保留，再确认 Delete），总回到 261 kcal、1 entry、1,739 remaining。
5. **自定义食物（AC-05）**：表单空提交显示 `Invalid name`；超范围能量显示 `Invalid energy value`（期间因空 Fat 字段出现 `Invalid nutrient value`，域层拒绝非法状态）；按 12.5/9.5/17.5 填齐后保存成功，食物库 25 种（24 built-in + 1 custom），可搜索并录入，预览和宏量按份量计算正确。删除 SnapFood 后库回到 24/0，但历史晚餐条目仍显示 SnapFood 名称、1piece 份量与 123 kcal。
6. **非法计划（AC-06）**：Plan 页能量改 0 → 保存显示 `Energy target must be a whole number from 1 to 20000`，数据未写入；改 1800 保存成功并 Toast；Today 立即显示 1,800 目标、1,539 remaining；重启后保持。
7. **日期隔离（AC-07）**：点前一天 → 标题 `每日摄入` / `当日摄入`，0 kcal、0 条，计划仍 1800；点后一天回 Today 显示 261；再前一天后点 `回到今天` 一步返回当天。UI 自动化只操作了相邻日期与返回，数据库以 epoch day 为过滤键。
8. **外观（AC-12）**：Kioku / Follow system / Dynamic Color（API37）初始生效；点 Sakura chip 后 Dynamic 自动关闭，摘要 `Sakura · Follow system`；切 Dark → 深色 Sakura；切 AMOLED → 摘要 `Dark · AMOLED`，surface 纯黑；回 Today 深色 hero/FAB/导航均更新，状态栏图标为浅色。再切中文并开 Dynamic Color，摘要 `深色 · 动态取色 · AMOLED`，首页主题色由 Sakura 粉变为系统动态蓝灰，说明系统色阶被采用。
9. **语言（AC-13）**：切简体中文后 Settings / Today / Foods / 对话框 / 导航 / FAB contentDescription 全部更新；`今日摄入` `每日计划 … 剩余 …` `餐次` `暂无记录` 等中文显示正常；橄榄油所在 Noto SC 字形已补全。

v0.1.0 APK：`KiokuIntake-0.1.0.apk`，10,788,617 bytes，SHA-256 `A4805CBF02D63CA194C7851189C6179C28200BE6754911FDDD3A35F05666FEB5`（历史交付，不在 v0.2.0 最终产物中）。

## v0.1.0 · 未进行

- 未在实体 OnePlus 真机安装；只有 Android API 37 模拟器。
- 未对所有 7 个预设逐一截图；共享设计库单测覆盖 7 个唯一预设、Dynamic、AMOLED 解析。UI 实测 Kioku 浅色、Sakura 深色、Sakura AMOLED、Dynamic Color 深色。
- 未验证字体倍率 1.3/1.5 的视觉矩阵；布局全部 wrap_content + TypeRole，需后续设备验收。
