package dev.gomoku.zenyth.feature.joseki

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.gomoku.zenyth.core.designsystem.component.CardFace
import dev.gomoku.zenyth.core.designsystem.component.LabeledProgress
import dev.gomoku.zenyth.core.designsystem.component.MiniBoard
import dev.gomoku.zenyth.core.designsystem.component.PillBadge
import dev.gomoku.zenyth.core.designsystem.component.TileShape
import dev.gomoku.zenyth.core.designsystem.theme.RowNoteStyle
import dev.gomoku.zenyth.core.designsystem.theme.RowTitleStyle
import dev.gomoku.zenyth.core.designsystem.theme.tabular
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.joseki.Course
import dev.gomoku.zenyth.core.joseki.CourseKind
import dev.gomoku.zenyth.core.joseki.CourseLevel
import dev.gomoku.zenyth.core.joseki.CourseSide
import dev.gomoku.zenyth.core.joseki.CurriculumCatalog
import dev.gomoku.zenyth.core.joseki.JosekiOps
import dev.gomoku.zenyth.core.joseki.Markdown
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.Opening26

/**
 * The joseki home's shared pieces (Zenyth Web `catalogUi.tsx` · `catalogText.ts`):
 * names of levels, kinds and sides, the course card, the stat line. The learning
 * path, the atlas, all courses and the course page use the same card and the
 * same words, so a course seen in one looks the same in the others.
 */

internal val CourseLevel.label: String get() = tr(ko, en, zh, ja)
internal val CourseKind.label: String get() = tr(ko, en, zh, ja)
internal val CourseSide.label: String get() = tr(ko, en, zh, ja)

private fun en(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"

internal fun coursesText(n: Int) = tr("코스 ${n}개", en(n, "course", "courses"), "$n 门课程", "コース ${n}個")
internal fun lessonsText(n: Int) = tr("레슨 ${n}개", en(n, "lesson", "lessons"), "$n 课", "レッスン ${n}個")
internal fun challengesText(n: Int) = tr("도전 ${n}개", en(n, "challenge", "challenges"), "$n 个挑战", "チャレンジ ${n}個")
internal fun doneText(n: Int) = tr("${n}개 완료", "$n done", "已完成 $n", "${n}個完了")

/** An opening's name — «화월» (Kagetsu, 花月). An unknown abbreviation stays as it is. */
internal fun openingName(abbr: String): String =
    Opening26.abbr.indexOf(abbr).takeIf { it >= 0 }?.let { Opening26.name(it) } ?: abbr

/** The moves a course's thumbnail shows — its first lesson not done yet, else its first. */
internal fun thumbOf(c: Course, done: Set<String> = emptySet()): List<Move> {
    val l = c.lessons.firstOrNull { it.id !in done } ?: c.lessons.firstOrNull()
    return l?.let { JosekiOps.mainLine(it.root) }.orEmpty()
}

/** A mini board cut to the item card's tile. */
@Composable
internal fun BoardThumb(moves: List<Move>, size: Dp, modifier: Modifier = Modifier) {
    MiniBoard(stones = moves, modifier = modifier.size(size).clip(TileShape), showNumbers = false)
}

/** The tag line — level badge · kind · openings (· side). A missing kind or opening leaves no gap. */
@Composable
internal fun CourseTags(course: Course, max: Int = 2, side: Boolean = false, maxLines: Int = 1) {
    val ops = CurriculumCatalog.courseOpenings(course)
    val rest = listOfNotNull(
        course.kind?.label,
        ops.takeIf { it.isNotEmpty() }?.let { o ->
            o.take(max).joinToString(" · ") { openingName(it) } + if (o.size > max) " +${o.size - max}" else ""
        },
        if (side) CurriculumCatalog.courseSide(course).label else null,
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PillBadge(course.level.label)
        if (rest.isNotEmpty()) {
            Text(
                rest.joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The card's foot line, chess.com's: ▶ time · ✓ challenges · lessons. Wraps at large font sizes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StatLine(course: Course) {
    val s = CurriculumCatalog.courseStats(course)
    val style = MaterialTheme.typography.labelMedium.tabular()
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.PlayArrow, null, Modifier.size(14.dp), tint = color)
            Text(tr("약 ${s.minutes}분", "About ${s.minutes} min", "约 ${s.minutes} 分钟", "約 ${s.minutes}分"), style = style, color = color)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Check, null, Modifier.size(14.dp), tint = color)
            Text(challengesText(s.challenges), style = style, color = color)
        }
        Text(lessonsText(s.lessons), style = style, color = color)
    }
}

/** Lessons done of all, as the app's progress bar; nothing before the first is done unless [always]. */
@Composable
internal fun CourseMeter(done: Int, total: Int, modifier: Modifier = Modifier, always: Boolean = false) {
    if (total == 0 || (done == 0 && !always)) return
    LabeledProgress(done.toFloat() / total, modifier, label = "$done/$total")
}

/** A small round check in the accent — on a finished course's thumbnail, a finished lesson's number. */
@Composable
internal fun DoneCheck(modifier: Modifier = Modifier, size: Dp = 22.dp) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary)
            .semantics { contentDescription = tr("완료", "Done", "已完成", "完了") },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.Check, null, Modifier.size(size * 0.65f), tint = MaterialTheme.colorScheme.onPrimary)
    }
}

/**
 * A course card — the thumbnail large on the left; on the right the tags, the
 * title, two lines of summary, then the stat line and progress. The weights are
 * chess.com's lesson list: the title largest, the summary secondary, the numbers
 * smallest and quietest.
 */
@Composable
internal fun CourseCard(course: Course, done: Set<String>, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val finished = CurriculumCatalog.doneCount(course, done)
    val total = course.lessons.size
    val shape = MaterialTheme.shapes.large
    CardFace(
        shape = shape,
        modifier = modifier.fillMaxWidth().clip(shape).clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box {
                BoardThumb(thumbOf(course, done), 76.dp)
                if (total > 0 && finished == total) DoneCheck(Modifier.align(Alignment.TopEnd).padding(4.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                CourseTags(course)
                Text(
                    course.title,
                    style = RowTitleStyle.copy(fontWeight = FontWeight.Medium),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Markdown.plainText(course.summary).takeIf { it.isNotBlank() }?.let {
                    Text(
                        it,
                        style = RowNoteStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatLine(course)
                    CourseMeter(finished, total)
                }
            }
        }
    }
}
