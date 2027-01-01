package dev.gomoku.zenyth.core.model

/**
 * The per-position engine budget a review runs on (`review_send_budget`,
 * main.c:7073): either a wall-clock slice with the depth wide open, or a fixed
 * depth with the clock wide open.
 */
data class ReviewBudget(
    val seconds: Int = 3,
    val byDepth: Boolean = false,
    val depth: Int = 14,
) {
    /** `review_budget_str` — "3 s" or "depth 14", for logs and reports. */
    val label: String get() = if (byDepth) "depth $depth" else "$seconds s"

    /** Watchdog leash: a depth budget has no time bound (main.c:7131). */
    val watchdogSeconds: Int get() = if (byDepth) 1200 else seconds * 2 + 60

    fun sanitized(): ReviewBudget = copy(
        seconds = seconds.coerceIn(1, 120),
        depth = depth.coerceIn(4, 64),
    )
}

/** What the review pipeline is doing right now. */
data class ReviewProgress(
    val running: Boolean = false,
    /** Position being searched, 0..[total]. */
    val index: Int = 0,
    val total: Int = 0,
    val budget: ReviewBudget = ReviewBudget(),
    /** Queue position when the run came from the queue, else null. */
    val queue: QueueProgress? = null,
    /**
     * The line under review and its board size: the board finds where the
     * engine is in it, and shows it there (2026-10-31, in place of the badge).
     */
    val line: List<Move> = emptyList(),
    val size: Int = Move.DEFAULT_SIZE,
    /** The engine's current reading of position [index]: its best move so far… */
    val best: Move? = null,
    /** …the mover's win rate, a mate distance (mover's view, 0 = none) and the depth. */
    val winRatePct: Int? = null,
    val mate: Int = 0,
    val depth: Int = 0,
) {
    val fraction: Float get() = if (total <= 0) 0f else (index.toFloat() / (total + 1)).coerceIn(0f, 1f)
}

/**
 * An unfinished review: enough to go on from [index] rather than from the first
 * move. Written after every position, so stopping it — or losing the process —
 * costs one position at most.
 */
data class ReviewCheckpoint(
    val title: String,
    val size: Int,
    val moves: List<Move>,
    /** One per position, `moves.size + 1`; those from [index] on are empty. */
    val records: List<PositionRecord>,
    /** The next position to search. */
    val index: Int,
    val budget: ReviewBudget,
    val skipOpening: Boolean,
    /** [AppSettings.engineRule] the records were read under. */
    val rule: Int,
    /** [GameReport.engineLog] so far. */
    val engineLog: List<String> = emptyList(),
) {
    /**
     * Whether a review started now would only repeat this one. A different
     * budget, rule or opening skip makes different records, and half of each is
     * neither review.
     */
    fun continues(line: List<Move>, boardSize: Int, budget: ReviewBudget, skipOpening: Boolean, rule: Int): Boolean =
        moves == line && size == boardSize && this.skipOpening == skipOpening && this.rule == rule &&
            this.budget.byDepth == budget.byDepth &&
            (if (budget.byDepth) this.budget.depth == budget.depth else this.budget.seconds == budget.seconds)
}

data class QueueProgress(val index: Int, val total: Int, val name: String)

/** One game waiting in the analysis queue. */
data class QueueEntry(
    val uri: String,
    val name: String,
    val status: QueueStatus = QueueStatus.PENDING,
    /** Summary line once the game has been reviewed or has failed. */
    val result: String = "",
)

enum class QueueStatus { PENDING, RUNNING, DONE, FAILED }

/**
 * A finished review: the graded line plus everything the report screen and the
 * exports show. Built purely from [ReviewData], so it can be rebuilt with a
 * different preset without touching the engine.
 */
data class GameReport(
    val title: String,
    val size: Int,
    val budget: ReviewBudget,
    val data: ReviewData,
    val preset: GradingPreset,
    val skipOpening: Boolean,
    val moves: List<GradedMove>,
    val tally: ReviewTally,
    val worst: List<GradedMove>,
    /** `rule_name` (main.c:8008) — the opening protocol wins over the base rule. */
    val ruleName: String = "Freestyle Gomoku",
    /** Millis since the epoch, for the report header. */
    val createdAt: Long = 0,
    /** Names the saved review; empty for one that was never saved. */
    val id: String = "",
    /** What the engine read at each searched position, a line each; empty in reviews saved before 0.17. */
    val engineLog: List<String> = emptyList(),
) {
    val moveCount: Int get() = moves.size

    /** The same review graded by another preset. */
    fun regraded(preset: GradingPreset): GameReport =
        if (preset == this.preset) this else of(title, data, budget, preset, skipOpening, createdAt, ruleName, id, engineLog)

    companion object {
        fun of(
            title: String,
            data: ReviewData,
            budget: ReviewBudget,
            preset: GradingPreset,
            skipOpening: Boolean,
            createdAt: Long,
            ruleName: String = "Freestyle Gomoku",
            id: String = "",
            engineLog: List<String> = emptyList(),
        ): GameReport {
            val graded = MoveGrader.grade(data, preset, skipOpening)
            return GameReport(
                title = title,
                size = data.size,
                budget = budget,
                data = data,
                preset = preset,
                skipOpening = skipOpening,
                moves = graded,
                tally = MoveGrader.tally(graded),
                worst = MoveGrader.worst(graded),
                ruleName = ruleName,
                createdAt = createdAt,
                id = id,
                engineLog = engineLog,
            )
        }

        /** `rule_name`: the opening protocol names the rule when there is one. */
        fun ruleNameOf(settings: AppSettings): String = when (settings.opening) {
            OpeningProtocol.SWAP_FIRST -> "Swap after 1st move"
            OpeningProtocol.SOOSORV -> "Soosorv-8"
            OpeningProtocol.SWAP2 -> "Swap2"
            OpeningProtocol.TARAGUCHI10 -> "Taraguchi-10"
            else -> when (settings.engineRule) {
                1 -> "Standard Gomoku"
                2 -> "Renju"
                else -> "Freestyle Gomoku"
            }
        }
    }
}
