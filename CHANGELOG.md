# Changelog

## v0.10.0 · 2026-12-27

### 食物库解耦：one-off 手动录入 + 快照权威

- **New Intake 不再强制从食物库选择**。食物选择页顶部新增「手动录入未收录食物 / Enter a food not in library」：填写名称、份量描述、每份 kcal/蛋白/碳水/脂肪，钠可留空为未知；生成一条 `foodId=null` 的摄入快照，不污染食物库。未加入库的记录在编辑器显示「仅本条记录，未链接食物库」。
- 编辑器新增「改食物信息 / Edit food details」：可修改本条记录的名称、份量、每份营养和钠；**只改本条快照，不改 library**。原有「Change food」仍可切换到 library 食物。
- 可选择「保存并加入食物库 / Save & add to library」：将当前快照另存为自定义食物并建立 `foodId` 关联；未知钠需先填写钠才能存库（明确提示，不把未知写成 0）。
- 修复快照编辑漂移：`openEditIntake` 现在始终用 `entry.foodName/foodServing/unit/quantity` 初始化，不再用当前 `store.foodById` 覆盖；修改库中食物后旧记录显示与编辑都保持原值。实测库中 `OutsideNoodles` 从 650 改为 999 kcal 后，旧记录首页仍 650、打开编辑仍 650。
- 数据模型早已支持无 library 的快照条目（AI导入、模板整份）；本轮补齐手动 UI 与编辑语义。library 现在定位为快速选择/复用/条码/单位/模板的参考目录。

### 可选备注、进食时间与未知钠语义

- SQLite **schema 4→5**：`entries` 新增 `note TEXT NOT NULL DEFAULT ''`、`eaten_minute INTEGER`、`estimated INTEGER NOT NULL DEFAULT 0`、`sodium_known INTEGER NOT NULL DEFAULT 1`；旧条目默认空备注、无时间、非估算、钠已知，数据无损。
- **备注 note**：编辑器「更多信息」内可选，trim 后最多 280 字符；快照保存。Home 记录行在非空时单行截断显示。外食估算 assumptions 由 AI 写入 note。
- **进食时间**：可选 `HH:mm`（24小时制）→ `eatenMinute` 存储（0–1439 分钟，不再受时区/DST 影响）；与 `createdAt`（记录写入时间）明确分离。空值合法；非法格式就地报错。Home 仅在非空时显示时间；AI 仅当用户明确给出时间才填。
- **未知钠**：one-off/AI v2 可留空；保存 `sodium_known=false`（`unit_sodium=0` 仅作占位），`IntakeEntry.summaryTotal`/`IntakeMath.summarize`/`totalsByMeal` 跳过未知钠，不再冒充 0。Home 显示「钠未知，未计入总量」/总计提示；Trends 钠均值按「有已知钠记录的天」计算并显示未知条数。钠已知为真实 0 时仍正常计入。
- `copyPreviousMeal` 保留营养与估算/钠标记，但不复制上一天的 note 与 eaten time，避免把「没喝完汤」「12:30」错误带到今天。
- JSON 备份/恢复新增 `note`、`eaten_minute`、`estimated`、`sodium_known`；旧 v0.9 备份缺省为 `""/null/false/true`。CSV 追加 `eaten_time,note,estimated,sodium_known` 四列，daily 行也标记周期含估算/含未知钠。

### AI 外食/堂食估算（schema_version 2）

- 提示词弹窗新增模式：**标签/包装提取**（仍为 schema_version 1，严格抄录，缺值/null，不再允许估算）与 **外食/堂食估算**（schema_version 2）。
- 估算 Prompt 明确：按实际吃下的份量、`serving` 含估算克数、通常 `servings=1`；混合菜没配方就估整份、不虚拆原料；计入烹调油/酱汁/饮料；能量与4/4/9宏量尽量自洽；无法可靠估算填 null；`expected_kcal` 留 null；`estimated=true`；`confidence=low|medium|high`；`note` 写假设（≤280）；`time` 仅在明确给出时填；`sodium_mg` 可 null。
- 本地解析同时接受 v1/v2，v2 新字段：可选 `sodium_mg`、`estimated`（缺省 true）、`confidence`、`note`、`time`；非法 confidence/time/超长 note 逐字段拒绝；v1 行为保持并要求 sodium。未知钠在预览显示 `Sodium unknown`；估算卡显示「估算 · 置信度」，note/time 同步展示；低置信估算行默认不勾选，需用户主动勾选。导入确认额外提示估算行数。
- 行编辑表单新增 note、time、confidence、v2 可选钠提示；`recordFromText` 接收 schema 版本并保留估算/时间/备注；预览可编辑后再导入。
- `toEntry` 将 `estimated/note/eatenMinute/sodiumKnown` 写入快照。实测 v2 餐厅牛肉面（sodium null、medium、18:40、note）导入：Home 2,178 kcal，记录显示「估算」胶囊、18:40、估算假设、钠未知提示，钠总量排除该条。

### 验证 / 产物

