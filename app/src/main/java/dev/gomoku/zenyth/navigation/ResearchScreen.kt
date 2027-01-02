package dev.gomoku.zenyth.navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.gomoku.zenyth.core.designsystem.component.QuietSwitch
import dev.gomoku.zenyth.core.designsystem.component.ZenythSegmented
import dev.gomoku.zenyth.core.designsystem.component.ZenythTopBar
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.feature.explorer.MoveOrderSection
import dev.gomoku.zenyth.core.common.ResearchPage
import dev.gomoku.zenyth.feature.explorer.OpeningExplorerSection
import dev.gomoku.zenyth.feature.rankings.RankingsScreen
import dev.gomoku.zenyth.feature.review.ReviewScreen

/**
 * 연구 — everything that studies a position instead of playing one: the review
 * and prove pipeline, the two openings explorers, and the rankings dashboard.
 *
 * They were four bottom-bar entries; the desktop keeps all of them under one
 * Analysis menu. In order: what needs only the board (the review with the
 * proof, the move orders), then what RenjuNet's games fill (the openings, the
 * rankings). Each tab keeps its own view model and state, so switching costs
 * nothing and a running review is unaffected.
 */
@Composable
fun ResearchScreen(
    modifier: Modifier = Modifier,
    /** A page another screen asked for; [onOpened] once it is shown. */
    open: ResearchPage? = null,
    onOpened: () -> Unit = {},
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(open) {
        if (open != null) {
            tab = open.ordinal
            onOpened()
        }
    }
    val titles = remember {
        listOf(
            tr("리뷰·증명", "Review", "复盘·证明", "レビュー・証明"),
            tr("수순", "Move order", "手顺", "手順"),
            tr("오프닝", "Openings", "开局", "開局"),
            tr("랭킹", "Rankings", "排行", "ランキング"),
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        ZenythTopBar(title = tr("연구", "Research", "研究", "研究"))
        ZenythSegmented(
            options = titles.mapIndexed { i, title -> i to title },
            selection = tab,
            onSelect = { tab = it },
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            fill = true,
        )
        // A crossfade, not a slide: four panes that swap in place, on a screen
        // whose content is mostly boards and numbers. Sliding one board off
        // while another arrives is motion sickness, not polish.
        QuietSwitch(tab, Modifier.fillMaxSize()) { index ->
            when (ResearchPage.entries[index]) {
                ResearchPage.REVIEW -> ReviewScreen()
                ResearchPage.MOVE_ORDER -> MoveOrderSection()
                ResearchPage.OPENINGS -> OpeningExplorerSection()
                ResearchPage.RANKINGS -> RankingsScreen()
            }
        }
    }
}
