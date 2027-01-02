#!/usr/bin/env python3
"""Prepare the unmodified Firefox uBlock Origin distribution for GeckoView."""
from pathlib import Path
from hashlib import sha256
from zipfile import ZipFile
from io import BytesIO
import json
import shutil
import subprocess

URL = "https://addons.mozilla.org/firefox/downloads/file/5456990/ublock_origin-1.78.2.xpi"
DIGEST = "8e2ab7a53250b3543318fe5bf98c5017333296b5d24d6070add67142818d10fe"
DEST = Path(__file__).resolve().parents[1] / "app/build/extensions/ublock"
data = subprocess.check_output(["curl","-fsSL","--retry","3","--proto","=https",URL])
if sha256(data).hexdigest() != DIGEST:
    raise SystemExit("Unexpected uBlock Origin XPI. Check AMO before changing the pin.")
with ZipFile(BytesIO(data)) as xpi:
    meta = json.loads(xpi.read("manifest.json"))
    assert meta["browser_specific_settings"]["gecko"]["id"] == "uBlock0@raymondhill.net"
    assert meta["version"] == "1.78.2"
    if DEST.exists():
        shutil.rmtree(DEST)
    for path in xpi.namelist():
        if not path.startswith("META-INF/"):
            xpi.extract(path, DEST)
    print("Verified uBlock Origin", meta["version"], DIGEST)
