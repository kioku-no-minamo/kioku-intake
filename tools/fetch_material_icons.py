#!/usr/bin/env python3
"""Regenerate kioku-intake's Material Symbols Rounded drawables.

Every XML file is converted from Google's official Material Symbols Rounded SVG
(Apache-2.0), fetched from google/material-design-icons:

  outlined icons -> weight 500           ({symbol}_wght500_24px.svg)
  filled icons   -> weight 500, FILL=1   ({symbol}_wght500fill1_24px.svg)

No path data is written by hand: pathData is copied verbatim from the SVG.
The upstream SVGs use viewBox "0 -960 960 960", so every path is wrapped in the
same android:translateY="960" group as the ledger's icon template.

Usage:

    python tools/fetch_material_icons.py           # download, write, validate
    python tools/fetch_material_icons.py --check   # validate existing XML only

Requires network access to raw.githubusercontent.com for generation. The
generated XML is committed; run this script only when the icon set changes.
"""
from __future__ import annotations

import argparse
import concurrent.futures
import re
import sys
import time
import urllib.error
import urllib.request
import xml.etree.ElementTree as ET
from dataclasses import dataclass
from pathlib import Path

BASE_URL = (
    "https://raw.githubusercontent.com/google/material-design-icons/master/"
    "symbols/web/{name}/materialsymbolsrounded/{file}"
)
ROOT = Path(__file__).resolve().parent.parent
OUT_DIR = ROOT / "app" / "src" / "main" / "res" / "drawable"
ANDROID = "http://schemas.android.com/apk/res/android"


@dataclass(frozen=True)
class Icon:
    group: str
    # Preferred symbol first; later entries are fallbacks tried only on failure.
    symbols: tuple[str, ...]
    filled: bool = False


