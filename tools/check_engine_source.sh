#!/usr/bin/env bash
#
# Is lowqen/rapfi's GPL source branch exactly the source the shipped engine is built from?
#
# tools/build_engine_android.sh builds upstream dhbloo/rapfi at RAPFI_COMMIT with the Android CMake
# changes (tools/android_cmake_patch.py) and RAPFI_PATCHES applied in order. The corresponding source
# we publish (docs/publishing.md §0) is the commit named in ENGINE_VERSION.txt's `source` line
# (`브랜치 android = <sha>`): the same chain, one commit per patch, zstd in
# Rapfi/external/zstd, plus android/ with the PGO profile
# and the build options. This rebuilds the patched tree the same way — no NDK, no compiler, a minute —
# and fails when
#   - the published tree differs from it anywhere outside android/, or
#   - android/rapfi-dotprod.profdata is not tools/pgo/rapfi-dotprod.profdata.
#
#   bash tools/check_engine_source.sh            (from the repository root; needs git and python3)
#
# It found the first drift on 2026-11-30: two comments in Rapfi/CMakeLists.txt.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SCRIPT="$ROOT/tools/build_engine_android.sh"
pin () { sed -n "s/^$1=\"\(.*\)\".*/\1/p" "$SCRIPT" | head -1; }
RAPFI_COMMIT="$(pin RAPFI_COMMIT)"
RAPFI_PATCHES="$(pin RAPFI_PATCHES)"
PATCH_SET="$(pin PATCH_SET)"
ZSTD_VERSION="$(pin ZSTD_VERSION)"
ZSTD_SHA256="$(pin ZSTD_SHA256)"
SOURCE_SHA="$(sed -n 's/^source *: .*브랜치 android = \([0-9a-f]\{7,40\}\).*/\1/p' "$ROOT/app/src/main/jniLibs/ENGINE_VERSION.txt")"
for v in RAPFI_COMMIT RAPFI_PATCHES PATCH_SET ZSTD_VERSION ZSTD_SHA256 SOURCE_SHA; do
  [ -n "${!v}" ] || { echo "::error::$v not found (build script or ENGINE_VERSION.txt changed shape)"; exit 1; }
done

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
git init -q "$WORK/src"
cd "$WORK/src"
git config core.autocrlf false
# git fetch starts a detached maintenance run that can still be writing packs when the trap removes $WORK.
git config maintenance.auto false
git config gc.auto 0
git fetch -q --depth 1 https://github.com/dhbloo/rapfi.git "$RAPFI_COMMIT"
git -c advice.detachedHead=false checkout -q FETCH_HEAD
python3 "$ROOT/tools/android_cmake_patch.py" > /dev/null
for p in $RAPFI_PATCHES; do
  git apply "$ROOT/tools/patches/$PATCH_SET/$p" || { echo "::error::$p does not apply"; exit 1; }
done
# zstd is linked in, so it belongs to the corresponding source too. -f: an ignore rule must not hide a file.
curl -fsSL -o "$WORK/zstd.tar.gz" "https://github.com/facebook/zstd/releases/download/v$ZSTD_VERSION/zstd-$ZSTD_VERSION.tar.gz"
echo "$ZSTD_SHA256  $WORK/zstd.tar.gz" | sha256sum -c --quiet -
tar -xzf "$WORK/zstd.tar.gz" -C Rapfi/external/zstd --strip-components=1 "zstd-$ZSTD_VERSION/lib" "zstd-$ZSTD_VERSION/LICENSE"
git add -A
git add -f Rapfi/external/zstd
built_tree="$(git write-tree)"

git fetch -q https://github.com/lowqen/rapfi.git android
published="$(git rev-parse --verify -q "$SOURCE_SHA^{commit}" 2>/dev/null || true)"
[ -n "$published" ] || git fetch -q https://github.com/lowqen/rapfi.git "$SOURCE_SHA"
published="$(git rev-parse --verify "$SOURCE_SHA^{commit}")"
git merge-base --is-ancestor "$published" FETCH_HEAD 2>/dev/null \
  || echo "::warning::$SOURCE_SHA is not on lowqen/rapfi android"

fail=0
if ! git diff --quiet "$built_tree" "$published" -- . ':(exclude)android'; then
  echo "::error::lowqen/rapfi $SOURCE_SHA differs from what tools/build_engine_android.sh compiles:"
  git diff --stat "$built_tree" "$published" -- . ':(exclude)android'
  git diff "$built_tree" "$published" -- . ':(exclude)android' | head -80
  fail=1
fi
if ! git show "$published:android/rapfi-dotprod.profdata" | cmp -s - "$ROOT/tools/pgo/rapfi-dotprod.profdata"; then
  echo "::error::android/rapfi-dotprod.profdata at $SOURCE_SHA is not tools/pgo/rapfi-dotprod.profdata"
  fail=1
fi
[ "$fail" = 0 ] && echo "OK: lowqen/rapfi $SOURCE_SHA = upstream ${RAPFI_COMMIT:0:8} + Android CMake + $(wc -w <<< "$RAPFI_PATCHES") patches, same profile"
exit "$fail"
