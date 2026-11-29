#!/usr/bin/env python3
"""The versions Dependabot cannot see, against the newest stable ones.

Dependabot watches Gradle (version catalog, wrapper), GitHub Actions and pip
(tools/requirements-engine.txt). It does not watch the runner image, the JDK,
Python, Node, the ARM bench's LLVM, compileSdk or the NDK, and it misses any
androidx library whose newest release is a pre-release (docs/toolchain.md).
This reads what the repo pins, asks each upstream for its newest stable
release, and prints a Markdown table.

  python3 .github/scripts/toolchain_watch.py [--out report.md]

Exit 0 always; the last line is `outdated=<n>` (also written to
$GITHUB_OUTPUT when set). A lookup that fails is reported as such, never as
"up to date".
"""
import json
import os
import re
import sys
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
WF = ROOT / ".github" / "workflows"


def read(rel):
    return (ROOT / rel).read_text(encoding="utf-8")


def fetch(url, accept=None):
    req = urllib.request.Request(url, headers={"User-Agent": "zenyth-toolchain-watch"})
    if accept:
        req.add_header("Accept", accept)
    token = os.environ.get("GITHUB_TOKEN")
    if token and url.startswith("https://api.github.com/"):
        req.add_header("Authorization", f"Bearer {token}")
    with urllib.request.urlopen(req, timeout=60) as r:
        return r.read().decode("utf-8")


def vkey(v):
    return [int(x) for x in re.findall(r"\d+", v)]


def workflow_values(pattern):
    found = set()
    for f in sorted(WF.glob("*.yml")):
        found.update(re.findall(pattern, f.read_text(encoding="utf-8"), re.M))
    return found


def one(values, what):
    if len(values) != 1:
        raise ValueError(f"{what}: expected one pinned value, found {sorted(values) or 'none'}")
    return next(iter(values))


# --- what the repo pins -------------------------------------------------------

def pinned():
    p = {}
    p["runner"] = one(workflow_values(r"runs-on:\s*ubuntu-(\d+\.\d+)\s*$"), "x86 runner")
    p["runner_arm"] = one(workflow_values(r"runs-on:\s*ubuntu-(\d+\.\d+)-arm\s*$"), "ARM runner")
    p["jdk"] = one(workflow_values(r"java-version:\s*'(\d+)'"), "setup-java")
    p["jdk_daemon"] = re.search(r"^toolchainVersion=(\d+)", read("gradle/gradle-daemon-jvm.properties"), re.M).group(1)
    p["python"] = one(workflow_values(r"python-version:\s*'([\d.]+)'"), "setup-python")
    p["node"] = one(workflow_values(r'node-version:\s*"(\d+)"'), "setup-node")
    p["llvm"] = re.search(r'LLVM_MAJOR:\s*"(\d+)"', read(".github/workflows/arm-bench.yml")).group(1)
    gradle = read("app/build.gradle.kts")
    m = re.search(r"release\((\d+)\)\s*\{\s*minorApiLevel\s*=\s*(\d+)", gradle)
    p["compile_sdk"] = f"{m.group(1)}.{m.group(2)}" if m else re.search(r"compileSdk\s*=\s*(\d+)", gradle).group(1)
    p["ndk"] = re.search(r"android-ndk-(r\d+[a-z]?)-linux", read("tools/build_engine_android.sh")).group(1)
    toml = read("gradle/libs.versions.toml")
    p["lifecycle"] = re.search(r'^lifecycle = "([^"]+)"', toml, re.M).group(1)
    p["activity"] = re.search(r'^activityCompose = "([^"]+)"', toml, re.M).group(1)
    return p


# --- newest stable upstream ---------------------------------------------------

def latest_runner(arm):
    """Highest Ubuntu major with an image release in actions/runner-images."""
    majors = set()
    for page in (1, 2, 3):
        rels = json.loads(fetch(f"https://api.github.com/repos/actions/runner-images/releases?per_page=100&page={page}"))
        for r in rels:
            m = re.match(r"ubuntu(\d+)(-arm64)?/", r["tag_name"])
            if m and bool(m.group(2)) == arm and not r.get("prerelease"):
                majors.add(int(m.group(1)))
        if len(rels) < 100:
            break
    return f"{max(majors)}.04"


