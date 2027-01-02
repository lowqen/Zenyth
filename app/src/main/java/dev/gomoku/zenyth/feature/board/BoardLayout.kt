package dev.gomoku.zenyth.feature.board

import dev.gomoku.zenyth.core.designsystem.component.QuietSwitch
import dev.gomoku.zenyth.core.designsystem.theme.TonalRamp
import dev.gomoku.zenyth.core.designsystem.component.WavyProgress
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.Color
import dev.gomoku.zenyth.core.designsystem.component.rememberCalmFling
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import dev.gomoku.zenyth.core.designsystem.component.ZenythSegmented
import dev.gomoku.zenyth.core.designsystem.component.ZenythTopBar
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.designsystem.component.ShellActions
import dev.gomoku.zenyth.core.designsystem.theme.ZenythTheme

/**
 * Height of the move toolbar's row under the board: the 56dp keys with 12dp
 * of air above and below, so the group reads as the board's and not as the
 * sheet's head (device review, 2026-10-29: at 64 the sheet's grip sat right
 * under ▶).
 */
internal val ToolbarHeight = 80.dp

/** The sheet's handle: a 4dp grip with 10dp above and below it. */
internal val SheetHandleHeight = 24.dp

/** The least of the sheet that always shows: its handle and the summary line. */
internal val MinPeek = SheetHandleHeight + SummaryHeight

/** How a phone held upright splits its height: the board, the toolbar, the sheet's peek. */
internal data class PortraitMetrics(val side: Dp, val peek: Dp)

/**
 * The board first, and the sheet gets what is left.
 *
 * The board takes the width (less the eval bar). Whatever height remains under
 * it and the toolbar is the sheet's peek, so at rest the sheet never covers a
 * point of the board. Only when the screen is too short for that — less than
 * [minPeek] would be left — does the board give up height, and then exactly
 * enough for the handle and the summary line.
 */
internal fun portraitMetrics(width: Dp, height: Dp, evalBar: Dp, toolbar: Dp, minPeek: Dp): PortraitMetrics {
    val side = max(0.dp, min(width - evalBar, height - toolbar - minPeek))
    return PortraitMetrics(side = side, peek = height - side - toolbar)
}

/**
 * The board screen held upright (UI overhaul P3): the board stays where it is,
 * and the cards come up over it on a sheet.
 *
 * It used to be one long scroll — board, move bar, cards — so reading the
 * engine card meant pushing the board off the top of the screen. Now the board
 * and its toolbar are pinned, and the cards live on a sheet that rests below
 * them showing the [summary] line (best move, win rate, depth, speed) and is
 * pulled up to read the rest.
 *
 * Two resting places, not three: Material's standard sheet, whose drag, nested
 * scroll and accessibility actions are tested, rather than a hand-made one with
 * a half stop. A half stop can come later if it is missed.
 */
@Composable
internal fun BoardPortrait(
    ui: BoardUiState,
    board: @Composable (Modifier) -> Unit,
    toolbar: @Composable () -> Unit,
    summary: @Composable () -> Unit,
    cards: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
    sheetUp: Boolean = false,
    paneTabs: (@Composable () -> Unit)? = null,
    showLog: Boolean = false,
    logPane: @Composable (Modifier) -> Unit = {},
) = BoardPortrait(
    showBar = ui.showEvalBar,
    eval = { ui.eval },
    timedRun = { ui.timedRun() },
    board = board,
    toolbar = toolbar,
    summary = summary,
    cards = cards,
    modifier = modifier,
    sheetUp = sheetUp,
    paneTabs = paneTabs,
    showLog = showLog,
    logPane = logPane,
)

