#!/usr/bin/env python3
"""Fetch ModernIndustry 0.7.0 distribution JAR into gitignored libs/ for verification & GameTests."""
from __future__ import annotations

import argparse
import os
import shutil
import sys
import urllib.request
import zipfile
from pathlib import Path

DEFAULT_URL = (
    "https://github.com/MuXue1230-owo/ModernIndustry/releases/download/"
    "v0.7.0/modern-industry-neoforge-0.7.0.jar"
)
DEFAULT_FILENAME = "modern-industry-neoforge-0.7.0.jar"


def is_valid_mi_jar(path: Path) -> bool:
    if not path.is_file() or path.stat().st_size < 1024:
        return False
    try:
        with zipfile.ZipFile(path, "r") as zf:
            names = set(zf.namelist())
            return "META-INF/neoforge.mods.toml" in names and any(
                n.startswith("data/mi/") for n in names
            )
    except (zipfile.BadZipFile, OSError):
        return False


def download_file(url: str, dest: Path) -> None:
    dest.parent.mkdir(parents=True, exist_ok=True)
    tmp = dest.with_suffix(".jar.tmp")
    req = urllib.request.Request(url, headers={"User-Agent": "ModernIndustry-Guns-Fetcher/1.0"})
    with urllib.request.urlopen(req, timeout=120) as resp, open(tmp, "wb") as out:
        shutil.copyfileobj(resp, out)
    if not is_valid_mi_jar(tmp):
        tmp.unlink(missing_ok=True)
        raise RuntimeError(f"Downloaded file from {url} is not a valid ModernIndustry JAR")
    os.replace(tmp, dest)


def main() -> int:
    repo_root = Path(__file__).resolve().parent.parent
    parser = argparse.ArgumentParser(description="Fetch ModernIndustry 0.7.0 NeoForge JAR into libs/.")
    parser.add_argument("--url", default=DEFAULT_URL, help="Download URL")
    parser.add_argument(
        "--out",
        type=Path,
        default=repo_root / "libs" / DEFAULT_FILENAME,
        help="Destination JAR path",
    )
    parser.add_argument("--force", action="store_true", help="Re-download even if valid JAR exists")
    args = parser.parse_args()

    dest: Path = args.out.resolve()
    if not args.force and is_valid_mi_jar(dest):
        print(f"[fetch_mi_core] Already present and valid: {dest} ({dest.stat().st_size} bytes)")
        return 0

    print(f"[fetch_mi_core] Downloading {args.url} -> {dest}")
    try:
        download_file(args.url, dest)
    except Exception as exc:
        print(f"[fetch_mi_core] ERROR: {exc}", file=sys.stderr)
        return 1

    print(f"[fetch_mi_core] OK: {dest} ({dest.stat().st_size} bytes)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
