package dev.gomoku.zenyth.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Tune
import dev.gomoku.zenyth.core.designsystem.component.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.gomoku.zenyth.BuildConfig
import dev.gomoku.zenyth.core.designsystem.component.ChoiceChips
import dev.gomoku.zenyth.core.designsystem.component.ConnectedGroup
import dev.gomoku.zenyth.core.designsystem.component.FieldRow
import dev.gomoku.zenyth.core.designsystem.component.Hint
import dev.gomoku.zenyth.core.designsystem.component.ZenythSwitch
import dev.gomoku.zenyth.core.designsystem.theme.RowTitleStyle
import dev.gomoku.zenyth.core.designsystem.theme.hapticsEnabled
import dev.gomoku.zenyth.core.designsystem.theme.stoneSound
import dev.gomoku.zenyth.core.designsystem.theme.themeFollowsSystem
import dev.gomoku.zenyth.core.designsystem.theme.wallpaperToneAvailable
import dev.gomoku.zenyth.core.i18n.AppLocales
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.EngineIdlePolicy
import dev.gomoku.zenyth.core.model.SettingCategory
import dev.gomoku.zenyth.core.model.SettingsFile
import dev.gomoku.zenyth.data.prefs.UiPrefs
import dev.gomoku.zenyth.domain.library.StartMode

/**
 * The settings as Mornye lays its own out: a first page of tiles
 * (`SettingsTiles.kt`), the settings themselves one level down, and the search
 * a page of its own behind the header's round key. The desktop's 67 entries are
 * one more page, offered in expert mode only.
 */
internal enum class SettingsPage {
    Root, Search, Design, General, Engine, Data, Desktop, About, Licenses, LicenseText;

    /** How far below the first page: which side a page comes in from. */
    val depth: Int
        get() = when (this) {
            Root -> 0
            Licenses -> 2
            LicenseText -> 3
            else -> 1
        }

    val title: String
        get() = when (this) {
            Root -> tr("설정", "Settings", "设置", "設定")
            Search -> tr("설정 검색", "Search settings", "搜索设置", "設定を検索")
            Design -> tr("디자인", "Design", "外观", "デザイン")
            General -> tr("일반", "General", "常规", "一般")
            Engine -> tr("엔진", "Engine", "引擎", "エンジン")
            Data -> tr("데이터", "Data", "数据", "データ")
            Desktop -> tr("PC 설정", "PC settings", "PC 设置", "PC の設定")
            About -> tr("정보", "About", "关于", "情報")
            Licenses, LicenseText -> tr("라이선스", "Licences", "许可证", "ライセンス")
        }

    val icon: ImageVector
        get() = when (this) {
            Root -> Icons.Outlined.Tune
            Search -> Icons.Filled.Search
            Design -> Icons.Outlined.Palette
            General -> Icons.Outlined.Tune
            Engine -> Icons.Outlined.Memory
            Data -> Icons.Outlined.Storage
            Desktop -> Icons.Outlined.Computer
            About -> Icons.Outlined.Info
            Licenses, LicenseText -> Icons.AutoMirrored.Outlined.Article
        }
}
/**
 * What a page can ask of the screen. Plain callbacks rather than the view
 * model, so the pages can be drawn for the screenshot tests; every one
 * defaults to nothing for the same reason.
 */
internal class SettingsActions(
    val onOpen: (SettingsPage) -> Unit = {},
    /** The design page at one of its two tabs. */
    val onDesign: (Int) -> Unit = {},
    val onQuery: (String) -> Unit = {},
    /** The search field takes the keyboard as its page opens; off in a screenshot. */
    val focusSearch: Boolean = false,
    val onValue: (id: String, raw: String) -> Unit = { _, _ -> },
    val onDark: (Boolean) -> Unit = {},
    val onPro: (Boolean) -> Unit = {},
    val onThreads: (Int) -> Unit = {},
    val onHash: (Int) -> Unit = {},
    val onDatabase: (Boolean) -> Unit = {},
    val onServerEnabled: (Boolean) -> Unit = {},
    val onLocalMode: (Boolean) -> Unit = {},
    val onEndpoint: (host: String, port: String) -> Unit = { _, _ -> },
    val onImport: (SettingsFile) -> Unit = {},
    val onExport: (SettingsFile) -> Unit = {},
    val onFolder: () -> Unit = {},
    val onResetAppearance: () -> Unit = {},
    val onExportDebugLog: () -> Unit = {},
    val onClearDebugLog: () -> Unit = {},
    val onReset: () -> Unit = {},
    val onRifBuild: () -> Unit = {},
    val onWhatsNew: () -> Unit = {},
    val onLicense: (String) -> Unit = {},
    /** The tour of the four tabs; null where nothing can show it (a screenshot). */
    val onTour: (() -> Unit)? = null,
)
/** One block of a page: the screen lays them in a list, a test in a column. */
internal class SettingsSection(val key: String, val content: @Composable () -> Unit)
private class SectionsBuilder {
    val sections = mutableListOf<SettingsSection>()
    fun section(key: String, content: @Composable () -> Unit) {
        sections += SettingsSection(key, content)
    }
}
/**
 * The blocks of [page]. [pro] is «고급 사용자 모드», [prefs] the app's own
 * settings (null only in a preview without them).
 */
