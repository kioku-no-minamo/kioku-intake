# kioku-intake · 离线 OCR（v0.3.0）

## 定位与这次修复

从食品包装营养标签图片生成**可编辑、可核对的草稿**，再保存为自定义食物并记录摄入。

v0.2.0 的 Tesseract4Android 在合成清晰图上通过，但在用户提供的真实瓶装饮料照片上 **0/6 字段、平均置信度 38%**；局部裁剪、灰度、放大、sharp、tessdata_best 仍明显误读中文行名与零值。因此 v0.3.0 **替换引擎**为 RapidOCR Android ONNX（PaddleOCR PP-OCRv3 检测/识别模型），针对真实拍照场景加入预处理、按文字框几何重组营养表行、以及零克 OCR 混淆的保守归一化。

- 只解析：食品名称候选、份量基准、能量、蛋白质、碳水、脂肪。
- 不解析：配料表、钠、维生素、矿物质、过敏原、条码、医疗或个性化建议。
- 全程在设备上离线执行：无网络请求、无云端识别、无图片上传。
- OCR 是辅助录入：低置信度字段仍会预填并标「需确认」，缺失字段留空；保存前必须人工核对。

## 使用流程

1. 今日页点「识别营养标签 / Scan nutrition label」。
2. 系统文档选择器选一张标签图片（`image/*`，App 不申请存储或相机权限）。
3. 后台解码/EXIF → 灰度 + 1% 截尾自动对比度 → 放大 → RapidOCR 检测/识别 → 按文字框几何组装营养行 → 保守解析草稿。
4. 结果页显示唯一 `primaryContainer` hero：「识别到 X 项，Y 项需确认」与平均置信度；下方显示处理后的灰度预览、提示、可编辑字段和 OCR 原文。
5. 字段为空或来源行/token 最低置信度低于 65 时标「需确认」。用户修正后点「保存并记录摄入」。
6. 通过既有 `IntakeRules.validateCustomFood` → 写入 `foods` 自定义条目 → 进入已选好该食物的新建摄入页。图片与识别文本不落数据库、不写缓存；仅当前 Activity 内存。
7. 失败/不可读使用 `errorContainer` 主结论，可重新选择图片或转手动新建。

## 技术管线

| 层 | 实现 |
| --- | --- |
| 选择图片 | `Intent.ACTION_OPEN_DOCUMENT` + `image/*`，无权限 |
| 解码 | `OcrImages.load`：两步 `BitmapFactory` 解码、最长边限制 3000、EXIF 旋转/翻转 |
| 真实照片预处理 | ITU-R BT.601 亮度；按 1% 直方图截尾拉伸对比度；长边 <3000 时 LANCZOS 放大（最多 2×，输出约 ≤4000 长边）。真实瓶照 1773×2364 → 灰度增强 → 3546×4728 |
| OCR 引擎 | **RapidOcrAndroidOnnx 1.3.0**：Java/Kotlin wrapper + ONNX Runtime + C++ `libRapidOcr.so`；PaddleOCR `ch_PP-OCRv3_det_infer.onnx`、`ch_PP-OCRv3_rec_infer.onnx`、`ch_ppocr_mobile_v2.0_cls_infer.onnx`、`ppocr_keys_v1.txt` |
| 调参 | padding 50；boxScoreThresh=0.30（文字识别/框分阈值）；boxThresh=0.30；unClipRatio=1.6；doAngle=false；mostAngle=false。对低清小字更宽容，低分 token 由后面标需确认 |
| 原生库/模型 | AAR 已含全部模型和四 ABI（arm64-v8a/armeabi-v7a/x86/x86_64）`libonnxruntime.so` + `libRapidOcr.so`；构建时解包写入 APK 的 `lib/<abi>/` 与 `assets/`，无首次下载、无运行时复制模型 |
| 后台执行 | Activity 单线程 `ExecutorService` + generation 守卫；退出页面旧结果丢弃；OCR 引擎进程级复用（native 资源随进程回收） |
| 几何重组 | 纯 Kotlin `RapidOcrRows`：识别营养关键词锚点（能量/蛋白质/脂肪/碳水/糖/钠/维生素等），把右侧数值/单位/NRV 片段按水平与顶部距离归到最近的锚点，输出「一行一个营养素」文本。两栏并排且 y 交错也能分开 |
| 零值容错 | 只对蛋白/脂肪/碳水宏量锚点：把短 OCR 结果 `bo`、`b0`、`Og`、`0` 等保守规范为 `0g`；保留原 token 最低置信度，所以该类字段会进入「需确认」 |
| 行置信度 | 锚点 + 所附片段的**最低**块置信度（非平均，避免低分数字被高分标题掩盖） |
| 解析 | 纯 Kotlin `OcrParser`：从行内关键词/单位/kJ→kcal/份量基准生成 `OcrDraft`；仍保留常见 `干焦→千焦` 形近字容错 |
| 名称 | 只取表前且置信度 ≥65 的合理候选；低置信度的促销 logo/口号会被清空，不拿广告字当商品名。真实瓶照名称留空标需确认 |
| 业务接入 | 既有 `IntakeRules.validateCustomFood` → `IntakeStore.saveCustomFood` → Editor 自动选中 OCR 食物 → Today |

### 构建集成

