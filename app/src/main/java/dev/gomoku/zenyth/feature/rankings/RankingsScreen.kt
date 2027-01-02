package dev.gomoku.zenyth.feature.rankings

import dev.gomoku.zenyth.feature.research.Block
import dev.gomoku.zenyth.feature.research.ResearchLead
import dev.gomoku.zenyth.feature.research.ResearchEdges
import dev.gomoku.zenyth.core.designsystem.component.ZenythSegmented
import androidx.compose.material.icons.outlined.Leaderboard
import dev.gomoku.zenyth.feature.data.GameDataGate
import dev.gomoku.zenyth.feature.settings.SearchPill
import dev.gomoku.zenyth.core.designsystem.component.aboveBar
import dev.gomoku.zenyth.core.designsystem.component.ChipRow
import dev.gomoku.zenyth.core.designsystem.component.ZenythFilterChip
import dev.gomoku.zenyth.core.designsystem.component.rememberCalmFling
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.AssistChip
import dev.gomoku.zenyth.core.designsystem.component.FlatCard as Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.gomoku.zenyth.core.designsystem.component.MiniBoard
import dev.gomoku.zenyth.core.designsystem.component.EmptyState
import dev.gomoku.zenyth.core.designsystem.theme.ZenythTheme
import dev.gomoku.zenyth.core.designsystem.theme.tabular
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.Opening26
import dev.gomoku.zenyth.core.model.RankSide
import dev.gomoku.zenyth.core.model.ResultSplit

/**
 * 랭킹 — how the 26 openings and the five-move shapes did in real games. All of
 * it is counted from RenjuNet's games, so without them the tab is the guide to
 * adding them ([GameDataGate]).
 */
@Composable
fun RankingsScreen(modifier: Modifier = Modifier) {
    GameDataGate(
        note = tr(
            "26주형과 5수 모양이 실전에서 얼마나 나왔고 얼마나 이겼는지 볼 수 있어요",
            "See how often the 26 openings and the 5th-move shapes were played, and how they scored",
            "可以查看 26 种开局与第 5 手形状在实战中的出现次数和胜率",
            "26珠型と5手目の形が、実戦でどれだけ現れ、どれだけ勝ったかを見られます",
        ),
        modifier = modifier,
    ) { Rankings() }
}

@Composable
private fun Rankings(viewModel: RankingsViewModel = hiltViewModel()) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    RankingsPage(
        ui,
        RankingsActions(
            onFilter = viewModel::onOpenFilter,
            onDismissError = viewModel::onDismissError,
            onTab = viewModel::onSelectTab,
            onDirect = viewModel::onDirectFilter,
            onThreeSort = viewModel::onThreeSort,
            onFiveSort = viewModel::onFiveSort,
            onFiveQuery = viewModel::onFiveQueryChange,
        ),
    )
    if (ui.filterSheetOpen) {
        FilterSheet(ui, viewModel)
    }
}

internal class RankingsActions(
    val onFilter: () -> Unit = {},
    val onDismissError: () -> Unit = {},
    val onTab: (RankTab) -> Unit = {},
    val onDirect: (DirectFilter) -> Unit = {},
    val onThreeSort: (RankSort) -> Unit = {},
    val onFiveSort: (RankSort) -> Unit = {},
    val onFiveQuery: (String) -> Unit = {},
)

@Composable
internal fun RankingsPage(ui: RankingsUiState, actions: RankingsActions, modifier: Modifier = Modifier) {
    // The lead card scrolls away with the list: pinned, it kept a third of a
    // phone screen for controls nobody touches while reading down the list.
    val top: LazyGridScope.() -> Unit = {
        fullWidth("lead") { Block { Lead(ui, actions) } }
        ui.error?.let { fullWidth("error") { ErrorBanner(it, actions.onDismissError) } }
    }
    when (ui.tab) {
        RankTab.THREE_MOVE -> ThreeMoveTab(ui, top, modifier.fillMaxSize())
        RankTab.FIVE_MOVE -> FiveMoveTab(ui, actions, top, modifier.fillMaxSize())
    }
}

/** One item across the whole grid — the controls that lead each list. */
private fun LazyGridScope.fullWidth(key: String, content: @Composable () -> Unit) {
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }
}

