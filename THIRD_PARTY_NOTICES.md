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
- **No third-party runtime libraries or frameworks are bundled.** Only Android
  framework APIs and the pure-Kotlin `kioku-design` submodule are used.

If a modified build is redistributed, retain this file and `licenses/`.
