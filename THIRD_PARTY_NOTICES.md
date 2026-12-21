# Third-party notices

Kioku Intake is licensed under the [MIT License](LICENSE) —
Copyright (c) 2026 kioku-no-minamo (記憶の水面).

Third-party assets remain under their own licenses:

| Component | Used in | Upstream | License | Local license |
| --- | --- | --- | --- | --- |
| **Roboto** (Regular / Medium / Bold) | `res/font/roboto_*.ttf` | [googlefonts/roboto](https://github.com/googlefonts/roboto) | Apache License 2.0 | [licenses/Apache-2.0.txt](licenses/Apache-2.0.txt) · [Roboto-LICENSE.txt](Roboto-LICENSE.txt) |
| **Material Symbols Rounded** | generated `res/drawable/ic_*.xml` | [google/material-design-icons](https://github.com/google/material-design-icons) | Apache License 2.0 | [licenses/Apache-2.0.txt](licenses/Apache-2.0.txt) |
| **Noto Sans SC / Noto Sans JP** | `res/font/noto_sc_*.ttf`, `res/font/noto_jp_*.otf` | [notofonts/noto-cjk](https://github.com/notofonts/noto-cjk) · [google/fonts](https://github.com/google/fonts) | SIL Open Font License 1.1 | [licenses/OFL-1.1.txt](licenses/OFL-1.1.txt) |

## Attribution notes

- **Material Symbols Rounded.** `tools/fetch_material_icons.py` downloads the
  upstream SVG paths (Rounded, weight 500; selected states use `FILL=1`) and
  converts them to Android vector drawables. Copyright Google LLC; Apache-2.0.
  Only the intake icon subset is generated.
- **Roboto / Noto fonts.** Font files are taken unmodified from the sibling
  Kioku Ledger asset distribution, which packages Roboto and Noto Sans SC / JP
  subsets under Apache-2.0 / SIL OFL 1.1 respectively. Noto Sans SC subsets
  cover GB2312 level-1 plus common punctuation and modern extras. Copyright
  2014–2021 Adobe and Google LLC; Noto is a trademark of Google LLC.
- **Kioku Drop · 一滴 · 二重波.** `brand_kioku_mark.xml` and the adaptive
  launcher background / foreground / monochrome drawables are reused from the
  Kioku Ledger asset set. They are original works for kioku-no-minamo and
  covered by this project's MIT license.
- **No third-party runtime libraries or frameworks are bundled.** Only Android
  framework APIs and the pure-Kotlin `kioku-design` submodule are used.

If a modified build is redistributed, retain this file and `licenses/`.
