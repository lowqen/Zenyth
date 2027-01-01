#!/usr/bin/env bash
#
# Rapfi -> arm64-v8a 온디바이스 엔진 빌드 (Zenyth E0).
#
# 이 스크립트가 만드는 것:
#   app/src/main/jniLibs/arm64-v8a/libengine.so          (탑재본, 기본 NEON — 모든 arm64)
#   app/src/main/jniLibs/arm64-v8a/libengine_dotprod.so  (탑재본, ARMv8.2+ — 앱이 런타임에 고른다)
#   app/src/main/assets/engine/*                  (가중치 4종 + 클래식 모델)
#   bench/                                        (폰에서 BENCH 대조할 묶음)
#
# 리눅스 x86_64 빌드 머신에서 통째로 실행한다. 이 저장소에 두는 이유는
# jniLibs/ENGINE_VERSION.txt 가 "이 바이너리가 어떻게 나왔는가"를 여기로
# 가리키기 때문이다 — 커밋된 바이너리의 출처가 없으면 재현할 수 없다.
#
set -euo pipefail

# 소스 고정. upstream HEAD 를 받으면 같은 스크립트가 날마다 다른 엔진을 만들고, 탑재본의
# BENCH 해시(9557e5ec)와 Zenyth Web 분석 엔진의 패치 기준(6d448614)이 말없이 어긋난다. 올릴 때는 이 두 줄과
# PATCH_SET 을 바꾸고 [6/7] · [7/7] 의 해시를 새로 확인한다(docs/engineering-notes.md §1).
# upstream 이 0.45.3 릴리스 커밋을 다시 만들어 6d448614 는 이제 어느 브랜치에도 없다. 3e4856ad 는 트리 해시까지 같은 커밋이다.
RAPFI_COMMIT="3e4856ad2b1cc0db83ebcff4e0c29fe971b232f8"     # dhbloo/rapfi 0.45.3 (2026-12-30)
NETWORKS_COMMIT="7eeb19b55219a48138756293f92211a1539bab4d"  # dhbloo/rapfi-networks (Networks 서브모듈)

# 패치 — tools/patches/6d448614/ 아래, 적는 순서대로 [4/7] 의 안드로이드 패치 뒤에 git apply 한다.
# 모두 결과 불변(BENCH 해시 = 패치 없는 upstream)이어야 하고, 하나라도 안 맞으면 [4/7] 에서 멈춘다.
#   k1-neon-vqdmulh.patch : 누산기 dwconv 의 mulhi(w, 4f) 를 NEON 에서 sqdmulh(w, 2f) 1명령으로 (비트 동일)
#   k2-neon-starblock-multi.patch : 값 헤드 starBlock 의 가중치를 입력 4개에 재사용. upstream 의 AVX512-VNNI 판을 NEON DotProd 로 (비트 동일)
#   a4-policy-cache.patch : 같은 국면의 정책 출력을 스레드별 2^12 표로 재사용 (결과 불변)
#   p2-2-keep-evaluators-on-rebuild.patch : 스레드 수를 바꿔도 평가기를 넘겨 가중치를 다시 읽지 않는다 (결과 불변)
#   p4-1-periodic-node-stats.patch : 탐색 중 0.5초마다 INFO TOTALNODES · TOTALTIME · SPEED (출력만)
#   db-keep-1387d113.patch : DB 코드를 1387d113 + db1 · db2 · db4 · db5 · db6 그대로 둔다(원자적 저장 · 뒤에서 저장 · 압축 표 · 저널)
#   zdb-storage.patch : ZDB 저장소. 이름이 *.zdb 인 파일만 새 형식이고 나머지는 yixindb 그대로 · YXEXPORTDATABASE
# a4 부터 다섯은 lowqen/Zenyth-web tools/patches/6d448614/ 과 바이트까지 같다.
# 옛 k7(코드북 프리페치)은 upstream 이 같은 자리에서 하므로 뺐다. tools/patches/ 바로 아래의 파일은 옛 바탕(3c94c2a9)의 것이다.
RAPFI_PATCHES="k1-neon-vqdmulh.patch k2-neon-starblock-multi.patch a4-policy-cache.patch p2-2-keep-evaluators-on-rebuild.patch p4-1-periodic-node-stats.patch db-keep-1387d113.patch zdb-storage.patch"
PATCH_SET="6d448614"
TOOLS_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PATCH_DIR="$TOOLS_DIR/patches/$PATCH_SET"

