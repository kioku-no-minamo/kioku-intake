# Changelog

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
