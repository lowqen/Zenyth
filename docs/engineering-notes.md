# 개발 기록 — 결정과 측정

2026-10 까지의 계획서 여덟 개(엔진 고도화 · UI 개편 1 · 2차 · 리팩토링 · 보안 · 연구 탭 · 온보딩 · Zenyth Web 역이식)를
압축한 것이다. 모두 완료됐고, 남긴 것은 **코드 주석이 근거로 가리키는 결정 · 측정 · 「하지 않은 것」** 뿐이다.
단계별 진행 기록 원문은 git 이력에 있다(`git log -- docs/`, 2026-11-01 정리 이전).

주석의 `§N ID` 는 이 문서의 절 번호와 그 절 안의 ID 다(예: `§1 D4` = 엔진 절의 D4).

---

## §1. 엔진 — 온디바이스 Rapfi 고도화 (2026-10-12 ~ 10-27)

기준 기기 갤럭시 A16. 기준 upstream `dhbloo/rapfi@3c94c2a9`, Networks `e32ad77a`. **BENCH 해시 `e240ab16` 은 모든 탑재
변경 뒤에도 그대로**다 — 앱의 분석은 PC · 서버와 같은 트리를 읽는다.

| ID | 내용 | 결과 |
|---|---|---|
| D0 | 실기 BENCH 기준선 | NEON · dotprod 모두 `e240ab16`, dotprod **+30%** nodes/s |
| D2 | simpleperf 시간 분해 | `Accumulator::move` ~50%, 노드당 L3 미스 ~220 — 코드북 메모리 대기가 1순위 |
| D3 | ARM CI `arm-bench.yml` | `ubuntu-24.04-arm`(Neoverse N2): 해시 게이트 · 같은 트리 속도 · SPRT. 코어 고정 · ASLR 끄기 뒤 A/A 바닥 ±1% |
| D4 | 스레드 1 ~ 4 × 지속 성능 | 당시 「기본 3」으로 판정 → R3 에서 「코어 전부」로 바뀜 |
| D4+ | 4 · 6 · 8 스레드 단기 피크 | 8 스레드 ×1.58(4 대비) |
| D5 | 엔진 메모리(RSS/PSS) | 상주 ≈ **해시 + ~95 MB**(8 스레드, 렌주 가중치 둘), 시작 즉시 잡힘. 해시 64 · 256 · 512 MB → 157 · 353 · 605 MB |
| R1 | dotprod 런타임 선택 | SIGILL 이면 NEON 으로 후퇴(`EngineVariantSelectorTest`), 실기에서 `libengine_dotprod.so` 확인 |
| R2 | 기동 예열 | **취소** — 엔진 기동 ~0.65 s(프로세스 377 ms + 가중치 280 ms) 중 아낄 몫이 첫 분석 한 번 0.28 s 뿐인데 분석 상태 기계를 건드려야 한다 |
| R3 | 기기 계층 기본값 | 스레드 = 코어 전부(최대 8), 해시 = 램 계층 64 · 128 · 256 · 512 MB. A16 = 8 스레드 · 256 MB. 작은 코어도 노드를 보탠다 |
| R4 | Zenyth Web P2-2 · P4-1 이식 | 스레드 수를 바꿔도 가중치 재적재 없음, 0.5 s 마다 `INFO TOTALNODES · TOTALTIME · SPEED`(앱 파서가 읽음) |
| K1 | 정확한 `vqdmulh` | 결과 불변, dotprod +7.6% · NEON +7.9% — 탑재 |
| K2 | A3 starBlock 배치 → NEON DotProd | 결과 불변, dotprod +7.9% — 탑재(NEON 은 −11.7% 라 제외) |
| K3 | A4 정책 결과 캐시 | 결과 불변, +3.1%(8 코어 부하에서도 +5 ~ 13%) — 탑재 |
| K4 | 큰 페이지 | **취소** — 안드로이드 커널 THP 가 `never` |
| K5 | i8mm `smmla` | **불채택** — 이득 1% 미만(하네스 바닥 이하). 패치는 `tools/patches/` 에 남김(탑재 목록 밖) |
| K6 | 네이티브 PGO | dotprod +3.0% — 탑재. NEON +0.2% — 불채택. 프로필은 `tools/pgo/` |
| K7 | 코드북 프리페치 앞당기기 | +1.3% — R4 와 함께 탑재. 행 재정렬 · 코드북 압축은 취소 |
| T1 | 발열 거버너 | MODERATE 절반(최소 2) · SEVERE 이상 1 · 절전 2 스레드, 저장값은 그대로. 상단 칩 「🌡 N」 |
| T2 | FGS | Android 14+ `specialUse`, 팩 빌드 `onTimeout` |
| T3 | 메모리 계층 | 메모리 부족 종료 뒤 해시 한 단계 낮춤 · 배경으로 갈 때 DB 저장 · DB 크기 경고 |
| T4 | PhantomProcessKiller · cpuset | 배경 8 스레드 15분 — 생존, `/foreground`, 대응 불필요 |
| T6 | 쉬는 엔진 자동 종료 | 배경 3분 · 탐색 중 아님 → 정상 종료, 돌아오면 다시 연결 |

