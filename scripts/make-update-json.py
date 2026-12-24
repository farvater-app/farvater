import datetime
from zoneinfo import ZoneInfo
import hashlib
import json
import os
import re
import sys

version, repo, tag, notes_file, dist = sys.argv[1:6]
stable, beta, _ = version.partition("-beta")
major, minor, patch = map(int, stable.split("."))

notes, critical = [], False
if os.path.exists(notes_file):
    for line in open(notes_file, encoding="utf-8"):
        line = line.strip()
        if line.lower() == "#critical":
            critical = True
        elif line.startswith(("- ", "• ")):
            notes.append(line[2:].strip())

assets = {}
for name in sorted(os.listdir(dist)):
    m = re.fullmatch(rf"Farvater-{re.escape(version)}-(.+)\.apk", name)
    if not m:
        continue
    path = os.path.join(dist, name)
    with open(path, "rb") as apk:
        digest = hashlib.sha256(apk.read()).hexdigest()
    assets[m.group(1)] = {
        "url": f"https://github.com/{repo}/releases/download/{tag}/{name}",
        "sha256": digest,
        "size": os.path.getsize(path),
    }

if set(assets) != {"arm64-v8a", "armeabi-v7a", "x86", "x86_64", "universal"}:
    sys.exit("Expected four ABI APKs and one universal APK")

print(json.dumps({
    "applicationId": "farvater.app",
    "versionCode": major * 10000 + minor * 100 + patch - int(bool(beta)),
    "versionName": version,
    "published": datetime.datetime.now(ZoneInfo("Europe/Moscow")).strftime("%d.%m.%Y"),
    "critical": critical,
    "notes": notes,
    "assets": assets,
}, ensure_ascii=False, indent=2))
