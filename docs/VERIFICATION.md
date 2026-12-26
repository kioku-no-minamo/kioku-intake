# kioku-intake · 验证记录

环境：Windows；android-37.0 / build-tools 36.0.0，kotlinc 2.4.21；Android 模拟器 Medium_Phone_API_37.0（Android 17 / API 37，x86_64，1080×2400，软件 GPU）。没有在实体手机做全量回归。

## v0.10.0 · 食物库解耦 / note与时间 / 未知钠 / AI 外食估算

最终产物：**`KiokuIntake-0.10.0.apk`，51,541,643 bytes**，SHA-256 `74773E003561A0E4B766B7A5709AE8B72618F69897BB4FD9011863EE09BCDAF0`；versionCode12 / 0.10.0；v2/v3通过；`aapt2 dump permissions`仅package行。schema **4→5**。

### 自动检查

- shared29；domain **119 passed**；OCR **558 passed**；i18n **467/467**；M3E35/50 Rounded/每页唯一hero；icons47；资产与diff检查通过。
- 新增覆盖：`validateNote`（trim/空/280/281）、`parseEatenMinute`（空/9:05/23:59/24:00/12:60）、未知钠从`summarize/totalsByMeal`排除、`TrendMath.sodiumLoggedDays`分母、AI v1/v2 schema、v2未知钠+estimated+confidence+note+time、非法metadata、`recordFromText` v1钠必填 vs v2可未知、估算Prompt（中/英）、CSV metadata四列、备份metadata + 旧v0.9备份缺省兼容。

### 食物库解耦 / 快照权威（Android17模拟器）

- New Intake → 手动录入未收录食物：填`OutsideNoodles / 1bowl / 650kcal / P25 C80 F24`，**钠留空** → 编辑器显示「One-off record, not linked to the library」、`Sodium unknown`（不再显示unknown mg）且可改食物信息；填note `EstimatedWithOil`、time `12:30`并保存：Home 748→**1,398 kcal**，记录行显示`12:30 · OutsideNoodles`、`EstimatedWithOil`、`Sodium unknown; excluded from totals`，钠总量显示`Unknown sodium excluded from total: 1`。Foods仍为24 built-in +1 custom（未被one-off污染）。
- 打开该记录 → Save & add to library（钠未知）被明确阻止并提示`Enter sodium before saving this food to the library`；经「Edit food details」补钠900 → 保存并加入库成功：Foods 24 built-in + **2 custom**，Home钠未知提示消失；再次打开仍是同一entry（id保留），时间/备注仍在。
- **库修改不漂移**：Foods编辑`OutsideNoodles`把650改为999 kcal；Home旧记录仍**650 kcal**；打开旧记录编辑器快照仍650、钠900，不读999。证明`openEditIntake`已改为快照权威。
- 未在真机/模拟器逐一验证「改成未知钠后保存已有entry」与非法note/time弹错误（UI校验由纯测试与共享`saveCurrent`路径覆盖）；「保存并加入库」对未知钠阻止与补钠成功均已实测。

### 元数据 / 未知钠 / 趋势

- 备份导出v0.10为6815 bytes JSON，含`"app_version":"0.10.0"`、`OutsideNoodles`、`"note":"EstimatedWithOil"`、`"eaten_minute":750`、AI note/time、`"estimated":true`、`"sodium_known":false`、模板与body logs；导入确认`26 foods · 6 entries · 1 barcode · 1 unit · 1 template · 1 body-log day`，恢复后Home 2,178 kcal、估算胶囊/18:40/假设note/未知钠提示、one-off 12:30/note均在。旧v0.9备份缺metadata的兼容性由纯测试验证（解析为默认值）；未实际拿旧文件覆盖设备数据。
- 趋势页钠均值/未知钠提示由纯测试覆盖（有已知钠的天数分母）；本轮未再截趋势画面。Home合计2,178 = 748+650+780；unknown钠条目仅AI牛肉面1条，OutsideNoodles补钠后已排除在unknown计数外。

### AI v2 外食估算（Android17模拟器）

- Prompt弹窗实测显示「Prompt mode / Label / package / Restaurant / meal estimate」及说明；切换estimate并复制无崩溃（Prompt文本由中/英断言验证：schema2、estimated/confidence/note/time、optional sodium、混合菜不虚拆、unknown sodium不可写0）。
- 导入`kioku_ai_estimate_v2.json`：v2餐厅牛肉面（780kcal、P32 C95 F28、sodium null、estimated true、confidence medium、note、time18:40）。预览显示`1 ready`、`Estimated · confidence medium`、`Eating time (optional) 18:40`、估算假设note、`Sodium unknown (total)`；导入确认额外显示估算行提示；写入后Home2,178kcal，行上「估算」胶囊、18:40、note、`Sodium unknown; excluded from totals`，daily sodium排除unknown；无崩溃。
- 低置信默认不勾选的筛选逻辑已接入`startFromText`；纯测试覆盖Prompt/解析/metadata，**未单独用low置信fixture测未勾选UI**。v1标签模式Prompt仍schema1且单测保留。
- 其余旧功能回归：OCR 558、模板/趋势/body logs/条码/备份等既有测试仍通过；schema4→5升级保留748kcal、钠上限1500、模板与体重。

### PLZ110部署

- `install -r`成功 `versionCode11/0.9.0→12/0.10.0`（lastUpdateTime 2026-12-27 00:03:07）。
- 安装后设备在午夜进入锁屏并显示密码输入；未解锁、未尝试绕过、未读取私有DB或修改真实数据。因此**本轮实体机仅确认安装成功与版本号**；UI/旧数据核验未在真机完成，以上运行时结论来自同APK模拟器。

## v0.9.0 · 组合餐模板 / Canvas 趋势 / 体重饮水 / OCR 换算

最终产物：**`KiokuIntake-0.9.0.apk`，51,525,259 bytes**，SHA-256 `DD4ACA6CCA7C337B813774E609F00B8152AC5F88D2AC90BFDBCDE2FF6A8F0130`；versionCode11 / versionName0.9.0；v2/v3通过；`aapt2 dump permissions`仅package行。schema **3→4**。

### 自动检查