**누적 효과(계획 전 대비).** 앱 국면 1 스레드 ×1.35, 앱 기본 설정 NPS ×1.74.

**판정 규칙.** 결과 불변 변경은 해시 일치 + 같은 트리 속도 이득이 두 런 연속 A/A 바닥(±1%)을 넘어야 한다 — ARM CI 로
1.5% 미만 효과는 판정하지 않는다. 트리를 바꾸는 변경은 SPRT 하나로. ISA 마다 속도가 다른 변경은 실제 ARM 에서 판정.
폰 측정은 식힌 뒤 · 코어 군 고정 · 순서 번갈음.

**하지 않는 것.** JNI 전환 · 탐색 매개변수 튜닝 · TT 구조 재설계 · MCTS · 출력 빈도 조절(병목 아님) · 스레드 수별 Elo
기준선(ARM 러너 4코어는 8코어 폰을 대변하지 못함).

---

## §2. UI 개편 — Mornye 벤치마크 (P0 ~ P5 2026-10-27 ~ 29, M1 ~ M7 2026-10-29)

Mornye(GPL-3.0, Flutter)의 코드는 옮기지 않았다. 구조(토큰 한 곳 · 감속 모드 게이트 · 연결 그룹 · 절제된 햅틱)와
화면의 모양 · 치수 · 색의 관계만 보고 Compose 로 새로 만들었다.

**경계 — 개편이 손대지 않은 것.** `data/**` · `domain/**` · `core/model/**` · `jniLibs/**`, ViewModel 공개 API,
`drawBoard`(화면과 PNG 내보내기가 같은 함수), 탭 좌표 매핑, 값의 색 `TagPalette`, `Color.kt` 램프(Zenyth Web
`tokens.golden.json` 909값과 묶임 — 역할 배정만 바꿀 수 있다), `settings.txt` 키. 판 주변에는 상시 도는 애니메이션 ·
블러 · 셰이더를 두지 않는다(분석 중 엔진이 코어 전부를 쓴다).

| ID | 결정 |
|---|---|
| D1 | 다이내믹 컬러는 크롬 톤만, 기본 꺼짐. 벽지 hue 는 `Ink`/`Neutral` 저채도 램프에만 |
| D2 | 블러 · 유리 없음. 불투명 틴트만 |
| D3 | 하단 탭 6개 유지, 가로/넓은 화면은 `NavigationRail` |
| D4 | 테마 시스템 · 라이트 · 다크 3상태 + AMOLED |
| D5 | Zenyth Web 과는 색 램프 · 토큰 값만 계속 일치, 시트 · 레일 · 햅틱은 안드로이드 고유 |
| D6 | 「미끄러지지 않는다 · 200 ms 이하」는 **판 영역 규칙**으로 좁히고, 크롬(시트 · 툴바 · 내비)은 스프링 허용. 감속 모드면 전부 현행 값 |
| E1 ~ E6 | (2차) 바탕을 살짝 차가운 흰색으로 · 카드 테두리 제거 · 설정은 목록 → 하위 화면 · 미니 분석 바 · 보드 시트 나무색 · 크기가 다른 툴바 버튼 그룹 |

**P0 — 스크린샷 골든.** Roborazzi + Robolectric(native graphics, SDK 35, `ko-rKR`, 420dp xhdpi). Gradle 플러그인 없이
`-Pscreenshots=record|verify|compare`. `screenshots.yml` 이 push 마다 verify, 수동 실행으로 record.
골든은 **CI 러너에서만 유효**(로컬 폰트 래스터가 다르다). 배운 것: 골든은 Gradle 입력이 아니라서 스크린샷 모드에서는
캐시를 꺼야 한다 — verify 녹색이면 로그에 `testDebugUnitTest FROM-CACHE` 가 없는지 본다. 토큰(`ZenythTokens`)은 값 불변
(`TokensTest`), 대비는 `ThemeContrastTest` 가 지킨다(새 스킴은 이 시험을 통과해야 들어온다).

