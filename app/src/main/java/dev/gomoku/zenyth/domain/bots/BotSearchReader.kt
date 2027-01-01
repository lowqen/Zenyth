package dev.gomoku.zenyth.domain.bots

import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.domain.engine.EngineResponse

/**
 * Collects one bot search into its candidates (`snapshotCandidates` in the web's
 * `engine/bot-port.ts`). Only the last **finished** round counts: the node limit cuts a
 * round short, and its first lines are a ply deeper than the rest, which would tilt
 * every comparison between them.
 */
class BotSearchReader {
    private class Line(val round: Int, val index: Int, val depth: Int, val candidate: BotCandidate)

    private var count = 1
    private var round = 0
    private var index = 0
    private var depth = 0
    private var eval: Double? = null
    private var mate: Int? = null
    private var head: Move? = null
    private val latest = HashMap<Int, Line>()
    private var current = HashMap<Int, Line>()
    private var finished: List<Line>? = null

    fun consume(r: EngineResponse) {
        when (r) {
            is EngineResponse.InfoPvStart -> {
                if (r.index == 0) {
                    round++
                    current = HashMap()
                }
                index = r.index
                eval = null
                mate = null
                head = null
            }
            is EngineResponse.InfoNumPv -> count = r.count.coerceAtLeast(1)
            is EngineResponse.InfoDepth -> depth = r.depth
            is EngineResponse.InfoEval -> {
                eval = r.cp?.toDouble()
                mate = r.mate
            }
            is EngineResponse.InfoBestline -> head = r.line.firstOrNull()
            is EngineResponse.InfoPvDone -> {
                val line = Line(round, index, depth, BotCandidate(head ?: return, eval, mate))
                latest[index] = line
                current[index] = line
                if (index + 1 >= count && current.size >= count) finished = current.values.toList()
            }
            else -> Unit
        }
    }

    /** [best] is the engine's answer, all there is when it replied without searching. */
    fun candidates(best: Move?): List<BotCandidate> {
        val lines = finished ?: latest.values.filter { it.round >= round - 1 }
        return lines.sortedWith(compareByDescending<Line> { it.round }.thenBy { it.index })
            .filter { it.depth != 0 || it.candidate.ev != null || it.candidate.mate != null }
            .map { it.candidate }
            .distinctBy { it.move }
            .ifEmpty { listOfNotNull(best).map { BotCandidate(it, null, null) } }
    }
}