internal fun settingsSections(
    page: SettingsPage,
    ui: SettingsUiState,
    actions: SettingsActions,
    pro: Boolean,
    prefs: UiPrefs?,
): List<SettingsSection> = SectionsBuilder().apply {
    when (page) {
        SettingsPage.Root -> rootSections(ui, actions, pro, prefs)
        SettingsPage.Search -> searchSections(ui, actions, pro)
        SettingsPage.Design -> designSections(ui, actions)
        SettingsPage.General -> generalSections(prefs)
        SettingsPage.Engine -> engineSections(ui, actions, pro, prefs)
        SettingsPage.Data -> dataSections(actions, prefs)
        SettingsPage.Desktop -> desktopSections(ui, actions)
        SettingsPage.About -> aboutSections(actions).forEach { section(it.key, it.content) }
        // Drawn by [LicensesPage] and [LicenseTextPage].
        SettingsPage.Licenses, SettingsPage.LicenseText -> Unit
    }
}.sections
// ---- 검색 ------------------------------------------------------------------------------

private fun SectionsBuilder.searchSections(ui: SettingsUiState, actions: SettingsActions, pro: Boolean) {
    section("search") { SearchPill(ui.query, actions.onQuery, takeFocus = actions.focusSearch) }
    val q = ui.query.trim()
    if (q.isEmpty()) return
    // The app's own settings are found by name; a tap opens their page.
    val found = appEntries(pro).filter { it.matches(q) }
    if (found.isNotEmpty()) {
        section("found-app") {
            ConnectedGroup(title = tr("앱 설정", "App settings", "应用设置", "アプリの設定")) {
                found.forEach { entry ->
                    row(onClick = {
                        actions.onQuery("")
                        if (entry.page == SettingsPage.Design) actions.onDesign(entry.tab) else actions.onOpen(entry.page)
                    }) { LinkRow(entry.page.icon, entry.title, entry.page.title) }
                }
            }
        }
    }
    desktopGroups(ui, actions)
    if (found.isEmpty() && ui.visible.isEmpty()) {
        section("none") { Hint(tr("«$q» 에 맞는 설정이 없습니다", "No setting matches «$q»", "没有与 «$q» 匹配的设置", "「${q}」に合う設定がありません")) }
    }
}
// ---- the first page ---------------------------------------------------------------