- shared29；domain **107 passed**（新增模板校验/合计/快照语义 helper、BodyLog 校验、7日趋势/日均/宏量占比/体重变化/饮水均值、备份含模板+body_logs往返）；OCR **558 passed**（原386+172 kJ/kcal/基准/NRV）；i18n **428/428**；M3E **35 files**、每页唯一hero（含Trends/Templates）、50 Rounded、零权限；icons **47**；OCR资产与diff检查通过。
- 无Gradle/AndroidX/Compose/新依赖；`check_m3e`确认无原始hex/固定动画等。JSON备份沿用schema_version1并新增可选`templates`/`body_logs`；旧v0.8 JSON缺少两字段时按空导入（测试覆盖）。

### 组合餐模板（Android17模拟器实测）

- Foods→「Meal templates」→空列表hero「Templates: 0」→New template→命名`OatBreakfast`→Add ingredient选Rolled oats（默认40g×1）→再选Milk（250ml×1）；模板合计显示`307 kcal · Protein 13 g · Carbs 38 g · Fat 11.3 g · Sodium 110 mg (total)`；列表卡显示两原料最终量、整份/展开/编辑入口（`v090_templates_after_restore.png`）。
- 整份记一条：选Breakfast确认→Home 134→441kcal；再展开为原料→Home 441→748kcal；滚动列表见`OatBreakfast 307 kcal`一行、`Rolled oats 40 g`与`Milk 250 ml`各一行（`v090_home_template_entries.png`）。
- 实机走通新建名称、经可搜索食物选择器添加2种原料、保存模板、整份/展开录入；编辑已有模板、调整原料份量、移除原料与删除模板的UI入口已编译并接入，但未在模拟器逐项点击验收；`validateTemplate`纯测试覆盖空名/超长/空原料/0.001份拒绝，`saveTemplate`/`deleteTemplate`走Store事务路径（经JSON导入后模板仍在验证）。
- 模板合计按当前食物营养实时计算；已写入历史为快照，编辑/删除模板不回写（代码语义+已有快照流程）；未做修改模板后的历史对照实机步骤。

### Canvas 趋势 + 体重/饮水（Android17模拟器实测）

- 底部5 tab正常排布（Home/Plan/Trends/Foods/Settings）；打开Trends：hero「7-day average intake 134 kcal / 1 of 7 days logged」、7/30切换、Canvas热量柱+目标虚线（2,000）、宏量堆叠条/百分比、钠均值卡、体重饮水卡（`v090_trends.png`）。
- 体重/饮水输入70.5、1500→保存→重新滚动：`Latest weight 70.5 kg`、`Average water 1500 ml per logged day`、两字段回填；体重折线Canvas出现（`v090_trends_body_saved.png`）。清空两项=删除已由代码/校验覆盖，未实机演练清除。
- 30天切换按钮已接通，`TrendMath` days=30纯逻辑通过；实机主要截图7天视图（30天标签/柱排布未截图验收）。空数据日仍画轴/目标线，单记录柱/点可显示。

### OCR 换算（Android17模拟器实测，系统图片选择器 + RapidOCR）

- `conversion_full.png`（每100g、1800千焦、每份30g）：识别为kcal默认430.21；点kJ→Energy(kJ)=1800，原文提示仍可读；点Per serving→energy540kJ、protein3.75、carbs16.8、fat2.46、sodium60，Serving description=`30 g`，显示「All nutrients scaled using the 30 g serving.」。
- 输入名称`TestOats`后保存：编辑器显示129.1kcal、Per serving·30g、3.75/16.8/2.46/60mg，证明显示kJ保存回kcal且基准换算正确（`v090_ocr_saved_editor.png`）。
- `conversion_nrv.png`（只有NRV%，无克数；每份30g）：初始能量/宏量/钠为空且needs review；点「Fill from NRV%」→能量421.61kcal、蛋白12.6、碳水57、脂肪8.4、钠200，全部Review并出现「NRV back-calculation — needs review」；再滚动仍全部Review（`v090_ocr_nrv_after2.png`）。空字段才填、超出可保存范围不填、无唯一NRV不填等由172新断言覆盖。
- 基准未知、无效能量/营养值阻止切换及每份模式改份量保持per100值：由纯测试覆盖并编译；实机未逐项演练错误弹层。原v0.6–0.8 OCR解析386断言仍全过。

### 备份 / 迁移 / 实体部署

- v0.9设置SAF导出`kioku-intake-backup-2026-12-26-v9.json`（5663 bytes）：含`"templates"`、`"body_logs"`、`"weight_kg":70.5`、`"water_ml":1500`、`OatBreakfast`、`TestOats`；旧v0.8导出文件（4484 bytes，无两新字段）仍在且可被同格式兼容解析。
- 导入该v9备份：确认文案列出`25 foods, 4 intake entries, 1 barcodes, 1 common units, 1 meal templates, 1 body-log days`；Replace and import→`Backup imported / Restored 25 foods and 4 intake entries`→Home 748kcal；进入Trends确认70.5/1500回来，进入Meal templates确认OatBreakfast与原料仍在（`v090_templates_after_restore.png`）。无SQLite/AndroidRuntime错误。
- **实体 PLZ110**：`install -r`成功 `versionCode10/0.8.0→11/0.9.0`（lastUpdateTime 2026-12-26 23:08:44，保留数据）；回12月25日仍显示原134kcal、3.9/21.4/2.8与`Daily limit 2.8 / 2,000 mg`（迁移前计划设置原样保留）、扫码/复制入口正常；截图`v090_plz110_home.png`。未在真机加模板/体重或执行OCR写操作，避免改真实数据。

## v0.8.0 · 条码闭环/单位克重/软归档/钠计划/本地备份

最终产物：**`KiokuIntake-0.8.0.apk`，51,463,453 bytes**，SHA-256 `88D5EE362F4473E5FFB455FD683FC805CE99A9173638460A281AB2A6B3831F0C`；versionCode10 / versionName0.8.0；v2/v3通过；`aapt2 dump permissions`仅package行（零权限）。DB schema **2→3**。

### 自动检查

