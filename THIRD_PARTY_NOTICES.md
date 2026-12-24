# Third-party notices

Kioku Intake is licensed under the [MIT License](LICENSE) —
Copyright (c) 2026 kioku-no-minamo (記憶の水面).

Third-party assets remain under their own licenses:

| Component | Used in | Upstream | License | Local license |
| --- | --- | --- | --- | --- |
| **Roboto** (Regular / Medium / Bold) | `res/font/roboto_*.ttf` | [googlefonts/roboto](https://github.com/googlefonts/roboto) | Apache License 2.0 | [third_party/legal/Apache-2.0.txt](third_party/legal/Apache-2.0.txt) · [third_party/legal/Roboto.txt](third_party/legal/Roboto.txt) |
| **Material Symbols Rounded** | generated `res/drawable/ic_*.xml` | [google/material-design-icons](https://github.com/google/material-design-icons) | Apache License 2.0 | [third_party/legal/Apache-2.0.txt](third_party/legal/Apache-2.0.txt) |
| **Noto Sans SC / Noto Sans JP** | `res/font/noto_sc_*.ttf`, `res/font/noto_jp_*.otf` | [notofonts/noto-cjk](https://github.com/notofonts/noto-cjk) · [google/fonts](https://github.com/google/fonts) | SIL Open Font License 1.1 | [third_party/legal/OFL-1.1.txt](third_party/legal/OFL-1.1.txt) |
| **RapidOcrAndroidOnnx 1.3.0** (RapidOCR Android wrapper, ONNX Runtime native libraries, libRapidOcr) | `third_party/ocr/rapidocr-android-onnx-1.3.0.aar` → packaged Java API + `lib/<abi>/libonnxruntime.so` + `lib/<abi>/libRapidOcr.so` | [RapidAI/RapidOcrAndroidOnnx](https://github.com/RapidAI/RapidOcrAndroidOnnx) · [microsoft/onnxruntime](https://github.com/microsoft/onnxruntime) | Apache License 2.0 (wrapper repository); ONNX Runtime MIT | [third_party/legal/RapidOcrAndroidOnnx.txt](third_party/legal/RapidOcrAndroidOnnx.txt) · [third_party/legal/Apache-2.0.txt](third_party/legal/Apache-2.0.txt) |
| **PaddleOCR PP-OCRv3 models** (`ch_PP-OCRv3_det_infer.onnx`, `ch_PP-OCRv3_rec_infer.onnx`, `ch_ppocr_mobile_v2.0_cls_infer.onnx`, `ppocr_keys_v1.txt`) | embedded in the RapidOcrAndroidOnnx AAR below `assets/`; read directly via AssetManager | [PaddlePaddle/PaddleOCR](https://github.com/PaddlePaddle/PaddleOCR) | Apache License 2.0 (model copyright belongs to PaddleOCR; see RapidOCR upstream notice) | [third_party/legal/Apache-2.0.txt](third_party/legal/Apache-2.0.txt) |
| **ZXing core 3.5.3** (pure-Java barcode decoding) | `third_party/barcode/zxing-core-3.5.3.jar` → compiled into the app's DEX; no native/resource payload | [zxing/zxing](https://github.com/zxing/zxing) | Apache License 2.0 | [third_party/legal/Apache-2.0.txt](third_party/legal/Apache-2.0.txt) |

## Attribution notes

- **Material Symbols Rounded.** `tools/fetch_material_icons.py` downloads the
  upstream SVG paths (Rounded, weight 500; selected states use `FILL=1`) and
  converts them to Android vector drawables. Copyright Google LLC; Apache-2.0.
  Only the intake icon subset is generated.
- **Roboto / Noto fonts.** Roboto and the Noto Sans JP subsets are taken from
  the sibling Kioku Ledger asset distribution. Noto Sans SC is regenerated for
  Intake by `tools/subset_cjk_font.py` from the full Noto Sans SC variable font
  at weight 400 / 500; the subset covers GB2312 level-1, common punctuation
  (including en dash), the `橄` / `榄` glyphs used by the built-in food list,
  and modern extras. This is a modified subset under SIL OFL 1.1, with
  attribution to Adobe and Google LLC; Noto is a trademark of Google LLC.
- **Kioku Drop · 一滴 · 二重波.** `brand_kioku_mark.xml` and the adaptive
  launcher background / foreground / monochrome drawables are reused from the
  Kioku Ledger asset set. They are original works for kioku-no-minamo and
  covered by this project's MIT license.
- **Offline OCR.** RapidOcrAndroidOnnx 1.3.0 is vendored as a pinned AAR and
  extracted by the manual build scripts. Its Java API is compiled into the
  app's DEX, `libonnxruntime.so` + `libRapidOcr.so` are packaged per ABI, and
  the PaddleOCR PP-OCRv3 detection/recognition models plus dictionary are
  packaged under `assets/` and read directly through AssetManager. Version and
  SHA-256 are pinned by `tools/fetch_ocr_artifacts.py`. OCR stays on-device; no
  network service is called and no model is downloaded at runtime. The previous
  v0.2.0 Tesseract dependency was removed from the working tree in v0.3.0.
- **Offline barcode.** ZXing core 3.5.3 is vendored as the upstream 607,650-byte
  JAR (SHA-256 `8d8064c1636fdaef7189dd9055c7d59950a8940a12f2293956446ec3c109fd82`)
  and linked into the same DEX. Only EAN-13/EAN-8/UPC-A/UPC-E/Code 128 decoding is
  enabled. No ZXing native library, model or network lookup is used.
- **Other runtime libraries.** Aside from the OCR and barcode dependencies above,
  only Android framework APIs and the pure-Kotlin `kioku-design` submodule are used.

The project itself is licensed under **MIT** ([root LICENSE](LICENSE)). Apache-2.0
and SIL OFL 1.1 apply only to their listed third-party components; their unchanged
license texts live under [`third_party/legal/`](third_party/legal/) and are not
additional licenses for kioku-intake's own source. If a modified build is
redistributed, retain this file and `third_party/legal/`.
