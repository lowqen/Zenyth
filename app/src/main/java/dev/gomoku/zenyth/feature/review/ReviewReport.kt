package dev.gomoku.zenyth.feature.review

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.gomoku.zenyth.core.designsystem.component.CalmCard
import dev.gomoku.zenyth.core.designsystem.component.ZenythSegmented
import dev.gomoku.zenyth.core.designsystem.theme.tabular
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.GameReport
import dev.gomoku.zenyth.core.model.GradedMove
import dev.gomoku.zenyth.core.model.GradingPreset
import dev.gomoku.zenyth.core.model.MoveGrader
import dev.gomoku.zenyth.core.model.MoveQuality
import dev.gomoku.zenyth.core.model.ReviewBudget
import kotlin.math.roundToInt

/*
 * A finished review, in two parts (2027-01-02): one table that compares the two
 * sides, and a list of moves. The list opens on the moves that decided
 * something, each with its one line of advice; the plain ones are behind the
 * switch. Saving and the grading scale are in the card's menu.
 */

/** The moves worth a second look: what won something and what lost it. */
internal val Telling = setOf(
    MoveQuality.BRILLIANT, MoveQuality.GREAT,
    MoveQuality.INACCURACY, MoveQuality.MISTAKE, MoveQuality.BLUNDER, MoveQuality.MISSED_WIN,
)

/** Good without being remarkable: one line of the table together. */
private val Plain = setOf(MoveQuality.BEST, MoveQuality.EXCELLENT, MoveQuality.GOOD)

internal fun budgetText(budget: ReviewBudget): String =
    if (budget.byDepth) {
        tr("깊이 ${budget.depth}", "depth ${budget.depth}", "深度 ${budget.depth}", "深さ ${budget.depth}")
    } else {
        tr("${budget.seconds}초/수", "${budget.seconds}s per move", "每手 ${budget.seconds} 秒", "${budget.seconds}秒/手")
    }

@Composable
internal fun ReportCard(report: GameReport, preset: GradingPreset, actions: ReviewActions) {
    CalmCard(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 14.dp), spacing = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(tr("리포트", "Report", "报告", "レポート"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "${report.title} · " +
                        tr("${report.moveCount}수", "${report.moveCount} moves", "${report.moveCount} 手", "${report.moveCount}手") +
                        " · " + budgetText(report.budget),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            ReportMenu(preset, actions)
        }
        val quiet = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            TableRow(
                label = {},
                black = { Side(black = true, quiet) },
                white = { Side(black = false, quiet) },
            )
            TableRow(
                label = { Text(tr("정확도", "Accuracy", "准确度", "正確度"), style = MaterialTheme.typography.bodyMedium) },
                black = { Figure(percent(report.tally.blackAccuracy), strong = true) },
                white = { Figure(percent(report.tally.whiteAccuracy), strong = true) },
            )
            HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
            tableOf(report).forEach { (color, name, count) ->
                TableRow(
                    label = {
                        GradeDot(color)
                        Spacer(Modifier.width(10.dp))
                        Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    black = { Figure("${count.first}", faint = count.first == 0) },
                    white = { Figure("${count.second}", faint = count.second == 0) },
                )
            }
        }
    }
}

/** The table's lines, best first; a grade nobody got is left out. */
private fun tableOf(report: GameReport): List<Triple<Color, String, Pair<Int, Int>>> {
    fun count(grades: Set<MoveQuality>): Pair<Int, Int> {
        val each = grades.mapNotNull { report.tally.counts[it] }
        return each.sumOf { it.first } to each.sumOf { it.second }
    }
    val good = tr("좋은 수", "Good moves", "好棋", "良い手")
    return buildList {
        listOf(MoveQuality.BRILLIANT, MoveQuality.GREAT).forEach { add(Triple(gradeColor(it), it.display, count(setOf(it)))) }
        add(Triple(gradeColor(MoveQuality.BEST), good, count(Plain)))
        listOf(MoveQuality.INACCURACY, MoveQuality.MISTAKE, MoveQuality.BLUNDER, MoveQuality.MISSED_WIN)
            .forEach { add(Triple(gradeColor(it), it.display, count(setOf(it)))) }
    }.filter { (_, _, n) -> n.first + n.second > 0 }
}

/** Widths that hold text grow with the font. */
@Composable
private fun textWidth(at100: Dp): Dp = at100 * LocalDensity.current.fontScale.coerceAtLeast(1f)

private val FigureWidth = 72.dp

@Composable
private fun TableRow(label: @Composable () -> Unit, black: @Composable () -> Unit, white: @Composable () -> Unit) {
    val width = textWidth(FigureWidth)
    Row(Modifier.fillMaxWidth().heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) { label() }
        Box(Modifier.width(width), contentAlignment = Alignment.CenterEnd) { black() }
        Box(Modifier.width(width), contentAlignment = Alignment.CenterEnd) { white() }
    }
}

@Composable
private fun Side(black: Boolean, style: TextStyle) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        StoneDisc(black, 12.dp)
        Text(if (black) tr("흑", "Black", "黑", "黒") else tr("백", "White", "白", "白"), style = style)
    }
}