- 最终 `KiokuIntake-0.10.0.apk`：**51,541,643 bytes**，SHA-256 `74773E003561A0E4B766B7A5709AE8B72618F69897BB4FD9011863EE09BCDAF0`；versionCode **12**；v2/v3通过；零权限/无 INTERNET。
- 检查：shared29；domain **119 passed**（新增 note/time 校验、未知钠汇总、趋势分母、AI v2、备份 metadata/旧备份兼容、CSV metadata）；OCR558；i18n **467/467**；M3E35/50 Rounded；icons47。
- Android17模拟器实测：schema4→5保留748kcal/钠上限/模板/体重；one-off「OutsideNoodles」650kcal（sodium未知、note、12:30）→Home显示未知钠提示→改信息补900mg→保存并加入库（Foods 24+2 custom）→库中改999kcal→首页/编辑仍650；AI v2导入→估算胶囊/时间/备注/未知钠→备份导出6815B（含全部新字段/模板/body logs）→恢复6 entries/26 foods后元数据仍在。
- **PLZ110**：`install -r`成功 `versionCode11/0.9.0→12/0.10.0`（lastUpdateTime 2026-12-27 00:03:07）。安装后设备进入锁屏并显示密码输入，未解锁/未尝试绕过；因此本轮实体机仅确认安装与版本，未在真机做UI或读取旧数据核验；schema5迁移与前日数据保留已在同代码模拟器实测。

### 仍未纳入

Ledger 双向 Intent、Widget/QS、本地提醒、按星期计划、可选纤维/糖/饱和脂肪；见 [docs/ROADMAP.md](docs/ROADMAP.md)。

## v0.9.0 · 2026-12-26

### 组合餐 / 食谱模板

- SQLite schema **3→4**：新增 `meal_templates`、`meal_template_items`、`body_logs`；旧数据无损升级。
- Foods 页新增「Meal templates / 组合餐」入口；模板列表 hero 显示模板数，卡片实时汇总模板热量/蛋白/碳水/脂肪/钠，并列出各原料最终克数/毫升与倍率（如 `Rolled oats 40 g · ×1`、`Milk 250 ml · ×1`）。
- 模板编辑：名称（1–60）、添加原料（可搜索食物）、调整原料份量（按目标 g/ml 反算倍率；无 g/ml 基准的食物直接改份数）、移除原料、删除模板。同名/空原料/非法份量都有就地提示。
- 录入两模式（确认弹窗可选餐次，默认按当前时间、记录到 Home 当前所选日期）：
  - **Log as one / 整份记一条**：生成一条 `foodId=null` 的摄入快照，名称=模板名、serving=「1份（组合餐）」、营养=模板合计；以后编辑模板不回写历史。
  - **Log ingredients / 展开为原料**：每种原料按当前食物快照各生成一条摄入（保留foodId/份量/倍率），之后可逐条编辑。实测同一模板两模式各写入一次，Home 由134→441→748kcal；展开行显示 Rolled oats 40 g / Milk 250 ml。
- 模板计算用当前食物营养（编辑食物后模板合计随之更新），已记录摄入始终是快照；模板与原料进入 JSON 备份。

### Canvas 趋势页 + 体重/饮水

- 底部导航由4增为5：Home / Plan / **Trends** / Foods / Settings；新增 `ic_trends/ic_trends_fill` 等图标。`TrendsPage.kt` 为唯一 `primaryContainer` hero，保持手写View+共享token，无图表库/AndroidX/Compose。
- **7天 / 30天**切换；`TrendMath`生成连续日序列（无记录日=0），hero 日均只按有记录天计算并显示`x of y days logged`。
- 原生 Canvas `CalorieBarChartView`：每日圆角柱 + 计划目标虚线（`withAlpha(onSurface)`，非新色板）、日期轴、最大刻度/目标文字、无障碍描述；空数据保有完整轴。
- 原生 Canvas `MacroShareBarView`：按蛋白/碳水4kcal/g、脂肪9kcal/g计算能量占比，显示堆叠条与各自克数/百分比（只用现有 primary/tertiary/secondary 角色）。
- 钠均值卡：有记录日均值、计划/参考上限进度条与对照；没有钠记录时明确空状态。
- **体重/饮水**（`body_logs`）：每天可只记体重、只记饮水或两者；体重20–300kg、饮水1–10000ml、最多两位小数，两项都空=清除；今日已有值回填。`WeightLineChartView` 原生Canvas折线展示周期内有体重的日期与变化；另有最近体重、周期变化、日均饮水。
- 实测：保存70.5kg/1500ml后显示`Latest weight 70.5 kg`、`Average water 1500 ml per logged day`与折线点；JSON备份导出含`"templates"`、`"body_logs"`、`"weight_kg":70.5`、`"water_ml":1500`（5663 bytes），导入确认显示`25 foods, 4 intake entries, 1 barcodes, 1 common units, 1 meal templates, 1 body-log days`，恢复后Home 748kcal、体重/饮水、模板与编辑入口均在，无崩溃。

### OCR kJ↔kcal / 基准 / NRV 辅助