private fun SectionsBuilder.rootSections(ui: SettingsUiState, actions: SettingsActions, pro: Boolean, prefs: UiPrefs?) {
    section("design") {
        val follow = prefs?.themeFollowsSystem?.state?.collectAsStateWithLifecycle()?.value ?: false
        DesignTile(
            choice = themeChoice(follow, ui.settings.darkMode),
            onClick = { actions.onOpen(SettingsPage.Design) },
            onTheme = { chooseTheme(it, prefs, actions) },
        )
    }
    section("general-data") {
        val context = LocalContext.current
        val language = AppLocales.current(context).let { tag -> AppLocales.choices().firstOrNull { it.tag == tag } }
        TilePair(
            HalfTile(
                SettingsPage.General.title,
                tr("언어 · 소리", "Language, sound", "语言 · 声音", "言語・音").let { if (language == null || language.tag.isEmpty()) it else language.label },
                { actions.onOpen(SettingsPage.General) },
            ) { LanguageArt() },
            HalfTile(
                SettingsPage.Data.title,
                tr("RenjuNet · 정석", "RenjuNet, joseki", "RenjuNet · 定式", "RenjuNet・定石"),
                { actions.onOpen(SettingsPage.Data) },
            ) { DataArt() },
        )
    }
    section("engine") {
        val threads = ui.localProfile.threads
        WideTile(
            SettingsPage.Engine.title,
            if (ui.serverChosen) tr("서버 엔진", "Server engine", "服务器引擎", "サーバーエンジン") else tr("스레드 ${threads}개", "$threads threads", "$threads 线程", "スレッド ${threads}個"),
            onClick = { actions.onOpen(SettingsPage.Engine) },
        ) { EngineArt() }
    }
    section("about-tour") {
        val about = HalfTile(SettingsPage.About.title, "Zenyth ${BuildConfig.VERSION_NAME}", { actions.onOpen(SettingsPage.About) }) { MarkArt() }
        TilePair(
            about,
            HalfTile(
                tr("둘러보기", "Tour", "功能导览", "ツアー"),
                tr("네 쪽으로 보는 Zenyth", "Zenyth in four pages", "四页了解 Zenyth", "4ページで見る Zenyth"),
                actions.onTour ?: {},
            ) { TourArt() },
        )
    }
    section("pro") {
        ConnectedGroup {
            row(onClick = { actions.onPro(!pro) }) {
                LinkRow(
                    Icons.Outlined.Science,
                    tr("고급 사용자 모드", "Expert mode", "高级用户模式", "上級者モード"),
                    tr("일괄 삭제 · 콘솔 입력 · 엔진 도구 · 파라미터 · PC 설정 ${ui.total}개", "Bulk delete, console input, engine tools, parameters, ${ui.total} PC settings", "批量删除 · 控制台输入 · 引擎工具 · 参数 · ${ui.total} 项 PC 设置", "一括削除・コンソール入力・エンジンツール・パラメータ・PC の設定 ${ui.total}個"),
                ) { ZenythSwitch(checked = pro, onCheckedChange = actions.onPro) }
            }
            if (pro) {
                row(onClick = { actions.onOpen(SettingsPage.Desktop) }) {
                    LinkRow(SettingsPage.Desktop.icon, SettingsPage.Desktop.title, tr("데스크톱 설정 · 설정 파일 · 기본값", "Desktop settings, files, defaults", "桌面版设置 · 设置文件 · 默认值", "デスクトップの設定・設定ファイル・初期値"))
                }
            }
        }
    }
}

