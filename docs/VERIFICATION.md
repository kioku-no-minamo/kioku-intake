# kioku-intake · 验证记录

环境：Windows，android-37.0 / build-tools 36.0.0，kotlinc 2.4.21，JRE 25；Android 模拟器 Medium_Phone_API_37.0（Android 17 / API 37，1080×2400，420dpi，x86_64）。

## v0.3.0 · RapidOCR 修复真实瓶照

最终产物：**`KiokuIntake-0.3.0.apk`，51,106,667 bytes**，SHA-256 `17027D56EF7EC2D5F755ACA49F16B021A0222FB9799B167478E7E3978CF36BB0`。`apksigner verify` v2/v3 通过；`aapt2 dump permissions` 只有 package 行，无任何 uses-permission；versionCode 3 / versionName 0.3.0，targetSdk 36。

### 问题与修复证据

v0.2.0（Tesseract）在用户真实瓶照上：**0 fields found, 6 need review, mean confidence 38%**，确认不可用。本地用 Tesseract 5.4 CLI 对原图/营养表裁剪/灰度/自动对比度/锐化/2×/3×/fast/best 模型 sweep：合成图可读，但这张瓶照中文行名仍大量误读、零值缺失，7.0g 被读成 70g，故不是单纯缺预处理。v0.3.0 改用 RapidOCR Android ONNX（PaddleOCR PP-OCRv3）并移除 Tesseract。

RapidOCR 对整张用户原图（非手工裁剪，`IMG20261221224853.jpg` 的工作区副本）在模拟器实机 app 内识别：约 9–10 秒返回，然后经锚点行重组与解析：

| 锚点行（行置信度） | 来源要点 | App 草稿字段 |
| --- | --- | --- |
| `能量 119kJ 1%`（81） | RapidOCR 检测到能量锚点、119kJ 数值框；kJ→kcal | Energy `28.44`，已识别 |
| `蛋白质 0g 0%`（58） | 数值 token `0g` 置信度低 → 行最低分 | Protein `0` + Review |
| `脂肪 0g 0%`（58） | OCR 把 0g 读成 `bo`，宏量零克容错规范为 `0g`，仍保留低置信度 | Fat `0` + Review |
| `碳水化合物 7.0g 2%`（71） | 正确的右栏锚点与 7.0g 数值框，未混入 6.9g 糖子行 | Carbs `7`，已识别 |
| `每100mL` header | 表头单独保留，不被并入能量行 | Serving `100 ml`，已识别 |

- 最终 APK 复测 Hero：**5 fields found, 3 need review，Mean confidence 61%**。Name 留空 + Review（低分促销/装饰文本 `圆乐`44、`6`75、`15`73 被丢弃或作为独立原文，不冒充商品名）；Serving `100 ml`；Energy `28.44`；Protein `0` Review；Carbs `7`；Fat `0` Review。真值对照标签：每100mL 119kJ、蛋白质0g、脂肪0g、碳水7.0g — **4/4 宏量字段值正确预填**。
- 填 Name=`IcedGrapefruitTea` 后 Save and log intake → Editor 已选中 OCR 食物，预览 28.4 kcal / Protein 0 g / Carbs 7 g / Fat 0 g / Per serving 100 ml；Save intake → Today 合计 415.6 kcal（既有 OriginalOats 387.19 + 本次 28.44）、2 entries、1,584.4 remaining。升级到最终 v0.3.0 `install -r` 后数据保留（415.6 / 2 entries），再次用同一真实原图 OCR 得到一致字段。
- 最终构建 `adb logcat -d | grep KiokuOcrRaw` = **0**（调试原始框日志已删除）；`AndroidRuntime:E`、`libc:F` 无崩溃。识别文本只在 Activity 内存，不写日志/DB/缓存。

### 自动检查