- `OcrDraft` 向后兼容地新增：原始 `energyKj` / `energyKcal`、`servingAmount` / `servingUnit`、各字段唯一清晰 `*NrvPercent`；解析器仍不自动用NRV猜值。
- 新纯 Kotlin `OcrConversions.kt`（JVM测试）：`1 kcal = 4.184 kJ`，两位HALF_UP；每100g/mL ↔ 每份按每份份量缩放；GB28050 NRV参考（能量8400kJ、蛋白60g、脂肪60g、碳水300g、钠2000mg）只回算**空白**字段；回算字段置信度降到Review阈值以下并加 `NRV_BACKFILLED`，永不伪装成高置信OCR。
- ScanPage「Quick conversions / 换算助手」：
  - kcal/kJ 分段切换，显示「标签原文」；显示kJ时保存仍换算回kcal（实测1800kJ→430.21kcal；切到每份30g后540kJ→保存进入Editor为129.1kcal、每份30g、蛋白3.75g/碳水16.8g/脂肪2.46g/钠60mg）。
  - 基准「每100克/每100毫升/每份」+「每份份量」可编辑；实测每100g→每份缩放0.3倍、Serving description由`100 g`变`30 g`、显示换算说明；每份模式下改份量保持per100值；无效值/≤0阻止切换并提示。
  - 「Fill from NRV%」按钮仅在识别到NRV%时出现；实测纯NRV标签：能量21%→421.61kcal、蛋白21%→12.6g、脂肪14%→8.4g、碳水19%→57g、钠10%→200mg，全部标Review并显示`NRV back-calculation — needs review`。
- `tools/test_ocr_parser.ps1` 386→**558 passed**（+172换算/NRV断言），原解析基线保持通过。

### 验证 / 产物

- 最终 `KiokuIntake-0.9.0.apk`：**51,525,259 bytes**，SHA-256 `DD4ACA6CCA7C337B813774E609F00B8152AC5F88D2AC90BFDBCDE2FF6A8F0130`；versionCode **11**；v2/v3通过；权限仍只有package行（零权限、无INTERNET）。
- 检查：shared29；domain **107 passed**；OCR **558 passed**；i18n **428/428**；M3E **35 Kotlin files** / 50 Rounded / 每页唯一hero；icons **47**；资产与diff检查通过。
- Android17模拟器实测模板创建/两模式录入、趋势图表、体重饮水保存、SAF JSON v1向后兼容导出/导入恢复；OCR kcal/kJ、基准、NRV三项与保存换算实测；截图`shots/v090_*.png`（含`v090_conversion_nrv.png`等测试标签）。
- **已部署实体 PLZ110**：`versionCode10/0.8.0→11/0.9.0`，`install -r`保留数据；12月25日原134kcal、3.9/21.4/2.8及用户计划的Daily limit 2,000mg仍显示，无崩溃。

### 仍未纳入

见 [docs/ROADMAP.md](docs/ROADMAP.md)：Kioku Ledger 双向 Intent、桌面 Widget / Quick Settings 磁贴、本地可选餐次提醒、按星期计划与默认隐藏的纤维/糖/饱和脂肪字段。

## v0.8.0 · 2026-12-26

### 条码闭环（入库 + 纯 ZXing）

- SQLite schema **2→3**：新增 `food_barcodes(id, food_id, code UNIQUE, format, created_at)`、`food_units(...)`、`foods.archived`、`plan.sodium_mg`；只ALTER/新建表，不丢旧数据。一份食物可绑多个条码，一个条码只属于一份有效食物；归档食物不参与条码匹配。
- OCR结果页识别到条码时显示「已关联/未关联」；保存为自定义食物会自动绑定该条码（冲突时保留原绑定并提示）。纯ZXing入口「Scan barcode to log」放在Home Meals标题行；走系统相机或相册，仅在本进程用ZXing，**不启动 :ocr / ONNX进程**（实测进程表只有主进程）。命中食物→展示每份营养→「Log this food」进入已选食物编辑器；未命中→选择食物绑定（24内置+自定义，可搜索）；命中页可增删该食物全部条码（支持换包装多码）。

### 直接克重、常用单位与复制上一餐

- 编辑器新增「Target amount (g/ml)」：从份量文字解析每份g/ml，输入目标量自动反算倍率；`IntakeRules.quantityForAmount`四舍五入四位小数。份量精度由2位扩到4位，最小值由0.25份下调到0.01份（使1勺15ml等小单位可用）；输入超出0.01–50范围时清空份数，保存仍拒绝非法值。
- 食物可配置多个「常用单位」（label+amount+同基准g/ml），点击chip直接设为目标量，如 `1scoop = 15 ml`；编辑器「Manage common units」可增删（仅对可解析g/ml的份量显示）。同名拒绝，非法值校验。
- Home每个餐次的复制按钮会找**更早日期里最近一次同餐次**的记录（如昨日早餐），确认后把全部条目以快照方式写入当前日期/餐次；现有记录保留。空餐次单行卡与非空餐次头部都有复制与直达`+`。

### 快照与软归档

- 摄入原本已在写入时保存名称/份量/数量/每份五项营养（`entries`快照，汇总只读entries），本轮明确保持并回归；编辑/归档食物不回写历史。
- 自定义食物删除改为**软归档**：`archived=1`，从`foods()`/编辑器/AI上下文/条码匹配隐藏，数据与条码/常用单位保留用于历史、备份；UI文案/图标改为Archive。旧schema自动`archived=0`。

### 钠上限进入计划