- shared29；domain **101 passed**（新增条码/常用单位/目标克重反算/4位份量/计划钠/备份JSON-CSV）；OCR386；i18n **332/332**；M3E **30 files**、每页唯一hero（含BarcodePage）、45 Rounded、零权限；icons42、资产与diff检查通过。
- 覆盖：`quantityForAmount(35g/100g=0.35, 35g/150g=0.2333)`；1勺15ml/250ml=0.06可用（最小值降为0.01份）；FoodUnit 1..20字符/0.01..10000/g·ml；计划钠空/1500.5/范围/格式；Backup JSON含archived/barcodes/units/plan钠/entries完整round-trip、非法schema/坏JSON/悬挂条码/坏meal拒绝；CSV BOM/header/daily/entry/引号逗号转义。

### 最终APK Android17模拟器实测（v0.7.1数据升级）

- 覆盖安装保留上版Oats 134kcal（Dec26）与1scoop/条码/计划等后续数据；`foods.archived`、`food_barcodes`、`food_units`、`plan.sodium_mg`迁移成功无崩溃。
- **纯ZXing条码**：Home Meals行「Scan barcode to log」→系统相机→无条码→失败页；相册选R013→**6977111933364 / EAN-13**；进程表始终只有主进程，无`:ocr`。未命中→Link to a food→搜索/选择Milk→绑定；命中页显示Milk每份营养、`Linked barcodes(1)`、移除/再添条码、Log this food；`Log this food`进入已选Milk编辑器。`food_barcodes.code UNIQUE`，同一食物多码、一码一食物。截图`v080_barcode_*.png`。
- 条码关联/移除与绑定后页面可用；OCR扫码自动绑定与冲突提示由代码+纯逻辑覆盖（未在实机跑OCR全流程）。
- **克重/单位**：Milk每份250ml→Target amount输入100→倍率自动0.4；添加`1scoop=15ml`并显示chip（可从`v080_editor_units_added.png`看到）；1scoop目标15ml可反算0.06份；单位只接受与份量同基准。输入低于0.01或高于50份目标时清空份数并由保存校验阻断。
- **计划钠**：Plan页留空时显示2,000mg general-adult参考；填1500保存→Home显示`Daily limit`、`2.8 / 1,500 mg`与`Daily ceiling set in Plan…`；改回空值逻辑回归为2,000参考（单测）。截图`v080_plan.png`、`v080_home_planlimit.png`。
- **软归档/快照**：自定义食物删除按钮改为archive图标/文案；Store改为archived=1，历史entries本来就是完整快照、汇总只读entries。未在模拟器创建自定义食物做整条归档UI回归（纯代码/查询路径）。
- **SAF JSON/CSV**：Settings→Data & backup→Export JSON backup→SAF保存`kioku-intake-backup-2026-12-26.json`（4484 bytes），内容含Oats/条码/1scoop/archived/plan1500；Export CSV analysis同一SAF写路径+daily/entry测试。随后Import JSON backup→确认`24 foods,1 intake,1 barcodes,1 common units`→Replace and import→`Backup imported / Restored 24 foods and 1 intake entries`→Home仍134kcal/3.9/21.4/2.8/`Daily limit 1,500`。截图`v080_backup_*.png`、`v080_after_backup_restore.xml`。
- **实体PLZ110**：`install -r`成功 `versionCode9/0.7.1→10/0.8.0`（lastUpdateTime 2026-12-26 10:10:16，保留数据），当前打开12月25日仍显示原134kcal与3.9/21.4/2.8；等宽TONAL按钮、Meals行扫码入口/复制按钮实机确认；截图`v080_plz110_home.png`。未在真机执行绑定/备份写操作，避免改真实数据。

## v0.7.1 · Home 打磨（按钮/精度/钠参考/空餐次/克重）

最终产物：**`KiokuIntake-0.7.1.apk`，51,413,939 bytes**，SHA-256 `3A8E8BA1C0C80E7A9F0E0A84080B2E388AD99DF521B766A11F1DA907DA34E336`；versionCode9 / versionName0.7.1；v2/v3签名通过、`aapt2 dump permissions`仅package（零权限）。本轮无DB schema或依赖变化。

### 自动检查

- shared29；domain **91 passed**（原86 + 本轮5组）：`fmtOneDecimal`固定一位且`11.0×0.35→3.9`、`61.1×0.35→21.4`；`scaledServingAmount`的100g×0.35→35g/带括号克重/中文克/ml/千分位/无单位/mg/kg/0份；`SODIUM_DAILY_REFERENCE_MG=2000`与progress=0.5/1.0；`fmtOneDecimal(3.85)`由两位吸附再取一位，修复双精度3.8499误显3.8。OCR386；i18n **252/252**（新增sodium上限与餐次a11y）；M3E27 files/每页唯一hero/40 Rounded/零权限；icons37/资产校验/`git diff --check`通过。

### 最终APK实际UI（Android17模拟器，深色系统）

