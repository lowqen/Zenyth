package dev.gomoku.zenyth.feature.joseki

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.gomoku.zenyth.core.designsystem.component.Button
import dev.gomoku.zenyth.core.designsystem.component.CalmCard
import dev.gomoku.zenyth.core.designsystem.component.ItemCard
import dev.gomoku.zenyth.core.designsystem.component.PillBadge
import dev.gomoku.zenyth.core.designsystem.component.ReadingWidth
import dev.gomoku.zenyth.core.designsystem.component.RoundBackButton
import dev.gomoku.zenyth.core.designsystem.component.rememberCalmFling
import dev.gomoku.zenyth.core.designsystem.theme.ZenythTheme
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.joseki.Course
import dev.gomoku.zenyth.core.joseki.JosekiOps
import dev.gomoku.zenyth.core.joseki.Markdown

/**
 * A course: its head (thumbnail, title, level, summary, start), then its lessons.
 * Moved out of `CurriculumScreens.kt` in P5-2; P5-3 rebuilds it as the web's
 * course page (tags · stat line · course info · related courses).
 */
@Composable
internal fun CoursePage(
    ui: JosekiUiState,
    course: Course,
    onBack: () -> Unit,
    onStart: () -> Unit,
    onLesson: (String) -> Unit,
) {
    val finished = course.lessons.count { it.id in ui.progress }
    LazyColumn(
        Modifier.fillMaxSize().widthIn(max = ReadingWidth),
        contentPadding = PaddingValues(ZenythTheme.tokens.screenPadding),
        verticalArrangement = Arrangement.spacedBy(ZenythTheme.tokens.listGap),
        flingBehavior = rememberCalmFling(),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundBackButton(onBack, Modifier.padding(end = 12.dp), label = tr("목록으로", "Back to courses", "返回课程列表"))
                Text(tr("코스", "Course", "课程"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            CalmCard {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    BoardThumb(thumbOf(course), 120.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(course.title, style = MaterialTheme.typography.titleLarge)
                        Text(tr(course.level.ko, course.level.en, course.level.zh), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                MarkdownText(course.summary)
                Button(onClick = onStart, modifier = Modifier.fillMaxWidth(), enabled = course.lessons.isNotEmpty()) {
                    Text(
                        when {
                            finished == 0 -> tr("시작", "Start", "开始")
                            finished < course.lessons.size -> tr("이어서 배우기", "Continue", "继续学习")
                            else -> tr("처음부터 다시", "Start over", "从头再来")
                        },
                    )
                }
            }
        }
        items(course.lessons.size) { i ->
            val lesson = course.lessons[i]
            val best = ui.progress[lesson.id]?.best
            // A lesson as an item card (M4): its number on the title, the best
            // score as the badge once there is one.
            ItemCard(
                title = "${i + 1}. ${lesson.title}",
                onClick = { onLesson(lesson.id) },
                leading = { BoardThumb(JosekiOps.mainLine(lesson.root), 56.dp) },
                badge = best?.let { { PillBadge(tr("${it}점", "$it pts", "$it 分"), accent = true) } },
                description = Markdown.plainText(lesson.summary),
            )
        }
    }
}