# zstd — ZDB 저장소가 쓴다(BSD-3-Clause). 릴리스의 lib/ 만 해시를 맞춰 넣는다.
ZSTD_VERSION="1.6.0"
ZSTD_SHA256="2ba599ae2a257976278e7e71e998433a387bfd18aa7b78678229fd5d84f5e9b8"

# K6 PGO — tools/pgo/rapfi-<변형>.profdata 는 위 커밋 + 위 패치로 만든 계측 빌드를 갤럭시 A16 에서
# tools/pgo/train.sh 로 돌려 모은 프로필이다(BENCH 국면은 일부러 빼서 측정과 학습을 가른다). 결과 불변 —
# 코드 배치 · 인라이닝만 바뀌므로 BENCH 해시는 그대로이고, 폰 dotprod +1.9%(옛 바탕 3c94c2a9 에서는 +3%).
#   PGO_MODE=use      (기본) 프로필로 최적화 빌드
#   PGO_MODE=generate 계측 빌드 — 소스 · 패치 · NDK 를 올렸을 때 프로필을 새로 뜨는 용도. 탑재하지 말 것
#   PGO_MODE=off      프로필 없이(이전 방식)
# PGO_TARGETS 는 폰에서 이득을 확인한 변형만 적는다. neon 은 같은 방법으로 +0.2%(잡음)라 뺐다
# (docs/engineering-notes.md §1 K6). generate 는 변형을 가리지 않는다.
PGO_MODE="${PGO_MODE:-use}"
#
# 소스 · 패치 · NDK 를 올리면 프로필이 맞지 않는다: 비워 두고("") 빌드한 뒤, 폰에서 다시 뜨면 "dotprod" 로 되돌린다.
# 비어 있으면 PGO_RAW_DIR 를 줘도 프로필만 합쳐지고 엔진은 PGO 없이 나온다(실패하지 않는다).
PGO_TARGETS="dotprod"
PGO_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/pgo"
# PGO_RAW_DIR=<폴더> 면 [2/7] 뒤에 그 폴더의 *.profraw 를 이 NDK 의 llvm-profdata 로 합쳐
# $PGO_DIR/rapfi-dotprod.profdata 를 새로 쓴다. 폰에서 모은 프로필을 그 NDK 의 도구로 합쳐야
# 형식이 맞는다(.github/workflows/engine-build.yml 이 이 경로를 쓴다).
PGO_RAW_DIR="${PGO_RAW_DIR:-}"

# NDK 고정 — 판과 SHA-1(Android SDK 저장소 repository2-3.xml 의 ndk;30.0.16248370 linux 아카이브).
# 올리면 탑재 .so 의 바이트가 바뀐다: 엔진 재빌드 · 폰 PGO 재학습 · BENCH 재확인(docs/toolchain.md).
NDK_REV="r30"
NDK_SHA1="5107f898313790e449e87eee2183d9a20602dee9"

echo ">>> [1/7] 시스템 도구"
sudo apt-get update -qq
sudo apt-get install -y unzip ccache file
pip install -q -r "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/requirements-engine.txt"

echo ">>> [2/7] Android NDK $NDK_REV"
cd "$HOME"
if [ ! -d "$HOME/android-ndk-$NDK_REV" ]; then
  wget -q --show-progress "https://dl.google.com/android/repository/android-ndk-$NDK_REV-linux.zip"
  echo "$NDK_SHA1  android-ndk-$NDK_REV-linux.zip" | sha1sum -c - || { echo "NDK 아카이브의 SHA-1 이 다르다"; exit 1; }
  unzip -q "android-ndk-$NDK_REV-linux.zip" && rm -f "android-ndk-$NDK_REV-linux.zip"
fi
export ANDROID_NDK="$HOME/android-ndk-$NDK_REV"
export NDK_BIN="$ANDROID_NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
"$NDK_BIN/clang" --version | head -1