- `DailyPlan`新增可选`sodiumLimitMg:Double?=null`，`plan.sodium_mg`可空列；计划页新增「Daily sodium limit (mg, optional)」留空=一般成人2,000mg参考，填写1–50000mg（最多两位）存为个人上限。Home Sodium行自动使用计划上限，胶囊变「Daily limit」、注记说明来自计划、进度条按该上限；未设仍显示参考上限。不改每日热量/宏量逻辑。

### 免权限本地备份与CSV

- Settings新增「Data & backup · Local」：SAF `CREATE_DOCUMENT` 导出JSON、`OPEN_DOCUMENT` 导入JSON、导出CSV；全程零存储权限。
- JSON v1 完整包含计划（含钠上限）、全部食物（含archived）、条码、常用单位、摄入快照（含时间/数量/五项单位营养）。导入严格解析+校验（schema、范围、引用完整性），确认后单事务清空并恢复全部；失败回滚。实测导出→导入恢复后24食物/1摄入/1条码/1单位仍在，Home与钠上限保持。
- CSV：UTF-8 BOM、CRLF、`record_type`列；`daily`逐日汇总+`entry`逐条实际摄入合计行，含名称/份量/数量/时间；引号/逗号转义有纯测试。

### 验证 / 产物

- 最终 `KiokuIntake-0.8.0.apk`：**51,463,453 bytes**，SHA-256 `88D5EE362F4473E5FFB455FD683FC805CE99A9173638460A281AB2A6B3831F0C`；versionCode10；v2/v3通过；`aapt2 dump permissions`仅package行（零权限）。
- 测试：shared29、domain **101 passed**（新增条码/单位/克重/钠计划/备份/CSV）、OCR386、i18n **332/332**、M3E **30 Kotlin files**/45 Rounded/零权限、icons42、资产/diff检查通过。
- Android17模拟器实测：schema2→3升级保留134kcal数据；R013真实条码纯ZXing解码6977111933364/EAN-13，未启动ocr进程；绑定Milk→命中页→Log进入编辑器；Milk输入100ml→0.4份；加1scoop=15ml并显示chip；计划设1500→Home「Daily limit 2.8 / 1,500 mg」；SAF导出JSON(4484B)→导入确认→恢复成功。截图`shots/v080_*.png`。

### 本版未纳入（记录于 docs/ROADMAP.md）

- 组合餐/食谱模板、原生Canvas趋势页、体重/饮水、OCR的kJ↔kcal/基准/NRV反算、Ledger双向Intent、桌面Widget/QS磁贴、本地餐次提醒、按星期目标及默认隐藏的纤维/糖/饱和脂肪字段。这些是后续阶段，不在v0.8.0半成品上线。

## v0.7.1 · 2026-12-26

### Home 视觉权重与快捷入口

- `m3Button`新增`fillWidth`；Home「Take photo」「From gallery」两个外层仍各占半宽，内层胶囊现在**铺满至卡片左右边缘**（左[42..529]、右[550..1038]，与营养/餐次卡同一边界，中间8dp gap）。
- 两个快捷入口统一为**TONAL**（相机/相册图标同权），去掉原本最亮的FILLED浅沙色胶囊；高权重只留给能量hero与右下FAB，日常手动添加不再被抢戏。操作语义不变：Take photo调用系统相机，From gallery打开图片选择器。
- 「From gallery」图标由扫码感的`ic_scan`改为`ic_gallery`（Material `photo_library`），与文案/实际“从相册选图后OCR”一致。

### Home 营养卡读感

- Protein / Carbs / Fat / Sodium 当前值与三大目标统一固定一位小数（`fmtOneDecimal`）：截图场景 `11.0×0.35=3.85 → 3.9`、`61.1×0.35=21.385 → 21.4`、`8.0×0.35=2.8 → 2.8`，目标显示`100.0 g / 250.0 g / 65.0 g`，不再混用两位/一位/去尾0。实现先按两位小数HALF_UP吸附再取一位，避免双精度`3.8499…`误显3.8。
- Sodium与三大宏量做轻量区分：细分隔线之后独立一行，新增「Upper limit / 参考上限」胶囊、`2.8 / 2,000 mg`、独立进度条与「Reference ceiling for general adults; not personalized advice / 一般成人参考上限，非个体化建议」。`IntakeRules.SODIUM_DAILY_REFERENCE_MG = 2000.0`为固定Home参考（基于WHO一般成人<2g钠/日），**不写入DailyPlan、不改DB**；超过时进度条用`c.error`。此参考不是个人目标或医疗建议。

### 餐次与份量扫读

- 空餐次改为**56dp单行卡**：餐次图标+标题+`No entries`+右侧48dp `+`，去掉独立0kcal/空文案行；每个非空餐次头部同样有`+`。`openNewIntake(meal: Meal? = null)`让按钮直达已预选该餐次的新摄入（模拟器实测点Lunch的+后Lunch为selected）。FAB仍保留并沿用默认餐次推断。
- 记录行与AI草稿卡用`IntakeRules.scaledServingAmount(serving, quantity)`解析份量描述内的g/克/ml/毫升并乘以份数：Home从`×0.35 · 100 g`改为前置突出 **`35 g`** + 次要`· ×0.35`；`1 碗（150 g）`×0.5→`75 g`、`1 杯（300 ml）`×0.35→`105 ml`；无g/ml（如`1份`）或`mg/kg`不会误解析，回退原份量/倍率。份数为1时省略×1。
- 模拟器以 `Oats, serving100g, servings0.35, kcal382.89, protein11, carbs61.1, fat8, sodium8` 导入，Home显示 **134 kcal / 3.9 / 21.4 / 2.8 / 2.8，Sodium 2.8 / 2,000 mg**，空早餐/午餐/加餐为单行，晚餐显示`35 g · ×0.35`；截图`shots/v071_home.png`、`v071_home_meals.png`。

