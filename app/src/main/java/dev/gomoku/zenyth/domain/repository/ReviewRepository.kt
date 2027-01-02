package dev.gomoku.zenyth.domain.repository

import dev.gomoku.zenyth.core.model.GameReport
import dev.gomoku.zenyth.core.model.GradingPreset
import dev.gomoku.zenyth.core.model.ReviewBudget
import dev.gomoku.zenyth.core.model.ReviewCheckpoint
import dev.gomoku.zenyth.core.model.ReviewProgress
import kotlinx.coroutines.flow.StateFlow

/** Outcome of asking for a run — the desktop logs the same refusals. */
sealed interface ReviewStart {
    data object Started : ReviewStart
    data class Refused(val reason: String) : ReviewStart
}

/**
 * Game review (main.c `game_review`):
 * search every position of the line on a fixed budget, grade the moves from
 * what came back, and hand out a report.
 *
 * A singleton for the same reason the game is: a review outlives the screen
 * that started it.
 */
interface ReviewRepository {
    val progress: StateFlow<ReviewProgress>

    /** The review on show: the last finished one, or one picked from [reports]. */
    val report: StateFlow<GameReport?>

    /** Every saved review, newest first. They survive a restart. */
    val reports: StateFlow<List<GameReport>>

    /** The review that was stopped or cut off, if any. [start] goes on from it. */
    val checkpoint: StateFlow<ReviewCheckpoint?>

    /** Status lines, the desktop's `printf_log` output for these runs. */
    val log: StateFlow<List<String>>

    /**
     * Review the line on the board — from where [checkpoint] stopped when that
     * was the same game under the same settings.
     */
    suspend fun start(budget: ReviewBudget): ReviewStart

    /** Stop the run; what it has read so far stays in [checkpoint]. */
    suspend fun cancel()

    /** Re-grade the current report with another preset (settings_dev line 3). */
    fun setPreset(preset: GradingPreset)

    /** Show a saved review. */
    fun selectReport(id: String)

    suspend fun deleteReport(id: String)

    /** Forget the unfinished review, so the next [start] begins at the first move. */
    suspend fun discardCheckpoint()
}
