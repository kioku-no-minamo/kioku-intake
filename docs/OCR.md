# kioku-intake · 离线 OCR、拍摄与商品条码（v0.9.0）

## 定位

从食品包装照片生成**可编辑、可核对的营养草稿**，并可同时提取图片中的商品条形码。照片可以直接在 App 内点「拍摄标签」用系统相机拍摄，也可以从系统文档选择器选已有图片。全部在设备离线执行：不声明网络权限，不上传图片/识别文本/条码，不提供联网商品查询。

- OCR 解析：食品名称、份量基准、能量、蛋白质、碳水、脂肪、**钠（mg）**；钠不设每日计划目标，只计入每份/当日总量。
- 条形码只提取并展示：EAN-13 / EAN-8 / UPC-A / UPC-E / Code 128；v0.8起OCR结果可随保存自定义食物绑定为食物条码，也可在独立条码页增删/绑定（详见 README 与 ARCHITECTURE）。
- 所有 OCR 结果都是草稿。低置信度、缺失、修复、推断、多表等状态必须由用户核对。

历史：v0.2 Tesseract 在真实瓶照 0 字段；v0.3 RapidOCR 修通了该瓶照，但 GB28050 106 张实测暴露内存累积、M003 OOM、多表串值、方向/缺字段/名称误取。v0.4 针对这些实测缺陷改造；完整前后数据见 [OCR_BENCHMARK_GB28050.md](OCR_BENCHMARK_GB28050.md)。

## 使用流程

1. 今日页有主操作「拍摄标签 / Take label photo」（FILLED，相机图标）和次操作「识别营养标签 / Scan nutrition label」（TONAL，相册图标）；结果页/失败页也有「重新拍摄 / Retake photo」。也可继续从相册选图。
2. 拍摄路径通过 `MediaStore.ACTION_IMAGE_CAPTURE` 与 `EXTRA_OUTPUT` 打开本机系统相机界面，拍完按 Done 即回到 App；取消返回原页面。相册路径仍是 `ACTION_OPEN_DOCUMENT image/*`。
3. UI 后台线程加载轻量 RGB 预览并调用私有的 `content://com.kiokunominamo.intake.ocrworker/ocr`。
4. 独立 `:ocr` 进程解码/预处理/运行 RapidOCR，同时用 ZXing 尝试解码条码，返回行、置信度、表数量、方向与条码。
5. 父进程应用修复、解析、Review 策略；每轮 OCR 后杀掉 worker，再启动下一次旋转或栅格尝试。结果页显示唯一 `primaryContainer` hero、原图（若旋转则正向）、通知、条码卡和七字段表单（含钠 mg）。
6. 用户确认/编辑后保存仍走 `IntakeRules.validateCustomFood` → `IntakeStore.saveCustomFood` → Editor（自动选中食物）→ Today。OCR文本、条码不落 DB/cache/log；相册选图不复制；拍摄的临时 JPEG 仅在私有 `cache/ocr-captures` 中供当前任务使用并按生命周期清理，不进公共相册。

## 草稿换算助手（v0.9.0）

结果页「Quick conversions / 换算助手」只换算当前这份可编辑草稿，不改原始图片或OCR文本：