### 验证与产物

- 最终`KiokuIntake-0.7.1.apk`：**51,413,939 bytes**，SHA-256 `3A8E8BA1C0C80E7A9F0E0A84080B2E388AD99DF521B766A11F1DA907DA34E336`；versionCode9 / versionName0.7.1；v2/v3签名通过，`aapt2 dump permissions`仍仅package行（零权限、无INTERNET）。
- 测试：shared29、domain **91 passed**（55 + AI31 + 本轮5：固定小数/四组份量解析/无单位与mg/kg排除/钠参考与progress）、OCR386、i18n **252/252**、M3E27/40 Rounded/zero permissions、icons37、资产校验与`git diff --check`通过。
- Android17模拟器：从空数据经AI分享载入并导入单条，验证Home深浅色（本轮最终截图深色）、快捷按钮铺满、无FILLED抢焦、photo_library图标、小数一致、钠参考行/进度/说明、空餐次单行、Dinner行最终35g前置、Lunch `+`直达预选；无崩溃。完整记录见[VERIFICATION.md](VERIFICATION.md)。
- 已`adb -s 192.168.1.1:9999 install -r`部署实体PLZ110（重连无线adb后Success；versionCode8→9，保留数据）。今天0 entries；切回12月25日仍保留原134kcal单餐，实机显示3.9/100.0、21.4/250.0、2.8/65.0、钠2.8/2,000mg与参考说明，以及齐边TONAL按钮/photo_library图标；截图`v071_plz110_home.png`、`v071_plz110_prevday.png`。

## v0.7.0 · 2026-12-25

### AI 摄入导入（参考 Kioku Ledger 的离线 AI 账单导入）

- **App 不调用 AI，也不申请联网权限**：没有 AI SDK、HTTP 客户端或遥测。新增 `AiImport.kt`（纯Kotlin协议/Prompt）与 `AiImportPage.kt`（UI/入库）；外部模型只把饮食文字/描述/照片整理成 JSON，回到 App 后全部本地校验。
- Settings 新增「AI 摄入导入 · 实验性」区块：复制解析提示词、从剪贴板导入、导入 `.json/.txt` 文件；MainActivity `singleTop` + `ACTION_SEND text/plain` 接收系统分享，`onNewIntent` 支持前台覆盖草稿，冷启动也可直接打开。四入口共用同一严格解析。
- 提示词弹窗可勾选注入当前日期（默认）、24条内置参考食物（默认）、自定义食物（默认不注入，名称/营养可能私人）；按当前中/英文生成。只注入名称/份量/每份营养，不含历史摄入或计划。提示词写系统剪贴板供发送前检查。
- JSON `schema_version:1`：`source`/可选`expected_kcal`/`records[]`，每行必填`date,meal,food,serving,servings,kcal,protein_g,carbs_g,fat_g,sodium_mg`；营养为每份值，合计=值×servings。复用 `IntakeRules.parseQuantity` 与自定义食物边界；营养接受 JSON string/number、最多两位小数。严格 RFC8259 parser + 围栏/前后文字/BOM宽松定位；逐行同时收集全部原因，非对象行也单独拒绝。
- 预览：唯一hero显示 ready/completion 数；可导入默认全选，逐行开关/全选/取消，卡片显示日期餐次、每份总kcal、份数×份量、合计五项营养、疑似重复/忽略字段；待补全显示全部原因。共用有限高度可滚动编辑表单预填原始值（缺失不默认今天），保存必须通过全部校验，补全后自动选中；选择/编辑/滚动位置保留。`expected_kcal` 与所有可解析 kcal×servings 比较，差>0.01显示不阻断警告；疑似重复按日期/餐次/NFKC归一食物名/servings/kcal/份匹配已有快照，不阻断。
- `IntakeStore.insertEntries()` 单 SQLite事务批量写入摄入快照（foodId/foodKey=null，不自动创建/修改foods），异常整批回滚；成功回Home（优先今天，否则批次首日）并弹完成条数。无自动备份/导入历史（Intake尚无备份设施）。

### 验证与产物