@Composable
private fun Figure(text: String, strong: Boolean = false, faint: Boolean = false) {
    Text(
        text,
        style = (if (strong) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium).tabular(),
        fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal,
        color = if (faint) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
    )
}

/** Saving the report, and how strictly it grades. */
@Composable
private fun ReportMenu(preset: GradingPreset, actions: ReviewActions) {
    var open by remember { mutableStateOf(false) }
    val pick = { action: () -> Unit ->
        open = false
        action()
    }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Outlined.MoreVert, contentDescription = tr("리포트 메뉴", "Report menu", "报告菜单", "レポートのメニュー"))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            MenuTitle(tr("저장", "Save as", "保存", "保存"))
            ExportFormat.entries.forEach { format ->
                DropdownMenuItem(text = { Text(format.label) }, onClick = { pick { actions.onExport(format) } })
            }
            DropdownMenuItem(
                text = { Text(tr("앱 폴더에 전부", "All to the app folder", "全部存到应用文件夹", "アプリのフォルダにすべて")) },
                onClick = { pick(actions.onExportAll) },
            )
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            MenuTitle(tr("등급 기준", "Grading", "评级标准", "評価の基準"))
            GradingPreset.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    onClick = { pick { actions.onPreset(option) } },
                    trailingIcon = { if (option == preset) Icon(Icons.Filled.Check, contentDescription = tr("선택됨", "Selected", "已选择", "選択中"), modifier = Modifier.size(20.dp)) },
                )
            }
        }
    }
}

@Composable
private fun MenuTitle(text: String) {
    Text(
        text,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

// ---- the moves --------------------------------------------------------------

@Composable
internal fun MovesSwitch(telling: Int, all: Int, everyMove: Boolean, onChange: (Boolean) -> Unit) {
    ZenythSegmented(
        options = listOf(
            false to tr("눈여겨볼 수 $telling", "Key moves $telling", "关键着法 $telling", "注目の手 $telling"),
            true to tr("모든 수 $all", "All moves $all", "全部着法 $all", "すべての手 $all"),
        ),
        selection = everyMove,
        onSelect = onChange,
        modifier = Modifier.fillMaxWidth().padding(bottom = 5.dp),
        fill = true,
    )
}

/**
 * One move: its stone, its point, its grade, and what it cost. [told] adds the
 * advice under it; without it the row names the better move instead.
 */
@Composable
internal fun MoveRow(move: GradedMove, size: Int, told: Boolean) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        StoneDisc(move.black, 30.dp, "${move.index}")
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    move.move.label(size),
                    modifier = Modifier.widthIn(min = textWidth(40.dp)),
                    style = MaterialTheme.typography.bodyLarge.tabular(),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                if (move.quality != MoveQuality.NONE) {
                    Spacer(Modifier.width(8.dp))
                    GradeDot(gradeColor(move.quality))
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    move.quality.display,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val best = move.best
                if (!told && best != null && best != move.move && move.quality in Losing) {
                    Text(
                        tr("최선 ${best.label(size)}", "best ${best.label(size)}", "最佳 ${best.label(size)}", "最善 ${best.label(size)}"),
                        modifier = Modifier.padding(start = 8.dp),
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = quiet,
                        maxLines = 1,
                    )
                }
                if (move.quality in Losing && move.delta >= 0.001) {
                    Text(
                        "−${"%.1f".format(move.delta * 100)}%p",
                        modifier = Modifier.padding(start = 12.dp),
                        style = MaterialTheme.typography.bodyMedium.tabular(),
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
            if (told && move.comment.isNotEmpty()) {
                val text = advice(move, size)
                Text(text, style = MaterialTheme.typography.bodySmall, color = quiet)
            }
        }
    }
}

/**
 * The move's comment as the row tells it: without the loss, which stands at the
 * row's end already, and with its point in the board's capitals.
 */
private fun advice(move: GradedMove, size: Int): String {
    val lost = (move.delta * 100).roundToInt()
    val text = move.comment.removePrefix(tr("$lost%p 손실 — ", "$lost%p lost — ", "损失 $lost%p，", "$lost%p の損 — "))
    val best = move.best ?: return text
    return text.replace(MoveGrader.coord(best, size), best.label(size))
}

private val Losing = setOf(MoveQuality.INACCURACY, MoveQuality.MISTAKE, MoveQuality.BLUNDER, MoveQuality.MISSED_WIN)

/** The grade's own colour: the desktop's, as on the board's badges. */
private fun gradeColor(quality: MoveQuality): Color =
    Color(0xFF000000L or (quality.colorHex.removePrefix("#").toLongOrNull(16) ?: 0x808080L))

@Composable
private fun GradeDot(color: Color) {
    Box(Modifier.size(10.dp).background(color, CircleShape))
}

private val BlackStone = Color(0xFF2A292F)
private val WhiteStone = Color(0xFFFBFAFC)

/** A flat stone, with the move's number when it is large enough to hold one. */
@Composable
private fun StoneDisc(black: Boolean, size: Dp, number: String? = null) {
    Box(
        Modifier
            .size(size)
            .background(if (black) BlackStone else WhiteStone, CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (number != null) {
            Text(
                number,
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = if (black) WhiteStone else BlackStone,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

private fun percent(value: Double?): String = if (value == null) "–" else "%.1f%%".format(value)
