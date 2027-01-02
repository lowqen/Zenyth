package dev.gomoku.zenyth.feature.database

import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.ConnectionState
import dev.gomoku.zenyth.core.model.DbDeleteScope
import dev.gomoku.zenyth.core.model.DbState
import dev.gomoku.zenyth.core.model.FontSpec
import dev.gomoku.zenyth.core.model.Position

data class DatabaseUiState(
    val db: DbState = DbState(),
    /** The path every position-scoped operation addresses (set by the board). */
    val position: Position = Position(),
    val connection: ConnectionState = ConnectionState.Disconnected,
    val autoSave: Boolean = true,
    val autoSaveMinutes: Int = 5,
    val showBoardText: Boolean = true,
    /** settings.txt line 35 — ask before deleting all branches. */
    val confirmDeletes: Boolean = true,
    val notice: String? = null,
    /** Non-null while a bulk delete waits for confirmation. */
    val pendingDelete: DbDeleteScope? = null,
    val deleteDraft: DbDeleteScope = DbDeleteScope(),
    /** Engine-side file path for the file operations. */
    val path: String = "",
    /**
     * The engine runs on this phone: files are the library's (import · merge ·
     * split · export there, L5-7), and the path commands — paths on the
     * engine's machine — are only for a server engine.
     */
    val localEngine: Boolean = true,
    /** settings.txt line 47 — the font the comment editor uses. */
    val commentEditFont: FontSpec = FontSpec.DEFAULT,
) {
    val connected: Boolean get() = connection.isLive
    val canWrite: Boolean get() = db.canWrite(connected)
    val canDestroy: Boolean get() = canWrite && db.destructiveUnlocked

    /** Current path as board labels, e.g. "H8 I9 J10" (empty board = "빈 판"). */
    fun pathLabels(): String =
        if (position.moves.isEmpty()) tr("빈 판", "empty board", "空棋盘", "空の盤")
        else position.moves.joinToString(" ") { it.label(position.size) }

    fun valueSummary(): String {
        val value = db.value ?: return tr("저장된 값 없음", "No stored value", "无保存的估值", "保存された値なし")
        return when {
            value.stmMate != null && value.stmMate > 0 -> tr("두는 쪽 승 · M${value.stmMate}", "Side to move wins · M${value.stmMate}", "轮到方胜 · M${value.stmMate}", "手番側の勝ち · M${value.stmMate}")
            value.stmMate != null -> tr("두는 쪽 패 · M${-value.stmMate}", "Side to move loses · M${-value.stmMate}", "轮到方负 · M${-value.stmMate}", "手番側の負け · M${-value.stmMate}")
            else -> tr("흑 ${(value.blackWinRate * 100).toInt()}%", "Black ${(value.blackWinRate * 100).toInt()}%", "黑 ${(value.blackWinRate * 100).toInt()}%", "黒 ${(value.blackWinRate * 100).toInt()}%")
        }
    }
}
