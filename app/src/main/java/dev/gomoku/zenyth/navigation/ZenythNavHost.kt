package dev.gomoku.zenyth.navigation

import androidx.compose.runtime.SideEffect
import dev.gomoku.zenyth.core.designsystem.component.Arriving
import dev.gomoku.zenyth.feature.board.MiniAnalysisBar
import dev.gomoku.zenyth.feature.board.ResearchMiniBar
import dev.gomoku.zenyth.feature.board.BoardViewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import dev.gomoku.zenyth.core.designsystem.component.HeroStage
import dev.gomoku.zenyth.core.designsystem.component.LocalBarInset
import dev.gomoku.zenyth.core.designsystem.component.LocalHeroStage
import dev.gomoku.zenyth.core.designsystem.component.LocalUiPrefs
import dev.gomoku.zenyth.core.designsystem.component.frostSource
import dev.gomoku.zenyth.core.designsystem.component.rememberFrost
import dev.gomoku.zenyth.core.designsystem.theme.LocalLook
import dev.gomoku.zenyth.core.designsystem.theme.LocalMotionPlan
import dev.gomoku.zenyth.core.designsystem.theme.LocalReducedMotion
import dev.gomoku.zenyth.core.designsystem.theme.effectBlur
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationRailDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.gomoku.zenyth.core.common.IncomingLinks
import dev.gomoku.zenyth.core.designsystem.component.LocalShellChrome
import dev.gomoku.zenyth.core.designsystem.component.LocalSnackbarHostState
import dev.gomoku.zenyth.core.designsystem.component.RailLayoutMin
import dev.gomoku.zenyth.core.designsystem.component.ShellChrome
import dev.gomoku.zenyth.core.model.ConnectionState
import dev.gomoku.zenyth.core.model.EngineTarget
import dev.gomoku.zenyth.data.prefs.EndpointStore
import dev.gomoku.zenyth.data.prefs.UiPrefs
import dev.gomoku.zenyth.domain.repository.EngineRepository
import dev.gomoku.zenyth.feature.library.DbActivityBar
import dev.gomoku.zenyth.domain.repository.GameRepository
import dev.gomoku.zenyth.feature.board.BoardScreen
import dev.gomoku.zenyth.feature.connection.ConnectionViewModel
import dev.gomoku.zenyth.feature.database.DatabaseScreen
import dev.gomoku.zenyth.feature.library.LibraryDetailScreen
import dev.gomoku.zenyth.feature.library.LibraryScreen
import dev.gomoku.zenyth.feature.library.LibraryViewModel
import dev.gomoku.zenyth.feature.joseki.JosekiScreen
import dev.gomoku.zenyth.feature.play.PlayScreen
import dev.gomoku.zenyth.feature.settings.SettingsScreen
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The shell's own state: the engine for the top-bar chip, and what another
 * screen or a link wants shown.
 *
 * **The engine starts with the app** (Zenyth Web's auto boot). It used to wait
 * for a tap on the engine tab, so the first thing a new user met was a board
 * that did nothing when asked to analyse. It connects to whatever was used last
 * — the engine inside the app unless the server was chosen — and the switch in
 * Settings turns this off.
 */
@HiltViewModel
class ShellViewModel @Inject constructor(
    private val engine: EngineRepository,
    private val links: IncomingLinks,
    private val endpoints: EndpointStore,
    private val ui: UiPrefs,
    game: GameRepository,
) : ViewModel() {
    val state: StateFlow<ConnectionState> = engine.state
    val thermalThreads: StateFlow<Int?> = engine.thermalThreads

    /** A curriculum link waiting: the shell moves to the joseki tab, which opens it. */
    val lessonLink = links.lesson

    private val _boardLines = MutableStateFlow(0)

    /** Counts the lines put on the board from elsewhere: the board wants to be seen. */
    val boardLines: StateFlow<Int> = _boardLines.asStateFlow()

    val researchLink = links.research

    fun researchOpened() = links.consumeResearch()

    init {
        // A line put on the board from elsewhere — a link, a joseki, a review — wants the
        // board seen. One more stone is only that board's own engine answering.
        viewModelScope.launch {
            var shown = game.position.value.moves
            game.position.collect { now ->
                if (now.moves != shown && now.moves.dropLast(1) != shown) _boardLines.value++
                shown = now.moves
            }
        }
        if (ui.autoStartEngine.value && engine.state.value == ConnectionState.Disconnected) start()
    }

    fun start() {
        viewModelScope.launch {
            if (engine.state.value is ConnectionState.Error) {
                runCatching { engine.retryNow() }
                return@launch
            }
            val local = endpoints.localMode.first()
            val endpoint = endpoints.endpoint.first()
            // The server engine with no address typed (there is no default one):
            // nothing to start; Settings ▸ 엔진 asks for it.
            if (!local && !endpoint.isConfigured) return@launch
            val target = if (local) EngineTarget.Local else EngineTarget.Remote(endpoint)
            runCatching { engine.connect(target) }
        }
    }

    /** The board sheet on «로그» — where the old engine tab's route lands (L5-5). */
    fun showEngineLog() = ui.boardLogPane.set(true)
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun ZenythRoot() {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination
    val snackbarHostState = remember { SnackbarHostState() }
    val shell: ShellViewModel = hiltViewModel()
    val connection by shell.state.collectAsStateWithLifecycle()
    val thermalThreads by shell.thermalThreads.collectAsStateWithLifecycle()
    val lessonLink by shell.lessonLink.collectAsStateWithLifecycle()
    val boardLines by shell.boardLines.collectAsStateWithLifecycle()
    val chrome = ShellChrome(
        connection = connection,
        onStartEngine = shell::start,
        // Settings themselves have no way further in.
        onSettings = if (currentRoute?.route == Routes.SETTINGS) {
            null
        } else {
            { navController.navigate(Routes.SETTINGS) { launchSingleTop = true } }
        },
        thermalThreads = thermalThreads,
    )

    val selected = Destination.entries.firstOrNull { dest ->
        currentRoute?.hierarchy?.any { it.route == dest.route } == true
    }
    val onSelect: (Destination) -> Unit = { dest ->
        // Settings lie over a tab; left there, they would be saved as part of it
        // and come back with it.
        if (navController.currentDestination?.route == Routes.SETTINGS) navController.popBackStack()
        navController.navigate(dest.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }
    LaunchedEffect(lessonLink) {
        if (lessonLink != null && selected != Destination.Joseki) onSelect(Destination.Joseki)
    }
    val researchLink by shell.researchLink.collectAsStateWithLifecycle()
    // A link opened over a bot game shows the board it changed. Before the
    // research effect: a bot game sent to review changes the board too, and
    // belongs on the research tab.
    var seenLines by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(boardLines) {
        val fresh = boardLines > seenLines
        seenLines = boardLines
        if (fresh && selected == Destination.Play && researchLink == null) onSelect(Destination.Board)
    }
    LaunchedEffect(researchLink) {
        if (researchLink != null) onSelect(Destination.Research)
    }
    val onBoard: () -> Unit = { onSelect(Destination.Board) }
    // The same five tabs in either mode (L5-5): expert mode guards dangerous
    // writes now, not whole screens — the DB editor is the library's, for all.
    val destinations = Destination.entries
    val look = LocalLook.current
    val plan = LocalMotionPlan.current
    val reduced = LocalReducedMotion.current
    val motion = remember(look, plan, reduced) {
        ScreenMotion(tabs = plan.tabs && !reduced, pages = plan.pages && !reduced, cupertino = look.cupertino)
    }
    val blur = LocalUiPrefs.current?.effectBlur?.state?.collectAsStateWithLifecycle()?.value == true
    val frost = rememberFrost()
    // The tab on the screen, for the next one to know which side it comes from; -1 before the first.
    val lastTab = remember { intArrayOf(-1) }
    val tabPage: @Composable (Destination, @Composable () -> Unit) -> Unit = { tab, content ->
        val side = remember {
            val from = lastTab[0]
            if (from < 0 || from == tab.ordinal || !plan.tabs) null else if (tab.ordinal > from) 1 else -1
        }
        SideEffect { lastTab[0] = tab.ordinal }
        Arriving(side, Modifier.fillMaxSize(), content)
    }

    CompositionLocalProvider(
        LocalSnackbarHostState provides snackbarHostState,
        LocalShellChrome provides chrome,
    ) {
        // One flat page behind every screen (M1: Mornye's pages are flat).
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            val rail = maxWidth >= RailLayoutMin
            // Five labelled items need ~420dp; a phone on its side has less.
            val railLabels = maxHeight >= 420.dp
            Row(Modifier.fillMaxSize()) {
                if (rail) {
                    ZenythRail(
                        selected = selected,
                        onSelect = onSelect,
                        showLabels = railLabels,
                        destinations = destinations,
                    )
                }
                Scaffold(
                    // The rail has taken the side inset; the content must not take it again.
                    modifier = if (rail) {
                        Modifier.consumeWindowInsets(NavigationRailDefaults.windowInsets.only(WindowInsetsSides.Start))
                    } else {
                        Modifier
                    },
                    containerColor = Color.Transparent,
                    // Said outright: Material reads no content colour off a
                    // transparent container and hands down the default black,
                    // which every bare text on a dark page then took (the
                    // research and engine titles, 2026-10-29).
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    snackbarHost = {
                        SnackbarHost(snackbarHostState) { data ->
                            Snackbar(data, shape = MaterialTheme.shapes.medium)
                        }
                    },
                    bottomBar = {
                        // Always there (user request, 2026-10-29: the bar folding away
                        // on scroll was unwanted).
                        // The board and a bot game lay themselves out to the edge; the rest are lists.
                        val list = selected != Destination.Board && selected != Destination.Play
                        val page = MaterialTheme.colorScheme.surface
                        Column(
                            when {
                                rail || !list -> Modifier
                                // The list runs on under a frosted bar, and pales toward the screen's edge.
                                blur -> Modifier.background(Brush.verticalGradient(listOf(page.copy(alpha = 0f), page.copy(alpha = 0.85f))))
                                else -> Modifier.fadeAbove(page)
                            },
                        ) {
                            // A review at work (2026-10-31): on every tab
                            // but research, where its own card is — the board
                            // included, and beside the rail too, since the bar is
                            // now the only place its progress and ⏹ are.
                            DbActivityBar(if (rail) Modifier.navigationBarsPadding() else Modifier)
                            if (selected != Destination.Research) {
                                ResearchBar(
                                    navController,
                                    onOpen = { onSelect(Destination.Research) },
                                    modifier = if (rail) Modifier.navigationBarsPadding() else Modifier,
                                )
                            }
                            if (!rail) {
                                // The board's engine at work, seen from the other tabs (M5).
                                if (selected != Destination.Board) {
                                    BoardMiniBar(navController, onOpen = onBoard)
                                }
                                ZenythBottomBar(selected = selected, onSelect = onSelect, destinations = destinations, frost = frost.takeIf { blur && list })
                            }
                        }
                    },
                ) { padding ->
                    // Frosted, the lists run to the screen's edge and pad their own ends
                    // ([aboveBar]); everything else still ends above the bar.
                    val under = blur && !rail
                    val foot = if (under) padding.calculateBottomPadding() else 0.dp
                    val direction = LocalLayoutDirection.current
                    val outer = if (!under) padding else PaddingValues(
                        start = padding.calculateStartPadding(direction),
                        top = padding.calculateTopPadding(),
                        end = padding.calculateEndPadding(direction),
                    )
                    SharedTransitionLayout(Modifier.padding(outer).then(if (under) Modifier.frostSource(frost) else Modifier)) {
                    val flights = this.takeIf { plan.hero && !reduced }
                    NavHost(
                        navController = navController,
                        startDestination = Destination.Board.route,
                        enterTransition = { motion.enter(this, back = false) },
                        exitTransition = { motion.exit(this, back = false) },
                        popEnterTransition = { motion.enter(this, back = true) },
                        popExitTransition = { motion.exit(this, back = true) },
                    ) {
                        composable(Destination.Board.route) {
                            tabPage(Destination.Board) { Box(Modifier.padding(bottom = foot)) { BoardScreen(engineLog = hiltViewModel<ConnectionViewModel>()) } }
                        }
                        composable(Destination.Research.route) { tabPage(Destination.Research) { UnderBar(foot) { ResearchScreen(open = researchLink, onOpened = shell::researchOpened) } } }
                        composable(Destination.Joseki.route) { tabPage(Destination.Joseki) { UnderBar(foot) { JosekiScreen() } } }
                        // The library tab's own graph, so a page under it keeps the
                        // tab lit and its stack survives a trip to another tab.
                        // One LibraryViewModel for the graph: the grid and a page
                        // read the same notices and selection (L5-6).
                        navigation(route = Destination.Library.route, startDestination = Routes.LIBRARY_HOME) {
                            composable(Routes.LIBRARY_HOME) { entry ->
                                val vm = libraryViewModel(navController, entry)
                                tabPage(Destination.Library) { UnderBar(foot, flights?.let { HeroStage(it, this) }) { LibraryScreen(
                                    viewModel = vm,
                                    onOpenDetail = { id -> navController.navigate(Routes.libraryDetail(id)) },
                                    onBoard = onBoard,
                                    onEditor = { navController.navigate(Routes.LIBRARY_EDIT) },
                                ) } }
                            }
                            composable(
                                Routes.LIBRARY_DETAIL,
                                arguments = listOf(navArgument("id") { type = NavType.StringType }),
                            ) { entry ->
                                val vm = libraryViewModel(navController, entry)
                                val id = entry.arguments?.getString("id").orEmpty()
                                tabPage(Destination.Library) { UnderBar(foot, flights?.let { HeroStage(it, this) }) { LibraryDetailScreen(
                                    viewModel = vm,
                                    id = id,
                                    // Idempotent: a trash sends «back» and the page also
                                    // sees its entry gone — two pops took the whole tab
                                    // away to the board (phone, L5-6).
                                    onBack = {
                                        if (navController.currentBackStackEntry?.id == entry.id) navController.popBackStack()
                                    },
                                    onBoard = onBoard,
                                    onEditor = { navController.navigate(Routes.LIBRARY_EDIT) },
                                ) } }
                            }
                            composable(Routes.LIBRARY_EDIT) {
                                tabPage(Destination.Library) { Box(Modifier.padding(bottom = foot)) {
                                    DatabaseScreen(onLibrary = { navController.popBackStack(Routes.LIBRARY_HOME, inclusive = false) })
                                } }
                            }
                        }
                        composable(Destination.Play.route) { tabPage(Destination.Play) { Box(Modifier.padding(bottom = foot)) { PlayScreen() } } }
                        composable(Routes.SETTINGS) {
                            Arriving(null, Modifier.fillMaxSize()) { UnderBar(foot) { SettingsScreen(onBack = { navController.popBackStack(Routes.SETTINGS, inclusive = true) }) } }
                        }
                        // The two tabs L5-5 took away, kept as routes so a back stack
                        // saved by the older app (or a link) still lands somewhere.
                        composable(Routes.LEGACY_DATABASE) {
                            LaunchedEffect(Unit) { onSelect(Destination.Library) }
                        }
                        composable(Routes.LEGACY_CONNECT) {
                            LaunchedEffect(Unit) {
                                shell.showEngineLog()
                                onBoard()
                            }
                        }
                    }
                    }
                }
            }
        }
    }
}

/** A screen whose lists run under the frosted bar, and the stage its covers fly on. */
@Composable
private fun UnderBar(foot: Dp, stage: HeroStage? = null, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBarInset provides foot, LocalHeroStage provides stage, content = content)
}

/** The library graph's one view model, kept by the graph's own entry. */
@Composable
private fun libraryViewModel(navController: NavHostController, entry: NavBackStackEntry): LibraryViewModel {
    val parent = remember(entry) {
        runCatching { navController.getBackStackEntry(Destination.Library.route) }.getOrDefault(entry)
    }
    return hiltViewModel(parent)
}

/** [ResearchMiniBar] for the board tab's view model, found as [BoardMiniBar] finds it. */
@Composable
private fun ResearchBar(navController: NavHostController, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val backStack by navController.currentBackStackEntryAsState()
    val entry = remember(backStack) {
        runCatching { navController.getBackStackEntry(Destination.Board.route) }.getOrNull()
    } ?: return
    val board: BoardViewModel = hiltViewModel(entry)
    ResearchMiniBar(board, onOpen, modifier)
}

/**
 * [MiniAnalysisBar] for the board tab's own view model. The board is the start
 * destination, so its entry — and the view model the board screen made — stays
 * in the back stack whichever tab is open.
 */
@Composable
private fun BoardMiniBar(navController: NavHostController, onOpen: () -> Unit) {
    val backStack by navController.currentBackStackEntryAsState()
    val entry = remember(backStack) {
        runCatching { navController.getBackStackEntry(Destination.Board.route) }.getOrNull()
    } ?: return
    val board: BoardViewModel = hiltViewModel(entry)
    MiniAnalysisBar(board, onOpen)
}
