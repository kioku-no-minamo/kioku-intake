# Kioku Intake · 記憶の水面

**Kioku Intake**（`kioku-intake`，包名 `com.kiokunominamo.intake`）是一个纯离线的每日摄入 Android App：手动记录，也可从营养标签图片识别草稿。界面使用 **Material 3 Expressive（M3E）**，与 Kioku Ledger 共用 [kioku-design](https://github.com/kioku-no-minamo/kioku-design) 设计内核。

> 一个极简的离线摄入日志。数据仅保留于本设备。网络权限未声明。

当前版本：**v0.3.0**（versionCode 3）。

## 当前能力

- **今日**：能量主结论、三大营养素进度、四餐明细、日期切换。
- **摄入**：新建 / 编辑 / 删除；选择餐次与食物、调整份量、实时预览。
- **食物库**：内置常见食物参考值与自定义食物管理。
- **计划**：每日能量与蛋白质 / 碳水 / 脂肪目标。
- **设置**：7 套主题、Dynamic Color、浅色 / 深色 / 跟随系统、AMOLED、中文 / English。
- **OCR（离线）**：选择营养标签图片 → 本设备 RapidOCR / PaddleOCR PP-OCRv3 检测识别 → 几何重组营养表行 → 中英文营养字段解析为可编辑草稿 → 确认后保存为自定义食物并继续记录摄入。可信度低或缺失的字段明确标为「需确认」，绝不假装确定。真实瓶照实测可正确预填能量、蛋白质、碳水、脂肪四项，详见 [docs/OCR.md](docs/OCR.md)。
- **离线**：SQLite 本地持久化；无账号、无网络；OCR 使用内置 RapidOcrAndroidOnnx 1.3.0（ONNX Runtime + PP-OCRv3 模型），图片与识别文本不离开设备。

v0.1 首版范围与验收见 [docs/PRODUCT.md](docs/PRODUCT.md)。当前仍不含条码、在线数据库、云同步、导出、统计图表与医疗建议。OCR 只处理营养标签，不是通用文档扫描仪。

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

默认使用 `C:\ProgramData\kioku-ledger-toolchain` 的 `kotlinc`、Android SDK 与 debug keystore；可通过 `KIOKU_TOOLCHAIN`、`ANDROID_SDK_ROOT` / `ANDROID_HOME`、`ANDROID_PLATFORM`、`ANDROID_BUILD_TOOLS` 覆盖。产物为 `KiokuIntake-0.3.0.apk`。RapidOcrAndroidOnnx AAR（含四架构 ONNX/RapidOcr `.so` 与 PP-OCRv3 模型）已 vendoring，构建不需要 Gradle，也不需要下载 OCR 依赖。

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

[MIT License](LICENSE) · Copyright (c) 2026 kioku-no-minamo（記憶の水面）。字体、Material Symbols、RapidOcrAndroidOnnx、ONNX Runtime 与 PaddleOCR 模型等第三方资产见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

GitHub：<https://github.com/kioku-no-minamo/kioku-intake>
