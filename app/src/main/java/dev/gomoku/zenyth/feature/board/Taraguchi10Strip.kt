package dev.gomoku.zenyth.feature.board

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.gomoku.zenyth.core.designsystem.component.Button
import dev.gomoku.zenyth.core.designsystem.component.OutlinedButton
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.T10Choice
import dev.gomoku.zenyth.core.model.T10State
import dev.gomoku.zenyth.core.model.T10Step
import dev.gomoku.zenyth.core.model.Taraguchi10

/**
 * The Taraguchi-10 question, in the summary line's place under the board. Not a
 * window: the answer depends on the board, which a window would cover.
 */
@Composable
internal fun T10AskStrip(ask: T10Step, state: T10State, onAnswer: (T10Choice) -> Unit, modifier: Modifier = Modifier) {
    var choosing by remember(ask) { mutableStateOf(false) }
    Row(
        modifier
            .fillMaxWidth()
            .height(SummaryHeight)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val (title, detail) = when (ask) {
            is T10Step.Swap -> tr("색을 바꿀까요?", "Swap colours?", "交换执子？") to
                tr("${ask.after}수를 둔 색을 가져옵니다", "Takes the side that played move ${ask.after}", "换成下第${ask.after}手的一方")
            T10Step.Choice -> tr("흑의 선택", "Black's choice", "黑方选择") to
                tr("5수를 어떻게 정할까요", "How is move 5 decided?", "如何决定第5手")
            T10Step.Offer -> tr("5수 후보 ${state.draft.size}/${Taraguchi10.OFFERS}", "Fifth moves ${state.draft.size}/${Taraguchi10.OFFERS}", "第5手候选 ${state.draft.size}/${Taraguchi10.OFFERS}") to
                tr("다시 누르면 뺍니다", "Tap again to remove", "再次点击可取消")
            T10Step.Pick -> tr("후보 하나를 고르세요", "Keep one candidate", "请选择一个候选点") to
                tr("고른 자리가 5수로 남습니다", "It stays as move 5", "所选之处成为第5手")
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                state.note ?: detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        when (ask) {
            is T10Step.Swap -> {
                OutlinedButton(onClick = { onAnswer(T10Choice.KEEP) }) { Text(tr("그대로", "Keep", "不换"), maxLines = 1) }
                Button(onClick = { onAnswer(T10Choice.SWAP) }) { Text(tr("교환", "Swap", "交换"), maxLines = 1) }
            }
            T10Step.Choice -> Button(onClick = { choosing = true }) { Text(tr("고르기", "Choose", "选择"), maxLines = 1) }
            T10Step.Offer -> Button(
                onClick = { onAnswer(T10Choice.OFFER) },
                enabled = state.draft.size == Taraguchi10.OFFERS,
            ) { Text(tr("내기", "Offer", "提出"), maxLines = 1) }
            T10Step.Pick -> Unit
        }
    }
    if (choosing) {
        T10ChoiceDialog(
            onDismiss = { choosing = false },
            onAnswer = {
                choosing = false
                onAnswer(it)
            },
        )
    }
}

/** Black's three ways on after move 4. Dismissed, the question stays under the board. */
@Composable
private fun T10ChoiceDialog(onDismiss: () -> Unit, onAnswer: (T10Choice) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("5수를 정하는 방법", "How move 5 is decided", "第5手的方式")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onAnswer(T10Choice.SWAP) }, modifier = Modifier.fillMaxWidth()) {
                    Text(tr("백과 색을 바꾸기", "Swap with White", "与白方交换"))
                }
                OutlinedButton(onClick = { onAnswer(T10Choice.ONE) }, modifier = Modifier.fillMaxWidth()) {
                    Text(tr("가운데 9×9 안에 한 수", "One move inside 9×9", "在中央 9×9 内下一手"))
                }
                OutlinedButton(onClick = { onAnswer(T10Choice.TEN) }, modifier = Modifier.fillMaxWidth()) {
                    Text(tr("후보 열 개 내기", "Offer ten moves", "提供十个候选点"))
                }
                Text(
                    tr(
                        "한 수를 두면 백이 그 뒤에 색을 바꿀 수 있습니다. 열 개를 내면 백이 하나를 남기고, 교환은 없습니다.",
                        "After one move White may swap. With ten, White keeps one and there is no swap.",
                        "下一手之后白方可以交换。提供十个时，白方保留一个，且不再交换。",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("판 보기", "See the board", "查看棋盘")) } },
    )
}