# output stem -> source symbol(s), variant and report group.
# Every non-filled entry is Material Symbols Rounded at weight 500 (FILL=0).
# Every "_fill" entry is the official weight-500 FILL=1 asset.
ICONS: dict[str, Icon] = {
    # Bottom navigation: outlined when unselected, filled when active.
    "ic_today": Icon("Navigation", ("today", "calendar_today")),
    "ic_today_fill": Icon("Navigation", ("today", "calendar_today"), filled=True),
    "ic_plan": Icon("Navigation", ("flag", "target")),
    "ic_plan_fill": Icon("Navigation", ("flag", "target"), filled=True),
    "ic_foods": Icon("Navigation", ("restaurant", "restaurant_menu")),
    "ic_foods_fill": Icon("Navigation", ("restaurant", "restaurant_menu"), filled=True),
    "ic_settings": Icon("Navigation", ("settings",)),
    "ic_settings_fill": Icon("Navigation", ("settings",), filled=True),
    # Chrome and action icons.
    "ic_add": Icon("Chrome", ("add",)),
    "ic_back": Icon("Chrome", ("arrow_back",)),
    "ic_check": Icon("Chrome", ("check", "done")),
    "ic_close": Icon("Chrome", ("close", "cancel")),
    "ic_chevron_left": Icon("Chrome", ("chevron_left", "navigate_before")),
    "ic_chevron_right": Icon("Chrome", ("chevron_right", "navigate_next")),
    "ic_delete": Icon("Chrome", ("delete",)),
    "ic_edit": Icon("Chrome", ("edit",)),
    "ic_remove": Icon("Chrome", ("remove", "minus")),
    # Meal types: outline + active FILL=1.
    "ic_breakfast": Icon("Meals", ("free_breakfast", "breakfast_dining")),
    "ic_breakfast_fill": Icon(
        "Meals", ("free_breakfast", "breakfast_dining"), filled=True
    ),
    "ic_lunch": Icon("Meals", ("lunch_dining",)),
    "ic_lunch_fill": Icon("Meals", ("lunch_dining",), filled=True),
    "ic_dinner": Icon("Meals", ("dinner_dining",)),
    "ic_dinner_fill": Icon("Meals", ("dinner_dining",), filled=True),
    "ic_snack": Icon("Meals", ("cookie", "bakery_dining")),
    "ic_snack_fill": Icon("Meals", ("cookie", "bakery_dining"), filled=True),
    # Misc / supporting icons (outlined).
    "ic_target": Icon("Misc", ("target", "track_changes")),
    "ic_calendar": Icon("Misc", ("calendar_month", "event")),
    "ic_info": Icon("Misc", ("info",)),
    "ic_theme": Icon("Misc", ("palette",)),
    "ic_language": Icon("Misc", ("translate", "language")),
    "ic_check_circle": Icon("Misc", ("check_circle",)),
    "ic_warning": Icon("Misc", ("warning", "error", "warning_amber")),
    "ic_expand_more": Icon("Misc", ("expand_more",)),
    # OCR entry / scan flow.
    "ic_scan": Icon("OCR", ("document_scanner", "scanner", "qr_code_scanner")),
    "ic_gallery": Icon("OCR", ("photo_library", "image", "add_photo_alternate")),
    "ic_camera": Icon("OCR", ("photo_camera", "camera_alt")),
    "ic_refresh": Icon("OCR", ("refresh", "sync")),
    # Product barcode and repeat/log helpers.
    "ic_barcode": Icon("Barcode", ("barcode_scanner", "qr_code_scanner", "barcode")),
    "ic_copy": Icon("Actions", ("content_copy", "copy")),
    "ic_archive": Icon("Actions", ("archive", "inventory_2")),
    # Local backup / export helpers.
    "ic_download": Icon("Backup", ("download", "file_download")),
    "ic_upload": Icon("Backup", ("upload", "file_upload")),
    # Trends + body records + meal templates.
    "ic_trends": Icon("Trends", ("monitoring", "show_chart", "insights")),
    "ic_trends_fill": Icon("Trends", ("monitoring", "show_chart", "insights"), filled=True),
    "ic_weight": Icon("Trends", ("monitor_weight", "scale")),
    "ic_water": Icon("Trends", ("water_drop", "water_full")),
    "ic_template": Icon("Trends", ("bookmarks", "bookmark", "restaurant_menu")),
}

TEMPLATE = """<?xml version="1.0" encoding="utf-8"?>
<!-- Material Symbols Rounded "{symbol}" ({variant}), Apache-2.0.
     Generated by tools/fetch_material_icons.py - do not edit by hand. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp" android:height="24dp"
    android:viewportWidth="960" android:viewportHeight="960">
{paths}
</vector>
"""

PATH_TEMPLATE = (
    '    <group android:translateY="960">\n'
    '        <path android:fillColor="#FF000000" android:pathData="{d}" />\n'
    "    </group>"
)

_ELEMENT_RE = re.compile(r"<\s*([A-Za-z][\w:-]*)")
_PATH_TAG_RE = re.compile(r"<path\b[^>]*>")
_D_RE = re.compile(r'\sd="([^"]+)"')


class Unavailable(Exception):
    """The symbol/variant could not be downloaded."""


@dataclass(frozen=True)
class Resolved:
    stem: str
    spec: Icon
    symbol: str
    variant: str  # "wght500" (outline) or "wght500fill1" (FILL=1)
    url: str
    paths: tuple[str, ...]


def source_url(symbol: str, filled: bool) -> str:
    variant = "wght500fill1" if filled else "wght500"
    return BASE_URL.format(name=symbol, file=f"{symbol}_{variant}_24px.svg")


