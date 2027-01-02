#!/usr/bin/env python3
"""fdroid/ 의 레시피가 앱과 같은 판을 가리키는지 견준다. 저장소 루트에서 실행한다."""
import glob
import re
import sys

gradle = open("app/build.gradle.kts", encoding="utf-8").read()
engine = open("app/src/main/jniLibs/ENGINE_VERSION.txt", encoding="utf-8").read()
app_id = re.search(r'applicationId = "([^"]+)"', gradle)[1]
name = re.search(r'versionName = "([^"]+)"', gradle)[1]
code = re.search(r"versionCode = (\d+)", gradle)[1]
recipe = open(f"fdroid/metadata/{app_id}.yml", encoding="utf-8").read()

want = [
    f"versionName: {name}",
    f"versionCode: {code}",
    f"commit: v{name}",
    f"CurrentVersion: {name}",
    f"CurrentVersionCode: {code}",
    "Rapfi@" + re.search(r"^source .*= ([0-9a-f]{40})", engine, re.M)[1],
    "ndk: " + re.search(r"^ndk\s*: (\S+)", engine, re.M)[1],
]
want += [f"- {so}" for so in sorted(glob.glob("app/src/main/jniLibs/arm64-v8a/*.so"))]
lines = {line.strip().removeprefix("- ") for line in recipe.splitlines()}
missing = [w for w in want if w.removeprefix("- ") not in lines]
for w in missing:
    print(f"fdroid/metadata/{app_id}.yml 에 없다: {w}")
sys.exit(1 if missing else 0)
