# kioku-intake · 交接

## 当前状态

- 版本 **v0.4.0 / versionCode 4**；分支 `main`。远端 `aliyun`、`github`、`termux` 为独立副本；Termux 是带工作树的 `receive.denyCurrentBranch=updateInstead` 仓库。
- 范围与验收基线：[docs/PRODUCT.md](docs/PRODUCT.md)。架构：[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)。验证：[docs/VERIFICATION.md](docs/VERIFICATION.md)。OCR/条码设计：[docs/OCR.md](docs/OCR.md)。GB28050完整前后报告：[docs/OCR_BENCHMARK_GB28050.md](docs/OCR_BENCHMARK_GB28050.md)。
- 强制规范在 `shared/docs/`（submodule），`docs/INTAKE_STYLE.md` 为副本。

## 常用命令

```powershell
git submodule update --init --recursive
.\shared\tools\test_design.ps1
.\tools\test_intake.ps1
.\tools\test_ocr_parser.ps1            # 368 pure tests
python tools\fetch_ocr_artifacts.py --check
python tools\check_i18n.py
python tools\check_m3e.py
python tools\fetch_material_icons.py --check
.\build.ps1                            # -> KiokuIntake-0.4.0.apk
```

## 接手注意

- **不用 Gradle / AndroidX / Compose / Material Components**。Android组件手写；shared只给纯Kotlin token。不能改`shared`。
- 全局Git `core.sshCommand` 是 `wsl ssh`；本仓库覆盖为 `C:/Windows/System32/OpenSSH/ssh.exe`。SSH密钥：aliyun/github用`id_ed25519_deepseek_harness`，Termux用`id_ed25519_agent`（见`C:/Users/Meng/.ssh/config`）。GitHub大pack的SSH上传很慢；已验证可用`gh`凭据的HTTPS：`git push https://github.com/kioku-no-minamo/kioku-intake.git main:main`。HTTPS显式URL后本地`github/main`不会自动更新，`git update-ref refs/remotes/github/main <sha>`对齐（远端以`ls-remote`为准）。
- 外观刷新：`resolveColors()`后必须`applySystemBars()`；重建时`contentHost`/`fab`样式按当前`c`/语言设，已在`render/updateChrome`处理。输入框先`setSingleLine`再minHeight；对话框的“0”可能只是hint。
- 摄入存储为快照；`IntakeEntry.total`是计算属性。schema改动必须升`DB_VERSION`并迁移；本轮**没有改DB schema**，条码只在Scan页展示、未持久化。
- APK、`build/`、`shots/`被gitignore；最终APK只在本机工作区。`shots/ocr_benchmark/`保留原始逐图JSON/人工真值/截图，可删可重建，不入库。

## OCR（v0.4）实现要点

- **不要在UI进程直接调用`OcrEngine.recognize`**。RapidOCR native每次识别增加约0.2–1.9GB RSS且不回落。`OcrWorkerProvider`在私有`:ocr`进程，`OcrWorkerClient`返回后shutdown并等进程消失。实际入口是`OcrWorkerClient.recognizeBest(appContext,uri)`；它管理方向(0/90/270/180)与备用栅格(detail/compact)。不要为了省冷启动把native引擎放回父进程。
- `OcrImages.load`默认7MP/3200px，profile1=detail12MP/4000，profile2=compact3.6MP/2600；小/中图先提议2×，再受像素/边上限。用户原瓶照仍得出四项宏量；M003旧必死现在可完成。
- `RapidOcrRows.analyze`按左缘列簇+表边界，多个重复主营养素锚点=>`tableCount>1, ambiguous`。解析只用primary `lines`，raw `allLines`含全部表。`OcrResultPolicy`把所有可见字段压到≤64并加`MULTIPLE_TABLES`；目前固定用最左表，没有选择器。绝不能退回v0.3全局锚点（会把R016两表糖/饱和脂肪当总碳水/脂肪）。
- 解析后顺序：`OcrParser.parse(rawLines)`与`OcrParser.parse(OcrLineRepair.apply(raw).lines)`分别评估；`OcrResultPolicy.apply`清除非显式名称/多表Review/加旋转通知；`OcrValueRecovery`仅在非多表且安全模式恢复第二克值。`OcrNotice`在ScanPage提示卡显示。
- `OcrLineRepair`任何改动行置信度强制≤64。`OcrParser`宏量提取会遍历段内全部数字候选，避免噪声前缀卡死。名称只把显式`食品名称/产品名称/产品品名`等保留到UI；启发式标题只留在纯parser测试，UI会清空。
- `BarcodeScanner.scan`用ZXing core纯Java扫描同一增强图；4方向、EAN13/EAN8/UPCA/UPCE/Code128，返回`BarcodeResult`。ScanPage显示可选择的条码数字卡；不写DB。条码也是worker内完成，不占父进程native。没有新增权限。

## 已交付产物

- **v0.4.0**：`KiokuIntake-0.4.0.apk`，**51,360,619 bytes**，SHA-256 `8D289032DF5DD2812995DEE1E142A2B4711ED53E8F5983B25565ADA559ABA1DF`；apksigner v2/v3通过，零权限；24 Kotlin App源文件（总29含shared）；shared29/domain49/OCR368/i18n169/M3E/icons/资产校验通过。GB28050 **106/106返回**，父进程RSS稳定；真实16张宏量 **63/64正确、0错填、1缺失**，四项全对15/16；条码检出31张。最终App截图`shots/final04_r013_top.png`（旋转+条码）、`shots/final04_r016_top.png`（多表警告+条码）。
- v0.3.0：`c215908`，APK 51,106,667 bytes，SHA-256 `17027D56EF7EC2D5F755ACA49F16B021A0222FB9799B167478E7E3978CF36BB0`；真实瓶照可用但内存/多表等缺陷由v0.4修复。
- v0.2.0：`5a470c1` Tesseract，真实瓶照0字段，已撤回可用性声明。
- v0.1.0：`0803d88`，10,788,617 bytes，SHA-256 `A4805CBF02D63CA194C7851189C6179C28200BE6754911FDD3A35F05666FEB5`。

## 后续候选（非本轮范围）

多表手动选择一个表并重新解析；名称自动覆盖提高（表下方大标题、品牌+品名组合，须保持不误猜）；条码保存到自定义食物并用于离线查重/编辑（需schema迁移）；钠/糖等额外营养只展示不纳入宏量；实体手机与更多真实照片回归；相机拍摄/裁剪/透视。新增功能先更新PRODUCT与Review/隐私验收。