---

## §3. 리팩토링 · 성능 · 위생 (Phase 0 ~ 7, 2026-10-29 ~ 31)

**규칙.** 화면 변화 0(골든 diff 0) · 기능 회귀 0 · 엔진은 바이너리 · 가중치 · 통신 · 엔진이 받는 값 어느 것도 바꾸지 않는다.

| 지표 | 시작 | 끝 |
|---|---|---|
| 릴리스 APK | 56.3 MB(v0.15.0) | **46.0 MB** |
| dex(압축 전) | 51.3 MB | **9.3 MB** |
| 엔진 줄당 ViewModel 할당 | 19,119 B | **4,323 B** |
| 분석 중 재구성/프레임 | 55.4 | **27.8** |
| 시계 틱 재구성/프레임 | 53.0 | **15.0** |
| 파서 / 집계기 할당 | 625 / 4,127 B/줄 | **120 / 628 B/줄** |

- **Phase 0 기준선.** `EngineStreams`(파서가 아는 모든 줄 모양) · `BoardFakes` · `BoardLiveScreenshotTest`(실제 화면 골든) ·
  `EngineIoBaselineTest`/`PerfBaseline` → `perf-baseline.yml`(`refactor/**` 브랜치 푸시와 수동 실행).
- **Phase 2 ~ 4.** 엔진 I/O 할당 축소, `BoardUiState` 슬라이스(`BoardSlices`), 재구성 범위 축소. 클립보드는
  `core/common/Clipboard.kt` 로 모아 넣는 내용 · 읽는 방식을 예전 API 와 같게.
- **Phase 7-1 R8.** `-dontoptimize -dontobfuscate`(안 쓰는 코드만 제거), 엔진 패키지(`data.engine` · `domain.engine`) 통째 보존.
  `build.yml` 이 푸시마다 릴리스를 빌드하고 APK 안의 엔진 파일 8개를 저장소 원본과 SHA-256 대조(`check_engine_files.py`).
- **Phase 7-5.** 화면 상태 사상을 `BoardUiMapper.kt` 로 이동(`BoardViewModel.kt` 1,025 → 759줄).
- **Phase 7-6.** 동결 사본 대조 시험을 `EngineIoGoldenTest`(파서 · 집계기 출력 해시 25개, `engine_io_golden.txt`)로 대체.

**하지 않은 것.** 판 정적 층 캐싱(아낄 몫 < 픽셀 변화 위험) · `analyze()` 를 Default 디스패처로(정지 → 최선수 두기 순서가
경합에 노출) · Baseline Profile(CI 에뮬레이터에서 7회 실패, 흔적 제거) · 시계 틱 주기 변경(엔진이 받는 남은 시간이 달라짐) ·
엔진 정지 경로의 `NonCancellable` 정리 · 가중치 40 MB 줄이기(오프라인 앱의 성격이 바뀜).

---

## §4. 보안 (2026-10-31)

계정 · 결제 · 서버 · 개인정보가 없고 소스가 공개다. 그래서 지키는 것은 **배포 경로**(진짜 APK)와 **입력 견고성**이다.

