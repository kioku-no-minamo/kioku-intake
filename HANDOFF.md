# kioku-intake · 交接

## 当前状态

- 版本 **v0.1.0 / versionCode 1**；分支 `main`。远端 `aliyun`、`github`、`termux` 均为同一远端的独立副本；Termux 为带工作树的 `receive.denyCurrentBranch=updateInstead` 仓库。
- 首个版本范围、验收与未包含项：[docs/PRODUCT.md](docs/PRODUCT.md)。范围已冻结，不要在本版新增占位入口。
- 架构、schema、设计实现：[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)。验证矩阵：[docs/VERIFICATION.md](docs/VERIFICATION.md)。
- 强制规范在 `shared/docs/`（submodule），`docs/INTAKE_STYLE.md` 为启动时副本。

## 常用命令

```powershell
git submodule update --init --recursive
.\shared\tools\test_design.ps1
.\tools\test_intake.ps1
python tools\check_i18n.py
python tools\check_m3e.py
python tools\fetch_material_icons.py --check
.\build.ps1                  # -> KiokuIntake-0.1.0.apk
```

`tools/subset_cjk_font.py` 需完整 Noto Sans SC 变量字体（例如 Windows 字体目录 `NotoSansSC-VF.ttf`）与 `fonttools`。只有新增中文 UI 字形时才需重跑；`check_i18n.py` 会拦截缺字。

## 接手注意

- 本仓库**不用 Gradle / AndroidX / Compose / Material Components**；不要添加依赖。Android 组件是 intake 自己手写，共享库只给纯 Kotlin token。改 token 请改 `kioku-design` 并推进 submodule，不能在 App 复制一份。
- 全局 Git `core.sshCommand` 是 `wsl ssh`；本仓库 `.git/config` 本地覆盖为 `C:/Windows/System32/OpenSSH/ssh.exe`。SSH 密钥指向见 `C:/Users/Meng/.ssh/config`：aliyun/git 与 GitHub 用 `id_ed25519_deepseek_harness`，Termux 用 `id_ed25519_agent`（免口令自动化密钥）。Windows ssh-agent 服务 disabled，但 Git 直接引用密钥文件，已实测可 fetch/push。
- 外观刷新：`resolveColors()` 后必须 `applySystemBars()`；重建时 `contentHost` 和 `fab` 的 background/tint/contentDescription 需按当前 `c` / 语言重设（已在 `render` / `updateChrome` 处理）。不要在 `setContentView` 前读 `window.insetsController`。
- 输入框：`EditText` 先 `setSingleLine` 再 `minHeight=Size.textField`；M3E 用 full-round。对话框的“0”可能只是 hint，自动化测试不要把它当实际输入。
- `IntakeEntry.total` 是计算属性；改 `unit` 或 `quantity` 后 `copy()` 自动更新。存储 schema 变更请升 `DB_VERSION` 并在 `onUpgrade` 迁移，保留用户数据。
- 快照策略：摄入存名称/份量/单位营养。删除自定义食物只删 food 行，不级联。
- APK、`build/`、`shots/` 均被 gitignore，不放二进制产物到远端；交付 APK 在本机工作区。

## 已交付产物

- `KiokuIntake-0.1.0.apk`：10,788,617 bytes；SHA-256 `A4805CBF02D63CA194C7851189C6179C28200BE6754911FDDD3A35F05666FEB5`；`apksigner verify` v2/v3 通过。
- 代码基线提交：`73d6d3e`（规格/子模块）→ `505feb0`（Rounded 图标）→ 本次 `feat(intake)` 提交（App、测试、文档）。
- 模拟器最终干净安装：英文 / 跟随系统 / 浅色 / Kioku / Dynamic；0 kcal、四餐空、目标 2000/100/250/65；About 无崩溃。

## 后续候选（不属于 v0.1）

多日/周期统计与图表、导入导出、拍照 OCR 或条码（需先定义不确定性 UI 与隐私权限）、配方/餐食模板、按日期多套计划、平板/横屏与字体倍率视觉审计。新增功能前先更新 PRODUCT 范围与验收，保持每屏唯一 hero 与共享 token。
