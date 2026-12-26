# kioku-intake · 交接

## 当前状态

- 版本 **v0.10.0 / versionCode 12**；分支 `main`。远端 `aliyun`、`github`、`termux` 为独立副本；Termux 是带工作树的 `receive.denyCurrentBranch=updateInstead` 仓库。
- 范围与验收基线：[docs/PRODUCT.md](docs/PRODUCT.md)。架构：[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)。验证：[docs/VERIFICATION.md](docs/VERIFICATION.md)。OCR/条码设计：[docs/OCR.md](docs/OCR.md)。离线AI摄入导入：[docs/AI_IMPORT.md](docs/AI_IMPORT.md)。GB28050完整前后报告：[docs/OCR_BENCHMARK_GB28050.md](docs/OCR_BENCHMARK_GB28050.md)。
- 强制规范在 `shared/docs/`（submodule），`docs/INTAKE_STYLE.md` 为副本。

## 常用命令

```powershell
git submodule update --init --recursive
.\shared\tools\test_design.ps1
.\tools\test_intake.ps1
.\tools\test_ocr_parser.ps1            # 386 pure tests
python tools\fetch_ocr_artifacts.py --check
python tools\check_i18n.py
python tools\check_m3e.py
python tools\fetch_material_icons.py --check
.\build.ps1                            # -> KiokuIntake-0.10.0.apk
```

## 接手注意

- **不用 Gradle / AndroidX / Compose / Material Components**。Android组件手写；shared只给纯Kotlin token。不能改`shared`。
- 全局Git `core.sshCommand` 是 `wsl ssh`；本仓库覆盖为 `C:/Windows/System32/OpenSSH/ssh.exe`。SSH密钥：aliyun/github用`id_ed25519_deepseek_harness`，Termux用`id_ed25519_agent`（见`C:/Users/Meng/.ssh/config`）。GitHub大pack的SSH上传很慢；已验证可用`gh`凭据的HTTPS：`git push https://github.com/kioku-no-minamo/kioku-intake.git main:main`。HTTPS显式URL后本地`github/main`不会自动更新，`git update-ref refs/remotes/github/main <sha>`对齐（远端以`ls-remote`为准）。
- 外观刷新：`resolveColors()`后必须`applySystemBars()`；重建时`contentHost`/`fab`样式按当前`c`/语言设，已在`render/updateChrome`处理。输入框先`setSingleLine`再minHeight；对话框的“0”可能只是hint。
- 摄入存储为快照；`IntakeEntry.total`是计算属性。v0.6已升到schema2：`foods.sodium`、`entries.unit_sodium`，`DB_VERSION=2`，`onUpgrade`只ALTER加列并回填内置钠，不删数据；旧快照钠为0。条码仍只在Scan页展示、未持久化。
- **AI摄入导入（v0.7.0）**：App不调用AI/没有INTERNET；外部模型JSON走剪贴板、SAF `.json/.txt`、`ACTION_SEND text/plain`（MainActivity `singleTop`+`onNewIntent`）。纯逻辑`AiImport.kt`、UI`AiImportPage.kt`；协议/字段/隐私详见`docs/AI_IMPORT.md`。修改校验必须同步`tools/IntakeTest.kt`与`tools/test_intake.ps1`（脚本现在编译L.kt/AiImport.kt）。`MdDialog`内容显式高度（AI行编辑器ScrollView 520dp）必须保留，否则Save在屏外不可达；键盘会遮住底部按钮，测试需先隐藏键盘再点击。批量入库`IntakeStore.insertEntries`单事务；无自动备份/导入历史。
- APK、`build/`、`shots/`被gitignore；最终APK只在本机工作区。`shots/ocr_benchmark/`保留原始逐图JSON/人工真值/截图，可删可重建，不入库。

## Home/OCR/钠/拍摄（v0.6）实现要点