- AAR：`third_party/ocr/rapidocr-android-onnx-1.3.0.aar`，SHA-256 `735efdaeb7e43591eeabbb52d34064dea68aa0fcfc4554d04a0bfe44334e6e18`，`tools/fetch_ocr_artifacts.py --check` 校验。
- `build.ps1` / `build.sh` 解出 `classes.jar`（与 App/shared 一起编译进 DEX）、`jni/*.so`（写 APK `lib/<abi>/`）、`assets/*`（det/rec/cls onnx + 字典，写 APK `assets/`）。
- manifest `extractNativeLibs=true`。APK 资源 zip 条目由脚本直接写，避免 Windows `aapt2 -A` 给子路径写反斜杠。
- 不引入 Gradle / AndroidX / Compose / Material Components。第三方运行库仅为 RapidOCR/ONNX Runtime/PaddleOCR 模型。v0.2 的 Tesseract/AAR/模型/许可已从工作树移除，保留在历史提交。

## 真实用户照片实测（Android API 37 x86_64 模拟器）

输入就是用户提供的 1773×2364 `IMG20261221224853.jpg`（工作区副本 `shots/ocr_samples/real/bottle_original_photo.jpg`，gitignore），未手工裁剪。瓶身曲面、反光、手持，营养素表只占画面很小一块。

### 识别/组装结果（v0.3.0）

App 处理约 9–10 秒（模拟器软件 GPU，无基准承诺）。RapidOCR 原生返回的原始文字框经几何重组后，关键行包括：

| 营养素锚点 | 归组的数值片段 | 识别输出 | 行置信度 | 处理 |
| --- | --- | --- | --- | --- |
| 能量 | `119kJ`、`1%` | `能量 119kJ 1%` | 81 | 自动换算 |
| 蛋白质 | `0g`、`0%` | `蛋白质 0g 0%` | 58 | 预填 0 + 需确认 |
| 脂肪 | `bo`→`0g`、`0%` | `脂肪 0g 0%` | 58 | 预填 0 + 需确认 |
| 碳水化合物 | `7.0g`、`2%` | `碳水化合物 7.0g 2%` | 71 | 已识别 |
| 表头 | `每100mL`、`NRV%` | 独立保留 | — | 每 100 mL 基准 |

C++ 输出还包含：
- OCR 原文低分广告词 `圆乐`（44 分）与两行被误识为数字 `6`,`15` 的装饰/温度字样；v0.3 在 Activity 中丢弃低分名称候选，不把 `圆乐` 当产品名。
- 子行 `—糖`、`钠`、`维生素C`、`饱和脂肪` 等分别有自己的锚点行，不混入总脂肪/总碳水。零值 `bo`、`b0` 只在宏量锚点被归一为 `0g`，并因低置信度标 Review。
- 右栏部分号码识别仍存在误读（如糖 6.9g 被识别为 `696`，维 C 8.0mg 部分版本可能不同）；这些字段不属于 v0.3 首版解析范围，未被带入宏量进度。

### 草稿 UI 实测

- Hero：**5 fields found, 3 need review，Mean confidence 61%**。
- Name：空 + `Review`（促销词被清空，不猜名称）
- Serving description：`100 ml`（来自每100mL，已识别）
- Energy (kcal)：**`28.44`**（119 kJ ÷ 4.184，HALF_UP 两位）已识别
- Protein (g)：**`0`** + `Review`
- Carbs (g)：**`7`** 已识别（7.0 规范化去除尾零）
- Fat (g)：**`0`** + `Review`（`bo` OCR 混淆容错）
- 人工填 Name=`IcedGrapefruitTea` → 保存并记录摄入 → Editor 已预填该食物与每份 100 ml，预览 **28.4 kcal / Protein 0 g / Carbs 7 g / Fat 0 g** → Save intake → Today 合计 **415.6 kcal**（已有合成食品 387.19 + 真实瓶照 28.44）、2 entries、remaining 1,584.4。SQLite 中保存的是 28.44 精确值，UI 按一位小数显示。
- `adb logcat -s AndroidRuntime:E libc:F` 无崩溃、无 native 崩溃；无网络权限声明。
- v0.2→v0.3 升级安装保留既有摄入/自定义食物/设置（同签名 versionCode 2→3）。

### 诚实边界

- 这张真实瓶照现在 **4/4 宏量营养值正确预填**，能量/碳水高置信度直接采用，蛋白/脂肪为 0 但低置信度标 Review，名称留空需手填。比 v0.2 的 0 字段/38% 已可用，但不是无需核对的全自动。
- RapidOCR/PaddleOCR 模型在设备离线运行；仍可能误读低对比小字、数字或单位。字段级置信度用于提示，不保证数值正确。不用于医疗/过敏决策。
- 名称候选取表头前文字；瓶身真实商品名在表下方（冰茶葡萄柚绿茶）目前不会自动填入。可以后续把表下方最大字号文本纳入名称候选。
- 只解析每份/每100g(mL) 的能量与三大营养素；不解析钠、维生素、糖、配料或条码。低置信度非目标字段即使 OCR 到了也不写入摄入。
- 只实测了一张真实瓶照（以及模拟器合成样例），尚未收集多品牌、多光照、多语言实拍准确率；不要对外宣称生产级 OCR。
- 仍只从系统文档选择器选图，无相机拍照/裁剪/透视手工编辑；无网络。
- OCR 文本仅在 Activity 内存，不进日志/DB/磁盘。v0.3 构建已移除调试坐标日志。RapidOCR 原生引擎/模型驻留进程；无显式 release API。输出标注 bitmap 在识别后 recycle；Activity 退出后旧结果受 generation 守卫丢弃，输入 bitmap 随页面 GC。
