package dev.gomoku.zenyth.feature.board

import dev.gomoku.zenyth.core.model.Move

/**
 * The board a link replaced: [moves] on a [size]×[size] board; [title] heads the
 * card that offers it back. One preference string holds it: size, points as
 * `y * size + x`, title.
 */
internal data class LinkBackup(val moves: List<Move>, val size: Int, val title: String) {

    fun encode(): String = "$size|${moves.joinToString(",") { "${it.y * size + it.x}" }}|$title"

    companion object {
        /** Null for anything that is not a whole backup. */
        fun decode(text: String): LinkBackup? {
            val parts = text.split('|', limit = 3)
            val size = parts[0].toIntOrNull()?.takeIf { it > 0 } ?: return null
            if (parts.size < 3) return null
            val moves = parts[1].split(',').map { cell ->
                val c = cell.toIntOrNull()?.takeIf { it in 0 until size * size } ?: return null
                Move(c % size, c / size)
            }
            return LinkBackup(moves, size, parts[2])
        }
    }
}
