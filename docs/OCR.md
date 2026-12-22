# kioku-intake · 离线 OCR 与商品条码（v0.4.0）

## 定位

从食品包装照片生成**可编辑、可核对的营养草稿**，并可同时提取图片中的商品条形码。全部在设备离线执行：不声明网络权限，不上传图片/识别文本/条码，不提供联网商品查询。

- OCR 只解析：食品名称、份量基准、能量、蛋白质、碳水、脂肪。
- 条形码只提取并展示：EAN-13 / EAN-8 / UPC-A / UPC-E / Code 128；不把条码写入食物数据库。
- 所有 OCR 结果都是草稿。低置信度、缺失、修复、推断、多表等状态必须由用户核对。

历史：v0.2 Tesseract 在真实瓶照 0 字段；v0.3 RapidOCR 修通了该瓶照，但 GB28050 106 张实测暴露内存累积、M003 OOM、多表串值、方向/缺字段/名称误取。v0.4 针对这些实测缺陷改造；完整前后数据见 [OCR_BENCHMARK_GB28050.md](OCR_BENCHMARK_GB28050.md)。

## 使用流程

1. 今日页点「识别营养标签 / Scan nutrition label」。
2. 系统文档选择器选择一张图片（`image/*`；无相机/存储权限）。
3. UI 后台线程加载轻量 RGB 预览并调用私有的 `content://com.kiokunominamo.intake.ocrworker/ocr`。
4. 独立 `:ocr` 进程解码/预处理/运行 RapidOCR，同时用 ZXing 尝试解码条码，返回行、置信度、表数量、方向与条码。
5. 父进程应用修复、解析、Review 策略；每轮 OCR 后杀掉 worker，再启动下一次旋转或栅格尝试。结果页显示唯一 `primaryContainer` hero、原图（若旋转则正向）、通知、条码卡和六字段表单。
6. 用户确认/编辑后保存仍走 `IntakeRules.validateCustomFood` → `IntakeStore.saveCustomFood` → Editor（自动选中食物）→ Today。图片、OCR文本、条码不落 DB/cache/log。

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
6. `OcrResultPolicy` 对多表结果将六个可见字段的置信度都压到 ≤64 并加 `MULTIPLE_TABLES`；UI 显示「检测到多张营养表，仅采用最左侧一张；所有字段均需核对」。R016 不再把两张表的糖/饱和脂肪混成总碳水/总脂肪。

### 方向（P1）

`OcrWorkerClient.recognizeBest` 先正放0°。只有数值证据为0且至少有3行文字时才尝试90°、270°、180°，每次独立 worker。选择数字字段证据更多的一遍（证据≥2 停止）；方向角随结果返回，识别成功后预览也重新按该角度加载为正向，并显示旋转通知。R013 横放照片由 v0.3 的1个垃圾字段变为名称/份量/四宏量全对+条码。

### 栅格重试

首遍及方向选择后若四项宏量证据<4，依次尝试 detail(1) 和 compact(2) 两个独立 worker，以修复后的解析结果数字证据更多者为佳；证据到4即停。因此正常完整标签只跑1遍；缺字段照片可能多跑1–2遍（最慢约20s，模拟器；常规中位约2.75s）。备用遍失败不会覆盖已有 best。

## 解析、修复、推断与 Review（P1）

- `OcrParser.parse` 保留保守规则：同字段取同一行、单位必须成立、kJ÷4.184 HALF_UP两位、跳过饱和/反式/糖子行；宏量提取在分隔段内**尝试后续数值候选**，所以 `5 55.6克` 不会被首个噪声5卡死。
- `OcrLineRepair` 是独立、可测试的小范围修复层，任何改动行的置信度都强制 `<65`：
  - `脂肪 4.69 8% → 4.6g`（g误成9）；`08/09/o9/b9/6q/0q → 0g`。
  - `手/乎/午/干/乾/天 焦 → 千焦`，同类卡路里；`OkJ → 0kJ`、`Okcal → 0kcal`。
  - `碳水花合物/华合物、炭水化合物 → 碳水化合物`；去宏量值前误识的单个汉字前缀（如 `刃57.3`）。
- `OcrValueRecovery` 更严格：仅当总脂肪缺失、蛋白行有两个克值、且另有带数值的饱和脂肪行时，把第二个克值恢复为总脂肪（R008 47.1）；置信度压到64，加 `INFERRED_FROM_ROW` 通知，多表结果跳过。它不根据能量反算缺失蛋白、不从NRV猜克数。
- `OcrResultPolicy`：
  - 名称只有 `nameExplicit=true`（明确的食品名称/产品名称/产品品名等字段）且置信度≥65才保留；启发式标题/品牌/配料被清空为空白+Review。
  - 多表全部字段强制 Review。
  - 旋转/文本修复/相邻推断写入 `notices`，UI 在提示卡逐条显示。
- `OcrParser` 名称：先在所有行中找显式名称标签（容忍“食品名修”等OCR），截到产品类型/配料/标准/净含量等下一字段或分隔符，清掉【】。无显式标签时仍可为纯解析API返回启发式标题，但UI策略绝不自动采用它。真实16张中自动保留7个名称，人工核对均正确；其余9个空白 Review。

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
- v0.4真实16张宏量63/64正确、0错填、1缺失（R003蛋白9.5未被OCR识别，未反算猜测）；全对15/16。数值高置信46/46正确；17个正确格仍被保守标Review。`Review=0`真实仅R010/R012，二者人工全对。名称准确保守但只覆盖7/16。
- v0.4比v0.3更少 `validDraft`/`review0`（55/44 vs74/69）是刻意：名称不再乱填、多表/修复/推断必须Review。数值非空由399/424提升到406/424。
- 只解析能量/三大营养素；钠、维生素、糖等即使OCR识别也不写入宏量。无相机拍照、手动裁剪或表选择UI；多表仅固定采用最左表并警告。无实体手机整批验证（模拟器API37 x86_64）。
- 条码不存DB；不联网查询；不保证所有角度/尺码/反光均可读。OCR极端模糊、完全缺字仍会留空Review，不把猜测伪装为确定。