/** «테마» writes settings.txt line 27 or hands it to the phone (D4). */
internal fun chooseTheme(choice: Int, prefs: UiPrefs?, actions: SettingsActions) {
    prefs?.themeFollowsSystem?.set(choice == 0)
    if (choice != 0) actions.onDark(choice == 2)
}
/** A setting of the app's own, as the search knows it: its name, more words for it, its page. */
private class AppEntry(val page: SettingsPage, val title: String, val words: String = "", val tab: Int = 0) {
    fun matches(q: String): Boolean =
        title.contains(q, ignoreCase = true) || words.contains(q, ignoreCase = true) || page.title.contains(q, ignoreCase = true)
}
private fun appEntries(pro: Boolean): List<AppEntry> = buildList {
    fun design(tab: Int, title: String, words: String) = add(AppEntry(SettingsPage.Design, title, words, tab))
    design(0, tr("테마", "Theme", "主题", "テーマ"), "테마 다크 라이트 밝은 어두운 theme dark light 深色 浅色")
    design(0, tr("앱 스타일", "App style", "应用风格", "アプリのスタイル"), "머티리얼 쿠퍼티노 material cupertino ios 아이폰")
    design(0, tr("부드러운 바탕", "Softer background", "柔和背景", "やわらかい背景"), "soft 눈부심 바탕 배경")
    design(0, tr("검은 배경", "Black background", "纯黑背景", "黒い背景"), "amoled black 검정")
    if (wallpaperToneAvailable) {
        design(0, tr("동적 색상", "Dynamic colour", "动态颜色", "ダイナミックカラー"), "dynamic color wallpaper 배경화면 material you")
        design(0, tr("배경화면 색조", "Wallpaper tone", "壁纸色调", "壁紙の色合い"), "wallpaper 배경화면")
    }
    design(0, tr("색상과 팔레트", "Colour and palette", "颜色与调色板", "色とパレット"), "색 강조 color accent palette 차분함 선명함 다채로움 충실함")
    design(0, tr("앱 아이콘", "App icon", "应用图标", "アプリのアイコン"), "아이콘 icon launcher 홈 화면")
    design(1, tr("글꼴", "Font", "字体", "フォント"), "폰트 font ttf otf 글씨 시스템 글꼴")
    design(1, tr("애니메이션", "Animations", "动画", "アニメーション"), "움직임 motion animation 속도 speed 히어로 hero")
    design(1, tr("성능 모드", "Performance mode", "性能模式", "パフォーマンスモード"), "주사율 120 refresh rate hz performance")
    design(1, tr("블러 효과", "Blur", "模糊效果", "ぼかし効果"), "블러 흐림 반투명 blur glass")
    add(AppEntry(SettingsPage.About, tr("버전과 바뀐 점", "Version and what's new", "版本与更新内容", "バージョンと変更点"), "정보 about version 버전 github 문제 신고 issue"))
    add(AppEntry(SettingsPage.Licenses, tr("오픈소스 라이선스", "Open-source licences", "开源许可证", "オープンソースライセンス"), "라이선스 license gpl bsd apache"))
    add(AppEntry(SettingsPage.General, tr("언어", "Language", "语言", "言語"), "언어 language 한국어 English 中文"))
    add(AppEntry(SettingsPage.General, tr("진동", "Vibration", "振动", "振動"), "진동 haptic vibration"))
    add(AppEntry(SettingsPage.General, tr("착수 소리", "Stone sound", "落子声", "着手音"), "소리 효과음 sound 돌"))
    add(AppEntry(SettingsPage.General, tr("앱을 열면 엔진 시작", "Start the engine with the app", "打开应用时启动引擎", "アプリを開いたらエンジンを起動"), "auto start 자동"))
    add(AppEntry(SettingsPage.Engine, tr("스레드 수", "Threads", "线程数", "スレッド数"), "스레드 threads"))
    if (pro) {
        add(AppEntry(SettingsPage.Engine, tr("해시 크기 (MB)", "Hash size (MB)", "哈希表大小 (MB)", "ハッシュの大きさ (MB)"), "해시 hash memory 메모리"))
        add(AppEntry(SettingsPage.Engine, tr("DB 사용", "Use the database", "使用数据库", "DB を使う"), "rapfi.db database 데이터베이스 라이브러리 library"))
        add(AppEntry(SettingsPage.Engine, tr("서버 엔진 사용", "Use a server engine", "使用服务器引擎", "サーバーエンジンを使う"), "server 서버 tailscale"))
        add(AppEntry(SettingsPage.Engine, tr("서버 주소", "Server address", "服务器地址", "サーバーのアドレス"), "server host port 주소 포트 tailscale 연결 connect"))
        add(AppEntry(SettingsPage.Desktop, tr("데스크톱 설정 파일", "Desktop settings files", "桌面版设置文件", "デスクトップの設定ファイル"), "settings.txt 가져오기 내보내기 import export"))
        add(AppEntry(SettingsPage.Desktop, tr("PC 기본값으로 되돌리기", "Back to the PC defaults", "恢复 PC 默认值", "PC の初期値に戻す"), "reset 초기화"))
    }
    add(AppEntry(SettingsPage.Data, tr("대국 데이터 추가 (RenjuNet)", "Add game data (RenjuNet)", "添加对局数据 (RenjuNet)", "対局データを追加 (RenjuNet)"), "renjunet rif 기보 통계"))
    add(AppEntry(SettingsPage.Data, tr("정석 커리큘럼 자동 업데이트", "Update the joseki curriculum", "自动更新定式课程", "定石カリキュラムの自動更新"), "정석 커리큘럼 joseki curriculum"))
}
/** The desktop's entries the state shows, one group per category. */
private fun SectionsBuilder.desktopGroups(ui: SettingsUiState, actions: SettingsActions) {
    val groups = ui.visible.groupBy { it.category }
    SettingCategory.entries.forEach { category ->
        val rows = groups[category] ?: return@forEach
        section("group-" + category.name) {
            ConnectedGroup(title = category.label) {
                rows.forEach { spec ->
                    row { SettingRow(spec = spec, state = ui, onValue = { raw -> actions.onValue(spec.id, raw) }) }
                }
            }
        }
    }
}
// ---- 디자인 ----------------------------------------------------------------------------

