package dev.gomoku.zenyth.core.designsystem

import dev.gomoku.zenyth.feature.settings.AboutHero
import dev.gomoku.zenyth.feature.settings.aboutSections
import dev.gomoku.zenyth.feature.settings.Components
import dev.gomoku.zenyth.feature.settings.ComponentRow
import dev.gomoku.zenyth.feature.settings.LicensesHead
import dev.gomoku.zenyth.feature.settings.LicenseTextHead
import dev.gomoku.zenyth.feature.settings.LicenseParagraph
import dev.gomoku.zenyth.feature.settings.PlainHeader
import dev.gomoku.zenyth.feature.settings.licenseParagraphs
import dev.gomoku.zenyth.core.model.AppSettings
import androidx.compose.ui.Alignment
import dev.gomoku.zenyth.core.designsystem.component.rememberFrost
import dev.gomoku.zenyth.core.designsystem.component.frostSource
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import dev.gomoku.zenyth.feature.settings.motionSections
import dev.gomoku.zenyth.feature.settings.themeSections
import dev.gomoku.zenyth.feature.settings.MotionHero
import dev.gomoku.zenyth.feature.settings.ThemeHero
import dev.gomoku.zenyth.feature.settings.DesignTabs
import dev.gomoku.zenyth.feature.settings.DesignHeader
import dev.gomoku.zenyth.core.designsystem.theme.accentOwn
import dev.gomoku.zenyth.core.designsystem.theme.motionMode
import dev.gomoku.zenyth.core.designsystem.theme.MotionMode
import dev.gomoku.zenyth.core.designsystem.theme.PaletteStyle
import dev.gomoku.zenyth.core.designsystem.theme.Accent
import dev.gomoku.zenyth.BuildConfig
import dev.gomoku.zenyth.core.designsystem.component.WavyProgress
import dev.gomoku.zenyth.core.designsystem.component.OutlinedButton
import dev.gomoku.zenyth.core.designsystem.component.FilledTonalButton
import dev.gomoku.zenyth.core.designsystem.component.Button
import dev.gomoku.zenyth.core.designsystem.component.LocalWaveFrames
import dev.gomoku.zenyth.feature.board.MiniAnalysisContent
import dev.gomoku.zenyth.feature.board.ResearchMiniContent
import dev.gomoku.zenyth.feature.board.ResearchRun
import dev.gomoku.zenyth.core.designsystem.component.ReviewFocus
import dev.gomoku.zenyth.core.designsystem.component.LabeledProgress
import dev.gomoku.zenyth.core.designsystem.component.PillBadge
import dev.gomoku.zenyth.core.designsystem.component.IconTile
import dev.gomoku.zenyth.core.designsystem.component.ItemCard
import dev.gomoku.zenyth.core.designsystem.component.ZenythFilterChip
import dev.gomoku.zenyth.core.designsystem.component.ChipRow
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.School
import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import dev.gomoku.zenyth.core.designsystem.component.BoardRender
import dev.gomoku.zenyth.core.designsystem.component.CalmCard
import dev.gomoku.zenyth.core.designsystem.component.CardTitle
import dev.gomoku.zenyth.core.designsystem.component.ChoiceChips
import dev.gomoku.zenyth.core.designsystem.component.DisclosureCard
import dev.gomoku.zenyth.core.designsystem.component.EmptyState
import dev.gomoku.zenyth.core.designsystem.component.EngineChip
import dev.gomoku.zenyth.core.designsystem.component.GomokuBoard
import dev.gomoku.zenyth.core.designsystem.component.Hint
import dev.gomoku.zenyth.core.designsystem.component.LocalShellChrome
import dev.gomoku.zenyth.core.designsystem.component.LocalUiPrefs
import dev.gomoku.zenyth.core.designsystem.component.ZenythCollapsingTopBar
import dev.gomoku.zenyth.core.designsystem.component.ZenythSegmented
import dev.gomoku.zenyth.core.designsystem.component.ZenythTopBar
import dev.gomoku.zenyth.core.designsystem.component.ShellChrome
import dev.gomoku.zenyth.core.designsystem.component.StatusDot
import dev.gomoku.zenyth.core.designsystem.theme.ZenythTheme
import dev.gomoku.zenyth.core.model.AnalysisSnapshot
import dev.gomoku.zenyth.core.model.CellTag
import dev.gomoku.zenyth.core.model.ConnectionState
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.PvSnapshot
import dev.gomoku.zenyth.core.model.SearchStats
import dev.gomoku.zenyth.core.model.TagKind
import dev.gomoku.zenyth.feature.board.AnalysisCard
import dev.gomoku.zenyth.feature.board.AnalysisOptions
import dev.gomoku.zenyth.feature.board.BoardLandscape
import dev.gomoku.zenyth.feature.board.BoardPaneTabs
import dev.gomoku.zenyth.feature.connection.ConnectionUiState
import dev.gomoku.zenyth.feature.connection.EngineLogContent
import dev.gomoku.zenyth.core.model.ConsoleLine
import dev.gomoku.zenyth.core.model.EngineEndpoint
import dev.gomoku.zenyth.feature.board.BoardPortrait
import dev.gomoku.zenyth.feature.board.BoardUiState
import dev.gomoku.zenyth.feature.board.EvalView
import dev.gomoku.zenyth.feature.board.GameFileActions
import dev.gomoku.zenyth.feature.board.MoveToolbar
import dev.gomoku.zenyth.feature.board.PositionCard
import dev.gomoku.zenyth.feature.board.PositionStrip
import dev.gomoku.zenyth.feature.board.SummaryStrip
import dev.gomoku.zenyth.feature.board.VerticalEvalBar
import dev.gomoku.zenyth.data.prefs.UiPrefs
import dev.gomoku.zenyth.feature.settings.SettingsActions
import dev.gomoku.zenyth.feature.settings.WhatsNew
import dev.gomoku.zenyth.feature.settings.WhatsNewCard
import dev.gomoku.zenyth.core.i18n.AppLanguage
import dev.gomoku.zenyth.feature.settings.SettingsPage
import dev.gomoku.zenyth.feature.settings.settingsSections
import dev.gomoku.zenyth.feature.settings.SettingsUiState
import dev.gomoku.zenyth.navigation.Destination
import dev.gomoku.zenyth.navigation.ZenythBottomBar
import dev.gomoku.zenyth.navigation.ZenythRail
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The design system, photographed — the baseline the UI overhaul is judged
 * against (docs/engineering-notes.md §2, P0).
 *
 * Every part that can be drawn without a view model: the board with analysis
 * values on it, the eval bar, the move bar, the cards, the chips, the top bar.
 * Each in light and dark, at the default font scale and at 1.3. Whole screens
 * join this set as each one is split into a stateless body (P2 – P4).
 *
 * Unset, these tests only compose. With `-Pscreenshots=record` they write the
 * goldens in `src/test/screenshots/`; `-Pscreenshots=verify` fails on any pixel
 * that moved. The goldens are recorded on the CI runner (`screenshots.yml`), not
 * on a desktop: font rasterisation differs between machines, and a golden is
 * only worth what the machine that checks it agrees with.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// A plain Application: the real one is a Hilt app that starts the engine watcher.
