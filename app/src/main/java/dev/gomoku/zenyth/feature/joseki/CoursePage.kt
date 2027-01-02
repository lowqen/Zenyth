package dev.gomoku.zenyth.feature.joseki

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.gomoku.zenyth.core.designsystem.component.Button
import dev.gomoku.zenyth.core.designsystem.component.CalmCard
import dev.gomoku.zenyth.core.designsystem.component.CardFace
import dev.gomoku.zenyth.core.designsystem.component.ReadingWidth
import dev.gomoku.zenyth.core.designsystem.component.RoundBackButton
import dev.gomoku.zenyth.core.designsystem.component.rememberCalmFling
import dev.gomoku.zenyth.core.designsystem.component.rememberStagger
import dev.gomoku.zenyth.core.designsystem.component.staggerIn
import dev.gomoku.zenyth.core.designsystem.theme.RowNoteStyle
import dev.gomoku.zenyth.core.designsystem.theme.RowTitleStyle
import dev.gomoku.zenyth.core.designsystem.theme.ZenythTheme
import dev.gomoku.zenyth.core.designsystem.theme.tabular
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.joseki.Course
import dev.gomoku.zenyth.core.joseki.CurriculumCatalog
import dev.gomoku.zenyth.core.joseki.JosekiOps
import dev.gomoku.zenyth.core.joseki.Lesson
import dev.gomoku.zenyth.core.joseki.Markdown

/** From this width the course page puts its info beside the lessons (Zenyth Web's course page). */
private val CourseWideFrom = 840.dp
private val CourseWideWidth = 1040.dp
private val SideWidth = 340.dp

/**
 * A course — Zenyth Web `CoursePage.tsx` (P1), chess.com's course page in three
 * parts:
 *
 *  - **head**: a large thumbnail, the tags (level · kind · openings · side), the
 *    title, the stat line, «start / continue / start over» with the progress,
 *    then the description.
 *  - **lessons**: a numbered circle each (✓ once done, with the best score), the
 *    next lesson to do outlined.
 *  - **course info**: level · kind · openings · side · lessons · time ·
 *    challenges · updated, the progress, and up to three related courses. An
 *    opening goes to the atlas at that opening.
 *
 * 840dp and wider: the head and the lessons | the info beside them. A phone:
 * head → lessons → related courses → the info table. The web folds the table
 * away on a narrow screen; the app keeps it under the lessons (P5 decision), so
 * the way from an opening to the atlas is on a phone too.
 */