/** How many games are counted, the filter, which of the two lists, and its order. */
@Composable
private fun Lead(ui: RankingsUiState, actions: RankingsActions) {
    val counted = if (ui.tab == RankTab.THREE_MOVE && ui.filterActive) ui.threeTotalGames else ui.freqGameCount
    ResearchLead(
        Icons.Outlined.Leaderboard,
        title = tr("실전 %,d판", "%,d games", "实战 %,d 盘", "実戦 %,d局").format(counted),
        note = if (ui.filterActive) tr("필터: ", "Filter: ", "筛选：", "フィルター: ") + selectedLabel(ui) else tr("RenjuNet 대국 전체", "All RenjuNet games", "全部 RenjuNet 对局", "RenjuNet の全対局"),
        trailing = {
            ZenythFilterChip(
                selected = ui.filterActive,
                onClick = actions.onFilter,
                label = { Text(tr("필터", "Filter", "筛选", "フィルター")) },
                leadingIcon = { Icon(Icons.Filled.FilterList, contentDescription = null, modifier = Modifier.size(18.dp)) },
            )
        },
    ) {
        ZenythSegmented(
            options = listOf(
                RankTab.THREE_MOVE to tr("3수 (주형)", "Move 3 (openings)", "第3手 (开局)", "3手目 (珠型)"),
                RankTab.FIVE_MOVE to tr("5수 모양", "Move 5 shapes", "第5手形状", "5手目の形"),
            ),
            selection = ui.tab,
            onSelect = actions.onTab,
            fill = true,
        )
        // The chips carry 48dp of touch room: rows of them need no more between.
        Column {
        if (ui.tab == RankTab.THREE_MOVE) {
            ChipRow {
                DirectFilter.entries.forEach { df ->
                    ZenythFilterChip(
                        selected = ui.directFilter == df,
                        onClick = { actions.onDirect(df) },
                        label = {
                            Text(
                                when (df) {
                                    DirectFilter.ALL -> tr("전체", "All", "全部", "すべて")
                                    DirectFilter.DIRECT -> tr("직접(直)", "Direct", "直接(直)", "直接")
                                    DirectFilter.INDIRECT -> tr("간접(間)", "Indirect", "间接(间)", "間接")
                                },
                            )
                        },
                    )
                }
            }
            SortChips(ui.sortOptions(RankTab.THREE_MOVE), ui.threeSort, ui.scoringSide, actions.onThreeSort)
        } else {
            SortChips(ui.sortOptions(RankTab.FIVE_MOVE), ui.fiveSort, ui.scoringSide, actions.onFiveSort)
        }
        }
    }
}

private fun selectedLabel(ui: RankingsUiState): String = buildString {
    if (ui.selectedPlayers.isNotEmpty()) append(ui.selectedPlayers.first().name)
    val rules = ui.filter.ruleIndices.size
    if (rules > 0) { if (isNotEmpty()) append("·"); append(tr("룰$rules", "rule$rules", "规则$rules", "規定${rules}")) }
    val extra = ui.selectedPlayers.size - 1
    if (extra > 0) append(" +$extra")
    // A side on its own is a whole filter — it decides which side the win-rate
    // sort reads — so without this the chip could read "필터·" and name nothing.
    val side = when (ui.filter.side) {
        RankSide.BLACK -> tr("흑", "Black", "黑", "黒")
        RankSide.WHITE -> tr("백", "White", "白", "白")
        RankSide.EITHER -> ""
    }
    if (side.isNotEmpty()) { if (isNotEmpty()) append("·"); append(side) }
}

@Composable
private fun ErrorBanner(message: String, onDismiss: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(message, color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onDismiss) { Text(tr("닫기", "Close", "关闭", "閉じる")) }
        }
    }
}

// ---------------- 3-move tab ----------------

@Composable
private fun ThreeMoveTab(
    ui: RankingsUiState,
    top: LazyGridScope.() -> Unit,
    modifier: Modifier,
) {
    // A re-sorted or re-filtered list is a *new* list, and a lazy list keeps the
    // item that was on screen: it re-finds it by key and scrolls to wherever it
    // landed, which drops the user into the middle of a ranking they just asked
    // to see from the top. Reset when the content itself changes — an identical
    // list (toggling a sort with no dataset loaded) compares equal and is left
    // alone, so an idle recomposition never yanks the scroll.
    val gridState = rememberLazyGridState()
    LaunchedEffect(ui.openingCards) { gridState.scrollToItem(0) }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 158.dp),
        state = gridState,
        modifier = modifier,
        contentPadding = aboveBar(ResearchEdges),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        top()
        items(ui.openingCards, key = { it.index }) { card ->
            OpeningCardView(card, ui.freqLoaded, ui.threeTotalGames)
        }
    }
}

