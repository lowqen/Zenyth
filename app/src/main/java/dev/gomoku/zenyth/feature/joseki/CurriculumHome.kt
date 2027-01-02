package dev.gomoku.zenyth.feature.joseki

import dev.gomoku.zenyth.core.designsystem.component.aboveBar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.gomoku.zenyth.core.designsystem.component.CardFace
import dev.gomoku.zenyth.core.designsystem.component.Hint
import dev.gomoku.zenyth.core.designsystem.component.ReadingWidth
import dev.gomoku.zenyth.core.designsystem.component.ZenythSegmented
import dev.gomoku.zenyth.core.designsystem.component.rememberCalmFling
import dev.gomoku.zenyth.core.designsystem.component.rememberStagger
import dev.gomoku.zenyth.core.designsystem.theme.LocalReducedMotion
import dev.gomoku.zenyth.core.designsystem.theme.ZenythTheme
import dev.gomoku.zenyth.core.designsystem.theme.tabular
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.joseki.CatalogView
import dev.gomoku.zenyth.core.joseki.Course
import dev.gomoku.zenyth.core.joseki.CurriculumCatalog
import dev.gomoku.zenyth.core.joseki.CurriculumCatalog.CourseFilter
import dev.gomoku.zenyth.core.model.Opening26
import dev.gomoku.zenyth.data.joseki.CurriculumSource
import kotlinx.coroutines.launch

internal val CatalogView.label: String
    get() = when (this) {
        CatalogView.PATH -> tr("학습 경로", "Learning path", "学习路线", "学習ルート")
        CatalogView.OPENINGS -> tr("주형 도감", "Opening atlas", "开局图鉴", "珠型図鑑")
        CatalogView.ALL -> tr("전체 코스", "All courses", "全部课程", "すべてのコース")
    }

/** How wide the atlas may grow when it shows its two halves side by side. */
private val AtlasWideWidth = 1040.dp
private val WideFrom = 840.dp

/**
 * The curriculum's front page (Zenyth Web `CurriculumHome.tsx`, P1): a quiet
 * head (what it is for, how much there is, where the file came from), «continue
 * learning» once a course is started, then [학습 경로 | 주형 도감 | 전체 코스]
 * over one list that scrolls as a whole.
 *
 * The view, the atlas's opening and the filters live in [JosekiNav], so a
 * course's ← comes back to the same view. Only the search text is held here
 * too, so typing never waits on the state's round trip.
 */
@Composable
internal fun CurriculumHome(
    ui: JosekiUiState,
    onOpenCourse: (String) -> Unit,
    onRefresh: () -> Unit,
    onView: (CatalogView) -> Unit,
    onOpening: (String?) -> Unit,
    onFilter: (CourseFilter) -> Unit,
) {
    val curriculum = ui.curriculum
    val nav = ui.nav
    val done = ui.progress.keys
    val stagger = rememberStagger()
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val reduced = LocalReducedMotion.current
    var query by rememberSaveable { mutableStateOf(nav.filter.query) }
    val filter = nav.filter.copy(query = query)
    val setQuery = { q: String ->
        query = q
        onFilter(nav.filter.copy(query = q))
    }
    val picked = nav.opening?.takeIf { it in Opening26.abbr }
    val resume = curriculum?.let { CurriculumCatalog.continueCourse(it.courses, done) }
    // The list's row of the atlas's picked courses: after the head, «continue»
    // if shown, the views, and the two maps.
    val pickAt = 1 + (if (resume != null) 1 else 0) + 1 + AtlasRowsBeforePick

    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val atlasWide = maxWidth >= WideFrom && nav.homeView == CatalogView.OPENINGS
        val pick = { abbr: String? ->
            onOpening(abbr)
            // One column: the courses are under the 26 maps, so go down to them
            // (only on a tap — a link opens where it is). Side by side they are
            // already in view.
            if (abbr != null && !atlasWide) {
                scope.launch {
                    withFrameNanos { } // let the picked rows be laid out first
                    if (reduced) list.scrollToItem(pickAt) else list.animateScrollToItem(pickAt)
                }
            }
        }
        LazyColumn(
            Modifier.fillMaxSize().widthIn(max = if (atlasWide) AtlasWideWidth else ReadingWidth),
            state = list,
            contentPadding = aboveBar(PaddingValues(ZenythTheme.tokens.screenPadding)),
            verticalArrangement = Arrangement.spacedBy(ZenythTheme.tokens.listGap),
            flingBehavior = rememberCalmFling(),
        ) {
            item(key = "intro") { Intro(ui, onRefresh) }
            if (curriculum == null) {
                item(key = "loading") { Hint(tr("불러오는 중", "Loading", "载入中", "読み込み中"), Modifier.padding(horizontal = 4.dp)) }
                return@LazyColumn
            }
            val courses = curriculum.courses
            if (courses.isEmpty()) {
                item(key = "empty") { Hint(tr("아직 실린 코스가 없습니다.", "No courses yet.", "还没有课程。", "まだコースがありません。"), Modifier.padding(horizontal = 4.dp)) }
                return@LazyColumn
            }
            if (resume != null) {
                item(key = "resume") { ResumeCard(resume, done) { onOpenCourse(resume.id) } }
            }
            item(key = "views") {
                ZenythSegmented(
                    options = CatalogView.entries.map { it to it.label },
                    selection = nav.homeView,
                    onSelect = onView,
                    fill = true,
                )
            }
            when (nav.homeView) {
                CatalogView.PATH -> pathRows(courses, done, stagger, onOpenCourse)
                CatalogView.OPENINGS -> if (atlasWide) {
                    item(key = "atlas-wide") { AtlasWide(courses, done, picked, pick, onOpenCourse) }
                } else {
                    atlasRows(courses, done, picked, pick, onOpenCourse)
                }
                CatalogView.ALL -> allRows(courses, done, filter, setQuery, onFilter, onOpenCourse)
            }
        }
    }
}