def fetch_svg(url: str, attempts: int = 3) -> str:
    """Download one SVG, retrying transient failures; 404 fails immediately."""
    last_error = "unknown error"
    for attempt in range(1, attempts + 1):
        request = urllib.request.Request(
            url, headers={"User-Agent": "kioku-intake-icon-fetcher/1.0"}
        )
        try:
            with urllib.request.urlopen(request, timeout=30) as response:
                return response.read().decode("utf-8")
        except urllib.error.HTTPError as exc:
            if exc.code == 404:
                raise Unavailable("HTTP 404") from None
            last_error = f"HTTP {exc.code}"
        except (urllib.error.URLError, TimeoutError, OSError) as exc:
            last_error = str(exc)
        if attempt < attempts:
            time.sleep(attempt)
    raise Unavailable(f"{last_error} (after {attempts} attempts)")


def extract_paths(svg: str, url: str) -> tuple[str, ...]:
    """Return the verbatim path data from a Google Material Symbols SVG."""
    if not svg.lstrip().startswith("<svg"):
        raise ValueError(f"{url}: response is not an SVG")
    if 'viewBox="0 -960 960 960"' not in svg:
        raise ValueError(f"{url}: expected viewBox 0 -960 960 960")
    unexpected = set(_ELEMENT_RE.findall(svg)) - {"svg", "path"}
    if unexpected:
        raise ValueError(f"{url}: unsupported SVG elements {sorted(unexpected)}")
    paths: list[str] = []
    for tag in _PATH_TAG_RE.findall(svg):
        match = _D_RE.search(tag)
        if not match or not match.group(1).strip():
            raise ValueError(f"{url}: <path> without path data")
        data = match.group(1).strip()
        if any(char in data for char in '<>&"'):
            raise ValueError(f"{url}: unexpected characters in path data")
        paths.append(data)
    if not paths:
        raise ValueError(f"{url}: SVG contains no <path> data")
    return tuple(paths)


def resolve(stem: str, spec: Icon) -> Resolved:
    """Download the preferred symbol, falling back through spec.symbols."""
    variant = "wght500fill1" if spec.filled else "wght500"
    failures: list[str] = []
    for symbol in spec.symbols:
        url = source_url(symbol, spec.filled)
        try:
            svg = fetch_svg(url)
            paths = extract_paths(svg, url)
        except (Unavailable, ValueError) as exc:
            failures.append(f"{symbol}: {exc}")
            continue
        return Resolved(stem, spec, symbol, variant, url, paths)
    raise LookupError("; ".join(failures) or "no symbol candidates")


def resolve_all() -> list[tuple[str, Resolved | Exception]]:
    """Resolve every icon concurrently, keeping declaration order in the result."""
    results: dict[str, Resolved | Exception] = {}
    with concurrent.futures.ThreadPoolExecutor(max_workers=8) as pool:
        futures = {
            pool.submit(resolve, stem, spec): stem for stem, spec in ICONS.items()
        }
        for future in concurrent.futures.as_completed(futures):
            stem = futures[future]
            try:
                results[stem] = future.result()
            except Exception as exc:  # noqa: BLE001 - reported per drawable below
                results[stem] = exc
    return [(stem, results[stem]) for stem in ICONS]


def render(item: Resolved) -> str:
    variant = "filled, FILL=1" if item.spec.filled else "outlined, weight 500"
    body = "\n".join(PATH_TEMPLATE.format(d=data) for data in item.paths)
    return TEMPLATE.format(symbol=item.symbol, variant=variant, paths=body)


