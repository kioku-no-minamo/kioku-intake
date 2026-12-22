# kioku-intake · 实验性离线 OCR（v0.2.0）

## 定位

从食品包装上的营养标签图片生成**可编辑、可核对的草稿**，再保存为自定义食物并记录摄入。

- 只解析：食品名称、份量基准、能量、蛋白质、碳水、脂肪。
- 不解析：配料表、钠、维生素、矿物质、过敏原、条码、医疗或个性化建议。
- 全部在设备上离线执行。没有网络请求、云端识别或图片上传。

> OCR 是实验性辅助录入。印刷质量、反光、弯曲、字号、字体和语言都会影响结果。界面显示的识别原文与置信度仅用于核对；保存前需要人工确认所有字段，尤其是带「需确认」标记的字段。

## 使用流程

1. 今日页点「识别营养标签 / Scan nutrition label」。
2. 系统文档选择器选择一张营养标签图片（`image/*`，App 不申请存储或相机权限）。
3. 后台解码 → EXIF 纠正方向 → 长边限制到约 2200 px；小图温和放大 → Tesseract 识别 → 解析草稿。
4. 结果页显示唯一 `primaryContainer` hero：「识别到 X 项，Y 项需确认」与平均置信度；下方是原图、提示、可编辑字段和识别原文。
5. 缺失或置信度低于 65 的字段预填为空/低置信度值并标「需确认」。用户修正后点「保存并记录摄入」。
6. 通过既有 `IntakeRules.validateCustomFood` 校验 → 写入 `foods` 自定义条目 → 进入已选好该食物、份量 1 的新建摄入页。保存摄入后按常规流程写入 SQLite。
7. 图片与识别文本仅保留在当前 Activity 内存和页面中；不写数据库、不写日志、不落盘缓存。离开页面后旧后台结果被 generation 守卫丢弃。

失败页使用 `errorContainer` 主结论，并提供「重新选择图片」与「新建摄入」退路。无字段可用时显示事实提示，不显示假数据。

## 技术管线

| 层 | 实现 |
| --- | --- |
| 选择图片 | `Intent.ACTION_OPEN_DOCUMENT` + `image/*`；`onActivityResult` 获取临时读取授权 |
| 图片解码 | `OcrImages.load`：`BitmapFactory` 两步解码、下采样、EXIF 矩阵旋转/翻转、小图放大 |
| OCR 引擎 | Tesseract4Android 4.9.0（Tesseract 5.5.1，`OEM_LSTM_ONLY`），`eng+chi_sim` fast 模型，`PSM_AUTO`，`preserve_interword_spaces=1` |
| 模型部署 | AAR 的 `assets/tessdata/*.traineddata` 构建进 APK；首次识别时复制到 `filesDir/ocr-engine/tessdata/` 并校验字节数 |
| 后台执行 | Activity 持有单线程 `ExecutorService`；识别串行，generation 防旧结果回写；退出页面/销毁取消后续任务 |
| 解析 | 纯 Kotlin `OcrParser` 使用行文本 + Tesseract 行置信度生成 `OcrDraft` |
| 结果进入业务 | `IntakeRules.validateCustomFood` → `IntakeStore.saveCustomFood` → 既有 Editor → Today |

### 构建集成

- AAR 保存在 `third_party/ocr/tesseract4android-4.9.0.aar`，由 `tools/fetch_ocr_artifacts.py --check` 校验 SHA-256。
- `build.ps1` / `build.sh` 解出 AAR 的 `classes.jar`，与 App + shared 源一起编译进单一 DEX；将 `jni/<abi>/*.so` 写成 APK 的 `lib/<abi>/*.so`，manifest `extractNativeLibs=true`。
- 四 ABI：`arm64-v8a`、`armeabi-v7a`、`x86`、`x86_64`。模型：`eng.traineddata` 4,113,088 bytes，`chi_sim.traineddata` 2,469,156 bytes。
- APK zip 中的资源路径必须为正斜杠 `assets/tessdata/eng.traineddata`。Windows `aapt2 -A` 会写出反斜杠子目录路径，AssetManager 读不到，因此资产由构建脚本直接写入 zip。
- 不引入 Gradle / AndroidX / Compose / Material Components。仅新增 Tesseract4Android 及其原生依赖。

## 解析规则（保守）

实现与完整说明在 `OcrParser.kt` / `tools/OcrParserTest.kt`：

