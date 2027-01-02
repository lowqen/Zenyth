package dev.gomoku.zenyth.feature.board

import dev.gomoku.zenyth.core.designsystem.component.dialogIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import dev.gomoku.zenyth.core.designsystem.component.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.gomoku.zenyth.core.designsystem.component.ZenythSheet
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.DbCellKind
import dev.gomoku.zenyth.core.model.FontSpec
import dev.gomoku.zenyth.core.model.GamePrompt
import dev.gomoku.zenyth.core.model.Move
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalClipboard
import dev.gomoku.zenyth.core.common.plainText
import dev.gomoku.zenyth.core.common.plainTextClip
import kotlinx.coroutines.launch

/*
 * The board screen's dialogs: the desktop's game prompts, balance, position
 * string, board text and comment, plus the research badge drawn over the board.
 */

/** What a tap or a script can be told on the analysis board; openings are negotiated on the bots' tab. */
@Composable
internal fun GamePromptDialog(
    prompt: GamePrompt,
    size: Int,
    onDismiss: () -> Unit,
) {
    when (prompt) {
        is GamePrompt.Forbidden -> InfoDialog(
            tr("금수", "Forbidden", "禁手", "禁手"),
            tr("${prompt.cell.label(size)}는 흑의 금수입니다.", "${prompt.cell.label(size)} is forbidden for Black.", "${prompt.cell.label(size)} 是黑棋的禁手。", "${prompt.cell.label(size)} は黒の禁手です。"),
            onDismiss,
        )
        GamePrompt.Timeout -> InfoDialog(tr("시간 초과", "Time out", "超时", "時間切れ"), tr("제한 시간을 모두 사용했습니다.", "The time limit has run out.", "限定时间已用完。", "制限時間を使い切りました。"), onDismiss)
        is GamePrompt.Info -> InfoDialog(tr("보드", "Board", "棋盘", "盤"), prompt.text, onDismiss)
        else -> Unit
    }
}

@Composable
private fun InfoDialog(title: String, text: String, onDismiss: () -> Unit) {
    AlertDialog(
        modifier = Modifier.dialogIn(),
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { Button(onClick = onDismiss) { Text(tr("확인", "OK", "确定", "OK")) } },
    )
}

/**
 * Balance search options. `balance1` looks for the single move that levels the
 * position, `balance2` for the pair; the number is the desktop's optional bias
 * argument in engine value units (`balance1 100`), 0 meaning dead even.
 */
@Composable
internal fun BalanceDialog(onDismiss: () -> Unit, onConfirm: (Boolean, Int) -> Unit) {
    var bias by remember { mutableStateOf("0") }
    val value = bias.trim().toIntOrNull() ?: 0
    ZenythSheet(
        title = tr("균형점 찾기", "Balance", "平衡点", "均衡点を探す"),
        onDismiss = onDismiss,
        dismiss = {
            TextButton(onClick = onDismiss) { Text(tr("취소", "Cancel", "取消", "キャンセル")) }
            Button(onClick = { onConfirm(true, value) }) { Text(tr("두 수", "Two moves", "两手", "二手")) }
        },
        confirm = {
            Button(onClick = { onConfirm(false, value) }) { Text(tr("한 수", "One move", "一手", "一手")) }
        },
    ) {
        Text(
            tr("승률 50 %에 가장 가까운 수를 찾아 바로 둡니다", "Finds the move nearest 50 % and plays it", "寻找最接近 50 % 的着法并直接落子", "勝率が 50 % に最も近い手を探して、そのまま打ちます"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = bias,
            onValueChange = { bias = it },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(tr("치우침 (0 = 완전 균형)", "Bias (0 = dead even)", "偏差 (0 = 完全均势)", "偏り (0 = 完全な均衡)")) },
        )
    }
}

/**
 * The line as text, in the desktop's clipboard format (`getpos` / `putpos`,
 * main.c:10345-10405) — the practical way to carry a position between the phone
 * and the PC.
 */
