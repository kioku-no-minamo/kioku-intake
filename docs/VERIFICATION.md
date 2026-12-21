# kioku-intake v0.1.0 · 验证记录

环境：Windows，android-37.0 / build-tools 36.0.0，kotlinc 2.4.21，JRE 25；模拟器 Medium_Phone_API_37.0（Android 17 / API 37，1080×2400，420dpi）。

## 自动检查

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

最终 APK：`KiokuIntake-0.1.0.apk`，10,788,617 bytes，SHA-256 `A4805CBF02D63CA194C7851189C6179C28200BE6754911FDDD3A35F05666FEB5`。

## 未进行

- 未在实体 OnePlus 真机安装；只有 Android API 37 模拟器。
- 未对所有 7 个预设逐一截图；共享设计库单测覆盖 7 个唯一预设、Dynamic、AMOLED 解析。UI 实测 Kioku 浅色、Sakura 深色、Sakura AMOLED、Dynamic Color 深色。
- 未验证字体倍率 1.3/1.5 的视觉矩阵；布局全部 wrap_content + TypeRole，需后续设备验收。
