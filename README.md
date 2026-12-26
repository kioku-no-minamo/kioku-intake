# Kioku Intake · 記憶の水面

**Kioku Intake**（`kioku-intake`，包名 `com.kiokunominamo.intake`）是一个纯离线的每日摄入 Android App：手动记录，可从营养标签图片识别草稿，也可把外部 AI 返回的结构化饮食 JSON 经本地校验后导入。界面使用 **Material 3 Expressive（M3E）**，与 Kioku Ledger 共用 [kioku-design](https://github.com/kioku-no-minamo/kioku-design) 设计内核。

> 一个极简的离线摄入日志。数据仅保留于本设备。网络权限未声明。

当前版本：**v0.10.0**（versionCode 12）。

## 当前能力

- **Home 首页**：仿照 Kioku Ledger 的大标题结构，顶部显示品牌名 **Kioku Intake** 与副标题「离线摄入 · 逐日记录 / Offline intake · daily records」；下方 tonal 日期切换条、当日能量 primaryContainer hero、三大营养素固定一位小数进度、独立的钠上限区（默认一般成人 2,000 mg/日，可在计划页设为个人钠上限；带进度条与「非个体化建议」注记）、四餐明细。Meals 标题行提供「扫条码记一顿」纯 ZXing 入口；空餐次为单行卡并带餐次 `+` 与「复制上一次该餐」按钮，有记录时也保留；记录行把最终摄入量（如 `35 g`）放在前面，`×0.35` 作为次要倍率。底部导航标签为 Home / 首页。
- **拍照 / 相册导入**：首页同一行两个等宽铺满、与卡片左右边缘齐平的 TONAL 入口——相机图标「拍照 / Take photo」直接调用系统相机；相册图标「从相册导入 / From gallery」打开系统图片选择器。两者视觉权重相同，亮色主操作留给右下角 FAB 与能量 hero；结果页和失败页仍分别提供「重新拍摄 / Retake photo」与「从相册导入 / From gallery」。
- **摄入**：新建 / 编辑 / 删除；选择餐次与食物、调整份量、实时预览。
- **食物库**：内置常见食物参考值与自定义食物管理；每条营养摘要含 **Na 钠（mg/份）**，自定义食物表单可输入并校验 0–50000 mg，内置 24 种参考值附带估算钠含量。
- **计划**：每日能量与蛋白质 / 碳水 / 脂肪目标。
- **设置**：7 套主题、Dynamic Color、浅色 / 深色 / 跟随系统、AMOLED、中文 / English。
- **直接拍摄标签（离线）**：今日页「拍摄标签 / Take label photo」调用本机系统相机应用拍一张全分辨率 JPEG，自动回到扫描页预览并识别；结果页/失败页可「重新拍摄」，也可继续从相册选择。相机只获得应用私有缓存中单次写入授权，图片不进入公共相册、不联网、不需要声明 CAMERA 或存储权限，离开/保存/取消后清理临时文件。
- **OCR（离线）**：拍摄或选择营养标签图片 → 本设备 RapidOCR / PaddleOCR PP-OCRv3 检测识别 → 按表列隔离、重组营养行 → 中英文营养字段解析为可编辑草稿（能量、蛋白质、碳水、脂肪、**钠 mg**）→ 确认后保存为自定义食物并继续记录摄入。每张扫描在独立短命工作进程中运行，横放标签自动转正，多表页面仅采用最左表且全部标「需确认」；自动名称只采用明确的食品名称/产品名称字段；竖排挤在一个检测框内的钠/磷/钾/镁等矿物标签会按行拆开，钠不再丢失。草稿页新增**换算助手**：kcal↔kJ 一键切换（1 kcal = 4.184 kJ，保存始终为 kcal）、基准在每 100 g/100 mL 与每份之间换算（按标签/可编辑每份份量）、以及只对空白字段触发且保持「需核对」的 GB 28050 NRV% 辅助回算。详见 [docs/OCR.md](docs/OCR.md)。
- **商品条形码（离线）**：同一张图片在设备上解码 **EAN-13 / EAN-8 / UPC-A / UPC-E / Code 128**，结果页显示可选择的数字与格式；使用 ZXing core 3.5.3，带校验的条码格式才返回。原瓶照条码被裁切时不会猜测。OCR 识别到的条码可在保存自定义食物时自动绑定，详见下方「条码闭环」。
- **AI 摄入导入（离线 · 实验性）**：设置页提供「复制 AI 解析提示词」「从剪贴板导入」「导入 AI JSON / TXT 文件」，并接收外部 App 的 `ACTION_SEND text/plain` 分享。App 不调用 AI、不内置模型、不申请联网权限：用户把提示词交给外部模型，标签模式模型输出 `schema_version:1` 的 JSON 信封（date / meal / food / serving / servings / kcal / protein_g / carbs_g / fat_g / sodium_mg），本地逐条校验并预览。合法行默认勾选、可逐条编辑或取消；待补全行显示全部原因，可在本地表单补全后转为可导入。支持 `expected_kcal` 非阻断对账与疑似重复提示；确认后在单个 SQLite 事务写入摄入快照并回到 Home。协议、隐私与限制见 [docs/AI_IMPORT.md](docs/AI_IMPORT.md)。
- **条码闭环**：OCR 扫标签时若同时识别到商品条码，保存为自定义食物会自动绑定；Home「扫条码记一顿」只启动系统相机/相册 + 纯 ZXing 解码，不启动 OCR/ONNX 进程。命中已有食物可直接进入份量页，未命中可选择食物绑定；一份食物可绑定多个条码（换包装），可在命中页增删。EAN-13/EAN-8/UPC-A/UPC-E/Code 128 均可。
- **直接克重 / 常用单位 / 复制上一餐**：编辑器可按目标 g/mL 反算倍率（如 Milk 每份250ml，输入100ml→0.4份）；食物可添加多个常用换算单位（1片=35g、1勺=15ml、1瓶=250ml…），点按即设份量；每个餐次可从更早日期复制最近一次同样餐次的全部记录到当前日期。
- **食物库只是快捷入口，不是录入前提**：New Intake 可直接「手动录入未收录食物」——名称、份量、每份 kcal/蛋白/碳水/脂肪，钠可留空为未知；保存为独立快照，不污染食物库。每条记录都可「改食物信息」修改本条快照，不影响食物库；也可显式「保存并加入食物库」。编辑旧记录始终使用条目快照，不回读当前食物库——修改食物库不会改变历史数值。
- **Note / 可选进食时间 / 未知钠**：每条摄入可带 optional note（≤280字，Home 单行截断显示）和可选的 `HH:mm` 进食时间（与记录写入时间分开，不根据餐次猜测）。无标签/外食可把钠留空：未知钠不按 0 计入每日总量，Home/Trends 明示「未知钠未计入」，有已知钠的天才参与钠均值。复制上一餐保留营养与估算/钠标记，但不复制 note/time。
- **AI 外食/堂食估算（schema_version 2）**：Prompt 弹窗新增模式：**标签/包装提取**（v1，严格抄录、不估算）与**外食/堂食估算**（v2）。估算模式按实际份量估能量与蛋白/碳水/脂肪，带 `estimated:true`、`confidence`、假设 `note`、仅在明确给出时的 `time`，`sodium_mg` 可 null；混合菜按整份估、不虚构拆料。预览显示「估算 · 置信度」、时间、备注与未知钠；低置信默认不勾选。导入后 Home 保留「估算」胶囊与 note/time，并计入（除未知钠外）每日汇总。旧 v1 JSON 继续可导入。
- **软归档与快照**：所有摄入在写入时保存名称、份量、份数与每份营养快照；修改/归档食物不会改写历史。自定义食物「删除」现为**归档**：从食物库与选择列表隐藏，数据仍保留用于历史、条码和备份。
- **计划钠上限**：计划页可留空使用一般成人参考，或填写 1–50000 mg 的个人每日钠上限；Home Sodium 行自动采用并切换为「Daily limit」。
- **本地备份与分析**：设置页「数据与备份 · 本地」通过 SAF 导出/导入完整 JSON 备份（食物含归档、条码、常用单位、计划、摄入快照、组合餐模板、体重/饮水记录；导入为单事务替换，失败回滚），并导出带 UTF-8 BOM 的 CSV 分析表（`daily` 汇总行 + `entry` 逐条合计行）；无需存储权限。v0.8 的 v1 JSON 仍可导入（新字段缺省为空）。
- **备份/CSV 元数据（v0.10）**：entries 备份与 CSV 增加 `note / eaten_minute / estimated / sodium_known`；旧 v0.9 备份缺省按 `""/null/false/true` 导入；CSV 末尾追加 `eaten_time,note,estimated,sodium_known` 四列。
- **组合餐 / 食谱模板**：Foods →「组合餐 / Meal templates」可把常吃的食物按固定份量组合并命名；模板卡实时按当前食物营养汇总总热量/蛋白/碳水/脂肪/钠，并显示每种原料的最终克数/毫升与倍率。基础操作支持新增、编辑名称、添加原料、调整原料份量（按目标 g/ml 反算，或直接改份数）、移除原料、删除模板。录入时可选择「整份记一条」——按模板合计营养生成一条不可变摄入快照；或「展开为原料」——每种原料各生成一条链接食物的摄入，之后可逐条编辑份量。修改模板不会回写已记录的历史。
- **趋势页（原生 Canvas）**：底部导航新增 **Trends / 趋势**。7/30 天切换；`primaryContainer` hero 显示有记录日的日均热量与已记录天数；原生 Canvas 画每日热量柱状图（带计划目标虚线）、三大宏量能量占比堆叠条（4/4/9 kcal 每克）与钠均值条；周期汇总的宏量克数与占比、钠均值对照计划/参考上限。没有第三方图表库。
- **体重与饮水（可选）**：趋势页「Weight & water」可只记体重、只记饮水或都记；按天保存（20–300 kg、1–10,000 ml 校验），并展示周期内最近体重、体重变化原生 Canvas 折线、日均饮水。数据仅存本机，随 JSON 备份导出/恢复，也会被旧备份导入时保留为空。
- **离线**：SQLite 本地持久化；无账号、无网络；OCR 使用内置 RapidOcrAndroidOnnx 1.3.0（ONNX Runtime + PP-OCRv3 模型），条码使用内置 ZXing。图片、识别文本与条码不离开设备。

v0.1 首版范围与验收见 [docs/PRODUCT.md](docs/PRODUCT.md)。当前仍不含在线数据库、云同步、账号与医疗建议。OCR 面向食品标签营养表与商品条码，不是通用文档扫描仪；条码与食物关联均仅在本机，不做商品联网查询。后续路线见 [docs/ROADMAP.md](docs/ROADMAP.md)。

## 设计与文案

以下规范在 `shared/` submodule 中维护，App 不另起一套 token：

- [INTAKE_STYLE.md](shared/docs/INTAKE_STYLE.md)：intake 风格约束。
- [M3E_NOTES.md](shared/docs/M3E_NOTES.md)：强制 Material 3 Expressive 规范。
- [COPY_STYLE.md](shared/docs/COPY_STYLE.md)：文案风格。

工作区另保留一份启动时复制的 [docs/INTAKE_STYLE.md](docs/INTAKE_STYLE.md)；发生冲突时以 `shared/` 规范与共享源码为准。

## 构建

无需 Gradle / AndroidX / Compose / Material Components。Windows 手动构建：

```powershell
git submodule update --init --recursive
python tools\fetch_ocr_artifacts.py --check
.\build.ps1
```

默认使用 `C:\ProgramData\kioku-ledger-toolchain` 的 `kotlinc`、Android SDK 与 debug keystore；可通过 `KIOKU_TOOLCHAIN`、`ANDROID_SDK_ROOT` / `ANDROID_HOME`、`ANDROID_PLATFORM`、`ANDROID_BUILD_TOOLS` 覆盖。产物为 `KiokuIntake-0.10.0.apk`。RapidOcrAndroidOnnx AAR（含四架构 ONNX/RapidOcr `.so` 与 PP-OCRv3 模型）和 ZXing core JAR 已 vendoring，构建不需要 Gradle，也不需要下载 OCR/条码依赖；拍摄通过系统相机 Intent，AI 导入只收文本/文件，备份走 SAF，不新增依赖或权限。

Android SDK 路径直接可用时也可在 Termux / Linux 使用 `build.sh`。

## 检查

```powershell
.\shared\tools\test_design.ps1
.\tools\test_intake.ps1
.\tools\test_ocr_parser.ps1
python tools\fetch_ocr_artifacts.py --check
python tools\check_i18n.py
python tools\check_m3e.py
```

## 数据与免责声明

摄入、计划、自定义食物与设置均保留于本设备应用私有目录。内置食物营养值为常见参考近似值，仅用于记录与估算，不构成医疗建议或个体化营养处方。

## 许可

[MIT License](LICENSE) · Copyright (c) 2026 kioku-no-minamo（記憶の水面）。字体、Material Symbols、RapidOcrAndroidOnnx、ONNX Runtime、PaddleOCR 模型与 ZXing 等第三方资产见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

GitHub：<https://github.com/kioku-no-minamo/kioku-intake>