@Composable
internal fun PositionDialog(
    ui: BoardUiState,
    onDismiss: () -> Unit,
    onLoad: (String) -> Unit,
    onCopied: () -> Unit,
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf("") }
    ZenythSheet(
        title = tr("국면 문자열", "Position string", "局面代码", "局面の文字列"),
        onDismiss = onDismiss,
        dismiss = { TextButton(onClick = onDismiss) { Text(tr("닫기", "Close", "关闭", "閉じる")) } },
        confirm = {
            Button(onClick = { onLoad(draft) }, enabled = draft.isNotBlank()) { Text(tr("불러오기", "Load", "载入", "読み込む")) }
        },
    ) {
        // This board's line, with the button that takes it away beside it.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    ui.positionString.ifEmpty { tr("(빈 판)", "(empty board)", "(空棋盘)", "(空の盤)") },
                    style = MaterialTheme.typography.bodyMedium
                        .copy(fontFamily = FontFamily.Monospace),
                )
                Text(
                    tr("${ui.moveCount}수", "${ui.moveCount} moves", "${ui.moveCount} 手", "${ui.moveCount}手") + if (ui.futureCount > 0) tr(" · 되돌린 ${ui.futureCount}수는 제외", " · ${ui.futureCount} undone moves excluded", " · 不含已悔的 ${ui.futureCount} 手", " · 戻した ${ui.futureCount}手は除く") else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(
                onClick = {
                    val text = ui.positionString
                    scope.launch {
                        clipboard.setClipEntry(plainTextClip(text))
                        onCopied()
                    }
                },
                enabled = ui.positionString.isNotEmpty(),
            ) { Text(tr("복사", "Copy", "复制", "コピー")) }
        }
        // A line to load, with the button that fills it from the clipboard.
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                singleLine = true,
                modifier = Modifier.weight(1f),
                label = { Text(tr("불러올 문자열 (예: h8i9g7)", "String to load (e.g. h8i9g7)", "要载入的代码 (例: h8i9g7)", "読み込む文字列 (例: h8i9g7)")) },
            )
            TextButton(onClick = { scope.launch { draft = clipboard.plainText().orEmpty() } }) {
                Text(tr("붙여넣기", "Paste", "粘贴", "貼り付け"))
            }
        }
    }
}

/**
 * Board text on one point — the desktop's dialog (main.c `show_dialog_boardtext`):
 * max six characters, and an empty value deletes the label.
 */
@Composable
internal fun BoardTextDialog(
    cell: Move,
    size: Int,
    initial: String,
    editable: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember(cell) { mutableStateOf(initial) }
    ZenythSheet(
        title = tr("보드 텍스트  ${cell.label(size)}", "Board text  ${cell.label(size)}", "棋盘文字  ${cell.label(size)}", "盤の文字  ${cell.label(size)}"),
        onDismiss = onDismiss,
        dismiss = { TextButton(onClick = onDismiss) { Text(tr("취소", "Cancel", "取消", "キャンセル")) } },
        confirm = {
            Button(onClick = { onConfirm(text) }, enabled = editable) { Text(tr("확인", "OK", "确定", "OK")) }
        },
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = { if (it.length <= 6) text = it },
            singleLine = true,
            enabled = editable,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(tr("최대 6자", "6 characters max", "最多 6 个字", "6文字まで")) },
        )
        Text(
            if (editable) tr("비우고 확인하면 라벨이 삭제됩니다.", "Confirming an empty value deletes the label.", "留空并确认会删除该标签。", "空のまま確定すると文字が消えます。")
            else tr("읽기 전용 상태에서는 편집할 수 없습니다.", "Nothing can be edited while the database is read-only.", "数据库只读时无法编辑。", "読み取り専用のため編集できません。"),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val kinds = mapOf(
            "W5" to DbCellKind.WIN, "L7" to DbCellKind.LOSS,
            "D" to DbCellKind.DRAW, "63%" to DbCellKind.RATE,
        )
        FlowRowChips(kinds.keys.toList(), enabled = editable) { text = it }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRowChips(values: List<String>, enabled: Boolean, onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        values.forEach { value ->
            AssistChip(onClick = { onPick(value) }, enabled = enabled, label = { Text(value) })
        }
    }
}

/** Position comment (`yxedittextdatabase`), multi-line like the desktop's panel. */
@Composable
internal fun CommentDialog(
    initial: String,
    editable: Boolean,
    editFont: FontSpec,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    ZenythSheet(
        title = tr("국면 주석", "Position comment", "局面注释", "局面のコメント"),
        onDismiss = onDismiss,
        dismiss = { TextButton(onClick = onDismiss) { Text(tr("취소", "Cancel", "取消", "キャンセル")) } },
        confirm = {
            Button(onClick = { onConfirm(text) }, enabled = editable) { Text(tr("저장", "Save", "保存", "保存")) }
        },
    ) {
        // settings.txt line 47, the desktop's second "Database Comment Font":
        // the one the editor uses.
        val base = MaterialTheme.typography.bodyMedium
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            enabled = editable,
            minLines = 3,
            maxLines = 8,
            modifier = Modifier.fillMaxWidth(),
            textStyle = base.copy(fontSize = base.fontSize * editFont.scale),
        )
    }
}