| ID | 무엇 | 처리 |
|---|---|---|
| S1 · S2 | Actions 를 움직이는 태그로 호출 · 서명과 빌드가 한 job | 커밋 SHA 고정, `release.yml` 을 세 job 으로 나눠 서명 키와 쓰기 토큰을 Gradle 빌드와 분리 |
| S3 | 태그 · `main` 보호 없음 | ruleset 셋(`main` 강제 push · 삭제 금지, `v*` 태그는 관리자만 생성 · 이동/삭제 금지) + `release` Environment(승인 필수). 서명 시크릿은 저장소 레벨 — `release.yml` 밖에서 `SIGNING_*` 를 쓰지 않는다 |
| S4 | Gradle 의존성 검증 | **보류** — S1 의 SHA 고정으로 대체 |
| S5 | 서명 키 단일 · 지문 미공개 | README 에 인증서 SHA-256 과 확인 방법 셋, 비상용 키 계보 절차(`publishing.md` §1-1, 실행은 필요할 때) |
| S6 | 커밋된 `libengine*.so` 의 출처 증명 없음 | `engine-repro.yml` 이 Linux NDK 로 재빌드해 대조. NEON 은 `.note.gnu.build-id` 20바이트 외 동일(`same_elf_but_build_id.py`), dotprod 는 PGO 프로필이 빌드 경로에 묶여 보고만 — 다음 엔진 재빌드 때 고정 경로에서 프로필을 뜨면 대조 가능 |
| S7 | 깨진 `%` 딥링크로 앱 종료 | 디코드 실패를 잡음 |
| S8 | Android 8 평문 HTTP 허용 | `network_security_config.xml` |
| S9 | 커리큘럼 내용 서명 | **보류** |
| S10 | 고른 파일 크기 상한 없음 | 상한 추가 |
| S11 | 서버 엔진 평문 TCP · 개인 tailnet IP 가 기본값 | 기본 주소 빈 칸, 빈 주소로는 시작 안 함, Tailscale · 사설망이 아닌 주소에 경고(`EndpointReach`), README 에 서버 쪽 안내 |
| S12 | 백업 규칙 없음 | `backup_rules.xml` · `data_extraction_rules.xml` 로 가중치 · 캐시 · 로그 제외 |
| S13 | 리포트를 `Android/data` 에 씀 | **유지** — 파일 관리자로 보는 편의 |
| S14 | 비공개 신고 창구 | `SECURITY.md` + GitHub private vulnerability reporting |
| S15 | 정적 분석 · 의존성 스캔 | **넣지 않음** — CodeQL · OSV 의 빌드 지연 · 소음에 비해 Dependabot(보안 업데이트 포함)으로 충분 |

**하지 않는 것.** 난독화(소스가 공개) · 루팅/에뮬레이터 탐지 · 서명 자가 검사(F-Droid 판을 망가뜨림) · 커리큘럼 인증서
피닝(Cloudflare 회전에 깨짐) · 서버 엔진 TLS · 엔진 명령 필터링(엔진 불가침, 피해 범위가 앱 샌드박스뿐).

---

## §5. 연구 탭 데이터 유도 · 형세 그래프 · 국면 카드 (R1 ~ R3, 2026-10-31)

RenjuNet 라이선스상 앱은 데이터를 받지도 싣지도 않는다 — 유도는 «사용자가 받은 파일을 고르게» 하는 데까지.

- **R1 국면 카드.** «둘 차례 · 수 · 마지막» 3칸 삭제, 기보 메뉴는 열기 · 저장 · 공유 · 이미지 4칸(형식 선택은 저장 · 공유 안).
  D8: 새 설치 기본 테마는 시스템을 따른다.
- **R2 데이터 유도.** 데이터 없이 오프닝 · 랭킹을 처음 열면 설치당 한 번 시트로 권하고, 큰 카드는 «나중에»로 얇은 배너까지
  접힌다. 수순 탭은 데이터를 쓰지 않으므로 아무것도 넣지 않는다(`GameDataPrompt`).
- **R3 형세 그래프.** 다시 그림(`EvalGraph`), 탭/끌어서 수 이동, 자리는 엔진 카드 아래.

---

## §6. 첫 실행 안내 — 온보딩 (O0 ~ O5, 2026-10-31)

Mornye 의 처음 설정 · 둘러보기를 기준으로 했지만 11화면은 많아 **최대 2화면**으로 줄였다(§0 개정).

- **처음 설정.** 1/2 환영(앱 마크 · 소개 · 기능 행 3, 왼쪽 위 언어 알약) → 2/2 알림 권한(마지막이라 «시작하기»).
  Android 12 이하는 알림 단계가 없어 환영 1화면. 화면 모드 · 기보 데이터 단계는 뺐다(이미 있는 자리에서 다룬다).
- **둘러보기(O3).** 자동으로 띄우지 않는다. 4쪽(보드 · 연구 · 정석 · 엔진), 설정 ▸ 정보 ▸ «둘러보기».
- 기존 사용자(업데이트)에게는 보이지 않는다. 엔진 자동 시작은 처음 설정이 끝날 때까지 미룬다.
  «새로워진 점» 창은 처음 설정 · 둘러보기가 모두 끝난 뒤에.
- 온보딩은 이미 있는 저장값(언어 · 테마 · 알림 권한)을 처음 한 번 묻는 창구일 뿐, 새 설정을 만들지 않는다.

---

## §7. Zenyth Web → 앱 역이식 (P1 ~ P8, 2026-10-11, v0.15.0)