/** The page itself is [DesignPage]; this is what is left of it without prefs (a preview). */
private fun SectionsBuilder.designSections(ui: SettingsUiState, actions: SettingsActions) {
    section("theme") {
        ConnectedGroup(title = tr("테마", "Theme", "主题", "テーマ")) {
            row { SwitchRow(tr("다크 모드", "Dark mode", "深色模式", "ダークモード"), null, ui.settings.darkMode, actions.onDark) }
        }
    }
}
// ---- 일반 ------------------------------------------------------------------------------

private fun SectionsBuilder.generalSections(prefs: UiPrefs?) {
    section("language") { LanguageGroup() }
    if (prefs == null) return
    section("behaviour") {
        val haptics by prefs.hapticsEnabled.state.collectAsStateWithLifecycle()
        val sound by prefs.stoneSound.state.collectAsStateWithLifecycle()
        val auto by prefs.autoStartEngine.state.collectAsStateWithLifecycle()
        ConnectedGroup(title = tr("동작", "Behaviour", "行为", "動作")) {
            row { SwitchRow(tr("진동", "Vibration", "振动", "振動"), null, haptics) { prefs.hapticsEnabled.set(it) } }
            row { SwitchRow(tr("착수 소리", "Stone sound", "落子声", "着手音"), null, sound) { prefs.stoneSound.set(it) } }
            row { SwitchRow(tr("앱을 열면 엔진 시작", "Start the engine with the app", "打开应用时启动引擎", "アプリを開いたらエンジンを起動"), null, auto) { prefs.autoStartEngine.set(it) } }
        }
    }
}
// ---- 엔진 ------------------------------------------------------------------------------

private fun SectionsBuilder.engineSections(ui: SettingsUiState, actions: SettingsActions, pro: Boolean, prefs: UiPrefs?) {
    section("threads") {
        ConnectedGroup(title = tr("탐색", "Search", "搜索", "探索")) {
            row {
                // Many small numbers: these stay chips (M3 keeps chips where the
                // choices are many and short).
                FieldRow(tr("스레드 수", "Threads", "线程数", "スレッド数"), note = tr("많을수록 빠르고 · 뜨거워짐", "More is faster · and warmer", "越多越快 · 也越热", "多いほど速く、熱くなります")) {
                    ChoiceChips(
                        options = ui.threadChoices.map { it to "$it" },
                        selected = ui.localProfile.threads,
                        onSelect = actions.onThreads,
                    )
                }
            }
            if (prefs != null) {
                row {
                    val stopMin by prefs.backgroundAnalysisStopMin.state.collectAsStateWithLifecycle()
                    FieldRow(
                        tr("앱을 떠난 뒤 분석 정지", "Stop analysis after leaving the app", "离开应用后停止分析", "アプリを離れた後の解析停止"),
                        note = tr("밤새 돌지 않게", "So it never runs all night", "避免通宵运行", "一晩中動き続けないように"),
                    ) {
                        ChoiceChips(
                            options = EngineIdlePolicy.BACKGROUND_STOP_CHOICES.map { m ->
                                m to if (m == 0) tr("끔", "Off", "关", "オフ") else tr("${m}분", "$m min", "$m 分钟", "${m}分")
                            },
                            selected = stopMin,
                            onSelect = { prefs.backgroundAnalysisStopMin.set(it) },
                        )
                    }
                }
            }
        }
    }
    if (pro) {
        section("local") {
            LocalEngineCard(ui = ui, onHash = actions.onHash, onDatabase = actions.onDatabase, onServerEnabled = actions.onServerEnabled)
        }
    }
    // Which engine and the server's address — the engine tab's top half until
    // L5-5. Shown whenever the server is offered, expert mode or not: without it
    // there would be no way back to the on-device engine.
    if (ui.serverEnabled) {
        section("server") { ServerEngineCard(ui = ui, onLocalMode = actions.onLocalMode, onEndpoint = actions.onEndpoint) }
    }
}
// ---- 데이터 ----------------------------------------------------------------------------