@Composable
internal fun CoursePage(
    ui: JosekiUiState,
    course: Course,
    onBack: () -> Unit,
    onStart: () -> Unit,
    onLesson: (String) -> Unit,
    onCourse: (String) -> Unit,
    onOpening: (String) -> Unit,
) {
    val courses = ui.curriculum?.courses.orEmpty()
    val done = ui.progress.keys
    val related = CurriculumCatalog.relatedCourses(courses, course)
    val finished = CurriculumCatalog.doneCount(course, done)
    // The lesson «start» opens — the first not done; none once all are done.
    val next = course.lessons.firstOrNull { it.id !in done }?.id
    val padding = PaddingValues(ZenythTheme.tokens.screenPadding)
    val gap = Arrangement.spacedBy(ZenythTheme.tokens.listGap)
    // A related course is a new page: its own scroll and its own stagger.
    key(course.id) {
        val stagger = rememberStagger()
        val lessonRows: LazyListScope.() -> Unit = {
            item(key = "lessons-head") { LessonsHead(course.lessons.size) }
            itemsIndexed(course.lessons, key = { _, l -> "lesson-${l.id}" }) { i, l ->
                LessonRow(
                    number = i + 1,
                    lesson = l,
                    best = ui.progress[l.id]?.best,
                    next = l.id == next,
                    onClick = { onLesson(l.id) },
                    modifier = Modifier.staggerIn(stagger, i),
                )
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            if (maxWidth >= CourseWideFrom) {
                Row(Modifier.fillMaxSize().widthIn(max = CourseWideWidth), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LazyColumn(
                        Modifier.weight(1f).fillMaxSize(),
                        contentPadding = padding,
                        verticalArrangement = gap,
                        flingBehavior = rememberCalmFling(),
                    ) {
                        item(key = "bar") { CourseBar(course, onBack) }
                        item(key = "head") { CourseHead(course, done, finished, onStart) }
                        lessonRows()
                    }
                    Column(
                        Modifier
                            .width(SideWidth)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(padding),
                        verticalArrangement = gap,
                    ) {
                        // Level with the head, under the bar's height.
                        Box(Modifier.size(48.dp))
                        CourseFacts(course, finished, progress = true, onOpening = onOpening)
                        if (related.isNotEmpty()) RelatedCourses(related, onCourse)
                    }
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize().widthIn(max = ReadingWidth),
                    contentPadding = padding,
                    verticalArrangement = gap,
                    flingBehavior = rememberCalmFling(),
                ) {
                    item(key = "bar") { CourseBar(course, onBack) }
                    item(key = "head") { CourseHead(course, done, finished, onStart) }
                    lessonRows()
                    if (related.isNotEmpty()) item(key = "related") { RelatedCourses(related, onCourse) }
                    item(key = "facts") { CourseFacts(course, finished, progress = false, onOpening = onOpening) }
                }
            }
        }
    }
}

/** ← and where this is: «공식 커리큘럼 › 입문». ← goes back to the view the course was opened from. */
@Composable
private fun CourseBar(course: Course, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        RoundBackButton(onBack, Modifier.padding(end = 12.dp), label = tr("목록으로", "Back to courses", "返回课程列表", "一覧へ戻る"))
        Text(
            tr("공식 커리큘럼", "Curriculum", "官方课程", "公式カリキュラム") + " › " + course.level.label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CourseHead(course: Course, done: Set<String>, finished: Int, onStart: () -> Unit) {
    val total = course.lessons.size
    CalmCard {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box {
                BoardThumb(thumbOf(course, done), 112.dp)
                if (total > 0 && finished == total) DoneCheck(Modifier.align(Alignment.TopEnd).padding(4.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CourseTags(course, max = 4, side = true, maxLines = 3)
                Text(course.title, style = MaterialTheme.typography.titleLarge)
                StatLine(course)
            }
        }
        if (total > 0) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Button(onClick = onStart) {
                    Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp))
                    Text(
                        when {
                            finished == 0 -> tr("시작", "Start", "开始", "始める")
                            finished < total -> tr("이어서 배우기", "Continue", "继续学习", "続きから学ぶ")
                            else -> tr("처음부터 다시", "Start over", "从头再来", "最初からやり直す")
                        },
                        Modifier.padding(start = 6.dp),
                    )
                }
                CourseMeter(finished, total, Modifier.weight(1f))
            }
        }
        if (course.summary.isNotBlank()) MarkdownText(course.summary)
    }
}