웹에서 다듬은 디자인(«판이 주인공», 글자만의 값, 판 두 벌)과 기능(빠른 팩 파이프라인 `RifStreamParser` · `ZobristScanner` ·
`RenjuPack`, 정석 탭 · 공식 커리큘럼 연동)을 앱으로 되돌렸다. **앱만 가진 기능**(원격 엔진 · 도구 · 스왑2 · 시계 · 규칙 선택 ·
데스크톱 설정 전 항목)은 지우지 않고 접어 두거나 메뉴 뒤로 보냈다.

---

## §8. 정석 홈 — Zenyth Web 정석 확장 이식 (P5-1 ~ P5-4, 2026-12-06)

계획 · 단계 기록은 `docs/정석-홈-P5-계획.md`, 웹 쪽은 Zenyth-web `docs/정석-확장-계획.md`(P1 ~ P4). 웹 P1 의 정석 홈 ·
코스 페이지를 같은 구조로 옮겼다. 스튜디오 · 초안 검토 · 엔진 사실(P2 ~ P4)은 관리자 도구라 웹에만 둔다.

- **코스 선택 필드.** `kind` · `openings` · `side` · `updated`(schema 1 의 선택 필드). 파서는 웹 `cleanCurriculum` 규칙 —
  모르는 유형 · 모르거나 겹친 주형은 버리고 `problems` 에 까닭, 틀린 관점 · 날짜는 조용히 버림, 코스는 남는다. 그 밖의 모르는
  열쇠는 여전히 무시(`JosekiTest`). 비면 레슨에서 미룬다 — 주형은 주 변화 첫 세 수의 `Opening26.classify`, 관점은 학습자
  색의 다수.
- **목록 계산은 웹 그대로.** `core/joseki/CurriculumCatalog.kt` = 웹 `core/curriculum/catalog.ts`. 예상 시간은
  `ceil(2·레슨 + 도전/2)` 분. 다른 점 하나: 앱은 읽을 때 글을 한 언어로 접으므로 찾기도 앱 언어의 글에서만.
- **웹과 교차 확인.** 웹 `scripts/fixtures/curriculum.json` 사본(`app/src/test/resources/joseki/catalog-sample.json`)에서 웹이
  계산한 값을 `CurriculumCatalogTest` 에 적어 두었다. **웹 픽스처가 바뀌면 사본 · 기대값 · 스크린샷 골든을 같이 바꾼다.**
- **홈은 한 목록.** 머리 · 이어서 학습 · 보기 세그먼트 · 보기의 줄이 모두 한 `LazyColumn` — 머리째 스크롤된다. 학습 경로의
  세로선은 줄마다 `drawBehind` 로 목록 간격까지 그린다. 도감 타일은 Lazy 안이라 폭에 맞춘 고정 열(최소 68dp). 폰에서 주형을
  고르면 그 코스 줄로 `animateScrollToItem`(줄임 움직임이면 바로), 840dp 이상은 도감만 1040dp 까지 넓혀 두 칸.
- **상태.** `JosekiNav.homeView` · `opening` · `filter` — 코스의 ← 가 온 보기로 돌아온다. 찾기 글자만 화면에도
  (`rememberSaveable`). 링크 `?view=openings&opening=D4` · `?view=all` 은 `LessonLink.parse` 가 읽는다.
- **코스 페이지.** 머리(꼬리표 · 바닥 줄 · 시작/이어서/처음부터 + 진도 · 설명) → 레슨(번호 원 · ✓ · 최고 점수 · 다음 레슨
  테두리) → 관련 코스(셋) → 코스 정보 표. 웹은 좁으면 표를 걷지만 **앱은 레슨 아래에 둔다**(사용자 결정 — 주형 → 도감 길).
  840dp 이상은 본문 | 옆 칸 340dp. 관련 코스로 가면 `key(course.id)` 로 스크롤 · stagger 를 새로.
- **APK 사본.** 2026-12-06 `2026.12.06.5`(코스 4)로 맞췄다. 릴리스 전 `tools/sync_curriculum.sh`.
- **골든.** `JosekiHomeScreenshotTest` — 학습 경로 · 도감(D4) · 전체 코스(칩 하나) · 코스(밝게/어둡게 × 100/130%) + 넓은
  코스 한 장. 줄임 움직임으로 찍는다(stagger 가 중간에 잡히지 않게).
- **하지 않은 것.** 커리큘럼 글의 중국어(배포본에 `zh` 없음 — 영어로 물러남, 새 화면 글은 `tr(ko, en, zh)`), schema 2 ·
  코스 상한(100), 관리자 «커리큘럼 편집».
