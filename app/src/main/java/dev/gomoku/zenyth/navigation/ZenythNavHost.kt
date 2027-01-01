package dev.gomoku.zenyth.navigation

import dev.gomoku.zenyth.feature.board.MiniAnalysisBar
import dev.gomoku.zenyth.feature.board.ResearchMiniBar
import dev.gomoku.zenyth.feature.board.BoardViewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import dev.gomoku.zenyth.core.designsystem.component.LocalUiPrefs
import dev.gomoku.zenyth.core.designsystem.component.LocalSnackbarHostState
import dev.gomoku.zenyth.core.designsystem.component.RailLayoutMin
import dev.gomoku.zenyth.core.designsystem.component.ShellChrome
import dev.gomoku.zenyth.core.designsystem.theme.MOTION_QUICK
import dev.gomoku.zenyth.core.designsystem.theme.themeFollowsSystem
import dev.gomoku.zenyth.core.model.ConnectionState
import dev.gomoku.zenyth.core.model.EngineTarget
import dev.gomoku.zenyth.data.prefs.EndpointStore
import dev.gomoku.zenyth.data.prefs.UiPrefs
import dev.gomoku.zenyth.domain.repository.EngineRepository
import dev.gomoku.zenyth.domain.repository.GameRepository
import dev.gomoku.zenyth.domain.repository.SettingsRepository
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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The shell's own state: the engine for the top-bar chip and the tab dot, and
 * the theme switch.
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
    private val settings: SettingsRepository,
    private val ui: UiPrefs,
    game: GameRepository,
) : ViewModel() {
    val state: StateFlow<ConnectionState> = engine.state
    val thermalThreads: StateFlow<Int?> = engine.thermalThreads

    /** A curriculum link waiting: the shell moves to the joseki tab, which opens it. */
    val lessonLink = links.lesson

    private val _playing = MutableStateFlow(false)

    /** «봇과 대국» is open in the board tab's place. */
    val playing: StateFlow<Boolean> = _playing.asStateFlow()

    val researchLink = links.research

    fun researchOpened() = links.consumeResearch()

    fun openPlay(open: Boolean) {
        _playing.value = open
    }

    val dark: StateFlow<Boolean> = settings.settings.map { it.darkMode }
        .stateIn(viewModelScope, SharingStarted.Eagerly, settings.settings.value.darkMode)

    init {
        // A line put on the board from elsewhere — a link, a joseki, a review — wants the
        // board seen. One more stone is only that board's own engine answering.
        viewModelScope.launch {
            var shown = game.position.value.moves
            game.position.collect { now ->
                if (now.moves != shown && now.moves.dropLast(1) != shown) _playing.value = false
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

    fun toggleTheme() {
        viewModelScope.launch { settings.set("darkMode", if (dark.value) "0" else "1") }
    }
}

@Composable
fun ZenythRoot() {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination
    val snackbarHostState = remember { SnackbarHostState() }
    val shell: ShellViewModel = hiltViewModel()
    val connection by shell.state.collectAsStateWithLifecycle()
    val thermalThreads by shell.thermalThreads.collectAsStateWithLifecycle()
    val dark by shell.dark.collectAsStateWithLifecycle()
    val lessonLink by shell.lessonLink.collectAsStateWithLifecycle()
    val playing by shell.playing.collectAsStateWithLifecycle()
    LaunchedEffect(lessonLink) {
        if (lessonLink != null && currentRoute?.route != Destination.Joseki.route) {
            navController.navigate(Destination.Joseki.route) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }
    // What is on screen, which is not settings.txt line 27 when the theme
    // follows the phone. The switch picks the opposite of it, and picking is a
    // choice: it leaves «기기 설정».
    val shownDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val prefs = LocalUiPrefs.current
    val chrome = ShellChrome(
        connection = connection,
        dark = shownDark,
        onStartEngine = shell::start,
        onToggleTheme = {
            prefs?.themeFollowsSystem?.set(false)
            if (dark == shownDark) shell.toggleTheme()
        },
        thermalThreads = thermalThreads,
    )

    val selected = Destination.entries.firstOrNull { dest ->
        currentRoute?.hierarchy?.any { it.route == dest.route } == true
    }
    val onSelect: (Destination) -> Unit = { dest ->
        navController.navigate(dest.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }
    val researchLink by shell.researchLink.collectAsStateWithLifecycle()
    LaunchedEffect(researchLink) {
        if (researchLink != null) {
            shell.openPlay(false)
            onSelect(Destination.Research)
        }
    }
    // To the board itself, not to a bot game open in its place.
    val onBoard: () -> Unit = {
        shell.openPlay(false)
        onSelect(Destination.Board)
    }
    // The same five tabs in either mode (L5-5): expert mode guards dangerous
    // writes now, not whole screens — the DB editor is the library's, for all.
    val destinations = Destination.entries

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
                        Column {
                            // A review or a proof at work (2026-10-31): on every tab
                            // but research, where its own card is — the board
                            // included, and beside the rail too, since the bar is
                            // now the only place its progress and ⏹ are.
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
                                ZenythBottomBar(selected = selected, onSelect = onSelect, destinations = destinations)
                            }
                        }
                    },
                ) { padding ->
                    NavHost(
                        navController = navController,
                        startDestination = Destination.Board.route,
                        modifier = Modifier.padding(padding),
                        // QuietSwitch's rule for every screen change: a crossfade, 150 ms.
                        // Navigation's own default is a 700 ms fade.
                        enterTransition = { fadeIn(tween(MOTION_QUICK)) },
                        exitTransition = { fadeOut(tween(MOTION_QUICK)) },
                        popEnterTransition = { fadeIn(tween(MOTION_QUICK)) },
                        popExitTransition = { fadeOut(tween(MOTION_QUICK)) },
                    ) {
                        composable(Destination.Board.route) {
                            if (playing) {
                                PlayScreen(onBack = { shell.openPlay(false) })
                            } else {
                                BoardScreen(
                                    engineLog = hiltViewModel<ConnectionViewModel>(),
                                    onPlay = { shell.openPlay(true) },
                                )
                            }
                        }
                        composable(Destination.Research.route) { ResearchScreen(open = researchLink, onOpened = shell::researchOpened) }
                        composable(Destination.Joseki.route) { JosekiScreen() }
                        // The library tab's own graph, so a page under it keeps the
                        // tab lit and its stack survives a trip to another tab.
                        // One LibraryViewModel for the graph: the grid and a page
                        // read the same notices and selection (L5-6).
                        navigation(route = Destination.Library.route, startDestination = Routes.LIBRARY_HOME) {
                            composable(Routes.LIBRARY_HOME) { entry ->
                                val vm = libraryViewModel(navController, entry)
                                LibraryScreen(
                                    viewModel = vm,
                                    onOpenDetail = { id -> navController.navigate(Routes.libraryDetail(id)) },
                                    onBoard = onBoard,
                                    onEditor = { navController.navigate(Routes.LIBRARY_EDIT) },
                                )
                            }
                            composable(
                                Routes.LIBRARY_DETAIL,
                                arguments = listOf(navArgument("id") { type = NavType.StringType }),
                            ) { entry ->
                                val vm = libraryViewModel(navController, entry)
                                val id = entry.arguments?.getString("id").orEmpty()
                                LibraryDetailScreen(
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
                                )
                            }
                            composable(Routes.LIBRARY_EDIT) {
                                DatabaseScreen(onLibrary = { navController.popBackStack(Routes.LIBRARY_HOME, inclusive = false) })
                            }
                        }
                        composable(Destination.Settings.route) { SettingsScreen() }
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