// Korean, the app's first language: Robolectric sets the JVM's default locale
// from the qualifiers, and `tr()` reads that, so without it every label is English.
@Config(sdk = [35], application = Application::class, qualifiers = "ko-rKR-w420dp-h900dp-xhdpi")
class DesignSystemScreenshotTest(private val variant: Variant) {

    data class Variant(val dark: Boolean, val fontScale: Float) {
        val tag: String get() = (if (dark) "dark" else "light") + "_" + (fontScale * 100).toInt()
        override fun toString(): String = tag
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants(): List<Array<Any>> = listOf(
            Variant(dark = false, fontScale = 1f),
            Variant(dark = true, fontScale = 1f),
            Variant(dark = false, fontScale = 1.3f),
            Variant(dark = true, fontScale = 1.3f),
        ).map { arrayOf(it) }
    }

    @Test
    fun board() {
        // The board's text is drawn by `Paint` at its own size; the font scale
        // does not reach it, so the 1.3 picture would be the 1.0 one again.
        assumeTrue(variant.fontScale == 1f)
        shot("board") { GomokuBoard(render = sampleRender, modifier = Modifier.width(396.dp)) }
    }

    @Test
    fun evalBar() = shot("eval_bar") {
        Row(Modifier.height(240.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            VerticalEvalBar(EvalView(blackPct = 63.0, evalCp = 85), Modifier.width(30.dp))
            VerticalEvalBar(EvalView(blackPct = 12.0, mate = -7), Modifier.width(20.dp), compact = true)
            VerticalEvalBar(EvalView(blackPct = 55.0, fromDb = true), Modifier.width(30.dp))
            VerticalEvalBar(null, Modifier.width(30.dp))
        }
    }

    @Test
    fun boardChrome() = shot("board_chrome") {
        toolbar(analysing)
        toolbar(analysing.copy(analyzing = false))
        // The summary line the sheet rests on: read, nothing read yet.
        SummaryStrip(analysing)
        SummaryStrip(BoardUiState(connection = ConnectionState.Ready))
    }

    /**
     * The board screen upright (P3): the board pinned, the cards on a sheet
     * resting on the summary line. A Galaxy A16's board area under the header:
     * 411 × 723dp, with the tab bar and status bar already taken.
     */
    @Test
    fun boardPortrait() = screen("screen_board_portrait", 411.dp, 771.dp) {
        portrait(sheetUp = false)
    }

    /** The same, the sheet pulled up over the board — [개요 | 로그] under the summary (L5-5). */
    @Test
    fun boardPortraitSheet() {
        assumeTrue(variant.fontScale == 1f)
        screen("screen_board_sheet", 411.dp, 771.dp) { portrait(sheetUp = true) }
    }

    /**
     * The sheet on «로그» (L5-5, where the engine tab was): the state line with
     * start/stop and «해시 비우기», the folded figures, the tools fold and the
     * console with the command line (expert mode, as tests run).
     */
    @Test
    fun boardPortraitLog() = screen("screen_board_log", 411.dp, 771.dp) {
        portrait(sheetUp = true, log = true)
    }

    /** On its side, beside the rail: board at full height, cards on the right. */
    @Test
    @Config(qualifiers = "+w900dp-h420dp-land")
    fun boardLandscape() {
        assumeTrue(variant.fontScale == 1f)
        screen("screen_board_landscape", 811.dp, 371.dp) {
            BoardLandscape(
                ui = analysing,
                board = { mod -> GomokuBoard(render = sampleRender, modifier = mod) },
                toolbar = { toolbar(analysing) },
                summary = { SummaryStrip(analysing) },
                cards = {
                    AnalysisCard(analysing, onPreview = {})
                    PositionCard(analysing, noFiles)
                },
            )
        }
    }

    @Composable
    private fun portrait(sheetUp: Boolean, log: Boolean = false) {
        BoardPortrait(
            ui = analysing,
            board = { mod -> GomokuBoard(render = sampleRender, modifier = mod) },
            toolbar = { toolbar(analysing) },
            summary = { SummaryStrip(analysing) },
            cards = {
                PositionStrip(analysing)
                AnalysisCard(analysing, onPreview = {})
                PositionCard(analysing, noFiles)
            },
            sheetUp = sheetUp,
            paneTabs = { BoardPaneTabs(log, onSelect = {}, Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) },
            showLog = log,
            logPane = { mod -> EngineLogContent(sampleLog, mod) },
        )
    }

    /** The engine as the log pane reads it a few moves into an analysis. */
    private val sampleLog = ConnectionUiState(
        state = ConnectionState.Thinking,
        dbTitle = "내 DB",
        console = listOf(
            ConsoleLine(outbound = true, text = "START 15"),
            ConsoleLine(outbound = false, text = "OK"),
            ConsoleLine(outbound = true, text = "BOARD"),
            ConsoleLine(outbound = true, text = "7,7,2"),
            ConsoleLine(outbound = true, text = "DONE"),
            ConsoleLine(outbound = false, text = "MESSAGE Load config from config.toml"),
            ConsoleLine(outbound = false, text = "MESSAGE Depth 16-21 | Eval 78 | Time 2310ms | H8 I9 G7"),
            ConsoleLine(outbound = false, text = "MESSAGE Depth 18-24 | Eval 85 | Time 5804ms | H8 I9 G7"),
            ConsoleLine(outbound = false, text = "MESSAGE Speed 2.1M | Depth 18-24 | Eval 85 | Node 12.3M | Time 5804ms"),
            ConsoleLine(outbound = false, text = "8,9"),
        ),
    )

    @Composable
    private fun toolbar(ui: BoardUiState) = MoveToolbar(
        ui,
        onNewBoard = {},
        onFirst = {},
        onUndo = {},
        onToggle = {},
        onRedo = {},
        onLast = {},
    )

    /**
     * A review and a proof at work (2026-10-31): the bar over the tabs that
     * took over from the badge on the board.
     */
    @Test
    fun researchBar() = shot("research_bar") {
        ResearchMiniContent(
            ResearchRun(
                prove = false,
                title = "게임 리뷰 · 국면 12/41",
                detail = "최선 J10 · 승률 62% · 깊이 18",
                stones = stones.take(4),
                fraction = 0.3f,
            ),
            onOpen = {},
            onStop = {},
        )
        ResearchMiniContent(
            ResearchRun(
                prove = true,
                title = "국면 증명 · 해결 3 · 미결 5",
                detail = "공격 · 후보 2/4 · 깊이 14 · 71% · 12/40초",
                stones = stones,
                fraction = 0.3f,
            ),
            onOpen = {},
            onStop = {},
        )
    }

    /**
     * A review's place on the board itself: the stones past the position being
     * read faded, the stone it ends on ringed (the pulse's bright half), the
     * engine's best there so far as a ghost with the best-move ring.
     */
    @Test
    fun boardReview() {
        assumeTrue(variant.fontScale == 1f)
        shot("board_review") {
            GomokuBoard(
                render = BoardRender(
                    stones = stones,
                    review = ReviewFocus(reached = 4, focus = stones[3], best = Move(9, 7)),
                    provePulse = true,
                ),
                modifier = Modifier.width(396.dp),
            )
        }
    }

    /** The engine seen from another tab, the game tab's toolbar, the wave at a few points (M5). */
    @Test
    fun boardMiniBar() = shot("board_mini") {
        MiniAnalysisContent(analysing, onOpen = {}, onPause = {})
        WavyProgress(0f)
        WavyProgress(0.4f)
        WavyProgress(1f)
    }

    /** A whole screen at [width] × [height], the shell's chip and switch provided. */
    @OptIn(ExperimentalRoborazziApi::class)
    private fun screen(
        name: String,
        width: Dp,
        height: Dp,
        dark: Boolean = variant.dark,
        amoled: Boolean = false,
        fontScale: Float = variant.fontScale,
        fileTag: String? = variant.tag,
        content: @Composable () -> Unit,
    ) {
        val file = if (fileTag == null) name else "${name}_$fileTag"
        captureRoboImage("src/test/screenshots/$file.png") {
            ZenythTheme(darkTheme = dark, amoled = amoled) {
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density, fontScale),
                    LocalShellChrome provides ShellChrome(ConnectionState.Thinking, onStartEngine = {}, onSettings = {}),
                    LocalWaveFrames provides false,
                ) {
                    Surface(Modifier.size(width, height), color = MaterialTheme.colorScheme.background) { content() }
                }
            }
        }
    }

    @Test
    fun calmParts() = shot("calm_parts") { calmPartsContent() }

    @OptIn(ExperimentalLayoutApi::class)
    @Test
    fun chrome() = shot("chrome") {
        CompositionLocalProvider(
            LocalShellChrome provides ShellChrome(
                connection = ConnectionState.Ready,
                onStartEngine = {},
                onSettings = {},
            ),
        ) {
            ZenythTopBar(title = "보드")
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            EngineChip(ConnectionState.Ready, onStart = {})
            EngineChip(ConnectionState.Thinking, onStart = {})
            EngineChip(ConnectionState.Connecting, onStart = {})
            EngineChip(ConnectionState.Error("x"), onStart = {})
            EngineChip(ConnectionState.Disconnected, onStart = {})
            EngineChip(ConnectionState.Ready, onStart = {}, thermalThreads = 4)
        }
        EmptyState(Icons.Filled.Storage, "기보가 없습니다", "파일을 열면 여기에 나옵니다")
    }

    /** The first settings page: the pages as tiles, each with its picture. */
    @Test
    fun settingsRoot() = shot("settings_root") { SettingsPageShot(SettingsPage.Root, SettingsUiState(advanced = true)) }

    /** What the picture above has no room for: the last tiles and the rows under them. */
    @Test
    fun settingsRootRest() = shot("settings_root_rest") {
        val prefs = UiPrefs(LocalContext.current.applicationContext)
        CompositionLocalProvider(LocalUiPrefs provides prefs) {
            settingsSections(SettingsPage.Root, SettingsUiState(), SettingsActions(), pro = true, prefs = prefs).drop(3).forEach { it.content() }
        }
    }

    /**
     * M7's far ends, once each rather than per variant: the board screen on a
     * black (AMOLED) page, and the largest font Android offers (2.0) on the
     * board, a settings page and the welcome window — nothing may clip or
     * overlap there.
     */
    @Test
    fun extremes() {
        assumeTrue(variant == Variant(dark = false, fontScale = 1f))
        screen("m7_board_amoled", 411.dp, 771.dp, dark = true, amoled = true, fileTag = null) { portrait(sheetUp = false) }
        screen("m7_board_font200", 411.dp, 771.dp, fontScale = 2f, fileTag = null) { portrait(sheetUp = false) }
        shot("m7_settings_general_font200", dark = true, fontScale = 2f, fileTag = null) {
            SettingsPageShot(SettingsPage.General, SettingsUiState())
        }
        shot("settings_root_font200", fontScale = 2f, fileTag = null) { SettingsPageShot(SettingsPage.Root, SettingsUiState()) }
        shot("m7_whats_new_font200", fontScale = 2f, fileTag = null) {
            val notes = WhatsNew.parse(java.io.File("src/main/assets/whatsnew/${BuildConfig.VERSION_CODE}.txt").readText())
            WhatsNewCard(notes.getValue(AppLanguage.KOREAN), onDismiss = {})
        }
    }

    /** The three pills (M7): 48dp, the press-morphing shape at rest. */
    @Test
    fun pills() = shot("pills") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {}) { Text("분석 시작") }
            FilledTonalButton(onClick = {}) { Text("저장") }
            OutlinedButton(onClick = {}) { Text("취소") }
        }
        Button(onClick = {}, enabled = false) { Text("엔진이 꺼져 있음") }
    }

    /** The sheet shown once after an update: the band of ripples, the title, short notes, the two keys. */
    @Test
    fun whatsNew() = shot("whats_new") {
        val notes = WhatsNew.parse(java.io.File("src/main/assets/whatsnew/${BuildConfig.VERSION_CODE}.txt").readText())
        WhatsNewCard(notes.getValue(AppLanguage.KOREAN), onDismiss = {})
    }

    /** 디자인 ▸ 테마: the one-line header, the hero, the two tabs, and every group (2027-01-02). */
    @Test
    fun settingsDesign() = shot("settings_design") { DesignPageShot(0) }

    /** 디자인 ▸ 글자와 움직임, with the four switches of «직접 선택» open. */
    @Test
    fun settingsDesignMotion() = shot("settings_design_motion") { DesignPageShot(1) }

    /** The groups below the fold of the two tabs. */
    @Test
    fun settingsDesignBelow() {
        shot("settings_design_colour") { DesignPageShot(0, only = setOf("colour", "icon")) }
        shot("settings_design_speed") { DesignPageShot(2, only = setOf("motion", "effects")) }
    }

    /** The same page in a green accent on soft paper, and as «쿠퍼티노» with its tab bar. */
    @Test
    fun settingsDesignLooks() {
        assumeTrue(variant.fontScale == 1f)
        shot("settings_design_green", accent = Accent(150f, 0.10f, PaletteStyle.VIVID), soft = true) { DesignPageShot(0) }
        shot("settings_design_cupertino", accent = Accent(240f, 0.10f), cupertino = true) {
            DesignPageShot(0)
            ZenythBottomBar(selected = Destination.Play, onSelect = {})
        }
    }

    @Composable
    private fun DesignPageShot(tab: Int, only: Set<String>? = null) {
        val context = LocalContext.current
        val prefs = remember {
            UiPrefs(context.applicationContext).apply {
                motionMode.set(if (tab == 1) MotionMode.CHOSEN.key else MotionMode.AUTO.key)
                accentOwn.set(if (tab == 0) Accent(120f, 0.08f).code() else "")
            }
        }
        CompositionLocalProvider(LocalUiPrefs provides prefs) {
            if (only == null) {
                DesignHeader({}, {})
                Box(Modifier.fillMaxWidth().height(198.dp)) { if (tab == 0) ThemeHero() else MotionHero() }
                DesignTabs(tab, {})
            }
            val state = SettingsUiState(settings = AppSettings(darkMode = variant.dark))
            val sections = if (tab == 0) themeSections(state, SettingsActions(), prefs) else motionSections(prefs) {}
            sections.forEach { if (only == null || it.key in only) it.content() }
        }
    }

    /** 정보, the licences under it, and one licence's text (2027-01-02). */
    @Test
    fun settingsAbout() = shot("settings_about") {
        DesignHeader({}, {}, SettingsPage.About.title)
        Box(Modifier.fillMaxWidth().height(198.dp)) { AboutHero() }
        aboutSections(SettingsActions()).forEach { it.content() }
    }

    @Test
    fun settingsLicenses() = shot("settings_licenses") {
        PlainHeader(SettingsPage.Licenses.title) {}
        LicensesHead()
        Column { Components.forEach { ComponentRow(it) {} } }
    }

    @Test
    fun settingsLicenseText() = shot("settings_license_text") {
        val part = Components.first { it.name == "LZ4" }
        PlainHeader(part.name) {}
        LicenseTextHead(part)
        Column { licenseParagraphs(java.io.File("src/main/assets/licenses/${part.file}").readText()).forEach { LicenseParagraph(it) } }
    }

    /** 일반: the language as rows with a check on the chosen one (M3). */
    @Test
    fun settingsGeneral() = shot("settings_general") { SettingsPageShot(SettingsPage.General, SettingsUiState()) }

    /** 엔진: the thread chips, the on-device engine's own group (M3) and — the server offered — which engine and where (L5-5). */
    @Test
    fun settingsEngine() = shot("settings_engine") {
        SettingsPageShot(
            SettingsPage.Engine,
            SettingsUiState(
                advanced = true,
                serverEnabled = true,
                localMode = false,
                endpoint = EngineEndpoint(host = "100.64.0.9"),
                localDbTitle = "내 DB",
                localDbBytes = 12L shl 20,
            ),
        )
    }

    /** A search finds an app setting a page down, and the desktop's entry of the same name (M3). */
    @Test
    fun settingsSearch() = shot("settings_search") { SettingsPageShot(SettingsPage.Search, SettingsUiState(query = "스레드")) }

    /** M4's list parts: a scrolling chip row, badges, icon tiles, item cards with their progress. */
    @Test
    fun listParts() = shot("list_parts") {
        ChipRow {
            ZenythFilterChip(selected = true, onClick = {}, label = { Text("전체") })
            ZenythFilterChip(selected = false, onClick = {}, label = { Text("시간") }, leadingIcon = { Icon(Icons.Outlined.Timer, null, Modifier.size(18.dp)) })
            ZenythFilterChip(selected = false, onClick = {}, label = { Text("깊이") })
            ZenythFilterChip(selected = false, onClick = {}, label = { Text("꺼짐") }, enabled = false)
        }
        ItemCard(
            title = "화월 기본",
            onClick = {},
            leading = { IconTile(Icons.Outlined.School) },
            badge = { PillBadge("입문") },
            description = "흑 3수 화월에서 백의 대표 응수를 따라 두며 익힙니다. 두 줄을 넘는 설명은 말줄임으로 끝납니다.",
            footer = { LabeledProgress(0.375f, label = "3/8") },
        )
        ItemCard(
            title = "포월 심화",
            leading = { IconTile(Icons.Outlined.School, active = false) },
            badge = { PillBadge("완료", accent = true) },
            description = "짧은 설명",
            footer = { LabeledProgress(1f) },
        )
    }

    /** The five tabs (L5-5): upright along the bottom, and down the side when wide (P2). */
    @Test
    fun shellNavigation() = shot("shell_nav") {
        ZenythBottomBar(selected = Destination.Board, onSelect = {})
        ZenythBottomBar(selected = Destination.Library, onSelect = {})
        Row(Modifier.height(360.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            // A phone on its side: only the selected tab keeps its label.
            ZenythRail(selected = Destination.Research, onSelect = {}, showLabels = false)
            ZenythRail(selected = Destination.Library, onSelect = {})
        }
    }

    /** «블러 효과»: what is behind the bar shows through it, out of focus (2027-01-02). */
    @Test
    fun frostedBar() = shot("frosted_bar") {
        val frost = rememberFrost()
        Box(Modifier.fillMaxWidth().height(160.dp)) {
            Column(Modifier.frostSource(frost)) {
                repeat(6) { Text("목록의 글줄 $it · 흑 5수 화월 · 국면 12,480", style = MaterialTheme.typography.titleMedium) }
            }
            ZenythBottomBar(Destination.Library, {}, Modifier.align(Alignment.BottomCenter), frost = frost)
        }
    }

    /** The board's low header, a list screen's tall one, the full-width tabs (P2). */
    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun headers() = shot("headers") {
        CompositionLocalProvider(
            LocalShellChrome provides ShellChrome(ConnectionState.Ready, onStartEngine = {}, onSettings = {}),
        ) {
            ZenythTopBar(title = "보드", height = 48.dp)
            ZenythCollapsingTopBar("설정", TopAppBarDefaults.exitUntilCollapsedScrollBehavior())
        }
        ZenythSegmented(
            options = listOf(0 to "리뷰·증명", 1 to "오프닝", 2 to "수순", 3 to "랭킹"),
            selection = 0,
            onSelect = {},
            fill = true,
        )
        ZenythSegmented(options = listOf(0 to "공식 커리큘럼", 1 to "내 정석"), selection = 1, onSelect = {}, fill = true)
    }

    @Test
    fun analysisCards() = shot("analysis_cards") {
        AnalysisCard(BoardUiState(connection = ConnectionState.Ready), onPreview = {})
        AnalysisCard(analysing, onPreview = {})
        PositionCard(analysing, noFiles)
    }

    /** The rule among the analysis settings, where the game card had it. */
    @Test
    fun analysisOptions() = shot("analysis_options") {
        AnalysisOptions(analysing, onAnalysisSec = {}, onMultiPv = {}, onPlayBest = {}, onNote = {}, onRule = {})
    }

    /**
     * The theme choices of P1 — AMOLED and the wallpaper tone at a blue and a
     * warm wallpaper — on the parts where they show: page, cards, chips, the
     * segmented control, the buttons, the top bar. Once, not per variant: each
     * choice fixes its own brightness.
     */
    @Test
    fun themeChoices() {
        assumeTrue(variant == Variant(dark = false, fontScale = 1f))
        listOf(
            Triple("amoled", true, null),
            Triple("tone250_light", false, 250f),
            Triple("tone250_dark", true, 250f),
            Triple("tone30_light", false, 30f),
        ).forEach { (tag, dark, hue) ->
            shot("theme_$tag", dark = dark, amoled = tag == "amoled", chromeHue = hue, fileTag = null) {
                CompositionLocalProvider(
                    LocalShellChrome provides ShellChrome(ConnectionState.Ready, onStartEngine = {}, onSettings = {}),
                ) { ZenythTopBar(title = "보드") }
                AnalysisCard(analysing, onPreview = {})
                calmPartsContent()
            }
        }
    }

    @Composable
    private fun calmPartsContent() {
        CalmCard {
            CardTitle("카드 제목") { StatusDot(ZenythTheme.colors.positive) }
            Hint("한 줄 안내")
            ChoiceChips(
                options = listOf(1 to "1초", 3 to "3초", 10 to "10초", 0 to "무제한"),
                selected = 3,
                onSelect = {},
            )
        }
        DisclosureCard(id = "screenshot-closed", title = "분석 설정", summary = "3초 · 후보 1") {}
        DisclosureCard(id = "screenshot-open", title = "도구", defaultOpen = true) {
            Hint("펼친 내용")
        }
    }

    /** A settings page as the screen lays it out, minus the list's scrolling. */
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun SettingsPageShot(page: SettingsPage, state: SettingsUiState) {
        val context = LocalContext.current
        val prefs = remember { UiPrefs(context.applicationContext) }
        CompositionLocalProvider(LocalUiPrefs provides prefs) {
            ZenythCollapsingTopBar(
                page.title,
                TopAppBarDefaults.exitUntilCollapsedScrollBehavior(),
                onBack = {},
                onSearch = if (page == SettingsPage.Root) ({}) else null,
            )
            settingsSections(page, state, SettingsActions(), pro = true, prefs = prefs).forEach { it.content() }
        }
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun shot(
        name: String,
        dark: Boolean = variant.dark,
        amoled: Boolean = false,
        chromeHue: Float? = null,
        accent: Accent? = null,
        soft: Boolean = false,
        cupertino: Boolean = false,
        fontScale: Float = variant.fontScale,
        fileTag: String? = variant.tag,
        content: @Composable () -> Unit,
    ) {
        val file = if (fileTag == null) name else "${name}_$fileTag"
        captureRoboImage("src/test/screenshots/$file.png") {
            ZenythTheme(darkTheme = dark, amoled = amoled, chromeHue = chromeHue, accent = accent, soft = soft, cupertino = cupertino) {
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density, fontScale),
                    LocalWaveFrames provides false,
                ) {
                    Surface(color = MaterialTheme.colorScheme.background) {
                        Column(
                            Modifier.width(420.dp).padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) { content() }
                    }
                }
            }
        }
    }

    // ---- fixtures -------------------------------------------------------------

    private val stones = listOf(
        Move(7, 7), Move(8, 6), Move(8, 8), Move(6, 6), Move(9, 9), Move(6, 8), Move(10, 10),
    )

    private val sampleRender = BoardRender(
        stones = stones,
        lastMove = stones.last(),
        forbidden = listOf(Move(11, 11)),
        bestMark = Move(6, 10),
        tags = mapOf(
            Move(6, 10) to CellTag("71", TagKind.RATE, depth = 18, winRatePct = 71),
            Move(11, 11) to CellTag("58", TagKind.RATE, depth = 18, winRatePct = 58),
            Move(5, 5) to CellTag("44", TagKind.RATE, depth = 17, winRatePct = 44),
            Move(10, 7) to CellTag("W9", TagKind.WIN, depth = 18),
            Move(4, 9) to CellTag("L5", TagKind.LOSE, depth = 16),
        ),
    )

    private val analysing = BoardUiState(
        render = sampleRender,
        moveCount = stones.size,
        connection = ConnectionState.Ready,
        analyzing = true,
        // A timed analysis, 3.2 s of 8 run: the sheet's wave shows it (M5).
        analysisSec = 8,
        futureCount = 2,
        multiPv = 2,
        eval = EvalView(blackPct = 63.0, evalCp = 85),
        shown = AnalysisSnapshot(
            pvs = listOf(
                PvSnapshot(0, depth = 18, winRate = 0.71, mate = null, eval = 120, line = listOf(Move(6, 10), Move(5, 11), Move(7, 9))),
                PvSnapshot(1, depth = 18, winRate = 0.58, mate = null, eval = 40, line = listOf(Move(11, 11), Move(5, 5))),
            ),
            depth = 18,
            stats = SearchStats(depth = 18, selDepth = 27, evalCp = 120, winRatePct = 71, timeMs = 3_200, nodes = 1_230_000, speed = 384_000),
        ),
    )

    private val noFiles = GameFileActions(open = {}, save = {}, copyLink = {}, positionString = {}, saveImage = {}, saveShareCard = {})
}