- **不要在UI进程直接调用`OcrEngine.recognize`**。RapidOCR native每次识别增加约0.2–1.9GB RSS且不回落。`OcrWorkerProvider`在私有`:ocr`进程，`OcrWorkerClient`返回后shutdown并等进程消失。实际入口是`OcrWorkerClient.recognizeBest(appContext,uri)`；它管理方向(0/90/270/180)与备用栅格(detail/compact)。不要为了省冷启动把native引擎放回父进程。
- `OcrImages.load`默认7MP/3200px，profile1=detail12MP/4000，profile2=compact3.6MP/2600；小/中图先提议2×，再受像素/边上限。用户原瓶照仍得出四项宏量；M003旧必死现在可完成。
- `RapidOcrRows.analyze`按左缘列簇+表边界，多个重复主营养素锚点=>`tableCount>1, ambiguous`。解析只用primary `lines`，raw `allLines`含全部表。`OcrResultPolicy`把所有可见字段压到≤64并加`MULTIPLE_TABLES`；目前固定用最左表，没有选择器。绝不能退回v0.3全局锚点（会把R016两表糖/饱和脂肪当总碳水/脂肪）。
- 解析后顺序：`OcrParser.parse(rawLines)`与`OcrParser.parse(OcrLineRepair.apply(raw).lines)`分别评估；`OcrResultPolicy.apply`清除非显式名称/多表Review/加旋转通知；`OcrValueRecovery`仅在非多表且安全模式恢复第二克值。`OcrNotice`在ScanPage提示卡显示。
- `OcrLineRepair`任何改动行置信度强制≤64。`OcrParser`宏量提取会遍历段内全部数字候选，避免噪声前缀卡死。名称只把显式`食品名称/产品名称/产品品名`等保留到UI；启发式标题只留在纯parser测试，UI会清空。
- `BarcodeScanner.scan`用ZXing core纯Java扫描同一增强图；4方向、EAN13/EAN8/UPCA/UPCE/Code128，返回`BarcodeResult`。ScanPage显示可选择的条码数字卡；不写DB。条码也是worker内完成，不占父进程native。没有新增权限。
- **拍摄**：Today FILLED `startCameraCapture()` → `ACTION_IMAGE_CAPTURE` + `EXTRA_OUTPUT`。`CaptureFileProvider`（`capturefiles`, exported=false, grantUriPermissions=true）只服务私有`cacheDir/ocr-captures`并由Activity校验清理；相机拿单文件临时写grant，无CAMERA/存储权限。结果`REQUEST_OCR_CAMERA=4202`进入同一`startOcr(uri)`；取消/重拍/相册/返回/保存/新建/onDestroy清缓存，`onSaveInstanceState`保存当前缓存名。Ready/Failed有Retake photo。不要改成公共相册输出或加CAMERA权限（系统相机Intent不需要）。这一步是系统相机UI，不是自绘Camera2。
- **Home/入口**：`buildTodayPage()`顶部`pageTitle(app_name,tagline)`（Kioku Intake + 离线摄入·逐日记录）；日期为Ledger式tonal全圆切换条；拍照/相册两按钮同一行、`fillWidth=true`铺满到卡片边缘、均为TONAL等权（相册图标用`ic_gallery`/photo_library，不是`ic_scan`），文案「拍照/Take photo」「从相册导入/From gallery」；高权重留给hero与FAB。内部枚举仍叫TODAY，但用户可见底部标签/页面为Home/首页。不要改回竖排、FILLED相机、窄胶囊或含混的Scan nutrition label。v0.7.1 Home：`fmtOneDecimal`修值/目标固定一位；Sodium有`Upper limit`胶囊+`2,000 mg`参考上限+独立bar+非个体化注记（`SODIUM_DAILY_REFERENCE_MG`不进DailyPlan）；空餐次56dp单行带`+`、非空餐次头也带`+`均调`openNewIntake(meal)`；记录行用`IntakeRules.scaledServingAmount`把最终g/ml前置，`×0.35`降为次要。
- **钠**：`Nutrition.sodiumMg:Double=0`贯穿缩放/加减/汇总/DB/UI。内置24条有估算mg；`validateCustomFood`尾参`sodiumText`默认"0"兼容旧调用，Dialog/ScanPage必须传第7参；`FOOD_SODIUM_MAX=50000`。`OcrDraft.sodiumMg/sodiumConfidence`尾字段，present/review共7项；`extractSodium`仅接受mg/毫克/㎎；`OcrResultPolicy`多表cap钠。Home显示当日钠mg无目标；Foods/Editor摘要四营养素字符串占位符4个。
- **竖排矿物合并框（v0.6.1）**：RapidOCR可能把`钠磷钾镁铁锌`压成一个高473px的box。不要用旧`sameDetectedLabel`（同OTHER+几何即合并）否则钠锚点被fiber吞掉。`splitStackedLabels`将完整可分词且高≥2.2中位行的框按位置拆，只保留营养锚点，合成piece带`stacked=true`使用1.25倍容差；去重必须同文本或同主宏量kind。实际`IMG20261225185647.jpg`：钠=8mg conf78，fiber=10.0g；真实框/输出在`shots/ocr_benchmark/new_photo_probe_v061.json`，UI截图`v061_newphoto_fields.png`。
- **结果页动作区**：Save FILLED整行；下方Retake/From gallery两TONAL等宽同排；Cancel TEXT独立居中整行。不要恢复重拍左挂/相册与取消混排。

## 已交付产物