@Composable
private fun LessonsHead(count: Int) {
    Row(Modifier.padding(start = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(tr("레슨", "Lessons", "课程", "レッスン"), style = MaterialTheme.typography.titleMedium)
        Text("$count", style = MaterialTheme.typography.titleMedium.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * A lesson: its number in a circle (a ✓ once done), the thumbnail, the title and
 * summary, the best score. The lesson «start» opens is outlined in the accent.
 */
@Composable
private fun LessonRow(number: Int, lesson: Lesson, best: Int?, next: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large
    CardFace(
        shape = shape,
        modifier = modifier
            .fillMaxWidth()
            .then(if (next) Modifier.border(BorderStroke(2.dp, scheme.primary), shape) else Modifier)
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { if (next) stateDescription = tr("다음 레슨", "Next lesson", "下一课", "次のレッスン") },
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (best != null) {
                DoneCheck(size = 28.dp)
            } else {
                Box(
                    Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(if (next) scheme.secondaryContainer else scheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "$number",
                        style = MaterialTheme.typography.labelLarge.tabular(),
                        color = if (next) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                    )
                }
            }
            BoardThumb(JosekiOps.mainLine(lesson.root), 56.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(lesson.title, style = RowTitleStyle.copy(fontWeight = FontWeight.Medium), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Markdown.plainText(lesson.summary).takeIf { it.isNotBlank() }?.let {
                    Text(it, style = RowNoteStyle, color = scheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (best != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Check, null, Modifier.size(14.dp), tint = scheme.primary)
                        Text(
                            tr("최고 ${best}점", "Best $best pts", "最高 $best 分", "最高 ${best}点"),
                            style = MaterialTheme.typography.labelMedium.tabular(),
                            color = scheme.primary,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                }
            }
            Icon(Icons.Filled.ChevronRight, null, tint = scheme.onSurfaceVariant)
        }
    }
}

/**
 * The course info table. Every row is something the head already says in
 * short, written out; the openings are the one thing to press — each goes to
 * the atlas at that opening.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CourseFacts(course: Course, finished: Int, progress: Boolean, onOpening: (String) -> Unit) {
    val stats = CurriculumCatalog.courseStats(course)
    val ops = CurriculumCatalog.courseOpenings(course)
    CalmCard(spacing = 10.dp) {
        Text(tr("코스 정보", "Course info", "课程信息", "コース情報"), style = MaterialTheme.typography.titleMedium)
        Fact(tr("수준", "Level", "水平", "レベル")) { FactText(course.level.label) }
        course.kind?.let { k -> Fact(tr("유형", "Type", "类型", "種類")) { FactText(k.label) } }
        if (ops.isNotEmpty()) {
            // A pill keeps the 48dp touch target, so its label sits at its middle.
            Fact(tr("주형", "Openings", "开局", "珠型"), center = true) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ops.forEach { o -> OpeningLink(o) { onOpening(o) } }
                }
            }
        }
        Fact(tr("관점", "Side", "视角", "立場")) { FactText(CurriculumCatalog.courseSide(course).label) }
        Fact(tr("레슨", "Lessons", "课数", "レッスン")) { FactText(tr("${stats.lessons}개", "${stats.lessons}", "${stats.lessons} 课", "${stats.lessons}個")) }
        Fact(tr("예상 시간", "Time", "预计时间", "目安の時間")) {
            FactText(tr("약 ${stats.minutes}분", "About ${stats.minutes} min", "约 ${stats.minutes} 分钟", "約 ${stats.minutes}分"))
        }
        Fact(tr("도전", "Challenges", "挑战", "チャレンジ")) { FactText(tr("${stats.challenges}개", "${stats.challenges}", "${stats.challenges} 个", "${stats.challenges}個")) }
        course.updated?.let { d -> Fact(tr("갱신", "Updated", "更新", "更新")) { FactText(d) } }
        if (progress && course.lessons.isNotEmpty()) {
            Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(tr("진도", "Progress", "进度", "進み具合"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                CourseMeter(finished, course.lessons.size, always = true)
            }
        }
    }
}

@Composable
private fun Fact(label: String, center: Boolean = false, value: @Composable () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = if (center) Alignment.CenterVertically else Alignment.Top,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(min = 72.dp, max = 112.dp).padding(top = if (center) 0.dp else 2.dp),
        )
        Box(Modifier.weight(1f)) { value() }
    }
}

@Composable
private fun FactText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium.tabular())
}

/** «D4 화월» as a small pill in the accent — to the atlas. */
@Composable
private fun OpeningLink(abbr: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = scheme.secondaryContainer,
        contentColor = scheme.onSecondaryContainer,
        modifier = Modifier.semantics {
            contentDescription = tr("$abbr ${openingName(abbr)} — 주형 도감에서 보기", "$abbr ${openingName(abbr)} — show in the atlas", "$abbr ${openingName(abbr)} — 在开局图鉴中查看", "${abbr} ${openingName(abbr)} — 珠型図鑑で見る")
        },
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(abbr, style = MaterialTheme.typography.labelLarge.tabular().copy(fontWeight = FontWeight.SemiBold))
            Text(openingName(abbr), style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Up to three courses that share an opening or the level — thumbnail, title, level · kind. */
@Composable
private fun RelatedCourses(related: List<Course>, onCourse: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    CalmCard(spacing = 4.dp) {
        Text(tr("관련 코스", "Related courses", "相关课程", "関連コース"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 6.dp))
        related.forEach { r ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .clickable(role = Role.Button) { onCourse(r.id) }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BoardThumb(thumbOf(r), 48.dp)
                Column(Modifier.weight(1f)) {
                    Text(r.title, style = RowTitleStyle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(r.level.label, r.kind?.label).joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                    )
                }
                Icon(Icons.Filled.ChevronRight, null, tint = scheme.onSurfaceVariant)
            }
        }
    }
}