if [ -n "$PGO_RAW_DIR" ]; then
  ls "$PGO_RAW_DIR"/*.profraw > /dev/null || { echo "$PGO_RAW_DIR 에 .profraw 가 없다"; exit 1; }
  "$NDK_BIN/llvm-profdata" merge -o "$PGO_DIR/rapfi-dotprod.profdata" "$PGO_RAW_DIR"/*.profraw
  echo "OK: $(ls "$PGO_RAW_DIR"/*.profraw | wc -l) 개 .profraw -> $PGO_DIR/rapfi-dotprod.profdata"
fi

echo ">>> [3/7] Rapfi 소스 + 가중치(40MB)"
cd "$HOME"
rm -rf rapfi
git clone https://github.com/dhbloo/rapfi.git
cd rapfi
git checkout -q -b android "$RAPFI_COMMIT"
# 패치하기 **전** 커밋을 잡아 둔다. 아래에서 로컬 패치 커밋을 만든 뒤 rev-parse HEAD 를
# 찍으면 그건 dhbloo/rapfi 에 없는 커밋이라, ENGINE_VERSION.txt 의 upstream 필드가
# 사실과 달라진다(Zenyth Web W0 스파이크에서 이 값으로 클론하려다 발견했다).
UPSTREAM_COMMIT="$(git rev-parse HEAD)"
[ "$UPSTREAM_COMMIT" = "$RAPFI_COMMIT" ] || { echo "rapfi 가 $RAPFI_COMMIT 이 아니다: $UPSTREAM_COMMIT"; exit 1; }
git submodule update --init --depth 1 Networks
NETWORKS_HEAD="$(git -C Networks rev-parse HEAD)"
[ "$NETWORKS_HEAD" = "$NETWORKS_COMMIT" ] || {
  echo "Networks 가 $NETWORKS_COMMIT 이 아니다: $NETWORKS_HEAD (rapfi 커밋의 서브모듈 포인터가 바뀌었다)"; exit 1; }

echo ">>> [4/7] Android 호환 패치 (실패하면 여기서 멈춘다)"
python3 "$TOOLS_DIR/android_cmake_patch.py"
git commit -aqm "build: Android(arm64-v8a) 크로스 컴파일 지원

- bionic 은 pthread 를 libc 에 넣어 두어 libpthread 가 없다 -> Android 는 atomic 만 링크
- Android 는 nativeLibraryDir 의 lib*.so 만 exec 할 수 있다 -> 출력 이름을 libengine.so 로"

for patch in $RAPFI_PATCHES; do
  git apply --check "$PATCH_DIR/$patch" || { echo "PATCH FAILED: $patch"; exit 1; }
  git apply "$PATCH_DIR/$patch"
  git add -A && git commit -qm "perf: $patch"
  echo "OK: $patch"
done

curl -fsSL -o "$HOME/zstd.tar.gz" "https://github.com/facebook/zstd/releases/download/v$ZSTD_VERSION/zstd-$ZSTD_VERSION.tar.gz"
echo "$ZSTD_SHA256  $HOME/zstd.tar.gz" | sha256sum -c - || { echo "zstd 아카이브의 SHA-256 이 다르다"; exit 1; }
tar -xzf "$HOME/zstd.tar.gz" -C Rapfi/external/zstd --strip-components=1 "zstd-$ZSTD_VERSION/lib" "zstd-$ZSTD_VERSION/LICENSE"

echo ">>> [5/7] 빌드 (NEON / DotProd)"
cd "$HOME/rapfi/Rapfi"
build_target () {
  local name=$1 dotprod=$2 pgo="" mode="$PGO_MODE"
  [ "$mode" = use ] && [[ " $PGO_TARGETS " != *" $name "* ]] && mode=off
  case "$mode" in
    # LTO 라 링크 단계에도 같은 플래그가 있어야 프로필이 먹는다.
    use)      pgo="-fprofile-use=$PGO_DIR/rapfi-$name.profdata -Wno-profile-instr-unprofiled"
              [ -f "$PGO_DIR/rapfi-$name.profdata" ] || { echo "프로필 없음: $PGO_DIR/rapfi-$name.profdata"; exit 1; } ;;
    generate) pgo="-fprofile-generate" ;;
    off)      ;;
    *)        echo "PGO_MODE 는 use|generate|off: $PGO_MODE"; exit 1 ;;
  esac
  echo "--- build: $name (DotProd=$dotprod, LTO=ON, PGO=$mode) ---"
  cmake -S . -B "build-$name" -G Ninja \
    -DCMAKE_TOOLCHAIN_FILE="$ANDROID_NDK/build/cmake/android.toolchain.cmake" \
    -DCMAKE_C_COMPILER_LAUNCHER=ccache \
    -DCMAKE_CXX_COMPILER_LAUNCHER=ccache \
    -DANDROID_ABI=arm64-v8a \
    -DANDROID_PLATFORM=android-26 \
    -DANDROID_STL=c++_static \
    -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON \
    -DCMAKE_BUILD_TYPE=Release \
    -DUSE_NEON=ON -DUSE_NEON_DOTPROD="$dotprod" \
    -DNO_COMMAND_MODULES=ON \
    -DENABLE_LTO=ON \
    -DCMAKE_CXX_FLAGS="$pgo" -DCMAKE_EXE_LINKER_FLAGS="$pgo"
  cmake --build "build-$name" -j"$(nproc)"
  [ "$PGO_MODE" = generate ] || "$NDK_BIN/llvm-strip" --strip-all "build-$name/libengine.so"
}
build_target neon    OFF   # 전 arm64 기기 안전 - 1차 탑재본
build_target dotprod ON    # ARMv8.2+ 전용 - 구형 기기에서는 SIGILL, 런타임 선택 필요

echo ">>> [6/7] 검증 게이트 - 조용한 저성능 빌드를 여기서 잡는다"
# 두 옵션 다 조용히 무시되는 경로가 있다: 크로스 컴파일이면 SIMD 자동감지가
# 꺼지고, ENABLE_LTO=ON 은 check_ipo_supported 실패 시 경고만 찍고 넘어간다.
# 둘 다 "빌드 성공, 바이너리는 느림"으로 끝나므로 여기서 실패시킨다.
verify () {
  local name=$1 march=$2 so="build-$1/libengine.so" nj="build-$1/build.ninja" fail=0
  echo "--- verify: $name ---"
  if ! file "$so" | grep -q "ARM aarch64"; then
    echo "  X aarch64 바이너리가 아님: $(file -b "$so")"; fail=1
  fi
  if "$NDK_BIN/llvm-readelf" -d "$so" | grep -q "libc++_shared"; then
    echo "  X libc++_shared 의존 - ANDROID_STL=c++_static 이 안 먹었다"; fail=1
  fi
  if ! grep -q "^USE_NEON:BOOL=ON" "build-$name/CMakeCache.txt"; then
    echo "  X USE_NEON 이 OFF - 스칼라(simde) 빌드다"; fail=1
  fi
  if ! grep -q -- "$march" "$nj"; then
    echo "  X $march 플래그가 컴파일 명령에 없다"; fail=1
  fi
  if ! grep -q -- "-flto" "$nj"; then
    echo "  X LTO 미적용 - check_ipo_supported 가 실패했는데 경고만 찍고 넘어갔다"; fail=1
  fi
  if ! grep -q -- "-ffp-contract=off" "$nj"; then
    echo "  X -ffp-contract=off 없음 - 서버와 탐색 결과가 갈릴 수 있다"; fail=1
  fi
  if [ "$PGO_MODE" = use ] && [[ " $PGO_TARGETS " == *" $name "* ]] && ! grep -q -- "-fprofile-use=" "$nj"; then
    echo "  X -fprofile-use 가 컴파일 명령에 없다 - PGO 없는 빌드다"; fail=1
  fi
  local sdot
  sdot=$("$NDK_BIN/llvm-objdump" -d "$so" | grep -cE '[[:space:]]sdot[[:space:]]' || true)
  echo "  . sdot 명령 수: $sdot   (neon=0 정상 / dotprod>0 기대)"
  echo "  . 크기: $(stat -c%s "$so") bytes"
  "$NDK_BIN/llvm-readelf" -d "$so" | grep NEEDED | sed 's/^/  . /'
  if [ "$fail" -ne 0 ]; then echo "검증 실패: $name"; exit 1; fi
  echo "  OK $name"
}
verify neon    "armv8-a+simd"
verify dotprod "armv8.2-a+dotprod"

echo ">>> [7/7] 호스트 기준선(bench) + 패키징"
cd "$HOME/rapfi/Rapfi"
cmake -S . -B build-host -G Ninja -DCMAKE_BUILD_TYPE=Release \
      -DCMAKE_C_COMPILER_LAUNCHER=ccache -DCMAKE_CXX_COMPILER_LAUNCHER=ccache \
      -DNO_COMMAND_MODULES=ON -DENABLE_LTO=ON
cmake --build build-host -j"$(nproc)"

# 엔진은 cwd 에서 config.toml 과 가중치를 찾는다(--config 인자가 없는 빌드).
# 이 config 는 default_thread_num = 1 이라 bench 가 결정적이다 - 폰과 대조하려면
# 스레드 수를 건드리지 말 것.
mkdir -p "$HOME/rapfi-run" && cd "$HOME/rapfi-run"
cp "$HOME/rapfi/Networks/config-example/config.toml" .
cp "$HOME/rapfi/Networks/mix9svq/"*.bin.lz4 .
cp "$HOME/rapfi/Networks/classical/model210901.bin" .
printf 'BENCH\nEND\n' | "$HOME/rapfi/Rapfi/build-host/pbrain-rapfi" > bench-host.txt 2>&1 || true
grep -E "Total Time|Nodes|Nodes/s|Hash:" bench-host.txt | sed 's/^/  host | /'
HOST_HASH=$(grep -oE "Hash: [0-9a-f]+" bench-host.txt | tail -1 || echo "Hash: ?")

OUT="$HOME/zenyth-engine"
rm -rf "$OUT"; mkdir -p "$OUT/jniLibs/arm64-v8a" "$OUT/assets/engine" "$OUT/bench"

cp "$HOME/rapfi/Rapfi/build-neon/libengine.so"    "$OUT/jniLibs/arm64-v8a/libengine.so"
# dotprod 판도 탑재한다(R1). 패키지 관리자는 lib*.so 만 추출하므로 이 이름이어야 하고, 앱의
# LocalEngineInstaller 가 asimddp 를 보고 고른다 — 못 쓰는 기기에서는 SIGILL 뒤 NEON 으로 물러난다.
cp "$HOME/rapfi/Rapfi/build-dotprod/libengine.so" "$OUT/jniLibs/arm64-v8a/libengine_dotprod.so"

# 앱 에셋: 가중치 4종 + 서버와 같은 클래식 모델
cp "$HOME/rapfi/Networks/mix9svq/"*.bin.lz4         "$OUT/assets/engine/"
cp "$HOME/rapfi/Networks/classical/model220723.bin" "$OUT/assets/engine/"

# 폰 검증 묶음 - 호스트와 '같은' config/가중치여야 대조가 성립한다
cp "$HOME/rapfi-run/config.toml" "$HOME/rapfi-run/"*.bin.lz4 \
   "$HOME/rapfi-run/model210901.bin" "$HOME/rapfi-run/bench-host.txt" "$OUT/bench/"
cp "$HOME/rapfi/Rapfi/build-neon/libengine.so"    "$OUT/bench/libengine.so"
cp "$HOME/rapfi/Rapfi/build-dotprod/libengine.so" "$OUT/bench/libengine_dotprod.so"

cat > "$OUT/jniLibs/ENGINE_VERSION.txt" <<EOF
engine     : Rapfi on-device (arm64-v8a)
upstream   : $UPSTREAM_COMMIT  (dhbloo/rapfi, 패치 전)
patched    : $(git -C "$HOME/rapfi" rev-parse HEAD)  (= 위 커밋 + 안드로이드 빌드 패치 + RAPFI_PATCHES. 이 저장소 밖에는 없다)
networks   : $(git -C "$HOME/rapfi/Networks" rev-parse HEAD)
ndk        : $NDK_REV ($("$NDK_BIN/clang" --version | head -1))
abi        : arm64-v8a / android-26 / c++_static / 16KB-page ready
cmake opts : -DUSE_NEON=ON -DUSE_NEON_DOTPROD=OFF|ON -DNO_COMMAND_MODULES=ON -DENABLE_LTO=ON -DCMAKE_BUILD_TYPE=Release
binaries   : libengine.so (NEON, armv8-a+simd) / libengine_dotprod.so (armv8.2-a+dotprod)
size       : $(stat -c%s "$OUT/jniLibs/arm64-v8a/libengine.so") / $(stat -c%s "$OUT/jniLibs/arm64-v8a/libengine_dotprod.so") bytes (stripped)
built_at   : $(date -u +%Y-%m-%dT%H:%M:%SZ)
bench(host): $HOST_HASH  <- 폰의 BENCH Hash 가 이 값과 같아야 한다
patches    : ${RAPFI_PATCHES:-없음}  (tools/patches/$PATCH_SET/)
zstd       : $ZSTD_VERSION
pgo        : ${PGO_MODE} · ${PGO_TARGETS:-없음}  (tools/pgo/rapfi-<변형>.profdata)
build_by   : Zenyth/tools/build_engine_android.sh
EOF
cat "$OUT/jniLibs/ENGINE_VERSION.txt"

cd "$HOME" && tar czf zenyth-engine.tar.gz -C "$HOME" zenyth-engine
echo "=========================================================="
echo "완료: $HOME/zenyth-engine.tar.gz  ($(du -h zenyth-engine.tar.gz | cut -f1))"
echo "=========================================================="