- 行置信度 `< OcrParser.CONFIDENCE_REVIEW`（65）或字段为空 → `needsReviewCount()` 计入；预填低置信度值但打「需确认」。
- 能量：`能量/热量/Energy/Calories`。`千焦/kJ` ÷ 4.184 转 kcal（HALF_UP 两位小数，去尾零）；`kcal/千卡/大卡` 直取。`Calories/Calorie` 按美式标签约定裸数字视为 kcal；`能量/Energy` 没有明确单位时不猜。
- 常见 OCR 形近字：仅在匹配副本把 `干焦/干卡` 折为 `千焦/千卡`；原始 OCR 显示不改写。
- 蛋白质 / 脂肪 / 碳水：英中关键词，第一个数值必须带克/g（或表头克单位），拒绝 mg、μg、oz 等。脂肪跳过饱和/反式/多不饱和/单不饱和子行；碳水跳过糖/纤维子行；同一行多字段用边界截断，不借数。
- 份量基准：优先每 100 g/ml（serving 规范成 `100 g` / `100 ml`）；否则识别每份/serving size 的原始短语（清理空白、最多 30 字符）。无法确定时留空或使用弱标记短语并保留其低置信度。
- 名称：仅在存在营养表证据时采用表格前第一条合理标题；不含营养表证据的纯文本、低质量或空输入返回全空草稿，绝不编造默认名。
- 千位逗号支持规范分组；小数只接受点/全角句点；拒绝 NaN/Infinity/负值/超长 token；不崩溃。

## 已实测样例（Android API 37 模拟器）

测试图片是工作区生成的干净合成标签（`shots/ocr_samples/`，gitignore）：

### 中文营养标签

原图：`原味燕麦片`，`每100克`，能量 `1620千焦`、蛋白质 `12.5克`、脂肪 `8.0克`、碳水化合物 `65.0克`、钠 `50毫克`，含 NRV% 列。

Tesseract 原始输出（节选，保留 OCR 误字）：

```text
营养成分表
项目                      每100克                       NRV%
能量                      1620干焦                     19%
蛋白质                  12.5克                          21%
脂肪                     8.0克                            13%
碳水化合物       65.0克                  22…（NRV 列有误读，不参与营养字段解析）
钠                  50毫克                  3%
```

草稿结果：**找到 5 项，1 项需确认，平均置信度 87%**：

| 字段 | 自动草稿 | 核对标记 |
| --- | --- | --- |
| Name | 空 | 需确认（中文粗体商品名未被 Tesseract 识别；手动填 `OriginalOats`） |
| Serving description | `100 g` | 已识别 |
| Energy (kcal) | `387.19`（1620 kJ ÷ 4.184） | 已识别 |
| Protein (g) | `12.5` | 已识别 |
| Carbs (g) | `65` | 已识别 |
| Fat (g) | `8` | 已识别 |

在 Name 输入 `OriginalOats` 保存 → 进入新建摄入页，已选 OCR 食物、份量 1、预览 387.2 kcal；保存摄入 → Today 合计 387.2 kcal、1,612.8 remaining、1 entry，碳水 65 g / 蛋白质 12.5 g / 脂肪 8 g 全部进入汇总。无崩溃、无网络权限。

### 英文 Nutrition Facts

原图：`Crunchy Granola`、`Serving size 1/2 cup (60g)`、`Calories 280`、`Total Fat 9g`（含 Saturated/Trans 子行）、`Total Carbohydrate 42g`（含 Fiber/Sugars 子行）、`Protein 8g`。

草稿结果：**找到 6 项，0 项需确认，平均置信度 95%**：`Crunchy Granola` / `Serving size 1/2 cup (60g)` / `280` / `8` / `42` / `9`（蛋白质/碳水/脂肪顺序）。子行没有被误当合计。

## 已知边界与后续

- 仅在 API 37 x86_64 模拟器、上述两张合成清晰图上验证；尚未收集真实手机多品牌、多语言、多光照样本做准确率评估。不能对外承诺识别率或作为医疗/过敏判断依据。
- 中文样例的粗体大字商品名被漏识，这是当前最明显的已知缺口；名称字段可编辑且强制核对，不影响已识别营养字段的手工补全。
- Tesseract 可能把 `千焦` 读成 `干焦`；已对常见单位形近字容错，但其他误字（如营养素名称、数字）仍可能出现。所有结果仅作草稿。
- 首版 OCR 入口只从系统文档选择图片，未实现相机拍摄、裁剪/旋转编辑、多语言额外模型、钠或维生素解析、真实包装条码。
- 原生库体积使 APK 增大（见 VERIFICATION）；后续可按 ABI 拆包，但 v0.2 保留四架构便于模拟器/真机直接安装。