- 清空模拟器测试数据后通过AI分享导入单条`Oats, serving100g, servings0.35, kcal382.89, protein11, carbs61.1, fat8, sodium8`（模拟用户截图中的一餐场景）；Home显示`134 kcal`，四餐中仅Dinner有记录。截图`shots/v071_home.png`（顶部）与`v071_home_meals.png`（餐次）。
- **按钮**：Take photo/From gallery外层仍各占半宽，视觉胶囊现在铺满至[42..529]/[550..1038]（左右边界与卡片42..1038一致）。两者均TONAL等权，原浅沙FILLED消失，视觉焦点回到134kcal hero与FAB；相册按钮图标已由scan改为`photo_library`（截图中清晰为叠放相片）。结果页/失败页图标/文案保持。
- **营养精度**：Protein `3.9 / 100.0 g`、Carbs `21.4 / 250.0 g`、Fat `2.8 / 65.0 g`、Sodium `2.8 / 2,000 mg`；原来3.85/21.38/2.8/2.8混排消失，目标也有固定`.0`。初次编译实测11×0.35显示3.8，已改用两位HALF_UP吸附后取一位并回归为3.9。
- **Sodium**：薄分隔线后独立「Sodium + Upper limit胶囊 + 2.8 / 2,000 mg」行，下方有对应0–2000进度条与单行注记`Reference ceiling for general adults; not personalized advice`；达到/超过参考时ratio=1（超限fill用error色）。截图见上；代码中该参考不进入DailyPlan/DB，不改计划页。
- **空餐次/直达**：Breakfast、Lunch、Snack均为单行：餐次图标+标题+`No entries`+右侧`+`；Dinner卡头也有`+`。实际点击`Add Lunch intake`，编辑器顶部New intake里`Lunch`的selected=true，其余false；返回不改数据。截图`v071_home_meals.png`、`v071_editor_from_lunch.xml`。
- **最终克重**：Dinner的Oats行显示`35 g`（onSurface medium）后跟次要`· ×0.35`，右侧134 kcal；不再是以`×0.35 · 100 g`开头。AI草稿卡也显示`35 g · ×0.35`。原始`×0.35`信息未丢失；当无法解析g/ml时回退原文。截图与`v071_ai_preview.xml`。
- AndroidRuntime/SQLite无崩溃；`v071_home.xml`可核对数值与控件边界。测试后系统恢复由用户设备自行决定，模拟器仅本机验证。
- **实体PLZ110**：安装前无线adb掉线，重连`192.168.1.1:9999`后`install -r KiokuIntake-0.7.1.apk`成功（versionCode8/0.7.0→**9/0.7.1**，lastUpdateTime 2026-12-26 09:46:17，保留数据）。启动为12月26日今天0 entries；点前一日回12月25日仍保留用户原 **134 kcal / 1 entry**，实机直接显示`3.9 / 100.0 g`、`21.4 / 250.0 g`、`2.8 / 65.0 g`、`Sodium Upper limit 2.8 / 2,000 mg`与参考上限说明，快捷按钮与卡片齐边/均TONAL/photo_library图标亦在真机确认。截图`v071_plz110_home.png`（今天0 entries）、`v071_plz110_prevday.png`（保留下来的134kcal数据）。未在真机新增/编辑记录。

## v0.7.0 · 离线 AI 摄入导入

最终产物：**`KiokuIntake-0.7.0.apk`，51,413,939 bytes**，SHA-256 `CA37A56256B6BBE6F226BE8759DF87202DD213270733C3F42825CD73E007954E`；versionCode8 / versionName0.7.0；apksigner v2/v3通过；`aapt2 dump permissions`仅`package: com.kiokunominamo.intake`（**仍然零权限，无INTERNET**）。Manifest只增加`launchMode=singleTop`与`ACTION_SEND text/plain`声明；没有AI SDK、网络库或新Gradle/AndroidX依赖。

### 自动检查