/**
 * [BoardPortrait] from what it reads itself: whether the eval bar shows, and —
 * read only where they are drawn, so an engine line does not compose the
 * sheet again — the bar's value and the timed run's wave.
 *
 * Under the summary line the sheet's head carries [paneTabs], the board's
 * [개요 | 로그] (L5-5, Zenyth Web's U2): «개요» is the [cards], «로그» the
 * [logPane] — the engine's state and console, given the sheet's whole height so
 * the console can use it. The tabs are not counted in [MinPeek], so the board
 * keeps its size; on most phones the peek is taller and they show at rest.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BoardPortrait(
    showBar: Boolean,
    eval: () -> EvalView?,
    timedRun: () -> TimedRun?,
    board: @Composable (Modifier) -> Unit,
    toolbar: @Composable () -> Unit,
    summary: @Composable () -> Unit,
    cards: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
    sheetUp: Boolean = false,
    paneTabs: (@Composable () -> Unit)? = null,
    showLog: Boolean = false,
    logPane: @Composable (Modifier) -> Unit = {},
) {
    StoneTheme {
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        ZenythTopBar(title = tr("보드", "Board", "棋盘", "盤"), height = 48.dp)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            // A 4dp gutter left of the bar, so it does not touch the screen edge.
            val bar = if (showBar) evalBarWidth(compact = true) + 8.dp else 0.dp
            val metrics = portraitMetrics(maxWidth, maxHeight, bar, ToolbarHeight, MinPeek)
            val scaffold = rememberBottomSheetScaffoldState(
                bottomSheetState = rememberStandardBottomSheetState(
                    initialValue = if (sheetUp) SheetValue.Expanded else SheetValue.PartiallyExpanded,
                ),
            )
            BottomSheetScaffold(
                scaffoldState = scaffold,
                sheetPeekHeight = metrics.peek,
                // Mornye's queue sheet: a big top corner.
                sheetShape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
                sheetContainerColor = MaterialTheme.colorScheme.surface,
                sheetShadowElevation = 3.dp,
                sheetDragHandle = { SheetHandle() },
                // The page shows through behind the board.
                containerColor = Color.Transparent,
                sheetContent = {
                    summary()
                    SheetRule(timedRun)
                    paneTabs?.invoke()
                    QuietSwitch(showLog, Modifier.fillMaxWidth()) { log -> if (log) {
                        // The sheet's full height: the console wants what is left.
                        logPane(Modifier.fillMaxWidth().fillMaxHeight().padding(ZenythTheme.tokens.screenPadding))
                    } else {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState(), flingBehavior = rememberCalmFling())
                                .padding(ZenythTheme.tokens.screenPadding),
                            verticalArrangement = Arrangement.spacedBy(ZenythTheme.tokens.listGap),
                            content = cards,
                        )
                    } }
                },
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                        BoardWithBar(
                            eval,
                            showBar,
                            compact = true,
                            side = metrics.side,
                            board = board,
                            modifier = Modifier.padding(start = if (showBar) 4.dp else 0.dp),
                        )
                    }
                    Box(Modifier.fillMaxWidth().height(ToolbarHeight), contentAlignment = Alignment.Center) {
                        toolbar()
                    }
                }
            }
        }
    }
    }
}

/**
 * On its side: the board on the left at full height, everything else in a
 * column on the right — the engine chip and theme switch at its top (there is
 * no header, P2), then the mode, the summary line, [개요 | 로그] (L5-5) over the
 * cards or the log pane, and the toolbar at its foot.
 */
@Composable
internal fun BoardLandscape(
    ui: BoardUiState,
    board: @Composable (Modifier) -> Unit,
    toolbar: @Composable () -> Unit,
    summary: @Composable () -> Unit,
    cards: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
    paneTabs: (@Composable () -> Unit)? = null,
    showLog: Boolean = false,
    logPane: @Composable (Modifier) -> Unit = {},
) = BoardLandscape(
    showBar = ui.showEvalBar,
    eval = { ui.eval },
    board = board,
    toolbar = toolbar,
    summary = summary,
    cards = cards,
    modifier = modifier,
    paneTabs = paneTabs,
    showLog = showLog,
    logPane = logPane,
)

/** [BoardLandscape] from what it reads itself; see the portrait's. */
@Composable
internal fun BoardLandscape(
    showBar: Boolean,
    eval: () -> EvalView?,
    board: @Composable (Modifier) -> Unit,
    toolbar: @Composable () -> Unit,
    summary: @Composable () -> Unit,
    cards: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
    paneTabs: (@Composable () -> Unit)? = null,
    showLog: Boolean = false,
    logPane: @Composable (Modifier) -> Unit = {},
) {
    StoneTheme {
    BoxWithConstraints(modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        val side = min(maxHeight - 16.dp, maxWidth * 0.62f)
        Row(Modifier.fillMaxSize().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BoardWithBar(eval, showBar, compact = false, side = side, board = board)
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ShellActions(Modifier.align(Alignment.End))
                summary()
                paneTabs?.invoke()
                QuietSwitch(showLog, Modifier.weight(1f).fillMaxWidth()) { log -> if (log) {
                    logPane(Modifier.fillMaxSize())
                } else {
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState(), flingBehavior = rememberCalmFling()),
                        verticalArrangement = Arrangement.spacedBy(ZenythTheme.tokens.listGap),
                        content = cards,
                    )
                } }
                toolbar()
            }
        }
    }
    }
}