- **kcal ↔ kJ**：分段按钮切换能量单位的显示与编辑；`1 kcal = 4.184 kJ`，两位小数 HALF_UP。保存的自定义食物永远是 kcal：显示 kJ 时点保存会先把输入校验并换算回 kcal；无效输入会提示并阻止切换/保存。标签同时印有kJ与kcal时保留两者原文，仅kJ时默认显示kcal并注明原文kJ值；切换到非原始单位后该“标签原文”提示隐藏。
- **基准：每100g / 每100mL ↔ 每份**：仅当解析器识别出可用基准时出现。显示「每份份量」数值输入（由标签“每份30克”等识别，也可编辑，单位g/ml）；切换会把五项营养全部按 `每份份量 / 100` 换算，并把 `Serving description` 同步为每份文案（如 `30 g`）。在每份模式下修改份量会反算并保持同一组每100g/mL数值；切换到每100基准会恢复原基准量。基准未识别时关闭换算并显示说明；营养值无效/份量≤0时阻止切换并提示。
- **NRV% 辅助回算**：解析器仍绝不自动用 NRV 猜克数；仅在用户点「Fill from NRV%」时，把**空白**字段按 GB28050 参考值回算（能量8400 kJ、蛋白60g、脂肪60g、碳水300g、钠2000mg；能量先用kJ换算）。只使用同一营养行上唯一清晰的 NRV%；超出自定义食物可保存上限时不填。回算后的字段置信度压到 Review 阈值以下，并持续显示「NRV back-calculation — needs review / 已按 NRV% 回算，请核对」；不会把回算值伪装成高置信OCR。
- 换算与回算皆为纯 Kotlin `OcrConversions`，JVM 测试覆盖；`OcrDraft` 增量保存 `energyKj/energyKcal/servingAmount/servingUnit/*NrvPercent`，新字段均有默认值以兼容旧测试。

## 拍摄输入（v0.5.0）

- **不新增依赖、不新增敏感权限**：使用系统相机应用拍照；本 App 不声明 `CAMERA`，也不需要存储/媒体权限。没有相机应用/启动失败会 toast「没有可用的相机应用」，不影响相册路径。
- **全分辨率写入私有缓存**：`CaptureFileProvider` 是私有的 `ContentProvider`（authority `com.kiokunominamo.intake.capturefiles`，`exported=false`，`grantUriPermissions=true`）。`startCameraCapture()` 在 `cacheDir/ocr-captures/` 用 `createTempFile("capture_", ".jpg")` 建空 JPEG，然后只把该文件的 `content://` URI 作为 `EXTRA_OUTPUT` 交给相机，并同时设置读/写 URI grant 与 `ClipData`，权限随 Intent 一次性授予。相机没有整个目录/公共存储访问权。
- Provider 只接受规范化后直接位于 `ocr-captures` 下的已有常规文件；拒绝路径穿越、其他目录或非图片路径。`getType=image/jpeg`，`query` 提供 `DISPLAY_NAME/SIZE`，`openFile`只映射常规读写模式。相机成功写入实际照片，App 随后用同一 URI 交给`:ocr`工作进程做 EXIF/图像解码；不另存到图库。
- **生命周期与清理**：`onActivityResult(REQUEST_OCR_CAMERA)` 收到 `RESULT_OK` 后进入原有扫描流程；取消则删除空文件并留在原页面。`onSaveInstanceState` 只保存当前缓存文件名，进程被回收后可恢复待处理拍摄；`onCreate`清理非当前文件的孤儿缓存；重新拍摄/选相册/返回/保存/进入手动新建/`onDestroy`删除应用自己的拍摄缓存。通过相册选入的外部文档从未被复制或删除。
- **实测（Android17 x86_64 模拟器，系统 Camera2，virtualscene）**：最终 v0.5.0 点 Today「Take label photo」→ 系统相机预览 → Shutter → 相机 Retake/Done/Cancel → 点 Done → 自动回 App，20s 后得到「0 fields found,6 need review」并显示刚拍摄的虚拟场景预览与条码未检出卡片。结果页向下可见「Retake photo / Choose another image / Cancel」；实际点 Retake 再次进入相机，按返回取消后原 OCR/预览仍在。`aapt2 dump permissions` 仍只有 package 行（零权限）；无崩溃。

## 内存与进程边界（P0）