- 最终 `KiokuIntake-0.7.0.apk`：**51,413,939 bytes**，SHA-256 `CA37A56256B6BBE6F226BE8759DF87202DD213270733C3F42825CD73E007954E`；versionCode8 / versionName0.7.0；v2/v3签名通过，`aapt2 dump permissions`仅package行（零权限）。
- 测试：shared29、domain **86 passed**（55 + AI31）、OCR386、i18n **249/249**、M3E **27 Kotlin files**/每页唯一hero/40 Rounded/zero manifest permissions、icons37、AAR/ZXing校验、`git diff --check`通过。
- Android17模拟器最终APK实测：Prompt弹窗三开关（日期/内置默认开、自定义默认关）；复制Prompt后剪贴板导入被识别为文本但非JSON→正确拒绝，证明复制/剪贴板链路；SAF `.json` 文件载入2合法+1缺sodium草稿；前台`ACTION_SEND onNewIntent`与冷启动share均成功；取消勾选后计数1、全选后2；补全表单（修复初始无法滚动问题：`MdDialog`支持显式有限高度）填写sodium90后转valid并自动选中，Import selected3→确认→完成3条；Home显示 **760 kcal / 蛋白55g / 碳水66g / 脂肪31g / 钠770mg / 3 entries**；同信封再次share后2条合法行均命中「疑似重复」；expected_kcal 100 vs 120显示不阻断警告。截图`shots/v07_*.png`。
- 简体中文界面实测Settings区块/Prompt/预览卡片完整；已部署实体PLZ110 Android16（install -r成功，versionCode8/0.7.0，保留数据），实机打开Settings显示AI导入区块；截图`shots/v07_settings_ai_zh.png`、`shots/v07_plz110_ai_settings.png`。
- 详细协议/隐私/限制见 [docs/AI_IMPORT.md](docs/AI_IMPORT.md)。

## v0.6.1 · 2026-12-25

### 扫描结果页动作区

- 修复用户截图圈出的不齐排版：主操作「Save and log intake」保持FILLED整行触达；其下「Retake photo」与「From gallery」改为**同一行等宽TONAL按钮**（各占一半，图标+文字居中）；「Cancel」改为下方独立居中的TEXT按钮。不再出现重拍左挂、相册与取消漂移的混排。

### 修复真实照片 Na 永远识别为空

- 用户新瓶照`IMG20261225185647.jpg`（3072×4096）实测：RapidOCR检测到一个473px高的竖排合并框`钠磷钾镁铁锌`；旧`sameDetectedLabel`只看同为OTHER且几何重叠，误把它当`膳食纤维`重复锚点丢弃，于是`8毫克(mg)`被归到纤维行，钠永远空白。
- `RapidOcrRows`新增竖排标签拆分：仅当整个高框文本可完整分词为已知营养素标签且高度≥2.2条正常行时，按原检测框位置切成单标签锚点；标记`stacked`的合成锚点使用更严格垂直容差，非本App解析的磷/钾/镁/铁/锌等富集矿物质不进锚点，避免抢走邻行数值或输出错配的矿物行。OCR重复框合并仅允许同文本（或同一宏量主营养素的OCR变体），OTHER不同类型不再互相吞掉。
- 结果：同图同一App OCR管线识别`钠 8毫克(mg) 0%`，草稿`Sodium (mg)=8`、行置信度78（不标Review），同时`膳食纤维=10.0g`仍只归纤维；其余宏量/能量保持 kcal382.89、protein11、carbs61.1、fat8、serving100g，条码6973431860182。
- 自动测试OCR parser由380增至**386 passed**：新增真实框几何回归（高合并矿物框拆钠、8mg不能归给磷228mg、fiber不含8mg、sodium 8mg置信度/解析）。
- 最终`KiokuIntake-0.6.1.apk`：51,368,883 bytes，SHA-256 `DF641EA88A1F5A8627F42767B4C2A06BFE2EDC20D0E32CCA168A9EF2617AF5DB`；versionCode7，v2/v3通过，零权限。模拟器最终App选该原图：`6 fields found,1 need review`、mean77、Sodium(mg)8、Screenshot `shots/v061_newphoto_fields.png`；结果页动作按钮bounds同排等宽[42,1554][529,1680]/[550,1554][1038,1680]，Cancel居中独立行。
- 已`adb install -r`部署实体PLZ110（Android16）：Success，versionCode7/name0.6.1，保留数据；启动后top resumed为kioku-intake MainActivity，无crash日志。

## v0.6.0 · 2026-12-24

### Home / Kioku Ledger风格

- 底部导航与其他用户可见命名从Today改为**Home / 首页**（内部Screen.TODAY枚举保持不变）。
- 首屏顶部原来的Today页名改为应用品牌大标题**Kioku Intake** + 副标题「离线摄入 · 逐日记录 / Offline intake · daily records」，沿用Ledger的DisplaySmall heavy + TitleMedium onSurfaceVariant结构。
- 日期切换改成Ledger风格的tonal `surfaceContainerHigh`全圆条，标题为实际选中日期；非今天时条下方出现「回到今天 / Back to today」。为Home标题腾出的日期不再丢失。

### 拍摄与相册语义

- Today页两个入口移到**同一行**等宽：FILLED相机按钮「拍照 / Take photo」，TONAL图片按钮「从相册导入 / From gallery」。
- 结果页/失败页的相册按钮也明确改为「从相册导入 / From gallery」；相机重拍仍为「重新拍摄 / Retake photo」。两个动作来源一目了然。

### Food / 摄入新增 Na 钠（mg）