/**
 * The head: what the curriculum is for, how much there is (and how much is
 * done), and, quietly, where the file came from — it is Zenyth Web's published
 * file, so «Zenyth Web 과 같음» is the normal state and the version says which one.
 */
@Composable
private fun Intro(ui: JosekiUiState, onRefresh: () -> Unit) {
    val courses = ui.curriculum?.courses.orEmpty()
    val done = ui.progress.keys
    val lessons = courses.sumOf { it.lessons.size }
    val finished = courses.sumOf { CurriculumCatalog.doneCount(it, done) }
    Column(Modifier.padding(horizontal = 4.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Hint(tr("오프닝 정석을 따라 두며 배웁니다", "Learn the opening joseki by playing them", "通过跟着下来学习开局定式", "開局の定石を、打ちながら学びます"))
        if (courses.isNotEmpty()) {
            Text(
                listOfNotNull(coursesText(courses.size), lessonsText(lessons), if (finished > 0) doneText(finished) else null)
                    .joinToString(" · "),
                style = MaterialTheme.typography.labelLarge.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SyncLine(ui, onRefresh)
    }
}

@Composable
private fun SyncLine(ui: JosekiUiState, onRefresh: () -> Unit) {
    val version = ui.curriculum?.version?.takeIf { it.isNotBlank() }
    val state = when {
        ui.sync.checking -> tr("웹에서 확인하는 중", "Checking the web", "正在联网检查", "Web で確認中")
        ui.sync.source == CurriculumSource.ONLINE -> tr("Zenyth Web 과 같음", "Same as Zenyth Web", "与 Zenyth Web 一致", "Zenyth Web と同じ内容")
        ui.sync.offline -> tr("오프라인 · 기기에 있는 것", "Offline · the copy on this phone", "离线 · 本机已有的版本", "オフライン · 端末にある内容")
        else -> tr("기기에 있는 것", "The copy on this phone", "本机已有的版本", "端末にある内容")
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            listOfNotNull(version?.let { tr("버전 $it", "Version $it", "版本 $it", "バージョン ${it}") }, state).joinToString(" · "),
            style = MaterialTheme.typography.labelMedium.tabular(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (!ui.sync.checking && ui.sync.source != CurriculumSource.ONLINE) {
            TextButton(onClick = onRefresh) { Text(tr("새로 고침", "Refresh", "刷新", "更新")) }
        }
    }
}

/** «Continue learning» — the first course on the path that was started and not finished. */
@Composable
private fun ResumeCard(course: Course, done: Set<String>, onClick: () -> Unit) {
    val shape = MaterialTheme.shapes.large
    val scheme = MaterialTheme.colorScheme
    CardFace(shape, Modifier.fillMaxWidth().clip(shape).clickable(role = Role.Button, onClick = onClick)) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            BoardThumb(thumbOf(course, done), 60.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(tr("이어서 학습", "Continue learning", "继续学习", "続きから学ぶ"), style = MaterialTheme.typography.labelMedium, color = scheme.primary)
                Text(course.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                CourseMeter(CurriculumCatalog.doneCount(course, done), course.lessons.size)
            }
            Box(Modifier.size(40.dp).clip(CircleShape).background(scheme.primary), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = scheme.onPrimary)
            }
        }
    }
}