- RapidOCR AAR 的原生识别状态在一次识别后会让进程 RSS 增加约 **0.2–1.9 GB**，同进程复用会累积。v0.4 把它完全移出 UI 进程。
- `OcrWorkerProvider` 声明 `android:process=":ocr"`、`exported=false`、无权限、无 intent-filter。`OcrWorkerClient` 阻塞调用，返回后调用 `shutdown` 并等待 ActivityManager 进程列表中的 `:ocr` 消失，再允许下一次尝试。Provider 也有 120 ms 定时自杀兜底。
- 父进程只保留约 7 MB 的预览与轻量结果对象。整批 GB28050 **106 张在同一父进程连续运行**，父进程 RSS 约 **126–143 MB**，远低于 v0.3 连续两张后的 1.16 GB。每次扫描都要承担新 worker 的模型冷启动开销。
- `OcrImages.load`（worker内）：
  - `BitmapFactory` 两步解码、`inSampleSize` 最长边≤3000，EXIF 旋转/翻转，可加 90/180/270 尝试方向。
  - BT.601 亮度 + 1% 截尾直方图自动对比度。
  - 默认预算：先提议 2×（仅最长边<3000）、然后受 **7,000,000 像素** 与 **3200 px 长边** 双上限约束。
  - 低产出备用：detail **12 MP / 4000 px**，compact **3.6 MP / 2600 px**。每遍都是全新 worker，所以高分辨率遍若被 LMK 拒绝仍保留已完成结果。
- M003（2000×2000；旧版放大到4000²后被杀）默认约7 MP 成功返回；原瓶照亦保持四项宏量正确。
- OOM/worker死亡映射为 `WORKER_FAILED`，结果页 `errorContainer` 可见；不会拖死 UI。
- worker 结束时 bitmap `recycle()`；OcrResult 标注 bitmap 在 OcrEngine.recognize 返回前 recycle。OcrResult 的原生残留由进程退出回收。

## 表格结构、方向与多表（P0/P1）

`RapidOcrRows.analyze(pieces)`（纯 Kotlin）得到 `lines`（仅选中表用于解析）、`allLines`（全部原文用于展示）、`tableCount`、`ambiguous`。

1. **锚点分类**只接受文字框开头的营养标签：能量、蛋白、总脂肪、饱和/反式脂肪子行、总碳水，以及糖/钠/维生素/纤维等 other anchors；避免把正文里的“高蛋白”等卖点当锚。
2. **按左缘聚类列**：同一列标签左坐标接近；左移超过约 2.4 个标签高度则另起一列。这能同时处理用户瓶照的左右并排营养素列，以及 R016 的两张独立表。
3. 数值/单位/NRV 片段按顶部距离与水平间隔归到**同列簇且锚点右侧**的最近标签；仅对蛋白/总脂肪/总碳水做 `bo/b0/Og/0 → 0g` 零克混淆归一。
4. **重复主营养素锚点**（如两个能量、两份蛋白）判为多表：`tableCount>1, ambiguous=true`。选择最左的含主营养素表（同列纵向多表则在第二个能量锚点前截止），只把这些行交给解析器；`allLines` 仍展示全部供核对。
5. 每行置信度取锚点及附件块的**最低分**，不是平均，避免低分数字被高分标签掩盖。
6. `OcrResultPolicy` 对多表结果将七个可见字段（含钠）的置信度都压到 ≤64 并加 `MULTIPLE_TABLES`；UI 显示「检测到多张营养表，仅采用最左侧一张；所有字段均需核对」。R016 不再把两张表的糖/饱和脂肪混成总碳水/总脂肪。

### 方向（P1）

`OcrWorkerClient.recognizeBest` 先正放0°。只有数值证据为0且至少有3行文字时才尝试90°、270°、180°，每次独立 worker。选择数字字段证据更多的一遍（证据≥2 停止）；方向角随结果返回，识别成功后预览也重新按该角度加载为正向，并显示旋转通知。R013 横放照片由 v0.3 的1个垃圾字段变为名称/份量/四宏量全对+条码。

### 栅格重试

首遍及方向选择后若四项宏量证据<4，依次尝试 detail(1) 和 compact(2) 两个独立 worker，以修复后的解析结果数字证据更多者为佳；证据到4即停。因此正常完整标签只跑1遍；缺字段照片可能多跑1–2遍（最慢约20s，模拟器；常规中位约2.75s）。备用遍失败不会覆盖已有 best。