private fun SectionsBuilder.dataSections(actions: SettingsActions, prefs: UiPrefs?) {
    section("games") {
        ConnectedGroup(title = tr("대국 데이터", "Game data", "对局数据", "対局データ")) {
            row(onClick = actions.onRifBuild) {
                LinkRow(
                    Icons.Outlined.Download,
                    tr("대국 데이터 추가 (RenjuNet)", "Add game data (RenjuNet)", "添加对局数据 (RenjuNet)", "対局データを追加 (RenjuNet)"),
                    tr("오프닝 통계를 기기에서 만듭니다", "Builds the opening statistics on the phone", "在本机生成开局统计", "開局の統計を端末で作ります"),
                )
            }
        }
    }
    if (prefs == null) return
    section("library") {
        val openAt by prefs.libraryOpenAt.state.collectAsStateWithLifecycle()
        ConnectedGroup(title = tr("라이브러리", "Library", "资料库", "ライブラリ")) {
            row {
                FieldRow(
                    tr("DB 열 때 시작 국면", "Where a DB opens", "打开数据库时的起始局面", "DB を開いたときの局面"),
                    note = tr("«이 DB 열기»가 판에 놓는 곳", "What «Open this DB» puts on the board", "«打开此数据库» 放到棋盘上的局面", "「この DB を開く」で盤に並べる局面"),
                ) {
                    ChoiceChips(
                        options = listOf(
                            StartMode.BRANCH.key to tr("갈라지는 곳", "Where it branches", "分叉处", "枝分かれする局面"),
                            StartMode.ROOT.key to tr("가장 큰 뿌리", "Largest root", "最大的根", "最も大きい根"),
                            StartMode.EMPTY.key to tr("빈 판", "Empty board", "空棋盘", "空の盤"),
                        ),
                        selected = StartMode.of(openAt).key,
                        onSelect = { prefs.libraryOpenAt.set(it) },
                    )
                }
            }
        }
    }
    section("curriculum") {
        val curriculum by prefs.curriculumAutoUpdate.state.collectAsStateWithLifecycle()
        ConnectedGroup(title = tr("정석", "Joseki", "定式", "定石")) {
            row {
                SwitchRow(
                    tr("정석 커리큘럼 자동 업데이트", "Update the joseki curriculum", "自动更新定式课程", "定石カリキュラムの自動更新"),
                    tr("zenythweb.pages.dev · 보내는 정보 없음", "zenythweb.pages.dev · nothing is sent", "zenythweb.pages.dev · 不发送任何信息", "zenythweb.pages.dev · 送る情報はありません"),
                    curriculum,
                ) { prefs.curriculumAutoUpdate.set(it) }
            }
        }
    }
}
// ---- PC 설정 ---------------------------------------------------------------------------

private fun SectionsBuilder.desktopSections(ui: SettingsUiState, actions: SettingsActions) {
    desktopGroups(ui, actions)
    section("files") {
        ConnectedGroup(title = tr("데스크톱 설정 파일", "Desktop settings files", "桌面版设置文件", "デスクトップの設定ファイル")) {
            SettingsFile.entries.forEach { file ->
                row {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(file.fileName, style = RowTitleStyle, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = { actions.onImport(file) }) { Text(tr("가져오기", "Import", "导入", "読み込む")) }
                        OutlinedButton(onClick = { actions.onExport(file) }) { Text(tr("내보내기", "Export", "导出", "書き出す")) }
                    }
                }
            }
            row {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(tr("툴바 · 핫키 · 언어 폴더", "Toolbar, hotkeys, language folder", "工具栏 · 快捷键 · 语言文件夹", "ツールバー・ホットキー・言語のフォルダ"), style = RowTitleStyle)
                        Hint(ui.appearanceSource ?: tr("기본값", "Defaults", "默认值", "初期値"))
                    }
                    OutlinedButton(onClick = actions.onFolder) { Text(tr("폴더", "Folder", "文件夹", "フォルダ")) }
                    if (ui.appearanceSource != null) {
                        TextButton(onClick = actions.onResetAppearance) { Text(tr("기본값", "Defaults", "默认值", "初期値")) }
                    }
                }
            }
            if (ui.settings.recordDebugLog || ui.debugLogBytes > 0) {
                row {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            tr("디버그 로그 ${ui.debugLogBytes / 1024}KB", "Debug log ${ui.debugLogBytes / 1024}KB", "调试日志 ${ui.debugLogBytes / 1024}KB", "デバッグログ ${ui.debugLogBytes / 1024}KB"),
                            style = RowTitleStyle,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(onClick = actions.onExportDebugLog, enabled = ui.debugLogBytes > 0) {
                            Text(tr("내보내기", "Export", "导出", "書き出す"))
                        }
                        TextButton(onClick = actions.onClearDebugLog, enabled = ui.debugLogBytes > 0) { Text(tr("지우기", "Clear", "清除", "消去")) }
                    }
                }
            }
            row { ResetRow(onReset = actions.onReset) }
        }
    }
}