- **v0.10.0**：`KiokuIntake-0.10.0.apk`，**51,541,643 bytes**，SHA-256 `74773E003561A0E4B766B7A5709AE8B72618F69897BB4FD9011863EE09BCDAF0`；v2/v3、零权限；shared29/domain119/OCR558/i18n467/M3E35/icons47/资产通过。schema5：entries加`note/eaten_minute/estimated/sodium_known`；one-off手动录入、快照权威编辑、修openEditIntake库漂移、note/可选进食时间/未知钠、AI v2外食估算Prompt+metadata+低置信默认不勾选；JSON/CSV含新字段并兼容旧备份。模拟器完整实测见VERIFICATION；**PLZ110 install -r成功到versionCode12；午夜后设备锁屏需密码，未解锁故本轮仅确认安装/版本，未做真机UI/旧数据校验**。
- **v0.9.0**：`KiokuIntake-0.9.0.apk`，51,525,259 bytes，SHA-256 `DD4ACA6CCA7C337B813774E609F00B8152AC5F88D2AC90BFDBCDE2FF6A8F0130`；shared29/domain107/OCR558/i18n428/M3E35/icons47；schema4模板/趋势/body logs/OCR换算；曾部署PLZ110 v11，已被v0.10.0取代。
- **v0.8.0**：`KiokuIntake-0.8.0.apk`，51,463,453 bytes，SHA-256 `88D5EE362F4473E5FFB455FD683FC805CE99A9173638460A281AB2A6B3831F0C`；v2/v3、零权限；shared29/domain101/OCR386/i18n332/M3E30/icons42/资产通过。schema3：`food_barcodes/food_units/foods.archived/plan.sodium_mg`；纯ZXing条码页、目标克重/常用单位/复制上一餐、软归档、计划钠上限、SAF JSON备份+CSV。模拟器完整实测见VERIFICATION；曾部署PLZ110 v10，已被v0.9.0取代。
- **v0.7.1**：`KiokuIntake-0.7.1.apk`，51,413,939 bytes，SHA-256 `3A8E8BA1C0C80E7A9F0E0A84080B2E388AD99DF521B766A11F1DA907DA34E336`；shared29/domain91/OCR386/i18n252/M3E27；Home打磨；曾部署PLZ110 v9，已被v0.8.0取代。
- **v0.7.0**：`KiokuIntake-0.7.0.apk`，51,413,939 bytes，SHA-256 `CA37A56256B6BBE6F226BE8759DF87202DD213270733C3F42825CD73E007954E`；shared29/domain86/OCR386/i18n249/M3E27；新增离线AI摄入导入；模拟器Prompt/clipboard/SAF/share/补全/事务导入验证；曾部署实体PLZ110 v8，已被v0.7.1取代。
- **v0.6.1**：`KiokuIntake-0.6.1.apk`，51,368,883 bytes，SHA-256 `DF641EA88A1F5A8627F42767B4C2A06BFE2EDC20D0E32CCA168A9EF2617AF5DB`；shared29/domain55/OCR386/i18n175/M3E25；修复结果页动作区与竖排钠框缺失；曾部署实体PLZ110 v7，已被v0.7.0取代。
- **v0.6.0**：`KiokuIntake-0.6.0.apk`，51,368,883 bytes，SHA-256 `B7022BA2DD2A248EFDFF490B8864E4D918AF1326831DEFF3178F2DA43972E836`；shared29/domain55/OCR380/i18n175；模拟器v0.5→v0.6迁移与R005钠160验证；曾部署实体PLZ110 v6，已被v0.6.1取代。
- **v0.5.0**：`KiokuIntake-0.5.0.apk`，51,364,787 bytes，SHA-256 `F6A8FADBF415C41DA16B489D9F44624FE5D384344F32ADBDE6FF193E89D8935A`；相机拍摄已验证，已由v0.6界面/钠升级取代但算法沿用。
- **v0.4.0**：`KiokuIntake-0.4.0.apk`，51,360,619 bytes，SHA-256 `8D289032DF5DD2812995DEE1E142A2B4711ED53E8F5983B25565ADA559ABA1DF`；零权限；24 Kotlin App files；GB28050 **106/106返回**，真实16张宏量 **63/64正确、0错填、1缺失**，四项全对15/16；条码检出31张。截图`shots/final04_r013_top.png`、`final04_r016_top.png`。
- v0.3.0：`c215908`，APK 51,106,667 bytes，SHA-256 `17027D56EF7EC2D5F755ACA49F16B021A0222FB9799B167478E7E3978CF36BB0`；真实瓶照可用但内存/多表等缺陷由v0.4修复。
- v0.2.0：`5a470c1` Tesseract，真实瓶照0字段，已撤回可用性声明。
- v0.1.0：`0803d88`，10,788,617 bytes，SHA-256 `A4805CBF02D63CA194C7851189C6179C28200BE6754911FDD3A35F05666FEB5`。

## 后续候选（非本轮范围）

多表手动选择一个表并重新解析；名称自动覆盖提高（表下方大标题、品牌+品名组合，须保持不误猜）；条码保存到自定义食物并用于离线查重/编辑（需schema迁移）；钠/糖等额外营养只展示不纳入宏量；实体手机与更多真实照片回归；自绘Camera2取景器/对焦/闪光/裁剪/透视（当前为系统相机Intent）。新增功能先更新PRODUCT与Review/隐私验收。