@Composable
private fun OpeningCardView(card: OpeningCard, freqLoaded: Boolean, totalGames: Int) {
    Card {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // 直 / 間 is a category, not a result, so it no longer borrows
                // the black-won / white-won colours.
                Text(card.abbr, style = MaterialTheme.typography.titleMedium,
                    color = if (card.direct) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.tertiary,
                    fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(6.dp))
                Text("${card.korean} · ${card.romaji}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(6.dp))
            MiniBoard(card.moves, Modifier.fillMaxWidth().height(120.dp))
            Spacer(Modifier.height(6.dp))
            if (freqLoaded && card.split != null && card.split.total > 0) {
                val pct = if (totalGames > 0) card.split.total * 100.0 / totalGames else 0.0
                Text(tr("%,d판 · %.1f%%", "%,d games · %.1f%%", "%,d 盘 · %.1f%%", "%,d局 · %.1f%%").format(card.split.total, pct),
                    style = MaterialTheme.typography.labelMedium.tabular())
                Spacer(Modifier.height(4.dp))
                ResultBar(card.split)
            } else if (!freqLoaded) {
                // The same height while the data loads, so the grid does not jump.
                Text(" ", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(MaterialTheme.shapes.extraSmall)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                )
            }
        }
    }
}

// ---------------- 5-move tab ----------------

@Composable
private fun FiveMoveTab(
    ui: RankingsUiState,
    actions: RankingsActions,
    top: LazyGridScope.() -> Unit,
    modifier: Modifier,
) {
    // Same as the 3-move grid: a new ordering starts at the top. A filter change
    // can drop every visible key, so the list would otherwise hold a raw index —
    // the middle of the old scroll. The search box is near the top, so typing
    // into it never scrolls it out of sight.
    val fiveState = rememberLazyGridState()
    LaunchedEffect(ui.fiveRows) { fiveState.scrollToItem(0) }
    // The same adaptive grid the 3-move tab uses: one column on a phone,
    // two or more on a tablet, from one number instead of a breakpoint.
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 320.dp),
        modifier = modifier,
        state = fiveState,
        contentPadding = aboveBar(ResearchEdges),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        top()
        fullWidth("search") {
            SearchPill(ui.fiveQuery, actions.onFiveQuery, hint = tr("수순 찾기 (예: h8 i9)", "Find a move order (e.g. h8 i9)", "搜索手顺 (例: h8 i9)", "手順を探す (例: h8 i9)"))
        }
        if (ui.fiveRows.isEmpty()) {
            fullWidth("empty") {
                EmptyState(
                    icon = Icons.Filled.BarChart,
                    title = tr("표시할 모양이 없습니다", "Nothing to show", "没有可显示的形状", "表示する形がありません"),
                    body = tr(
                        "검색이나 필터를 바꿔 보세요",
                        "Try another search or filter",
                        "请换一个搜索或筛选条件",
                        "検索やフィルターを変えてみてください",
                    ),
                )
            }
        }
        items(ui.fiveRows, key = { it.repMoves }) { row ->
            FiveRowView(row, ui.freqGameCount)
        }
    }
}


@Composable
private fun FiveRowView(row: FiveRow, totalGames: Int) {
    Card {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            MiniBoard(row.moves, Modifier.size(76.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        if (row.openingIndex in 0 until 26) Opening26.abbr[row.openingIndex] else "—",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (row.openingIndex in 0..12) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.tertiary,
                    )
                    Text(
                        tr("실전 %,d판", "%,d games", "实战 %,d 盘", "実戦 %,d局").format(row.count) +
                            if (totalGames > 0) " · %.2f%%".format(row.count * 100.0 / totalGames) else "",
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(row.repMoves,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace))
                row.split?.let { if (it.total > 0) { Spacer(Modifier.height(4.dp)); ResultBar(it) } }
            }
        }
    }
}