/** The eval bar beside a board of side [side]; the bar is as tall as the board. */
@Composable
internal fun BoardWithBar(
    eval: () -> EvalView?,
    showBar: Boolean,
    compact: Boolean,
    side: Dp,
    board: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Top) {
        if (showBar) {
            VerticalEvalBar(eval(), Modifier.width(evalBarWidth(compact)).height(side), compact = compact)
        }
        board(Modifier.size(side))
    }
}

/**
 * The line between the summary and the cards: while the engine runs against a
 * clock, how much of it has gone, as a wave ([WavyProgress], M5); otherwise a
 * hairline.
 */
@Composable
private fun SheetRule(timedRun: () -> TimedRun?) {
    val run = timedRun()
    Box(
        Modifier.fillMaxWidth().height(10.dp).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (run != null) {
            TimedWave(run)
        } else {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

/**
 * The board's [개요 | 로그] (L5-5, Zenyth Web's `PaneTabs`): the same place, two
 * things to open in it — the cards, or the engine's state and console.
 */
@Composable
internal fun BoardPaneTabs(showLog: Boolean, onSelect: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    ZenythSegmented(
        options = listOf(false to tr("개요", "Overview", "概览", "概要"), true to tr("로그", "Log", "日志", "ログ")),
        selection = showLog,
        onSelect = onSelect,
        modifier = modifier,
        fill = true,
    )
}

/**
 * The engine running against a clock, as the wave sees it: where it is known to
 * be ([fraction]), how fast it goes on its own ([perSecond]) and what makes one
 * run differ from the next ([run]).
 */
internal data class TimedRun(val fraction: Float, val perSecond: Float, val run: Any)

/**
 * A timed analysis (the engine's own reported time against the limit) or, in a
 * game with a time control, the engine thinking on its move. The game has no
 * reported time to read, so its wave starts when the move does and runs on the
 * clock — one run per move.
 */
internal fun BoardUiState.timedRun(): TimedRun? = when {
    analyzing && analysisSec > 0 && !stale ->
        TimedRun((shown?.stats?.timeMs ?: 0L) / (analysisSec * 1000f), 1f / analysisSec, "analysis")
    game.thinking && moveTimeMs > 0 -> TimedRun(0f, 1000f / moveTimeMs, moveCount)
    else -> null
}

/** [WavyProgress] for a [TimedRun]: a new run is a new wave. */
@Composable
internal fun TimedWave(run: TimedRun, modifier: Modifier = Modifier) {
    key(run.run) {
        WavyProgress(run.fraction, modifier, perSecond = run.perSecond)
    }
}

/**
 * The board screen's ▶ is a stone — black by day, white at night — and
 * everything else is the app's own colours.
 *
 * The whole page used to be drawn from the wood's hue, with two rounds of wood
 * light behind the board (M5); the yellow around the board was unwanted (user
 * request, 2027-01-01). The stones stay, as the violet ▶ they replaced was
 * unwanted before that (device review, 2026-10-29).
 */
@Composable
internal fun StoneTheme(content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val stone = remember(scheme) {
        val dark = scheme.surface.luminance() < 0.5f
        scheme.copy(
            primary = StoneInk.tone(if (dark) 92 else 22),
            onPrimary = StoneInk.tone(if (dark) 12 else 99),
        )
    }
    MaterialTheme(colorScheme = stone, content = content)
}

/** Grey without a hue. */
private val StoneInk = TonalRamp(hue = 0f, chroma = 0f)

/** A grip, not Material's 48dp handle: the peek is height the board gave up. */
@Composable
private fun SheetHandle() {
    Box(Modifier.fillMaxWidth().height(SheetHandleHeight), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(width = 32.dp, height = 4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        )
    }
}
