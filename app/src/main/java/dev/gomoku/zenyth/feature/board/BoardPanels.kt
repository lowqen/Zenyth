package dev.gomoku.zenyth.feature.board

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.gomoku.zenyth.core.designsystem.theme.tabular
import dev.gomoku.zenyth.core.i18n.tr
import kotlin.math.roundToInt

/**
 * One reading in its own tile: the name small, the figure under it. [big] for
 * the engine card's headline row (win rate · evaluation · depth), which used to
 * be a 12sp pill under the best move that nobody could read (user request,
 * 2026-11-01); the smaller size for the details under «세부 수치».
 */
@Composable
internal fun StatTile(label: String, value: String, modifier: Modifier = Modifier, big: Boolean = false) {
    Surface(modifier, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Column(
            Modifier.padding(horizontal = 12.dp, vertical = if (big) 10.dp else 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Text(
                value,
                style = (if (big) MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold) else MaterialTheme.typography.titleMedium).tabular(),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}
@Composable
internal fun KeyValue(key: String, content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            key,
            modifier = Modifier.width(44.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box(Modifier.weight(1f)) { content() }
    }
}
internal fun ruleLabel(rule: Int): String = when (rule) {
    0 -> tr("자유 오목", "Freestyle", "无禁手", "フリースタイル")
    1 -> tr("표준 오목", "Standard", "六不赢", "スタンダード")
    2 -> tr("렌주", "Renju", "连珠", "連珠")
    3 -> tr("첫 수 교환", "Swap after 1st", "一手交换", "初手後スワップ")
    4 -> tr("렌주 RIF", "Renju RIF", "连珠 RIF", "連珠 RIF")
    5 -> "Soosorv-8"
    6 -> tr("스왑2", "Swap2", "两次交换", "Swap2")
    7 -> tr("타라구치-10", "Taraguchi-10", "塔拉山口-10", "タラグチ-10")
    else -> "?"
}
internal fun evalText(mate: Int?, cp: Int?): String = when {
    mate != null && mate > 0 -> "+M$mate"
    mate != null && mate < 0 -> "-M${-mate}"
    cp != null -> "$cp"
    else -> tr("없음", "None", "无", "なし")
}
internal fun dbValueText(stmMate: Int?, stmRate: Double): String =
    if (stmMate != null) {
        (if (stmMate > 0) tr("승", "Win", "胜", "勝") else tr("패", "Loss", "负", "負")) + " " + (kotlin.math.abs(stmMate).takeIf { it > 0 }?.toString() ?: "*")
    } else {
        "${(stmRate * 100).roundToInt()}%"
    }
/** Nodes and speed only need their magnitude: 1.23M reads at a glance. */
internal fun compact(n: Long?): String = when {
    n == null -> tr("없음", "None", "无", "なし")
    n < 1_000 -> "$n"
    n < 1_000_000 -> "%.${if (n < 10_000) 1 else 0}fK".format(n / 1e3)
    n < 1_000_000_000 -> "%.${if (n < 10_000_000) 2 else 1}fM".format(n / 1e6)
    else -> "%.2fG".format(n / 1e9)
}
internal fun timeText(ms: Long): String =
    if (ms < 60_000) "%.1fs".format(ms / 1000.0) else "${ms / 60_000}:%02d".format((ms / 1000) % 60)
internal fun hexColor(hex: String): Color = Color(0xFF000000L or hex.removePrefix("#").toLong(16))