def latest_jdk():
    return str(json.loads(fetch("https://api.adoptium.net/v3/info/available_releases"))["most_recent_feature_release"])


def latest_python():
    for v in json.loads(fetch("https://raw.githubusercontent.com/actions/python-versions/main/versions-manifest.json")):
        if v["stable"]:
            return v["version"]


def latest_node_lts():
    for v in json.loads(fetch("https://nodejs.org/dist/index.json")):
        if v["lts"]:
            return v["version"].lstrip("v").split(".")[0]


def ndk_clang():
    # arm-bench follows the compiler of the shipped engine, not LLVM's newest:
    # the major the NDK's clang reported when the committed binaries were built.
    txt = read("app/src/main/jniLibs/ENGINE_VERSION.txt")
    return re.search(r"^ndk\s*:.*clang version (\d+)", txt, re.M).group(1)


_SDK = None


def sdk_repo():
    global _SDK
    if _SDK is None:
        _SDK = ET.fromstring(fetch("https://dl.google.com/android/repository/repository2-3.xml"))
    return _SDK


def stable_paths(prefix):
    root = sdk_repo()
    stable = {c.get("id") for c in root.iter("channel") if (c.text or "").strip() == "stable"}
    for p in root.iter("remotePackage"):
        ch = p.find("channelRef")
        if p.get("path", "").startswith(prefix) and ch is not None and ch.get("ref") in stable:
            yield p.get("path")[len(prefix):]


def latest_platform():
    vs = [v for v in stable_paths("platforms;android-") if re.fullmatch(r"\d+(\.\d+)?", v)]
    return max(vs, key=vkey)


def latest_ndk():
    return "r" + str(max(vkey(v)[0] for v in stable_paths("ndk;")))


def latest_androidx(group, artifact):
    xml = fetch(f"https://dl.google.com/android/maven2/androidx/{group}/group-index.xml")
    vs = re.search(rf'<{re.escape(artifact)} versions="([^"]+)"', xml).group(1).split(",")
    return max((v for v in vs if re.fullmatch(r"[\d.]+", v)), key=vkey)


# --- compare -------------------------------------------------------------------

ROWS = [
    # key, label, upstream lookup, how to compare
    ("runner", "x86 runner (Ubuntu)", lambda: latest_runner(False), "version"),
    ("runner_arm", "ARM runner (Ubuntu)", lambda: latest_runner(True), "version"),
    ("jdk", "JDK (setup-java)", latest_jdk, "version"),
    ("jdk_daemon", "JDK (Gradle daemon)", latest_jdk, "version"),
    ("python", "Python (engine-repro)", latest_python, "version"),
    ("node", "Node.js LTS (arm-bench)", latest_node_lts, "version"),
    ("llvm", "LLVM clang/lld (arm-bench) = NDK clang", ndk_clang, "match"),
    ("compile_sdk", "compileSdk", latest_platform, "version"),
    ("ndk", "Android NDK", latest_ndk, "major"),
    ("lifecycle", "androidx.lifecycle", lambda: latest_androidx("lifecycle", "lifecycle-runtime-ktx"), "version"),
    ("activity", "androidx.activity", lambda: latest_androidx("activity", "activity-compose"), "version"),
]


def main():
    out = None
    if "--out" in sys.argv:
        out = sys.argv[sys.argv.index("--out") + 1]
    pins = pinned()
    lines = ["| Item | Pinned | Newest stable | |", "|---|---|---|---|"]
    outdated = 0
    for key, label, lookup, how in ROWS:
        have = pins[key]
        try:
            new = lookup()
            if how == "major":
                newer = vkey(new)[0] > vkey(have)[0]
            elif how == "match":
                newer = new != have
            else:
                newer = vkey(new) > vkey(have)
            mark = ("**mismatch**" if how == "match" else "**update available**") if newer else "up to date"
            outdated += newer
        except Exception as e:  # report, never pass silently
            new, mark = "?", f"lookup failed: {type(e).__name__}"
        lines.append(f"| {label} | `{have}` | `{new}` | {mark} |")
    report = "\n".join(lines) + "\n"
    print(report)
    if out:
        Path(out).write_text(report, encoding="utf-8")
    print(f"outdated={outdated}")
    if os.environ.get("GITHUB_OUTPUT"):
        with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as f:
            f.write(f"outdated={outdated}\n")


if __name__ == "__main__":
    main()