// ---------------- shared bits ----------------

/**
 * How the list below is ordered, as chips. Both tabs use it, and both get their
 * options from [RankingsUiState.sortOptions] — so the win-rate ordering appears
 * and disappears with the filter in one place rather than two.
 *
 * Nothing is drawn when there is only one way to order the list: a single chip
 * that is always selected is a label pretending to be a control.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SortChips(
    options: List<RankSort>,
    current: RankSort,
    side: RankSide,
    onSort: (RankSort) -> Unit,
) {
    if (options.size < 2) return
    ChipRow {
        options.forEach { sort ->
            ZenythFilterChip(
                selected = current == sort,
                onClick = { onSort(sort) },
                label = { Text(sortLabel(sort, side)) },
            )
        }
    }
    // Said out loud, because the order will not always match the percentages on
    // the cards and that looks like a bug until you know why.
    if (current == RankSort.WIN_RATE) {
        Text(
            tr("대국 수가 적은 모양은 아래로 내려갑니다 (1판 100%는 20판 55%보다 아래).",
                "Shapes with few games rank lower — 100% from one game sits below 55% from twenty.",
                "对局数少的形状排在后面 (1 盘 100% 排在 20 盘 55% 之后)。",
                "対局数の少ない形は下に並びます (1局で100%は、20局で55%より下)。"),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The win-rate chip names the side, because that is the one thing about it that
 *  changes underneath the user: it follows the filter's side selection. */
private fun sortLabel(sort: RankSort, side: RankSide): String = when (sort) {
    RankSort.NUMBER -> tr("번호순", "By number", "按编号", "番号順")
    RankSort.GAMES -> tr("실전순", "By games", "按实战数", "実戦数順")
    RankSort.WIN_RATE ->
        if (side == RankSide.WHITE) tr("백 승률순", "White win rate", "按白胜率", "白の勝率順")
        else tr("흑 승률순", "Black win rate", "按黑胜率", "黒の勝率順")
}

