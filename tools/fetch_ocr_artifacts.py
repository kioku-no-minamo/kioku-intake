#!/usr/bin/env python3
"""Fetch / verify the pinned offline OCR and barcode artifacts.

  third_party/ocr/rapidocr-android-onnx-1.3.0.aar
    RapidOcrAndroidOnnx 1.3.0 (Apache-2.0), a self-contained Android library:
      - Java/Kotlin wrapper classes
      - ONNX Runtime + libRapidOcr native libraries for 4 ABIs
      - PaddleOCR PP-OCRv3 det/rec + v2 cls models and ppocr_keys_v1.txt
  third_party/barcode/zxing-core-3.5.3.jar
    ZXing core 3.5.3 (Apache-2.0), pure-Java EAN/UPC/Code128 decoding.

The AAR already carries the models, so no files are copied/downloaded at runtime.
The app reads the model/dictionary assets directly through AssetManager.

Usage:
    python tools/fetch_ocr_artifacts.py          # download missing/mismatched
    python tools/fetch_ocr_artifacts.py --check  # verify local files only

Keep the third-party notice texts in third_party/legal/ and THIRD_PARTY_NOTICES.md
when redistributing. Model copyright belongs to PaddleOCR (Apache-2.0).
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
        ROOT / "third_party/ocr/rapidocr-android-onnx-1.3.0.aar",
        "https://github.com/RapidAI/RapidOcrAndroidOnnx/releases/download/1.3.0/OcrLibrary-1.3.0-release.aar",
        "735efdaeb7e43591eeabbb52d34064dea68aa0fcfc4554d04a0bfe44334e6e18",
    ),
    (
        ROOT / "third_party/legal/RapidOcrAndroidOnnx.txt",
        "https://raw.githubusercontent.com/RapidAI/RapidOcrAndroidOnnx/main/LICENSE",
        None,
    ),
    (
        ROOT / "third_party/barcode/zxing-core-3.5.3.jar",
        "https://repo1.maven.org/maven2/com/google/zxing/core/3.5.3/core-3.5.3.jar",
        "8d8064c1636fdaef7189dd9055c7d59950a8940a12f2293956446ec3c109fd82",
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
            with urllib.request.urlopen(request, timeout=240) as response, partial.open("wb") as out:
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
    print("OCR artifacts OK (RapidOCR Android ONNX AAR + license + ZXing core jar)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
