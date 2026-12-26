"""Static Material 3 Expressive guard for kioku-intake.

Text checks only catch the conventions that are easy to regress mechanically:
  * shared token kernel is present and design docs are not duplicated in source;
  * no Gradle/AndroidX/Compose/Material Components/DynamicAnimation usage;
  * no fixed-duration or classic interpolator transitions in App code;
  * no raw font sizing / raw color construction in pages;
  * exactly one primaryContainer hero expression per page builder;
  * the offline manifest declares no permissions;
  * Material Symbols drawables come from the generated Rounded set.

Run: python tools/check_m3e.py
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "app/src/main/java/com/kiokunominamo/intake"
SHARED = ROOT / "shared/src/com/kiokunominamo/design"


def strip_comments(text: str) -> str:
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.DOTALL)
    return re.sub(r"//[^\n]*", "", text)


def main() -> int:
    errors: list[str] = []
    files = sorted(SRC.glob("*.kt"))
    if not files:
        errors.append("no Kotlin application sources")
    for needed in ("Type.kt", "Tokens.kt", "Colors.kt", "Appearance.kt", "Spring.kt"):
        if not (SHARED / needed).exists():
            errors.append(f"shared design kernel missing: {needed}")
    for forbidden in ("build.gradle", "build.gradle.kts", "settings.gradle", "settings.gradle.kts"):
        if (ROOT / forbidden).exists():
            errors.append(f"Gradle file present: {forbidden}")
    if list(ROOT.glob("gradlew*")):
        errors.append("Gradle wrapper present")

    forbidden_imports = re.compile(
        r"^\s*import\s+(androidx\.|com\.google\.android\.material|android\.support\.|kotlinx\.coroutines)"
    )
    classic_motion = re.compile(
        r"\b(DecelerateInterpolator|AccelerateDecelerateInterpolator|AccelerateInterpolator|"
        r"PathInterpolator|DynamicAnimation|SpringAnimation|FlingAnimation)\b"
    )
    duration_assignment = re.compile(r"\b(?:duration|startDelay)\s*=\s*\d+L?\b")
    raw_text_size = re.compile(r"setTextSize\s*\(\s*(?:TypedValue\.COMPLEX_UNIT_SP\s*,\s*)?\d")
    raw_color = re.compile(r"Color\.(?!TRANSPARENT\b)[A-Za-z_]+")
    hex_color = re.compile(r"0x[0-9A-Fa-f]{8}")

    for path in files:
        raw = path.read_text(encoding="utf-8")
        code = strip_comments(raw)
        name = path.name
        if forbidden_imports.search(raw):
            errors.append(f"{name}: forbidden / third-party UI import")
        if classic_motion.search(code):
            errors.append(f"{name}: classic interpolator / DynamicAnimation reference")
        if name not in ("Motion.kt", "SpringValue.kt") and duration_assignment.search(code):
            errors.append(f"{name}: raw duration assignment outside shared spring adapter")
        if raw_text_size.search(code):
            errors.append(f"{name}: raw text size instead of TypeRole")
        if name not in ("UiKit.kt",) and raw_color.search(code):
            errors.append(f"{name}: raw Android Color constant outside role-based helper")
        if hex_color.search(code):
            errors.append(f"{name}: literal ARGB in app Kotlin")
        if name in ("TodayPage.kt", "EditorPage.kt", "PlanPage.kt", "FoodsPage.kt", "SettingsPage.kt", "AiImportPage.kt", "BarcodePage.kt", "TrendsPage.kt", "TemplatesPage.kt"):
            # Each page has exactly one hero built from c.primaryContainer.
            hero_mentions = len(re.findall(r"\bc\.primaryContainer\b", code))
            if hero_mentions != 1:
                errors.append(f"{name}: expected one c.primaryContainer hero, found {hero_mentions}")

    manifest = (ROOT / "app/src/main/AndroidManifest.xml").read_text(encoding="utf-8")
    if "<uses-permission" in manifest:
        errors.append("manifest declares a permission; v0.1 must stay offline with none")
    if 'android:allowBackup="false"' not in manifest:
        errors.append("allowBackup should be false for local-only v0.1 data")

    drawables = sorted((ROOT / "app/src/main/res/drawable").glob("ic_*.xml"))
    if len(drawables) < 30:
        errors.append(f"expected generated Rounded icon set, found {len(drawables)} ic_*.xml")
    for path in drawables:
        if path.name.startswith("ic_launcher"):
            continue
        raw = path.read_text(encoding="utf-8")
        if "Material Symbols Rounded" not in raw or 'android:viewportWidth="960"' not in raw:
            errors.append(f"{path.name}: not a generated Rounded Material Symbol")

    theme_xml = (ROOT / "app/src/main/res/values/themes.xml").read_text(encoding="utf-8")
    if "@android:style/Theme.Material" not in theme_xml:
        errors.append("base window theme should stay framework-only")

    if errors:
        print(f"M3E check FAILED ({len(errors)} problems)")
        for e in errors:
            print("  -", e)
        return 1
    print(f"M3E OK: {len(files)} Kotlin files; one hero per page; shared spring/tokens; "
          f"no AndroidX/Compose/Gradle; {len(drawables)} Rounded drawables; zero manifest permissions")
    return 0


if __name__ == "__main__":
    sys.exit(main())
