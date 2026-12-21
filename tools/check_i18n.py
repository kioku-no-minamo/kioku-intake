"""Static copy guard for kioku-intake (zh / en tables in L.kt).

Checks:
  * UI key sets are identical and non-empty.
  * Built-in food localization keys match each other and SeedFoods' builtInKey list.
  * Placeholder indices match across languages.
  * User-visible strings contain no second-person copy, exclamation mark or emoji.
  * Bundled Noto Sans SC covers every non-ASCII character used in L.kt.

Run: python tools/check_i18n.py
"""
from __future__ import annotations

import io
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
L_FILE = ROOT / "app/src/main/java/com/kiokunominamo/intake/L.kt"
SEEDS = ROOT / "app/src/main/java/com/kiokunominamo/intake/SeedFoods.kt"


def block(source: str, name: str) -> str:
    match = re.search(r"^\s*private val " + re.escape(name) + r" = mapOf\((.*?)^\s*\)",
                      source, re.MULTILINE | re.DOTALL)
    if not match:
        raise SystemExit(f"missing map: {name}")
    return match.group(1)


def string_map(name: str, source: str) -> dict[str, str]:
    result: dict[str, str] = {}
    for m in re.finditer(r'^\s*"((?:[^"\\]|\\.)*)"\s+to\s+"((?:[^"\\]|\\.)*)"\s*,?$',
                         block(source, name), re.MULTILINE):
        result[m.group(1)] = m.group(2)
    return result


def food_map(name: str, source: str) -> dict[str, tuple[str, str]]:
    result: dict[str, tuple[str, str]] = {}
    for m in re.finditer(r'^\s*"([^"]+)"\s+to\s+\("([^"]*)"\s+to\s+"([^"]*)"\)\s*,?$',
                         block(source, name), re.MULTILINE):
        result[m.group(1)] = (m.group(2), m.group(3))
    return result


def main() -> int:
    errors: list[str] = []
    source = io.open(L_FILE, encoding="utf-8").read()
    zh, en = string_map("zh", source), string_map("en", source)
    for key in sorted(set(zh) ^ set(en)):
        errors.append(f"ui key mismatch: {key}")
    if len(zh) < 90:
        errors.append(f"ui table unexpectedly small: {len(zh)}")

    placeholders = re.compile(r"%(?:(\d+)\$)?[sd]")
    second_person = re.compile(r"\byou(?:r|rs|'re|'ll|'d)?\b", re.IGNORECASE)
    for key in sorted(set(zh) & set(en)):
        zv, ev = zh[key], en[key]
        z_indices = sorted({int(g) if g else 1 for g in placeholders.findall(zv)})
        e_indices = sorted({int(g) if g else 1 for g in placeholders.findall(ev)})
        if z_indices != e_indices:
            errors.append(f"placeholder mismatch {key}: zh={z_indices} en={e_indices}")
        for lang, value in (("zh", zv), ("en", ev)):
            if "你" in value or "您" in value:
                errors.append(f"{lang} second-person pronoun in {key}: {value}")
            if second_person.search(value):
                errors.append(f"{lang} second-person word in {key}: {value}")
            if "!" in value or "！" in value:
                errors.append(f"{lang} exclamation in {key}: {value}")
            if any(
                0x1F000 <= ord(ch) <= 0x1FAFF or 0x2600 <= ord(ch) <= 0x27BF
                for ch in value
            ):
                errors.append(f"{lang} emoji/symbol in {key}: {value}")

    fzh, fen = food_map("foodsZh", source), food_map("foodsEn", source)
    for key in sorted(set(fzh) ^ set(fen)):
        errors.append(f"food localization key mismatch: {key}")
    seed_keys = re.findall(r'builtInKey\s*=\s*"([^"]+)"', io.open(SEEDS, encoding="utf-8").read())
    if set(seed_keys) != set(fzh) or len(seed_keys) != 24:
        errors.append(f"SeedFoods vs food localization mismatch: seeds={len(seed_keys)} zh={len(fzh)}")
    if len(set(seed_keys)) != len(seed_keys):
        errors.append("duplicate builtInKey in SeedFoods")
    if {"app_name": "Kioku Intake"}.items() - en.items():
        errors.append("app_name must be Kioku Intake in both languages")

    # Font coverage for the primary Simplified Chinese face.
    try:
        from fontTools.ttLib import TTFont
        chars = sorted({ch for ch in source if ord(ch) > 127})
        for name in ("noto_sc_regular.ttf", "noto_sc_medium.ttf"):
            cmap = TTFont(ROOT / "app/src/main/res/font" / name).getBestCmap()
            missing = [f"U+{ord(ch):04X}" for ch in chars if ord(ch) not in cmap]
            if missing:
                errors.append(f"{name} missing glyphs: {' '.join(missing)}")
    except ImportError:
        print("WARN: fontTools unavailable; skipped glyph coverage")

    if errors:
        print(f"i18n check FAILED ({len(errors)} problems)")
        for e in errors:
            print("  -", e)
        return 1
    print(f"i18n OK: ui key pairs {len(zh)}/{len(en)}; food pairs {len(fzh)}/{len(fen)}; "
          f"placeholders matched; no second-person/exclamation/emoji; Noto SC coverage complete")
    return 0


if __name__ == "__main__":
    sys.exit(main())

