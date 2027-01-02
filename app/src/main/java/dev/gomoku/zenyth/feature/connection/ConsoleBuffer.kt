package dev.gomoku.zenyth.feature.connection

import dev.gomoku.zenyth.core.model.ConsoleLine

/**
 * Immutable, capped view of recent console lines (newest kept). [messages] has
 * a cap of its own, so a search's machine lines cannot push them out.
 */
data class ConsoleBuffer(
    val lines: List<ConsoleLine> = emptyList(),
    val messages: List<ConsoleLine> = emptyList(),
) {
    fun plus(line: ConsoleLine) =
        ConsoleBuffer(capped(lines, line), if (isHumanMessage(line)) capped(messages, line) else messages)

    private fun capped(list: List<ConsoleLine>, line: ConsoleLine) =
        (if (list.size >= MAX) list.drop(list.size - MAX + 1) else list) + line

    private companion object {
        const val MAX = 500
    }
}
