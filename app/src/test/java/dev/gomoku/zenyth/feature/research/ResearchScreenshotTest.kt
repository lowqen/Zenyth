package dev.gomoku.zenyth.feature.research

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import dev.gomoku.zenyth.core.designsystem.component.LocalWaveFrames
import dev.gomoku.zenyth.core.designsystem.component.ZenythSegmented
import dev.gomoku.zenyth.core.designsystem.theme.ZenythTheme
import dev.gomoku.zenyth.core.model.ExplorerNext
import dev.gomoku.zenyth.core.model.ExplorerPosition
import dev.gomoku.zenyth.core.model.ExplorerStatus
import dev.gomoku.zenyth.core.model.GameReport
import dev.gomoku.zenyth.core.model.GradingPreset
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.PositionRecord
import dev.gomoku.zenyth.core.model.ReviewBudget
import dev.gomoku.zenyth.core.model.ReviewData
import dev.gomoku.zenyth.core.model.ResultSplit
import dev.gomoku.zenyth.feature.rankings.OpeningCard
import dev.gomoku.zenyth.feature.explorer.MoveOrderActions
import dev.gomoku.zenyth.feature.explorer.MoveOrderPage
import dev.gomoku.zenyth.feature.explorer.MoveOrderRow
import dev.gomoku.zenyth.feature.explorer.MoveOrderUiState
import dev.gomoku.zenyth.feature.explorer.OpeningExplorerUiState
import dev.gomoku.zenyth.feature.explorer.OpeningsActions
import dev.gomoku.zenyth.feature.explorer.OpeningsPage
import dev.gomoku.zenyth.feature.rankings.RankingsActions
import dev.gomoku.zenyth.feature.rankings.RankingsPage
import dev.gomoku.zenyth.feature.rankings.RankingsUiState
import dev.gomoku.zenyth.feature.review.ReviewActions
import dev.gomoku.zenyth.feature.review.MoveRow
import dev.gomoku.zenyth.feature.review.MovesSwitch
import dev.gomoku.zenyth.feature.review.ReviewPage
import dev.gomoku.zenyth.feature.review.ReviewUiState
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The four research tabs under their switch, so that they can be held side by side: one family (2027-01-02). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "ko-rKR-w420dp-h1200dp-xhdpi")
class ResearchScreenshotTest(private val variant: Variant) {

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
        ).map { arrayOf(it) }
    }

    private val line = listOf(Move(7, 7), Move(7, 6), Move(8, 6))

    @Test
    fun review() = shot("research_review", 0) {
        ReviewPage(ReviewUiState(lineLength = 42, connected = true), ReviewActions())
    }

    @Test
    fun report() = shot("research_report", 0) {
        val report = reviewed()
        ReviewPage(ReviewUiState(lineLength = report.moveCount, connected = true, report = report, reports = listOf(report)), ReviewActions())
    }

    /** Every move, as the switch over the list shows them. */
    @Test
    fun reportMoves() = shot("research_report_moves", 0) {
        val report = reviewed()
        Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(RowGap)) {
            MovesSwitch(5, report.moveCount, everyMove = true) {}
            report.moves.forEachIndexed { i, move ->
                JoinedRow(i, report.moveCount, onClick = {}) { MoveRow(move, 15, told = false) }
            }
        }
    }

    /** Twenty moves with something of most grades in them. */
    private fun reviewed(): GameReport {
        val moves = listOf(
            7 to 7, 7 to 6, 8 to 6, 6 to 8, 8 to 8, 9 to 7, 6 to 6, 5 to 5, 8 to 5, 8 to 7,
            10 to 8, 9 to 9, 7 to 9, 10 to 6, 11 to 7, 5 to 7, 4 to 8, 9 to 5, 11 to 9, 12 to 10,
        ).map { (x, y) -> Move(x, y) }
        val rates = listOf(.52, .53, .52, .54, .53, .53, .54, .55, .66, .66, .67, .55, .56, .30, .31, .31, .50, .50, .58, .58, .96)
        return GameReport.of(
            title = "h8-h9-i9", data = ReviewData(moves, 15, rates.mapIndexed { i, r -> PositionRecord(r, best = if (i in setOf(6, 9, 14, 18)) moves.getOrNull(i) else Move(3, 10), gap = 0.05) }),
            budget = ReviewBudget(), preset = GradingPreset.DEFAULT, skipOpening = true, createdAt = 0, ruleName = "Renju", id = "a",
            engineLog = List(21) { "$it: d18 52.0%" },
        )
    }

    @Test
    fun moveOrder() = shot("research_order", 1) {
        MoveOrderPage(
            MoveOrderUiState(
                headline = "가능한 수순 12가지",
                openingLabel = "화월",
                rows = listOf(Move(7, 7), Move(8, 6), Move(6, 8)).mapIndexed { i, m ->
                    MoveOrderRow(m.y * 15 + m.x, m, m.label(), isBlack = false, count = 12.0 - i * 4, countText = "${12 - i * 4}", sharePercent = 60 - i * 20, actual = i == 0)
                },
                prefix = listOf(6 * 15 + 7), canApply = true,
                canBack = true,
            ),
            MoveOrderActions(),
        )
    }

    @Test
    fun openings() = shot("research_openings", 2) {
        OpeningsPage(
            OpeningExplorerUiState(
                status = ExplorerStatus.OK,
                position = ExplorerPosition(
                    key = "", line = "H8, H9, I9", gameCount = 8_412, parentGames = 21_300,
                    games = 8_412, blackWins = 4_100, draws = 620, whiteWins = 3_692,
                    next = listOf(
                        ExplorerNext(Move(9, 7), 3_020, 1_500, 220, 1_300),
                        ExplorerNext(Move(6, 8), 1_410, 610, 100, 700),
                        ExplorerNext(Move(9, 5), 820, 400, 60, 360),
                    ),
                ),
                nameChain = listOf("천원", "직접막기", "화월"),
                stones = line,
            ),
            OpeningsActions(),
        )
    }

    @Test
    fun rankings() = shot("research_rankings", 3) {
        RankingsPage(
            RankingsUiState(
                freqLoaded = true, freqGameCount = 151_204, threeTotalGames = 151_204,
                openingCards = listOf("화월" to Move(8, 6), "포월" to Move(8, 8), "운월" to Move(8, 7), "우월" to Move(8, 9)).mapIndexed { i, (name, third) ->
                    OpeningCard(i, "D${i + 4}", name, name, direct = true, moves = listOf(Move(7, 7), Move(7, 6), third), split = ResultSplit(9_000 - i * 1_500, 4_200 - i * 800, 4_000 - i * 600, 800 - i * 100))
                },
            ), RankingsActions())
    }

    private fun shot(name: String, tab: Int, content: @Composable () -> Unit) {
        captureRoboImage("src/test/screenshots/${name}_${variant.tag}.png") {
            ZenythTheme(darkTheme = variant.dark) {
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density, variant.fontScale),
                    LocalWaveFrames provides false,
                ) {
                    Surface(Modifier.size(411.dp, 1100.dp), color = MaterialTheme.colorScheme.background) {
                        Column {
                            ZenythSegmented(
                                options = listOf("리뷰", "수순", "오프닝", "랭킹").mapIndexed { i, t -> i to t },
                                selection = tab,
                                onSelect = {},
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                fill = true,
                            )
                            Box { content() }
                        }
                    }
                }
            }
        }
    }
}