- shared **29 passed**；domain **86 passed**（原55 + AI导入 **31** 条）；OCR **386 passed**；i18n **249/249** key pairs、food24/24、占位符一致、无第二人称/感叹号/emoji、Noto SC完整；M3E **27 Kotlin files**、每页唯一`primaryContainer`（checker已纳入AiImportPage）、40 Rounded、无AndroidX/Compose/Gradle、零权限；icons37、OCR AAR/ZXing校验通过；`git diff --check`通过。
- AI纯测试覆盖：说明文字+```json围栏定位、JSON字符串与数字混用、NFKC/trim、未知额外键ignored、每份值×servings、`toEntry`快照、逐行多重原因（缺日期/错日期、餐次、空food、servings范围、kcal/macro/sodium非法或缺失）、NOT_OBJECT、编辑重验/修正、空白不默认、expected_kcal包含可解析拒绝行且不阻断、重复提示与编辑后刷新、信封错误/严格JSON（尾逗号/单引号拒绝）、中英文Prompt和上下文开关。

### 最终APK实际流程（Android17模拟器）

1. Settings滚动至Language与About之间，可见「AI intake import · Experimental」及三个入口；Prompt弹窗三个开关初始状态：Current date开、Built-in reference foods开、Custom foods关；点Custom foods开、Built-in关后状态/高亮立即更新。点Copy prompt后，点Import from clipboard得到「No parseable JSON object found…」而非「clipboard has no text」，说明Prompt确实进入系统剪贴板且剪贴板入口读同一文本；空/非JSON错误不写数据。截图`v07_settings_ai.png`、`v07_prompt_toggled.png`、`v07_clipboard_prompt_error.png`。
2. SAF「Import AI JSON / TXT file」选择含2合法+1缺sodium的混合草稿：hero `2 ready to import / 1 need completion`、`Source: manual-test`；合法卡显示日期/餐次、每份总数kcal、份数×份量、合计五项营养与开关；待补全卡显示`Missing required field: sodium_mg`，无批量勾选。截图`v07_ai_preview.png`、`v07_ai_preview_rejected_before.png`。
3. 点首行开关→Import selected由2变1；Select all valid→回2。打开待补全「Complete row」：有限高度可滚动表单（日期/四餐选择/名称/份量描述/份数/每份五项营养）预填原始值，Snack高亮；初始版本表单过高导致Save在屏外不可达，已将`MdDialog`内容支持显式高度并将表单ScrollView固定520dp，Save/Cancel固定在对话框底部；填写sodium90后保存，草稿变3条合法、新行自动选中、Import selected(3)，合计250kcal/钠90mg。截图`v07_edit_dialog.png`、`v07_after_fix_preview.png`。
4. Import selected(3)→确认弹窗`This will add 3 validated intake rows in one database transaction; any failure rolls back the whole batch.`→Import→完成弹窗`Imported 3 intake rows.`→Done。Home自动显示2026-12-25：**760 kcal、蛋白质55g、碳水66g、脂肪31g、钠770mg、3 entries**（180 + 330 + 250 kcal；钠110+570+90），证明逐条快照、份数缩放、汇总与事务落库。截图`v07_import_done_dialog.png`、`v07_home_after_import.png`。
5. 前台`am start -a android.intent.action.SEND -t text/plain -p com.kiokunominamo.intake --es android.intent.extra.TEXT …`显示`Warning: Activity not started, intent has been delivered to currently running top-most instance`并打开新草稿，验证`onNewIntent`；`force-stop`后同一命令冷启动也进入草稿，验证冷启动share。再次分享同一信封时2条合法行均出现`Likely duplicate`角标，仍可选。截图`v07_duplicate_preview.png`。
6. 分享`expected_kcal:"100"`、实际120kcal的单行信封：显示不阻断红色警告`Detail total 120 kcal ≠ expected energy 100 kcal`，仍显示1 ready并可选；截图`v07_mismatch_preview.png`。AndroidRuntime/SQLite错误日志无崩溃。
7. 切到简体中文后再次分享混合草稿：Settings区块、Prompt开关、预览hero（`2 条可导入 / 1 条待补全`）、卡片（早餐/日期、kcal（合计）、五项营养（合计）、疑似重复、调整 AI 记录）全部为中文且未截断；截图`v07_settings_ai_zh.png`、`v07_ai_preview_zh.png`。
8. 已`adb -s 192.168.1.1:9999 install -r KiokuIntake-0.7.0.apk`部署实体 **PLZ110（Android16）**：versionCode7/0.6.1→**8/0.7.0**，lastUpdateTime 2026-12-25 19:31:15，Success并保留数据。实际打开Settings滚到新AI区块，显示三入口与Version0.7.0，无崩溃日志；截图`shots/v07_plz110_ai_settings.png`。为避免改动真实摄入/剪贴板，未在PLZ110执行Prompt复制或导入（完整链路在模拟器验证）。

## v0.6.1 · 结果页动作区 + 新标实拍钠修复

最终产物：**`KiokuIntake-0.6.1.apk`，51,368,883 bytes**，SHA-256 `DF641EA88A1F5A8627F42767B4C2A06BFE2EDC20D0E32CCA168A9EF2617AF5DB`；versionCode7 / versionName0.6.1；v2/v3签名、零权限。测试：shared29、domain55、OCR **386 passed**（新增6条竖排矿物回归）、i18n175/175、M3E25 files/40 Rounded、icons37/资产校验全部通过。临时OCR debug APK仅用于拿原始框，最终源码/APK不含`OcrDebugActivity`。

### 新实拍 `IMG20261225185647.jpg` 钠失败根因与修复

- 原图3072×4096，SHA-256 `6A0A36627CD6F3B9C7D258FE8DDAA3C999F00B67841B502188DF68608CC32B90`；营养表黑底白字。v0.6原始运行OCR mean77/tableCount1，结果已能读kcal382.89、protein11、carbs61.1、fat8、serving100g，但`sodiumMg=""`。真值标签：每100g能量1602kJ、蛋白11.0g、脂肪8.0g、碳水61.1g、钠8mg。
- 实际RapidOCR框：`膳食纤维` x555..794 y1270..1351 h81，一个**`钠磷钾镁铁锌` x558..638 y1352..1825 h473**；数值`8毫克(mg)` x928..1256 y1379..1461 h82。旧`sameDetectedLabel`只要求同OTHER且水平重叠、centerY在大框0.65高度内，于是把钠矿物框当纤维重复框丢弃（fiber conf88>矿物框78）。随后8mg被归入fiber行，OCR原文出现`膳食纤维 8毫克(mg) 10.0(g) 40% 0%`且无含数值的钠行。并非相机/格式问题，用同一原图稳定复现；不是轻微置信度阈值问题。
- 修复后`RapidOcrRows`只拆完全可由已知标签词表覆盖且高度≥2.2中位行的竖排框；合成`钠`框 top1352..1430.8、`stacked=true`并使用1.25倍垂直容差。`8毫克(mg)`与`0%`归钠；`10.0(g)`,`40%`仍归fiber；其他富集矿物质不进anchor，不会把228mg/294mg/106mg等误印到邻行。`sameDetectedLabel`还要求同文本或同一宏量主营养素的OCR变体，OTHER不同文本不得合并。
- 修复后用相同Android OCR管线对原图实际运行：mean77、tableCount1、kcal382.89、protein11、carbs61.1、fat8、**sodiumMg8 / sodiumConfidence78（不标Review）**；OCR行`钠 8毫克(mg) 0%`，`膳食纤维 10.0(g) 40%`；mean77；debug记录`shots/ocr_benchmark/new_photo_probe_v061.json`。
- 最终APK实际UI扫描该原图（通过Home From gallery→DocumentsUI）：hero `6 fields found,1 need review`、`Mean confidence 77%`、表单`Sodium (mg) 8`；条码卡`6973431860182 / EAN-13`；截图`shots/v061_newphoto_fields.png`。
- 已通过`adb -s 192.168.1.1:9999 install -r KiokuIntake-0.6.1.apk`部署实体 **PLZ110（Android16）**：versionCode6/0.6.0→**7/0.6.1**，lastUpdateTime 2026-12-25 19:08:28，安装Success并保留应用数据；启动后topResumedActivity为MainActivity，无crash日志。

### 结果页动作区（最终APK实际UI）

- 旧版：Save整行后Retake photo独立左对齐、From gallery与Cancel在下一行漂移。新版：Save FILLED整行（含图标文字居中）；下一行两个TONAL等宽按钮——左相机`Retake photo` bounds[42,1554][529,1680]，右图片`From gallery` [550,1554][1038,1680]，间距21px；最下方`Cancel`为独立居中的TEXT按钮，整行触达[42,1691][1038,1817]。主操作、次操作、取消层级清楚，中文对应「保存并记录摄入 / 重新拍摄 / 从相册导入 / 取消」。最终模拟器截图`shots/v061_newphoto_fields.png`已目视确认。

## v0.6.0 · Home品牌、同行入口、Na钠

最终产物：**`KiokuIntake-0.6.0.apk`，51,368,883 bytes**，SHA-256 `B7022BA2DD2A248EFDFF490B8864E4D918AF1326831DEFF3178F2DA43972E836`；versionCode6 / versionName0.6.0，apksigner v2/v3通过；`aapt2 dump permissions`仍只有package（零权限）；无新依赖、无schema之外存储。

### 自动检查

- shared29、domain **55 passed**（原49 + 钠缩放/加减/汇总/自定义范围/schema无关种子断言）、OCR **380 passed**（原368 + 12钠解析/多表cap等）；全部0 failed。
- `check_i18n.py`: UI **175/175** pairs、food24/24、placeholders匹配、无第二人称/感叹号/emoji、Noto SC覆盖。
- `check_m3e.py`:25 Kotlin files、每页唯一hero、40 Rounded、无AndroidX/Compose/Gradle、零权限；icons37、AAR/ZXing校验、`git diff --check`通过。

### Home与入口（最终v0.6界面）

- 英文系统模拟器截图`shots/v06_home_with_sodium.png`：顶部DisplaySmall heavy **Kioku Intake**；副标题 **Offline intake · daily records**；下方tonal全圆日期条 `‹ Thu, Dec 24, 2026 ›`；底部导航 Home / Plan / Foods / Settings。
- 首屏两个按钮在同一行等宽：左FILLED相机 **Take photo** bounds约[42,965][529,1091]，右TONAL图片 **From gallery** [550,965][1038,1091]，中间间距21px；图标分别camera与gallery。中文文案「拍照」/「从相册导入」；结果页/失败页相册按钮也改为From gallery，重拍保持Retake photo。
- 实拍R005通过点击Home右按钮「From gallery」进入系统DocumentsUI选择并识别：最终扫描页显示`6 fields found,1 need review`（七字段中六有值）、`Sodium (mg) 160`与OCR原文「钠 160mg 8%」；截图`shots/v06_r005_fields.png`。拍摄相机链路代码未改，v0.5回归仍适用。

### Na钠 · schema 1→2实际升级

1. 先在模拟器保留旧v0.5.0：从New intake选内置Egg（当时版英文显示Protein6.3/Carbs0.4/Fat4.8，无钠），保存后Today `70 kcal`、remaining1930、1 entry。再 `install -r KiokuIntake-0.6.0.apk`，包versionCode6/name0.6.0。
2. v0.6启动Home成功，旧摄入保留：今日`70 kcal`、remaining1930、1 entry；首页Nutrients新增`Sodium 0 mg`（旧快照钠未记录，按中性0），`AndroidRuntime:E`/`SQLiteDatabase:E`无错。截图`v06_post_upgrade_home.png`。
3. Foods页：内置Egg行显示 `Protein 6.3 g · Carbs 0.4 g · Fat 4.8 g · Sodium 71 mg`，迁移回填成功；Fresh自定义食物dialog滚动可见 `Sodium (mg)` 输入框（默认0）。截图`v06_custom_form.png`。
4. v0.6新建第二份Egg：Editor每份预览/已选卡显示 `Sodium 71 mg`，保存后Home `140 kcal`、remaining1860、2 entries、**Sodium 71 mg**（旧快照0 + 新条目71）；截图`v06_home_with_sodium.png`。证明新保存的食物、摄入快照和汇总/展示都含钠，旧数据未被清除。
5. 迁移SQL只增`foods.sodium`与`entries.unit_sodium`（NOT NULL DEFAULT0），按built_in_key更新内置钠，不DROP/RECREATE。旧自定义食物/历史摄入没有钠历史故为0mg；不伪称其历史钠值。

### 实体设备部署 · PLZ110

- `adb -s 192.168.1.1:9999 install -r KiokuIntake-0.6.0.apk`：`Performing Incremental Install` → `Success`（4s）；安装前后包versionCode5/0.5.0→**6/0.6.0**，lastUpdateTime 2026-12-24 23:49:38，使用`adb install -r`保留应用数据，未卸载/清数据。
- 设备型号PLZ110、Android16；`am start -n com.kiokunominamo.intake/.MainActivity`后topResumedActivity为该MainActivity，UI dump与截图`shots/v06_plz110_home.png`确认无崩溃：品牌标题Kioku Intake + 英文副标题、tonal日期、同行Take photo/From gallery按钮、Sodium行、底部Home；设备当前数据0 entries/0mg符合用户原数据状态。未在PLZ110上执行拍照/OCR/新建（避免改动用户真实记录；这些在模拟器/纯测试验证）。

### v0.6边界

- 钠仅显示每份mg与当日累计mg，没有每日钠目标/进度条或个体化建议；不替代医疗/营养师意见。24个内置钠为约略参考。
- OCR钠覆盖用单测+一张实拍R005验证，未重新逐格核对GB28050全部106张的钠准确率；其余OCR/条码仍为v0.4算法验证基线。

## v0.5.0 · App内相机拍摄

历史产物：**`KiokuIntake-0.5.0.apk`，51,364,787 bytes**，SHA-256 `F6A8FADBF415C41DA16B489D9F44624FE5D384344F32ADBDE6FF193E89D8935A`；versionCode5 / versionName0.5.0，apksigner v2/v3通过；`aapt2 dump permissions`仍只有package（**零权限，无CAMERA/存储权限**）。Manifest保留私有`:ocr`worker并新增私有`CaptureFileProvider` authority `com.kiokunominamo.intake.capturefiles`，exported=false、grantUriPermissions=true，无新依赖。

### 自动检查

shared29、domain49、OCR parser/策略368、`check_i18n.py` UI **172/172** +food24/24、`check_m3e.py` **25 Kotlin files**/40 Rounded drawables/zero manifest permissions、`fetch_material_icons.py --check` **37 XML**、`fetch_ocr_artifacts.py --check` AAR+ZXing通过；`build.ps1` 30源文件（25 App +5 shared）、134 class。`git diff --check`通过。v0.4→v0.5仅新增相机输入/UI/strings/icon/docs，OCR数值与条码算法未改，其368项纯测试保持通过。

### 最终APK · 模拟器实际拍摄流程

设备为Android17 x86_64模拟器，系统Camera2 `com.android.camera2/com.android.camera.CaptureActivity`，`-camera-back virtualscene -camera-front emulated`；虚拟场景不是营养标签，所以只验证相机链路/预览/返回/生命周期，不把0字段当OCR回归。

1. 安装最终APK，强制停止后启动：Today显示FILLED「Take label photo」在[42,943][473,1069]，其下为TONAL「Scan nutrition label」。点击拍摄后topResumedActivity为系统Camera2.
2. 点Shutter→系统相机Retake/Done/Cancel审核界面→点Done；top resumed回到`com.kiokunominamo.intake/.MainActivity`，自动进入Label scan。最终APK复测13s出现「0 fields found,6 need review」、刚拍摄的虚拟场景全分辨率预览、条码未检出；第一次最终代码流程为20s。`AndroidRuntime:E`/`libc:F`无崩溃。
3. 结果页滚动可见「Retake photo」「Choose another image」「Cancel」。实际点Retake再次进入Camera2；按返回取消后回到原OCR结果页，原预览与字段保持。取消不会误用旧文件开始新识别。
4. 外部隔离：`adb shell content read --uri content://com.kiokunominamo.intake.capturefiles/ocr-captures/nope.jpg` 返回`SecurityException: not exported from UID 10235`，其他应用/Shell不能直接读私有拍摄缓存。只有系统相机通过Intent临时grant能写当前空JPEG。
5. 截图：`shots/camera05_viewfinder.png`（系统相机取景）、`shots/camera05_final_result.png`（最终APK回传照片与结果页）；生命周期/重拍取证`camera05_after_retake_cancel.xml`。未在实体相机真实标签上测试对焦/曝光/暗光，也不声称虚拟场景能验证OCR质量。

