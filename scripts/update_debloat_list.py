#!/usr/bin/env python3
"""
Builds app/src/main/assets/debloat.json from a local clone of
https://github.com/MuntashirAkon/android-debloat-list (AGPL-3.0-or-later).

Usage: python3 scripts/update_debloat_list.py /path/to/android-debloat-list
"""
import json
import subprocess
import sys
from pathlib import Path

LISTS = ["aosp", "carrier", "google", "misc", "oem"]
KEEP = ["label", "description", "removal", "warning", "dependencies", "required_by", "web"]


def main(src: Path) -> None:
    out = {}
    for name in LISTS:
        for entry in json.loads((src / f"{name}.json").read_text(encoding="utf-8")):
            item = {k: entry[k] for k in KEEP if entry.get(k)}
            item["list"] = name
            out[entry["id"]] = item
    commit = subprocess.run(["git", "-C", str(src), "rev-parse", "HEAD"], capture_output=True, text=True).stdout.strip()
    data = {"source": "https://github.com/MuntashirAkon/android-debloat-list", "commit": commit, "apps": out}
    dest = Path(__file__).resolve().parent.parent / "app/src/main/assets/debloat.json"
    dest.write_text(json.dumps(data, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    print(f"{len(out)} apps, {dest.stat().st_size // 1024} KB, commit {commit[:10]}")


if __name__ == "__main__":
    main(Path(sys.argv[1]))
