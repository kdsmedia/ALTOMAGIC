#!/usr/bin/env python3
"""Naikkan versi sebelum rilis otomatis (Gradle, manifest bawaan, judul OTA)."""
import json, re

g = "app/build.gradle.kts"
s = open(g).read()
code = int(re.search(r"versionCode\s*=\s*(\d+)", s)[1]) + 1
a, b, c = re.search(r'versionName\s*=\s*"(\d+)\.(\d+)\.(\d+)"', s).groups()
name = f"{a}.{b}.{int(c) + 1}"
s = re.sub(r"versionCode\s*=\s*\d+", f"versionCode = {code}", s, count=1)
s = re.sub(r'versionName\s*=\s*"[^"]+"', f'versionName = "{name}"', s, count=1)
open(g, "w").write(s)
for path in ("app/src/main/assets/ota_manifest.json", "ALTOMEDIA/version.json", "ota/manifest.json"):
    data = json.load(open(path))
    data.update(version_name=name, version_code=code, latest=name,
                title=f"ALTOMAGIC {name} - pembaruan mixer pedal")
    if "description" in data:
        data["description"] = "Pembaruan mixer pedal dan popup Seting."
    with open(path, "w") as f:
        json.dump(data, f, indent=2, ensure_ascii=False)
        f.write("\n")
print(name, code)
