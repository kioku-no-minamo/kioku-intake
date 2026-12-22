# Changelog

## v0.2.0 · 2026-12-22

### 实验性离线 OCR

- 今日页新增「识别营养标签 / Scan nutrition label」入口：系统文档选择器选择 JPG / PNG 图片，不需要相机或存储权限。
- Tesseract4Android 4.9.0（Tesseract 5.5.1）手动接入无 Gradle 构建：Java API 编入单一 DEX，四架构原生库打包到 `lib/<abi>/`，`eng` + `chi_sim` fast 模型内置于 assets，首次识别解包到应用私有目录。
- 识别全程在应用后台单线程执行，离线、无网络调用；带 generation 取消保护，离开页面后旧结果不会覆盖当前状态。
- 新增 M3E 扫描 / 结果页：处理中、失败（errorContainer、可重试或转手动新建）、结果（唯一 primaryContainer hero 显示「找到 X 项，Y 项需确认」与平均置信度）、原图预览、逐字段「需确认」pill、可编辑 full-round fields、识别原文与隐私说明。
- 新增纯 Kotlin 营养标签解析器（323 项 JVM 断言）：中英文能量 / 蛋白质 / 碳水 / 脂肪识别，kJ→kcal 换算，每 100 g/ml 与每份基准，跳过饱和/反式脂肪、糖、纤维等子行。识别到可用字段自动填入草稿；缺失 / 低置信度如实标记，不编造名称。
- 保存 OCR 草稿会创建自定义食物并直接进入已预填的摄入编辑页；用户确认份量后照常写入 SQLite。OCR 图片与识别原文无持久化存储。
- 补齐离线 OCR 资产的版本、SHA-256 与许可证记录；`tools/fetch_ocr_artifacts.py --check` 可校验；`tools/fetch_material_icons.py` 新增 scan / gallery / refresh 图标。

### 已知边界

- 实验性：真实照片受反光、弯曲、低分辨率与包装字体影响；中文粗体商品名可能识别不到，需要手动填写。保存前必须核对预填草稿。
- 只解析每份营养值能量与三大营养素；不解析钠、维生素、配料表或过敏原。不提供医疗建议。

## v0.1.0 · 2026-12-22

首个可交付版本。

### 新增

- 纯 Kotlin 摄入领域：24 个内置食物、份量/自定义食物/计划校验、按餐汇总、进度与超额计算；49 项 JVM 断言。
- SQLite 离线存储：摄入快照、按日查询、自定义食物 CRUD（删除不影响历史）、每日计划、外观/语言偏好。
- Material 3 Expressive 手写 View UI：今日、摄入编辑、食物库、每日计划、设置。
- 中 / 英文运行时文案；全部 134 条 UI 文案 key 对齐，遵循无第二人称、短句、事实型错误。
- 共享 `kioku-design v0.1.1` submodule：颜色/主题/字体角色/形状/间距/弹簧全部复用；无自建 token。
- 7 套 ThemePreset 入口、Dynamic Color（API31+）、ColorMode 跟随系统/浅色/深色、AMOLED 深色。
- 33 个从 Google Material Symbols Rounded 生成的矢量图标；Kioku Drop 品牌资产与许可。
- 无 Gradle 手动构建链（Windows PowerShell / Termux shell）、静态 M3E/i18n 守卫、字体覆盖检查、可复现 Noto SC 子集脚本。

### 明确未包含

OCR、条码、在线数据库、账号/云同步/导入导出、统计图表、桌面组件、个性化营养建议。