| 检查 | 结果 |
| --- | --- |
| kioku-design | 29 passed，0 failed |
| Intake domain | 49 passed，0 failed |
| OCR parser + `RapidOcrRows`（`tools/test_ocr_parser.ps1`） | **340 passed，0 failed**；含真实瓶照 RapidOCR 框坐标/置信度回归：能量119kJ→28.44、蛋白0g、脂肪`bo`→0g、碳水7.0g、低分字段 flagged、促销词不附着营养行；含英文 FDA 子行跳过、低置信度、kJ换算等 |
| `check_i18n.py` | UI 161/161 key、食物 24/24 key 对齐；占位符一致；无第二人称/感叹号/emoji；Noto SC 覆盖全部 L.kt 非 ASCII |
| `check_m3e.py` | 19 个 Kotlin 文件；每页唯一 hero；无 AndroidX/Compose/Gradle；39 个 Rounded `ic_*.xml`；manifest 零 permission |
| `fetch_ocr_artifacts.py --check` | RapidOcrAndroidOnnx AAR SHA-256 `735efdaeb7e43591eeabbb52d34064dea68aa0fcfc4554d04a0bfe44334e6e18`；Apache-2.0 许可文件存在 |
| `build.ps1` | 24 个 Kotlin 源（19 App + 5 shared），112 个 class；APK 构建/签名成功 |
| APK packaging | 8 个 native `.so`：每个 ABI（arm64-v8a / armeabi-v7a / x86 / x86_64）含 `libonnxruntime.so` + `libRapidOcr.so`；assets 为 `ch_PP-OCRv3_det_infer.onnx`(2,432,880)、`ch_PP-OCRv3_rec_infer.onnx`(10,690,752)、`ch_ppocr_mobile_v2.0_cls_infer.onnx`(585,532)、`ppocr_keys_v1.txt`(26,249)；无 Tesseract 资产 |

### v0.3.0 边界

- 只实测一张真实瓶照（用户给的这张）；没有多品牌/多光照准确率统计。OCR 仍可能误读，Review 标记与人工核对必须保留。
- 瓶身真实产品名在营养表下方，目前名称只从表上方候选，故需手动填；促销 logo 不会被误当名称。营养值与份量基准自动预填正确。
- 只解析能量/蛋白质/碳水/脂肪；糖、钠、维生素识别到了也不会作为总营养写入。无相机/裁剪，只从系统文档选择器选图。全程离线，无 INTERNET 权限。
- RapidOCR 原生引擎/模型驻留进程、无显式 release API；输入/标注 Bitmap 生命周期按 Activity/GC 管理；退出后旧后台结果由 generation 丢弃。

## v0.2.0 · Tesseract OCR（已被 v0.3.0 取代，勿作为真实照片可用版本）

v0.2.0 APK：27,706,603 bytes，SHA-256 `9691EA5133A05C91764D0A3700A9D7819D6CBF51C5303A4CC6A7C46E2E630530`，提交 `5a470c1`。自动测试当时 325 passed，并在**合成的清晰标签**上成功（英文6/6、中文5/6），但真实瓶照实测 0/6、38%，因此 v0.3.0 替换引擎并撤回其可用性声明。历史 APK 本地已删除，Tesseract AAR/traineddata/许可已从工作树移除；仅保留历史提交与变更记录。

## v0.1.0 · 基础功能回归（历史）

- shared 设计测试29、domain49通过；真实模拟器手工验证新增/编辑/删除/重启持久化/日期隔离/自定义食物/计划校验/7主题与AMOLED/语言切换/i18n/M3E/签名零权限。v0.1.0 APK 10,788,617 bytes，SHA-256 `A4805CBF02D63CA194C7851189C6179C28200BE6754911FDDD3A35F05666FEB5`，提交 `0803d88`。
- 未在实体手机做完整回归；模拟器 API37 x86_64。无 AndroidX/Compose/Gradle；OCR 之外的领域逻辑与 UI 设计约束保持不变。