@Composable
private fun ResultBar(split: ResultSplit) {
    val decided = (split.blackWins + split.draws + split.whiteWins).coerceAtLeast(1)
    val colors = ZenythTheme.colors
    Column {
        Row(Modifier.fillMaxWidth().height(10.dp).clip(MaterialTheme.shapes.extraSmall)) {
            Box(Modifier.weight(split.blackWins.toFloat().coerceAtLeast(0.001f)).fillMaxHeight().background(colors.resultBlack))
            Box(Modifier.weight(split.draws.toFloat().coerceAtLeast(0.001f)).fillMaxHeight().background(colors.resultDraw))
            Box(Modifier.weight(split.whiteWins.toFloat().coerceAtLeast(0.001f)).fillMaxHeight().background(colors.resultWhite))
        }
        Text(tr("흑 ${pct(split.blackWins, decided)} · 무 ${pct(split.draws, decided)} · 백 ${pct(split.whiteWins, decided)}", "Black ${pct(split.blackWins, decided)} · draw ${pct(split.draws, decided)} · White ${pct(split.whiteWins, decided)}", "黑 ${pct(split.blackWins, decided)} · 和 ${pct(split.draws, decided)} · 白 ${pct(split.whiteWins, decided)}", "黒 ${pct(split.blackWins, decided)} · 分 ${pct(split.draws, decided)} · 白 ${pct(split.whiteWins, decided)}"),
            style = MaterialTheme.typography.labelSmall.tabular(),
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun pct(part: Int, total: Int): String =
    if (total <= 0) "0%" else "%.0f%%".format(part * 100.0 / total)

// ---------------- filter sheet ----------------

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FilterSheet(ui: RankingsUiState, vm: RankingsViewModel) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = vm::onCloseFilter, sheetState = sheetState) {
        // Everything above the actions scrolls, and `weight(1f, fill = false)`
        // is what keeps the actions on screen: it lets this block wrap its
        // content while it is short, and caps it at the space left over once the
        // buttons have theirs. Before, the sheet was one unscrolling Column, so
        // picking a player — which adds a 180dp suggestion list and then a row of
        // chips — grew it past the screen and cut «적용» and «필터 초기화» off the
        // bottom, with no way to reach them.
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState(), flingBehavior = rememberCalmFling())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(tr("필터", "Filter", "筛选", "フィルター"), style = MaterialTheme.typography.titleLarge)

            // dataset
            if (ui.freqLoaded) {
                Text(tr("실전 데이터: %,d판 (%s)", "Game data: %,d games (%s)", "实战数据: %,d 盘 (%s)", "実戦データ: %,d局 (%s)").format(ui.freqGameCount, ui.freqGenerated ?: "-"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(tr("실전 데이터가 없습니다", "No game data yet", "还没有实战数据", "実戦データがありません"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (ui.freqLoaded) {
                    AssistChip(onClick = vm::onClearFreq, label = { Text(tr("데이터 지우기", "Clear the data", "清除数据", "データを消去")) })
                }
            }

            if (ui.freqLoaded) {
                // player search
                OutlinedTextField(value = ui.playerQuery, onValueChange = vm::onPlayerQueryChange,
                    label = { Text(tr("선수 검색 (이름/국가)", "Search a player (name or country)", "搜索棋手 (姓名/国家)", "対局者を検索 (名前/国)")) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth())
                if (ui.playerSuggestions.isNotEmpty()) {
                    Surface(tonalElevation = 2.dp, shape = MaterialTheme.shapes.small) {
                        LazyColumn(Modifier.fillMaxWidth().height(180.dp), flingBehavior = rememberCalmFling()) {
                            items(ui.playerSuggestions, key = { it.index }) { p ->
                                Text(if (p.country.isBlank()) p.name else "${p.name}  ·  ${p.country}",
                                    modifier = Modifier.fillMaxWidth()
                                        .clickable { vm.onSelectPlayer(p) }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                if (ui.selectedPlayers.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ui.selectedPlayers.forEach { p ->
                            InputChip(selected = true, onClick = { vm.onRemovePlayer(p) },
                                label = { Text(p.name) },
                                trailingIcon = { Icon(Icons.Filled.Close, contentDescription = tr("제거", "Remove", "移除", "外す"),
                                    modifier = Modifier.size(16.dp)) })
                        }
                    }
                }

                // rule chips
                if (ui.ruleOptions.isNotEmpty()) {
                    Text(tr("룰", "Rule", "规则", "ルール"), style = MaterialTheme.typography.labelLarge)
                    ChipRow {
                        ui.ruleOptions.forEach { (idx, name) ->
                            ZenythFilterChip(selected = idx in ui.filter.ruleIndices,
                                onClick = { vm.onToggleRule(idx) }, label = { Text(name) })
                        }
                    }
                }

                // side
                Text(tr("색", "Side", "执色", "色"), style = MaterialTheme.typography.labelLarge)
                ChipRow {
                    RankSide.entries.forEach { s ->
                        ZenythFilterChip(selected = ui.filter.side == s, onClick = { vm.onSide(s) },
                            label = { Text(when (s) {
                                RankSide.EITHER -> tr("양쪽", "Either", "双方", "両方")
                                RankSide.BLACK -> tr("흑", "Black", "黑", "黒")
                                RankSide.WHITE -> tr("백", "White", "白", "白")
                            }) })
                    }
                }
                Text(
                    if (ui.selectedPlayers.isEmpty()) {
                        tr("승률 정렬이 어느 쪽 승률을 읽을지 정합니다.",
                            "Decides whose win rate the win-rate sort reads.",
                            "决定胜率排序读取哪一方的胜率。",
                            "勝率順の並べ替えで、どちらの勝率を使うかを決めます。")
                    } else {
                        tr("선수가 그 색으로 둔 대국만 셉니다. 승률 정렬도 그 색을 읽습니다.",
                            "Counts only the games they played with that colour, and the win-rate sort reads it too.",
                            "只统计棋手执该色的对局，胜率排序也读取该色。",
                            "対局者がその色で打った対局だけを数えます。勝率順の並べ替えもその色を使います。")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Pinned under the scroll, so they are reachable however tall the filter
        // grows.
        if (ui.freqLoaded) {
            HorizontalDivider()
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = vm::onClearFilter) { Text(tr("필터 초기화", "Reset the filter", "重置筛选", "フィルターをリセット")) }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = vm::onCloseFilter) { Text(tr("적용", "Apply", "应用", "適用")) }
            }
        }
    }
}

