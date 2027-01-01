package dev.gomoku.zenyth.feature.play

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.gomoku.zenyth.core.designsystem.component.DisclosureCard
import dev.gomoku.zenyth.core.designsystem.theme.tabular
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.domain.bots.BotCatalog
import dev.gomoku.zenyth.domain.bots.BotDefinition
import dev.gomoku.zenyth.domain.play.PlayRecord
import dev.gomoku.zenyth.domain.play.levelOf
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

internal fun BotCatalog.nameOf(bot: BotDefinition): String =
    levelOf(bot.id)?.let { tr("엔진 ${it}단계", "Engine level $it", "引擎 ${it} 级") } ?: bot.name.text

internal val BotDefinition.shownRating: String get() = strength.roundToInt().toString()

/** A bot's face: its colour and the first letter of its name, or an engine's level. */
@Composable
internal fun BotFace(bot: BotDefinition, catalog: BotCatalog, size: Dp = 44.dp) {
    val color = remember(bot.color) { Color(android.graphics.Color.parseColor(bot.color)) }
    Box(
        Modifier.size(size).clip(CircleShape).background(color).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Text(
            catalog.levelOf(bot.id)?.toString() ?: bot.name.text.take(1),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            // Black or white, whichever stands out more (WCAG).
            color = if (color.luminance() > 0.179f) Color.Black else Color.White,
        )
    }
}

/** «3승 1패», or null before the first game. Ends played on after an undo do not count. */
internal fun List<PlayRecord>.tally(botId: String): String? {
    val games = filter { it.botId == botId && !it.continued }
    if (games.isEmpty()) return null
    val won = games.count { it.score == 1.0 }
    val lost = games.count { it.score == 0.0 }
    val drawn = games.size - won - lost
    return listOfNotNull(
        tr("${won}승", "$won W", "${won}胜"),
        if (drawn > 0) tr("${drawn}무", "$drawn D", "${drawn}和") else null,
        tr("${lost}패", "$lost L", "${lost}负"),
    ).joinToString(" ")
}

private const val SHOWN_RECORDS = 30

/** The games played so far, newest first; a tap reviews one. */
@Composable
internal fun RecordsCard(
    records: List<PlayRecord>,
    catalog: BotCatalog,
    onReview: (List<Move>, String) -> Unit,
    defaultOpen: Boolean = false,
) {
    if (records.isEmpty()) return
    DisclosureCard(
        id = "play.records",
        title = tr("지난 대국", "Past games", "历史对局"),
        summary = tr("${records.size}판", "${records.size}", "${records.size} 局"),
        defaultOpen = defaultOpen,
    ) {
        val format = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
        records.takeLast(SHOWN_RECORDS).asReversed().forEach { r ->
            val bot = catalog[r.botId]
            val name = bot?.let { catalog.nameOf(it) } ?: r.botId
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .clickable(role = Role.Button, onClickLabel = tr("리뷰하기", "Review", "复盘")) { onReview(r.moves, reviewTitle(name)) }
                    .heightIn(min = 48.dp)
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    when (r.score) {
                        1.0 -> tr("승", "W", "胜")
                        0.0 -> tr("패", "L", "负")
                        else -> tr("무", "D", "和")
                    },
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (r.score == 1.0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        listOfNotNull(
                            if (r.humanBlack) tr("내가 흑", "as Black", "执黑") else tr("내가 백", "as White", "执白"),
                            tr("${r.cells.size}수", "${r.cells.size} moves", "${r.cells.size} 手"),
                            r.mode.label,
                            if (r.continued) tr("무른 뒤", "after undo", "悔棋后") else null,
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    format.format(Date(r.date)),
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

internal fun reviewTitle(botName: String): String = tr("봇 대국 · $botName", "Bot game · $botName", "机器人对局 · $botName")
