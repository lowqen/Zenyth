package dev.gomoku.zenyth.data.review

import com.google.common.truth.Truth.assertThat
import dev.gomoku.zenyth.core.model.GameReport
import dev.gomoku.zenyth.core.model.GradingPreset
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.PositionRecord
import dev.gomoku.zenyth.core.model.ReviewBudget
import dev.gomoku.zenyth.core.model.ReviewCheckpoint
import dev.gomoku.zenyth.core.model.ReviewData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FileReviewStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val moves = listOf("H8", "I9", "J10").map { Move.fromLabel(it)!! }
    private val records = listOf(
        PositionRecord(0.5, 0, moves[0], 0.1),
        PositionRecord(0.6, 0, moves[1], null),
        PositionRecord(),
        PositionRecord(1.0, 7, null, null),
    )

    private fun report(id: String, at: Long) = GameReport.of(
        title = "대국 $id", data = ReviewData(moves, 15, records), budget = ReviewBudget(5),
        preset = GradingPreset.DEFAULT, skipOpening = false, createdAt = at, ruleName = "Renju", id = id,
        engineLog = listOf("#0 흑 차례 · 즉답 · 최선 H8"),
    )

    private fun store() = FileReviewStore(folder.root, Dispatchers.Unconfined)

    @Test
    fun `reviews come back whole, newest first`() = runBlocking<Unit> {
        store().save(report("a", 1))
        store().save(report("b", 2))
        assertThat(store().loadAll(GradingPreset.DEFAULT)).containsExactly(report("b", 2), report("a", 1)).inOrder()
    }

    @Test
    fun `a damaged file costs only itself`() = runBlocking<Unit> {
        store().save(report("a", 1))
        File(folder.root, "review-broken.json").writeText("{ not json")
        assertThat(store().loadAll(GradingPreset.DEFAULT).map { it.id }).containsExactly("a")
    }

    /** Reviews saved before 0.17 have no engine log. */
    @Test
    fun `an older file still opens`() = runBlocking<Unit> {
        store().save(report("a", 1))
        val file = File(folder.root, "review-a.json")
        file.writeText(file.readText().replace(Regex(",\"engineLog\":\\[[^]]*]"), ""))
        assertThat(file.readText()).doesNotContain("engineLog")
        assertThat(store().loadAll(GradingPreset.DEFAULT).single()).isEqualTo(report("a", 1).copy(engineLog = emptyList()))
    }

    @Test
    fun `delete removes one`() = runBlocking<Unit> {
        store().save(report("a", 1))
        store().save(report("b", 2))
        store().delete("a")
        assertThat(store().loadAll(GradingPreset.DEFAULT).map { it.id }).containsExactly("b")
    }

    @Test
    fun `the checkpoint round-trips and is not listed as a review`() = runBlocking<Unit> {
        val at = ReviewCheckpoint("g", 15, moves, records, 2, ReviewBudget(3), skipOpening = false, rule = 2, engineLog = listOf("#0", "#1"))
        store().saveCheckpoint(at)
        assertThat(store().loadCheckpoint()).isEqualTo(at)
        assertThat(store().loadAll(GradingPreset.DEFAULT)).isEmpty()
        store().saveCheckpoint(null)
        assertThat(store().loadCheckpoint()).isNull()
    }
}
