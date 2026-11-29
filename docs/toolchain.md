# 도구 버전표

CI 와 빌드가 쓰는 도구는 전부 버전을 고정한다. 저절로 바뀌는 도구가 하나라도 있으면 같은 커밋이 날마다 다르게 빌드되고, 엔진 재현성 검사(바이트 비교)와 스크린샷 골든(픽셀 비교)이 의미를 잃는다. 고정한 버전은 아래 세 가지 방법으로 최신을 따라간다.

| 누가 | 무엇을 | 언제 |
|---|---|---|
| Dependabot (`.github/dependabot.yml`) | Gradle(버전 카탈로그 · wrapper) · GitHub Actions · pip(`tools/requirements-engine.txt`) | 매주 월요일 06:00 KST, PR |
| 월간 점검 (`toolchain-watch.yml`) | 아래 표에서 "월간 점검"으로 적은 것 | 매월 2일 06:00 KST, 새 버전이 있으면 `toolchain` 이슈 하나를 열거나 고친다 |
| 주간 카나리 (`latest-canary.yml`) | `ubuntu-latest` + 최신 Temurin(데몬 포함)으로 단위 테스트 · 디버그 · 릴리스 빌드 | 매주 월요일 07:30 KST, 실패하면 `canary` 이슈 |

카나리가 통과하면 다음 러너 · JDK 올리기는 안전하다는 뜻이다. 카나리는 스크린샷과 엔진을 빼고 돈다(러너가 바뀌면 글꼴 래스터라이저가, 컴파일러가 바뀌면 엔진 바이트가 늘 달라진다).

## 버전표

| 도구 | 버전 | 고정 위치 | 갱신 |
|---|---|---|---|
| x86 러너 | Ubuntu 26.04 | 워크플로 `runs-on: ubuntu-26.04` | 월간 점검 |
| ARM 러너 | Ubuntu 26.04 | `arm-bench.yml` `runs-on: ubuntu-26.04-arm` | 월간 점검 |
| JDK (setup-java) | Temurin 27 | 워크플로 `java-version: '27'` (5곳) | 월간 점검 · 카나리 |
| JDK (Gradle 데몬) | Temurin 27 | `gradle/gradle-daemon-jvm.properties` | 월간 점검 · 카나리 |
| Gradle | 9.9.3 | `gradle/wrapper/gradle-wrapper.properties` | Dependabot |
| AGP · Kotlin · KSP · 라이브러리 | — | `gradle/libs.versions.toml` | Dependabot (아래 예외) |
| androidx lifecycle · activity | 2.11.1 · 1.13.0 | `gradle/libs.versions.toml` | 월간 점검 (Dependabot 이 못 봄) |
| compileSdk | 37.2 | `app/build.gradle.kts` (`minorApiLevel`) | 월간 점검 |
| GitHub Actions | 커밋 SHA | 워크플로 `uses:` | Dependabot |
| Python (engine-repro) | 3.15.2 | `engine-repro.yml` `python-version` | 월간 점검 |
| CMake · Ninja (엔진 빌드) | 4.4.5 · 1.13.2 | `tools/requirements-engine.txt` | Dependabot (pip) |
| Android NDK (엔진 탑재본) | r30 (30.0.16248370, LTS) | `tools/build_engine_android.sh` `NDK_REV` · `NDK_SHA1` | 월간 점검 — 올릴 때 엔진 재빌드 · 폰 PGO 재학습 |
| LLVM clang · lld (arm-bench) | 21 (Ubuntu 패키지) | `arm-bench.yml` `LLVM_MAJOR` | 월간 점검 — 최신 LLVM 이 아니라 탑재 엔진을 빌드한 NDK clang 의 메이저(`ENGINE_VERSION.txt` 의 `ndk` 줄)와 같아야 한다. NDK 를 올리면 같이 올린다 |
| Node.js (arm-bench 하네스) | 26 | `arm-bench.yml` `node-version` | 월간 점검 (LTS 메이저) |
| apksigner (릴리스 서명 검사) | 러너의 최신 build-tools | `release.yml` | 고정 안 함 — 검증 전용이라 최신이 낫다 |

## Dependabot 이 못 보는 androidx 라이브러리

Dependabot 의 cooldown 필터는 릴리스 날짜를 모르는 버전을 걸러낸다. Google Maven 에서는 가장 최근 버전의 날짜만 알 수 있어서, 최신판이 알파 · 베타인 라이브러리는 안정판이 나와도 "No update possible" 로 끝난다. lifecycle 2.8.7 · activity-compose 1.9.3 이 최초 커밋부터 2026-11 까지 그대로였던 이유다(Dependabot Updates run 45069956640). 월간 점검이 이 둘을 따로 본다. 다른 androidx 라이브러리가 같은 이유로 멈춰 있으면 `.github/scripts/toolchain_watch.py` 의 `ROWS` 에 더한다.

## 올리는 절차

1. 도구 하나당 PR 하나. 이슈의 표가 무엇이 뒤처졌는지 말한다.
2. 위 표의 고정 위치를 고치고 이 표의 버전도 같이 고친다.
3. PR 의 CI(build · screenshots)가 통과하면 병합한다. 엔진 쪽(Python · CMake · NDK)은 `engine-repro` 를, LLVM 은 `arm-bench`(mode=bench)를 그 브랜치에서 수동으로 돌려 확인한다.
4. NDK 는 따로다. 탑재 `.so` 의 바이트가 바뀌므로 엔진을 다시 빌드하고, 폰에서 PGO 프로필을 다시 뜨고, BENCH 해시 · 속도를 폰에서 다시 잰다(`tools/build_engine_android.sh` 머리 주석).