- `Nutrition`新增`sodiumMg:Double=0`；`scaled/plus/minus/isZero/summarize/totalsByMeal`全部纳入钠。
- 24条内置食物增加估算钠/份（mg），如鸡蛋71、全脂牛奶108、全麦面包140、拿铁110；仅为近似参考，不构成医学建议。
- SQLite schema **1→2**：`foods.sodium`、`entries.unit_sodium`以NOT NULL DEFAULT 0增量加列；按built_in_key回填内置钠，不删任何旧食物/历史摄入。旧自定义食物和历史快照没有钠记录，中性保留0mg。
- 自定义食物表单新增「钠（mg）/Sodium (mg)」字段，校验0–50000mg、最多两位小数及新错误码/文案；Foods列表、Editor每份摘要、OCR草稿与首页Nutrients卡均显示钠；首页只显示当日累计mg（无钠目标、无个性化建议）。
- OCR新增`OcrDraft.sodiumMg/sodiumConfidence`，只接受`钠/鈉/Sodium`后带mg/毫克/㎎的数值（也支持`钠(mg) 160`表头单位）；多表Review同样压钠置信度。OCR found/review总数现在为七字段。实拍R005豆粉标签真实OCR行「钠160mg 8%」→App Sodium(mg)=160。

### 验证与产物