## 解析、修复、推断与 Review（P1）

- `OcrParser.parse` 保留保守规则：同字段取同一行、单位必须成立、kJ÷4.184 HALF_UP两位、跳过饱和/反式/糖子行；宏量提取在分隔段内**尝试后续数值候选**，所以 `5 55.6克` 不会被首个噪声5卡死。v0.9另保留原始kJ/kcal、每份份量与每行唯一NRV%（供上面的用户触发换算/回算），不改变解析结果本身。
- `OcrLineRepair` 是独立、可测试的小范围修复层，任何改动行的置信度都强制 `<65`：
  - `脂肪 4.69 8% → 4.6g`（g误成9）；`08/09/o9/b9/6q/0q → 0g`。
  - `手/乎/午/干/乾/天 焦 → 千焦`，同类卡路里；`OkJ → 0kJ`、`Okcal → 0kcal`。
  - `碳水花合物/华合物、炭水化合物 → 碳水化合物`；去宏量值前误识的单个汉字前缀（如 `刃57.3`）。
- `OcrValueRecovery` 更严格：仅当总脂肪缺失、蛋白行有两个克值、且另有带数值的饱和脂肪行时，把第二个克值恢复为总脂肪（R008 47.1）；置信度压到64，加 `INFERRED_FROM_ROW` 通知，多表结果跳过。它不根据能量反算缺失蛋白、不从NRV猜克数（NRV回算仅由用户在草稿页显式触发并标Review）。
- `OcrResultPolicy`：
  - 名称只有 `nameExplicit=true`（明确的食品名称/产品名称/产品品名等字段）且置信度≥65才保留；启发式标题/品牌/配料被清空为空白+Review。
  - 多表全部字段强制 Review。
  - 旋转/文本修复/相邻推断写入 `notices`，UI 在提示卡逐条显示。
- `OcrParser` 名称：先在所有行中找显式名称标签（容忍“食品名修”等OCR），截到产品类型/配料/标准/净含量等下一字段或分隔符，清掉【】。无显式标签时仍可为纯解析API返回启发式标题，但UI策略绝不自动采用它。真实16张中自动保留7个名称，人工核对均正确；其余9个空白 Review。

### 钠 Na（v0.6）

- `OcrDraft` 增加 `sodiumMg` 与 `sodiumConfidence`；`presentCount` / `needsReviewCount` 改为七个字段，OCR hero 的 found/review 数包含钠。
- 仅接受 `钠 / 鈉 / sodium` 后带 **mg / 毫克 / ㎎** 的数值；也支持 `钠(mg) 160` 的表头单位格式；克、微克、百分比、负值不会写入钠。仍不把糖、饱和脂肪、维生素等子行当作目标。
- 修复/多表/方向策略同样作用于钠：多表全部字段（含 sodiumConfidence）压到<65；修复行整行低置信；正常行保留标准 OCR 置信度。没有安全证据的钠保持空白+Review，不从NRV反推。
- **竖排合并框（v0.6.1）**：真实瓶照`IMG20261225185647.jpg`里 RapidOCR 把左列`钠/磷/钾/镁/铁/锌`识别成一个473px高文字框。`RapidOcrRows`现在只在整段文字可完整分词为已知标签且高度≥2.2条正常行时按比例拆成单标签合成锚点（`OcrPiece.stacked=true`），对这些锚点用更严格1.25×容差；不解析的磷/钾/镁/铁/锌等富集矿物质不再建锚点抢值。重复框去重必须同文本，或同属一个宏量主营养素的OCR变体；OTHER类别不再仅因几何重叠误合并`膳食纤维`与`钠…`。该图最终识别`钠 8毫克(mg) 0%` → Sodium(mg)=8，置信度78；fiber仍为10.0g。
- 真实 R005 高钠豆粉标签通过 v0.6 App 全流程实测：能量/蛋白/碳水/脂肪/钠全部显示，其中 **钠160mg** 来自 OCR 原始行「钠 160mg 8%」，页面表单字段可选。v0.6.1进一步用新瓶照`IMG20261225185647.jpg`原图实测Sodium=8mg（见上）。GB28050前轮106张未重新全量跑钠准确率，因此不声称钠全量准确率。