实现/风险边界：这是调用系统相机界面的应用内拍摄入口，不是自绘Camera2取景器；全分辨率JPEG只写应用私有`cache/ocr-captures`，取消/重拍/返回/保存/新建/销毁清理，`onSaveInstanceState`只保留当前缓存文件名供进程重建；相册原图不复制不删除。详见[OCR.md](OCR.md#拍摄输入v050)。

## v0.4.0 · P0/P1 + 离线条码

最终产物：**`KiokuIntake-0.4.0.apk`，51,360,619 bytes**，SHA-256 `8D289032DF5DD2812995DEE1E142A2B4711ED53E8F5983B25565ADA559ABA1DF`；apksigner v2/v3通过；`aapt2 dump permissions` 只有 package 行（零权限）；versionCode4 / versionName0.4.0，targetSdk36；manifest为私有`.OcrWorkerProvider`声明 `process=":ocr"`、`exported=false`、authority `com.kiokunominamo.intake.ocrworker`；无`OcrBenchActivity`/测试harness。

### 自动检查

| 检查 | 结果 |
| --- | --- |
| kioku-design | 29 passed，0 failed |
| Intake domain | 49 passed，0 failed |
| OCR parser + layout + repair + policy（`tools/test_ocr_parser.ps1`） | **368 passed，0 failed**（v0.3为340） |
| `check_i18n.py` | UI **169/169** key pairs、食物24/24、占位符一致、无第二人称/感叹号/emoji、Noto SC覆盖 |
| `check_m3e.py` | **24 Kotlin files**；每页唯一hero；共享token/spring；无AndroidX/Compose/Gradle；39 Rounded drawable；零权限 |
| `fetch_ocr_artifacts.py --check` | RapidOCR AAR hash通过；ZXing core 3.5.3 JAR hash通过；许可存在 |
| icons | 36 vector XML形状/24dp/960 viewport/路径校验通过 |
| `build.ps1` | 29源文件（24 App +5 shared；不含临时harness），132 class；构建/签名成功 |

新增纯测试覆盖：真实瓶照坐标仍为单表两列；合成左右双表 -> tableCount2/ambiguous、primary只取左表、raw保留两表；显式食品名称优先并清掉品牌logo启发式；多表所有置信度≤64且加通知；`4.69→4.6g`、`08→0g`、`刃57.3→57.3`、`手焦→千焦`、`OkJ→0kJ`；R008第二克值恢复但仅在非多表/饱和脂肪行存在/置信度≤64时；横放垃圾数值证据0触发旋转。

### GB28050 curated106 前后对比（Android实际运行）

同一批图、同一临时harness调用正式代码的 `OcrWorkerClient.recognizeBest → OcrLineRepair → OcrParser → OcrResultPolicy → OcrValueRecovery`。原始逐图新结果：`shots/ocr_benchmark/ocr_bench_v040.jsonl`；旧结果：`ocr_bench_106.jsonl`（均gitignore、含OCR原文）。人工真值仍见 `real16_ground_truth.json`，R016新增alternate_valid左表。

| 指标 | v0.3.0 | v0.4.0 |
| --- | ---: | ---: |
| 106张有返回 | 105 | **106**（M003不再OOM） |
| 单一UI/测试父进程连续运行 | 第3张M003被LMK杀；同进程M001后630MB、M002后1,158MB | **106张同一父进程完成**，RSS after首次126.9MB、末次130.8MB、最大142.8MB（before首次113.6、末次128.9） |
| 四宏量字段全非空（总格数） | 399/424 | **406/424** |
| 四宏量全非空且全conf≥65 | 83/105有返回 | 75/106（多表/修复/推断/低倍覆盖被更保守标Review） |
| 六字段齐全可过校验 | 74 | 55（名称收紧后少猜） |
| Review=0 | 69 | 44 |
| 多表结果 | R016未标Review且混表/高置信错值 | **10张带MULTIPLE_TABLES；ambiguous组所有可见字段≤64 Review** |
| 时间ms（含worker冷启动/重试） | mean3093/median2645/max7459 | mean3865/median2750/**max20153**（缺字段图可能多跑detail/compact；正常一张约2–5s；原瓶照实测15.4s含barcode遍历） |
| 条码 | 无 | **31/106解码**：EAN-13 18、UPC-E 13 |

v0.4总体字段非空（106张）：name58/106（严格仅显式字段，另53≥65）、serving106、kcal103、protein99、carbs102、fat102。主数值覆盖没有靠猜测提高；名称减少是刻意：旧版错误名称包括品牌、配料续行、保质期和横放乱码。

### 严格实拍16张 · 人工逐格判分

真值：v0.3人工从标签抄录；R016两张表分别为：左肉松表 2254kJ/21.6g蛋白/17.5g碳水/40.2g脂肪，右鱼松表 2198kJ/19.3g/24.1g/36.3g。v0.4对R016只采用左表且全部Review；左右表均可作为一致答案，不能把左表正确数字判错。

| 字段 | v0.3 正确/缺失/错填 | v0.4 正确/缺失/错填 |
| --- | --- | --- |
| 能量 kcal | 15 / 1 / 0 | **16 / 0 / 0** |
| 蛋白质 | 14 / 2 / 0 | **15 / 1 / 0** |
| 碳水 | 13 / 2 / 1 | **16 / 0 / 0** |
| 脂肪 | 11 / 4 / 1 | **16 / 0 / 0** |
| 合计 | 53 / 9 / 2（82.8%） | **63 / 1 / 0（98.4%）** |

- v0.4四项全对 **15/16**；唯一缺失R003蛋白质9.5g（OCR完全未识别该行，不反算猜测，空值Review）。所有已提取的63个数格均与对应标签一致，**错误0**。
- 高置信（≥65）数值格46个，人工核对 **46/46正确**（v0.3为47/49，其中R016两个高置信错值）。17个正确格因修复/推断/OCR低分仍保守Review。
- `Review=0`仅R010/R012，两张人工核对名称/份量/四宏量全对；v0.3 Review=0有5个，其中R016错误、R001名称错。多表R016现在 `5 fields found,6 need review`，banner说明仅用最左表；所有可见字段Review。
- 名称：v0.4自动保留7个——R009/R010玫瑰有机红糖、R011/R012生姜有机红糖、R013/R014有机红糖、R015桂圆抱莲子；人工核对均正确。其余9个留空Review，不再把滇二娃品牌/配料/日期当完整商品名。

逐项修复证据（最终代码实际App界面/worker结果）：

- **内存/大图**：连续worker结束后父进程RSS不累计；M003成功 `tableCount2/ambiguous`，四项宏量+serving共5项非空，全部Review；旧版独立识别即2.92GB被LMK。
- **多表**：R016输出左表 kcal538.72(=2254kJ)/protein21.6/carbs17.5/fat40.2，全部64 Review，通知 `MULTIPLE_TABLES`；旧版混入右表糖16.3/饱和脂肪5.5。M001–M005全部 `MULTIPLE_TABLES` 且无非Review字段。
- **方向**：R013最终 **6 fields found,1 need review**，名称有机红糖、100g、375kcal、蛋白2.4、碳水89.9、脂肪0（Review），通知 `ROTATED_FOR_OCR`，预览同一瓶身已转正；最终App截图 `shots/final04_r013_top.png`。首遍原图无数字，自动尝试90°后成功。
- **漏字段**：R002 `脂肪4.69→4.6g` 正确Review；R004备用compact遍得到`脂肪08→0g`正确Review；R007碳水55.6正确；R008从蛋白行第二克值恢复脂肪47.1 Review并通知`INFERRED_FROM_ROW`；D030能量286.09（1197千焦）恢复；D038碳水57.3恢复；D061脂肪0补全；D066能量/脂肪0恢复。R003 energy/carbs/fat恢复，仅protein仍缺；D044两个零宏量仍无值Review，不从NRV猜。
- **名称**：最终App对R013/ R016验证；见上7个实拍名称。旧版高置信品牌/配料名称不再自动采用。

### 条码实测

- 同批106运行中31张返回条码：EAN-13 18、UPC-E 13。真实组：R009/R010 `6977111933357`，R013/R014 `6977111933364`，R015 `6979059891195`（EAN-13）；R016 `04822158`（UPC-E）。最终App对R013界面显示条码6977111933364/EAN-13，文字可选中；R016界面显示04822158/UPC-E，并与多表警告同时出现。截图 `final04_r016_top.png`、`final04_r013_top.png`。
- 原用户瓶照 `bottle_original_photo.jpg`：条码未解码（照片裁切只余部分条码，不猜）；OCR仍得到Serving100ml、Energy28.44、Protein0(Review)、Carbs7、Fat0(Review)，mean61，tables1。`shots/ocr_benchmark/user_v040.jsonl`。
- 条码格式带校验（ZXing EAN/UPC校验位），但这31只是“解出数”，数据集没有人工条码真值，未报召回率/总体准确率；已人工目视核对R013包装数字与结果一致。

### 最终App实际流程（非harness）

`install -r KiokuIntake-0.4.0.apk` 升级后Today数据保留（415.6kcal/2 entries，来自前轮OCR瓶品记录）；从系统DocumentsUI选择真实GB照片，前台通过私有provider冷启动`:ocr`，返回后worker进程消失。R016测试：hero 5 found/6 review、mean74、多表英文警告、条码卡04822158、Name空Review、Serving/Energy/Protein/Carbs/Fat全部Review且值正确（见截图）。R013测试：hero6 found/1 review、mean76、旋转通知、条码卡6977111933364、六字段结果（见上）。`adb logcat -d -s AndroidRuntime:E libc:F DEBUG:F`无crash；未写原始OCR调试日志。

### v0.4边界

- 实拍数值判分仅16张，设计图79张无逐格真值，不报设计图准确率；106张是筛选压力集而非生产分布。
- 自动名称保守到只覆盖7/16实拍；真实商品名未被明确标注/OCR丢失时留空。未引入人工表选择UI（固定最左表+全Review）；最慢重试达20s；未在实体手机全量跑。
- 条码仅展示不写数据库/不联网；只尝试EAN/UPC/Code128；原瓶照裁切条码为未检出，不是已解码后验证错误。

## 历史记录

- v0.3.0 RapidOCR修复单瓶：提交`c215908`，APK `KiokuIntake-0.3.0.apk` 51,106,667 bytes，SHA-256 `17027D56EF7EC2D5F755ACA49F16B021A0222FB9799B167478E7E3978CF36BB0`。GB28050复测见 [OCR_BENCHMARK_GB28050.md](OCR_BENCHMARK_GB28050.md)；其P0/P1缺陷由v0.4处理。
- v0.2.0 Tesseract：27,706,603 bytes，SHA-256 `9691EA…30530`，提交`5a470c1`；合成清晰图可用但真实瓶照0字段/38%，已撤回可用性声明。
- v0.1.0：10,788,617 bytes，SHA-256 `A4805CBF…66FEB5`，提交`0803d88`；shared29/domain49及模拟器基础回归通过。