- 最终`KiokuIntake-0.6.0.apk`：51,368,883 bytes，SHA-256 `B7022BA2DD2A248EFDFF490B8864E4D918AF1326831DEFF3178F2DA43972E836`；versionCode6，v2/v3签名，零权限。
- 测试：domain **55**（新增钠缩放/累加/校验/种子）+ OCR **380**（新增mg/毫克/㎎/header unit/非法单位/多表cap）+ shared29；i18n175/175、M3E25 files/40 Rounded、icons37、资产校验通过。
- 模拟器v0.5→v0.6升级实测：旧70kcal Egg摄入保留，迁移后内置Egg钠71mg可见；给v0.6新增一份Egg后Today140kcal/1860 remaining/2 entries/**Sodium71mg**。自定义食物dialog可见Sodium(mg)。实拍R005通过「从相册导入」显示6 found/1 review/mean75及Sodium(mg)160。
- 已用`adb -s 192.168.1.1:9999 install -r`部署到实体 **PLZ110（Android16）**：安装Success，versionCode6/name0.6.0，启动后Home新品牌头、同行Take photo/From gallery、Sodium行与底部Home已实机确认（截图`shots/v06_plz110_home.png`）。

## v0.5.0 · 2026-12-24

- **App内直接拍摄标签**：Today新增 FILLED「拍摄标签 / Take label photo」入口；原「识别营养标签」保留为 TONAL 相册选择。Ready/Failed页新增「重新拍摄 / Retake photo」，与从相册重选、取消并列。
- 使用系统相机 `MediaStore.ACTION_IMAGE_CAPTURE` + `EXTRA_OUTPUT` 拍**全分辨率 JPEG**，拍完回到同一扫描流（预览→OCR→条码），不是缩略图。相机界面为系统 Camera2，不新增CameraX/Gradle依赖。
- 新增私有`CaptureFileProvider`（`exported=false`, `grantUriPermissions=true`）：相机只获得`cacheDir/ocr-captures/capture_*.jpg`单文件的临时读/写授权；Provider校验规范化路径，拒绝目录外文件，提供image/jpeg及OpenableColumns。无需声明CAMERA或存储权限，APK仍零权限。
- 取消拍摄回到原页面并清理文件；重新拍摄、选相册、返回、保存、手动新建与销毁时清理应用拍摄缓存。`onSaveInstanceState`保存当前缓存文件名，进程回收后可恢复待处理拍摄；启动时清理孤儿缓存。外部相册原图从不被复制或删除。
- 相机图标为官方Material Symbols Rounded `photo_camera`，由脚本生成，drawable由39增至40。
- 最终`KiokuIntake-0.5.0.apk`：51,364,787 bytes，SHA-256 `F6A8FADBF415C41DA16B489D9F44624FE5D384344F32ADBDE6FF193E89D8935A`；versionCode5，签名v2/v3通过，零权限。自动检查：shared29、domain49、OCR368、i18n172/172、M3E25 Kotlin files/40 Rounded、icons37、资产校验通过。
- Android17 x86_64模拟器系统Camera2(virtualscene)最终APK实测：点Take label photo→相机→Shutter→Done→自动回App扫描，显示刚拍的照片和0字段Review/未检测条码；Retake再次进入相机，取消返回保留原结果；Shell访问CaptureFileProvider被SecurityException拒绝。未在实体相机/真实标签实拍环境验证成片质量；OCR/条码算法本轮未改。

## v0.4.0 · 2026-12-22

### P0 · 稳定性与多表安全

- **独立 OCR 工作进程**：新增私有 `:ocr` ContentProvider worker。每个请求完成后该进程退出，父 UI 进程不加载 native OCR；连续 106 张同父进程实测 RSS 约 126–143 MB（不再每次 +500 MB）。旧版同进程前两张后达 1.16 GB。
- **大图与内存预算**：默认栅格受 7 MP / 3200 px 双上限约束；低产出的直立标签在全新工作进程尝试 12 MP detail 与 3.6 MP compact 两种备用栅格。M003（旧版必被 LMK 杀）现在可完成；用户原瓶照仍正确预填四项宏量。
- **多表隔离**：`RapidOcrRows` 按标签左缘聚类列，数值只在同列/同表范围归组；重复主营养素锚点判为多表，仅解析最左表、原文仍保留全部。全部字段置信度压到 Review 阈值以下并显示明确警告。R016 不再混合两张表，也不再以高置信提交错误脂肪/碳水。
- 失败可见：worker 崩溃/OOM 映射为新的 `WORKER_FAILED` 错误态，不再让 UI 进程被系统杀死。

### P1 · 漏字段、方向与名称

- **横放自动转正**：首遍无数字证据时依次尝试 90/270/180°，每次独立进程；识别成功后预览也旋转为正向。R013 由 0 字段变为四项全对、名称正确、条码可读，并标「已自动旋转」。
- **受限字符/单位修复**：`4.69→4.6g`、`08/09→0g`、`手焦→千焦`、`OkJ→0kJ`、`碳水花合物→碳水化合物`、碳水值前误识汉字去除；修复行置信度必压到 64 以下并标通知。
- **多值解析**：宏量行尝试后续候选，恢复被多余数字前缀挡住的正确克值（R007 碳水55.6）。
- **相邻行推断**：仅当总脂肪缺失、蛋白行含两个克值且另有带值饱和脂肪行时，把第二个克值作为脂肪并标 Review/推断通知（R008 47.1）。
- **名称可靠性**：优先提取明确的「食品名称/产品名称/产品品名/品名」字段，剥离【】与尾随配料等元数据；纯启发式标题/品牌/配料不再自动填入，留空 Review。真实16张中7个自动名称全部正确，其余留空。
- Review 更保守：多表、修复、推断及高倍率低置信字段均明确标记；真实16张数值高置信46/46正确，仅R003的蛋白质（9.5g）仍缺失。

### 新功能 · 离线商品条码

- 引入 ZXing core 3.5.3（纯 Java、Apache-2.0、607,650 bytes）手动接入无 Gradle 构建；支持 EAN-13/EAN-8/UPC-A/UPC-E/Code 128，仅在原方向的水平条码失败后尝试旋转。
- Scan 结果页新增可选择的产品条码卡片，显示数字和格式；无条码时明确显示未检测到，不猜测。当前不写入食物数据库。
- GB28050 106 张实测解码31张（EAN-13 18、UPC-E 13）；真实组6张。R013 解出 `6977111933364` 与包装可见数字一致。

### 验证

- `KiokuIntake-0.4.0.apk`，51,360,619 bytes，SHA-256 `8D289032DF5DD2812995DEE1E142A2B4711ED53E8F5983B25565ADA559ABA1DF`；签名v2/v3通过，零权限。
- shared 29、domain 49、OCR parser/布局/修复/策略 **368 passed**、i18n 169/169、M3E 与 36 icon/资产校验通过。
- GB28050 全部106张返回（v0.3为105，M003被OOM）；真实16张人工核对宏量 **63/64正确（98.4%）、0错填、1缺失**，四项全对15/16；v0.3为53/64正确、2错填、9缺失。v0.4的 `validDraft` 55/106低于v0.3的74，是刻意更保守的名称留空/多表Review导致，不是数值覆盖倒退。

## v0.3.0 · 2026-12-22

### 修复：真实瓶装标签 OCR 不可用

- 实测反馈：v0.2.0 Tesseract 在真实瓶照上 0 字段 / 38%。排查确认整图 Tesseract、局部裁剪、灰度/对比度/锐化、2×/3×、fast/best 模型均无法可靠读出中文营养行与零值。
- **替换 OCR 引擎为 RapidOcrAndroidOnnx 1.3.0**：ONNX Runtime + RapidOcr 原生库 + PaddleOCR PP-OCRv3 检测/识别 + v2 方向模型，四 ABI 自包含 AAR；完全移除 Tesseract AAR、traineddata 与相关许可。
- 新预处理：输入保留至 3000 长边、EXIF、BT.601 亮度、1% 截尾自动对比度、LANCZOS 放大（真实瓶照 1773×2364 → 3546×4728 灰度）；小字检测阈值调低。
- 新增纯 Kotlin `RapidOcrRows`：按营养素关键词锚点把 OCR 的独立文字框归并为可解析行，解决两栏营养表 y 交错、独立 `0g`/`1%` 小框与重叠重复识别。
- 对宏量锚点的 `bo`/`b0` 等零克 OCR 混淆做保守 `0g` 归一；行置信度取所附片段最低分，使低分数字标 Review。低置信度促销词不再作为食品名。
- 用户真实瓶照（曲瓶/反光/手持）：自动填入 **Serving 100 ml、Energy 28.44 kcal（119 kJ÷4.184）、Protein 0 g、Carbs 7 g、Fat 0 g**；蛋白/脂肪因 OCR 置信度 58 标「需确认」，名称留空需手填。填名保存后成功进入摄入页并记入 Today。
- 自动测试：OCR parser + 几何行测试 **340 passed**；其余 shared/domain/i18n/M3E/资产校验通过。

## v0.2.0 · 2026-12-22

> 已被 v0.3.0 取代：Tesseract 在合成样例上可用，但真实瓶装标签实测 0 字段，不建议使用 v0.2.0 APK 做真实 OCR。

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
