#!/usr/bin/env python3
"""Builds app/src/main/assets/trackers.tsv from App Manager's tracker list.

Usage: python3 scripts/update_trackers.py /path/to/AppManager/app/src/main/res/values/trackers.xml

App Manager (GPL-3.0-or-later, by Muntashir Al-Islam) keeps two parallel string arrays,
tracker_signatures and tracker_names, based on the Exodus Privacy tracker database.
Output: one "signature<TAB>name" line per signature.
"""
import sys
import xml.etree.ElementTree as ET
from pathlib import Path


def clean(text):
    # Android string resources escape quotes with a backslash.
    return (text or "").strip().replace("\\'", "'").replace('\\"', '"')


def main():
    root = ET.parse(sys.argv[1]).getroot()
    arrays = {a.get("name"): [clean(i.text) for i in a.findall("item")] for a in root.findall("string-array")}
    sigs, names = arrays["tracker_signatures"], arrays["tracker_names"]
    if len(sigs) != len(names):
        sys.exit(f"arrays differ in length: {len(sigs)} vs {len(names)}")
    out = Path(__file__).resolve().parent.parent / "app/src/main/assets/trackers.tsv"
    lines = [f"{s}\t{n}" for s, n in zip(sigs, names) if s and n and "\t" not in s + n]
    out.write_text("# Tracker signatures from App Manager (GPL-3.0-or-later), based on Exodus Privacy.\n" + "\n".join(lines) + "\n")
    print(f"{len(lines)} signatures -> {out}")


if __name__ == "__main__":
    main()