def validate_drawables() -> tuple[list[str], int, int]:
    """Check every generated drawable; return (problems, files checked, path count)."""
    problems: list[str] = []
    path_count = 0
    android = lambda name: f"{{{ANDROID}}}{name}"

    for stem in ICONS:
        path = OUT_DIR / f"{stem}.xml"
        if not path.is_file():
            problems.append(f"{stem}: missing file")
            continue
        text = path.read_text(encoding="utf-8")
        if not text.startswith('<?xml version="1.0" encoding="utf-8"?>'):
            problems.append(f"{stem}: does not start with an XML declaration")
        if "<vector" not in text:
            problems.append(f"{stem}: does not contain a <vector>")
            continue
        try:
            root = ET.fromstring(text)
        except ET.ParseError as exc:
            problems.append(f"{stem}: invalid XML ({exc})")
            continue
        if root.tag != "vector":
            problems.append(f"{stem}: root element is <{root.tag}>, not <vector>")
            continue
        expected = {
            "width": "24dp",
            "height": "24dp",
            "viewportWidth": "960",
            "viewportHeight": "960",
        }
        for name, value in expected.items():
            actual = root.attrib.get(android(name))
            if actual != value:
                problems.append(f"{stem}: android:{name}={actual!r}, expected {value!r}")
        if "Apache-2.0" not in text:
            problems.append(f"{stem}: missing Apache-2.0 source note")

        groups = root.findall("group")
        translated = [
            group
            for group in groups
            if group.attrib.get(android("translateY")) == "960"
        ]
        if not translated:
            problems.append(f'{stem}: no <group android:translateY="960">')
        grouped_paths = [path for group in translated for path in group.findall("path")]
        all_paths = root.findall(".//path")
        if len(grouped_paths) != len(all_paths):
            problems.append(f"{stem}: has path(s) outside the translated group")
        if not all_paths:
            problems.append(f"{stem}: has no pathData")
        for index, node in enumerate(all_paths, start=1):
            data = node.attrib.get(android("pathData"), "")
            if not data.strip():
                problems.append(f"{stem}: path {index} has empty pathData")
            else:
                path_count += 1
            fill = node.attrib.get(android("fillColor"))
            if fill != "#FF000000":
                problems.append(
                    f"{stem}: path {index} fillColor={fill!r}, expected #FF000000"
                )
    return problems, len(ICONS), path_count


def report_validation() -> bool:
    problems, checked, path_count = validate_drawables()
    if problems:
        print(f"Validation failed for {len(problems)} issue(s):", file=sys.stderr)
        for problem in problems:
            print(f"  {problem}", file=sys.stderr)
        return False
    try:
        shown = OUT_DIR.relative_to(ROOT)
    except ValueError:
        shown = OUT_DIR
    print(
        f"Validated {checked} XML drawables in {shown}: XML declaration + <vector>, "
        f"24dp / 960 viewport, translateY=960, #FF000000 fill, "
        f"non-empty pathData on all {path_count} path(s)."
    )
    return True


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument(
        "--check",
        action="store_true",
        help="validate the existing generated XML without downloading anything",
    )
    args = parser.parse_args(argv)
    if args.check:
        return 0 if report_validation() else 1

    ordered = resolve_all()
    failed = [(stem, result) for stem, result in ordered if not isinstance(result, Resolved)]
    if failed:
        print(
            f"error: could not resolve {len(failed)} of {len(ICONS)} drawables; "
            "nothing was written.",
            file=sys.stderr,
        )
        for stem, error in failed:
            print(f"  {stem}: {error}", file=sys.stderr)
        return 1

    resolved = [(stem, result) for stem, result in ordered if isinstance(result, Resolved)]
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    current_group = None
    for stem, item in resolved:
        if item.spec.group != current_group:
            current_group = item.spec.group
            print(f"{current_group}:")
        state = "filled FILL=1" if item.spec.filled else "outlined wght500"
        print(f"  {stem:<18} <- {item.symbol:<20} [{item.variant}, {state}]")
        with open(OUT_DIR / f"{stem}.xml", "w", encoding="utf-8", newline="\n") as out:
            out.write(render(item))

    substitutions = [(stem, item) for stem, item in resolved if item.symbol != item.spec.symbols[0]]
    if substitutions:
        print("Substitutions (preferred symbol unavailable):")
        for stem, item in substitutions:
            print(f"  {stem}: {item.spec.symbols[0]} -> {item.symbol}")
    else:
        print("Substitutions: none")

    return 0 if report_validation() else 1


if __name__ == "__main__":
    sys.exit(main())