## 离线商品条码

- 依赖：`third_party/barcode/zxing-core-3.5.3.jar`，607,650 bytes，SHA-256 `8d8064c1636fdaef7189dd9055c7d59950a8940a12f2293956446ec3c109fd82`，Apache-2.0。纯Java，无资源/额外native库。
- `BarcodeScanner.scan` 在 OCR worker 内、使用同一张已增强图：最长边限制1800px，`MultiFormatReader` + `HybridBinarizer` + `TRY_HARDER`。允许格式：EAN-13、EAN-8、UPC-A、UPC-E、Code128；未启用QR/PDF417等。
- 先正放，再试90°/270°/180°；每个方向RGBLuminance→BinaryBitmap→decodeWithState，失败继续。EAN/UPC由ZXing校验位验证；不接受空文本或超过64字符。
- 结果封装 `BarcodeResult(value, format)`，经 worker Bundle 回父进程。结果页新增「商品条形码 / Product barcode」卡：数字可选择复制、显示 `EAN-13/UPC-E` 格式和核对提示；未识别时显示「未检测到 EAN、UPC 或 Code 128 条形码」。不猜测、不查网、不存入DB。
- GB28050 106张实测解出 **31张**（EAN-13 18、UPC-E 13）；真实拍摄组6张：R009/R010、R013/R014、R015、R016。R013识别 `6977111933364` 与包装可见数字一致。该集合没有人工条码真值，因此31只是检出数，不是召回/准确率；校验位通过也不等于已与实体包装逐位核对。
- 用户之前那张瓶照的条码位于画面裁切边缘，不解码（不虚构）；完整清晰条码的照片可提取。

## 构建

- `third_party/ocr/rapidocr-android-onnx-1.3.0.aar` SHA-256 `735efdae…6e18`；AAR自含四ABI `libonnxruntime.so` + `libRapidOcr.so` 与 PP-OCRv3 det/rec、v2 cls onnx/字典。
- `build.ps1/build.sh` 解出 AAR的classes.jar/jni/assets；追加 ZXing JAR到 kotlinc classpath 与 d8；native写 `lib/<abi>/`；assets直接写zip；manifest保留 `extractNativeLibs=true`，新增私有provider。
- 无 Gradle / AndroidX / Compose / Material Components。`tools/fetch_ocr_artifacts.py --check` 校验AAR、许可、ZXing SHA-256。

## 边界与未声称

- 仅一张原瓶照 + GB28050 curated106；真实组16张（含双表R016）人工核对。设计图79张无逐格真值，只能报覆盖/置信度/一致性线索，不能报准确率。
- v0.4历史：真实16张宏量63/64正确、0错填、1缺失（R003蛋白9.5未被OCR识别，未反算猜测）；全对15/16。v0.6新增钠后的回归用单独纯测试+实拍R005验证；未重算16张钠真值。名称准确保守：自动保留7/16。
- v0.4比v0.3更少 `validDraft`/`review0`（55/44 vs74/69）是刻意：名称不再乱填、多表/修复/推断必须Review。数值非空由399/424提升到406/424。
- 解析能量/三大营养素与钠（mg）；糖、维生素等仍不写入可编辑营养字段。钠无每日参考目标，Home只显示当日累计 mg，不显示进度条或个性化建议。已有应用内拍摄入口（系统相机界面；不是自绘 Camera2 取景器）、手动裁剪或表选择UI；多表仅固定采用最左表并警告。无实体手机整批验证（模拟器API37 x86_64）；虚拟场景验证了拍摄/返回/重拍，不代表真实相机对焦/闪光/暗光画质。
- 条码不存DB；不联网查询；不保证所有角度/尺码/反光均可读。OCR极端模糊、完全缺字仍会留空Review，不把猜测伪装为确定。
