#!/usr/bin/env python3
"""Fetch / verify the pinned offline OCR artifacts.

Artifacts:
  third_party/ocr/tesseract4android-4.9.0.aar
    Tesseract4Android 4.9.0 (Tesseract 5.5.1), Apache-2.0
  app/src/main/assets/tessdata/{eng,chi_sim}.traineddata
    tessdata_fast LSTM models, Apache-2.0

Usage:
    python tools/fetch_ocr_artifacts.py          # download missing/mismatched
    python tools/fetch_ocr_artifacts.py --check  # verify local files only

The AAR and models are vendored so APK builds and OCR run offline. Keep their
licenses in third_party/licenses/ and THIRD_PARTY_NOTICES.md when redistributing.
"""
from __future__ import annotations

import argparse
import hashlib
import sys
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

ARTIFACTS = [
    (
        ROOT / "third_party/ocr/tesseract4android-4.9.0.aar",
        "https://jitpack.io/cz/adaptech/tesseract4android/tesseract4android/4.9.0/tesseract4android-4.9.0.aar",
        "bce5d6413a1a5ae3d7240033fbbc851ba3217d0a08d9769400e17a077f42cb2a",
    ),
    (
        ROOT / "app/src/main/assets/tessdata/eng.traineddata",
        "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/eng.traineddata",
        "7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2",
    ),
    (
        ROOT / "app/src/main/assets/tessdata/chi_sim.traineddata",
        "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/chi_sim.traineddata",
        "a5fcb6f0db1e1d6d8522f39db4e848f05984669172e584e8d76b6b3141e1f730",
    ),
    (
        ROOT / "third_party/licenses/Tesseract4Android-LICENSE.txt",
        "https://raw.githubusercontent.com/adaptech-cz/Tesseract4Android/master/LICENSE",
        None,
    ),
    (
        ROOT / "third_party/licenses/tessdata_fast-LICENSE.txt",
        "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/LICENSE",
        None,
    ),
]


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--check", action="store_true", help="verify local artifacts without network")
    args = parser.parse_args()
    problems: list[str] = []
    for path, url, expected in ARTIFACTS:
        if args.check:
            if not path.is_file():
                problems.append(f"missing: {path.relative_to(ROOT)}")
            elif expected and sha256(path).lower() != expected:
                problems.append(f"checksum mismatch: {path.relative_to(ROOT)}")
            continue
        if path.is_file() and (not expected or sha256(path).lower() == expected):
            print(f"OK       {path.relative_to(ROOT)} ({path.stat().st_size:,} bytes)")
            continue
        print(f"download {url}")
        path.parent.mkdir(parents=True, exist_ok=True)
        partial = path.with_suffix(path.suffix + ".part")
        request = urllib.request.Request(url, headers={"User-Agent": "kioku-intake-ocr-fetcher/1.0"})
        try:
            with urllib.request.urlopen(request, timeout=180) as response, partial.open("wb") as out:
                while True:
                    chunk = response.read(1024 * 1024)
                    if not chunk:
                        break
                    out.write(chunk)
            if expected and sha256(partial).lower() != expected:
                partial.unlink(missing_ok=True)
                problems.append(f"downloaded checksum mismatch: {url}")
                continue
            partial.replace(path)
            print(f"fetched  {path.relative_to(ROOT)} ({path.stat().st_size:,} bytes)")
        except Exception as exc:  # noqa: BLE001
            partial.unlink(missing_ok=True)
            problems.append(f"{path.relative_to(ROOT)}: {exc}")
    if problems:
        print("OCR artifacts FAILED:")
        for p in problems:
            print("  -", p)
        return 1
    print("OCR artifacts OK (AAR + eng/chi_sim traineddata + licenses)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
