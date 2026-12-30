#!/usr/bin/env python3
"""Check the actual release package before stable owner signing or normal fork CI."""
from pathlib import Path
import json
from zipfile import ZipFile

base = Path("app/build/outputs/apk/release")
metadata = json.loads((base / "output-metadata.json").read_text())
if metadata["applicationId"] != "io.github.articuno227.draftcue":
    raise SystemExit("Unexpected application ID")
with ZipFile(base / "app-release.apk") as apk:
    if apk.getinfo("assets/ranked.bin").file_size <= 0:
        raise SystemExit("Missing or empty ranked data")
print("Verified Frost application ID and nonempty ranked.bin in the release APK")
