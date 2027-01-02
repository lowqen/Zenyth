package dev.gomoku.zenyth.feature.joseki

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.gomoku.zenyth.core.designsystem.component.CardFace
import dev.gomoku.zenyth.core.designsystem.component.ChipRow
import dev.gomoku.zenyth.core.designsystem.component.Hint
import dev.gomoku.zenyth.core.designsystem.component.MiniBoard
import dev.gomoku.zenyth.core.designsystem.component.Stagger
import dev.gomoku.zenyth.core.designsystem.component.ZenythFilterChip
import dev.gomoku.zenyth.core.designsystem.component.cardColor
import dev.gomoku.zenyth.core.designsystem.component.staggerIn
import dev.gomoku.zenyth.core.designsystem.theme.ZenythTheme
import dev.gomoku.zenyth.core.designsystem.theme.tabular
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.joseki.Course
import dev.gomoku.zenyth.core.joseki.CourseLevel
import dev.gomoku.zenyth.core.joseki.CourseSide
import dev.gomoku.zenyth.core.joseki.CurriculumCatalog
import dev.gomoku.zenyth.core.joseki.CurriculumCatalog.CourseFilter
import dev.gomoku.zenyth.core.model.Opening26

/**
 * The joseki home's three views (Zenyth Web `CatalogViews.tsx`) — the point is
 * two ways in:
 *
 *  - **learning path**: the level is an *order*. Beginner → intermediate →
 *    advanced as steps, each in file order, so a newcomer need not choose.
 *  - **opening atlas**: the opening is an *index*. 13 direct and 13 indirect
 *    mini boards; pick one to see its courses by level.
 *  - **all courses**: search and filters (level · kind · opening · side); the
 *    chips offer only values some course has.
 *
 * Each view adds rows to the home's one list, so the page scrolls as one.
 */

// ---- learning path -------------------------------------------------------------

/** The rail's x — the middle of the step number. */
private val RailX = 16.dp
private val RailGutter = 44.dp

internal fun LazyListScope.pathRows(
    courses: List<Course>,
    done: Set<String>,
    stagger: Stagger,
    onOpen: (String) -> Unit,
) {
    val levels = CurriculumCatalog.byLevel(courses)
    val shown = CourseLevel.entries.filter { levels.getValue(it).isNotEmpty() }
    var row = 0
    shown.forEachIndexed { step, lv ->
        val list = levels.getValue(lv)
        val finished = list.count { it.lessons.isNotEmpty() && CurriculumCatalog.doneCount(it, done) == it.lessons.size }
        val lastStep = step == shown.lastIndex
        val headAt = row++
        item(key = "step-${lv.key}") {
            PathStepHead(step + 1, lv, list.size, finished, first = step == 0, Modifier.staggerIn(stagger, headAt))
        }
        val start = row
        row += list.size
        itemsIndexed(list, key = { _, c -> "path-${c.id}" }) { i, c ->
            Box(Modifier.staggerIn(stagger, start + i).rail(end = lastStep && i == list.lastIndex)) {
                CourseCard(c, done, onClick = { onOpen(c.id) }, modifier = Modifier.padding(start = RailGutter))
            }
        }
    }
}

/**
 * The vertical line down the learning path, through the gap above too (the list's
 * spacing), so the steps read as one road. The last card's line stops at its middle.
 */
@Composable
private fun Modifier.rail(end: Boolean = false): Modifier {
    val color = MaterialTheme.colorScheme.outlineVariant
    val gap = ZenythTheme.tokens.listGap
    return drawBehind {
        val x = RailX.toPx()
        val top = -gap.toPx()
        val bottom = if (end) size.height / 2 else size.height
        drawLine(color, Offset(x, top), Offset(x, bottom), strokeWidth = 2.dp.toPx())
    }
}

@Composable
private fun PathStepHead(number: Int, level: CourseLevel, count: Int, finished: Int, first: Boolean, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val all = finished == count
    val railColor = scheme.outlineVariant
    val gap = ZenythTheme.tokens.listGap
    Row(
        modifier
            .fillMaxWidth()
            .drawBehind {
                // Above the number (but not before the first step) and below it.
                val x = RailX.toPx()
                val w = 2.dp.toPx()
                val r = 16.dp.toPx()
                val mid = size.height / 2
                if (!first) drawLine(railColor, Offset(x, -gap.toPx()), Offset(x, mid - r), strokeWidth = w)
                drawLine(railColor, Offset(x, mid + r), Offset(x, size.height), strokeWidth = w)
            }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(if (all) scheme.primary else scheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            if (all) {
                Icon(Icons.Filled.Check, tr("완료", "Done", "已完成", "完了"), Modifier.size(18.dp), tint = scheme.onPrimary)
            } else {
                Text("$number", style = MaterialTheme.typography.labelLarge.tabular(), color = scheme.onSecondaryContainer)
            }
        }
        Spacer(Modifier.width(RailGutter - 32.dp))
        Column(Modifier.weight(1f)) {
            Text(level.label, style = MaterialTheme.typography.titleMedium)
            Text(
                listOfNotNull(coursesText(count), if (finished > 0) doneText(finished) else null).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium.tabular(),
                color = scheme.onSurfaceVariant,
            )
        }
        if (finished > 0) CourseMeter(finished, count, Modifier.width(110.dp))
    }
}

// ---- opening atlas ---------------------------------------------------------------

/**
 * The atlas as list rows (a phone): the two maps, then the picked opening's
 * head and courses — [AtlasRowsBeforePick] rows after the first, which is where
 * the home scrolls on a pick.
 */
internal fun LazyListScope.atlasRows(
    courses: List<Course>,
    done: Set<String>,
    picked: String?,
    onPick: (String?) -> Unit,
    onOpen: (String) -> Unit,
) {
    val counts = CurriculumCatalog.openingCounts(courses)
    item(key = "atlas-direct") { AtlasGroup(direct = true, counts, picked, onPick) }
    item(key = "atlas-indirect") { AtlasGroup(direct = false, counts, picked, onPick) }
    item(key = "atlas-pick") { PickHead(picked, courses) }
    if (picked == null) return
    val levels = CurriculumCatalog.byLevel(courses.filter { picked in CurriculumCatalog.courseOpenings(it) })
    for (lv in CourseLevel.entries) {
        val list = levels.getValue(lv)
        if (list.isEmpty()) continue
        item(key = "atlas-$picked-${lv.key}") { LevelLabel(lv) }
        items(list, key = { "atlas-$picked-${it.id}" }) { c -> CourseCard(c, done, onClick = { onOpen(c.id) }) }
    }
}

/** Rows the atlas puts before the picked courses — the home scrolls past them on a pick. */
internal const val AtlasRowsBeforePick = 2

/** The atlas side by side (840dp and wider): the maps on the left, the picked courses beside them. */
@Composable
internal fun AtlasWide(
    courses: List<Course>,
    done: Set<String>,
    picked: String?,
    onPick: (String?) -> Unit,
    onOpen: (String) -> Unit,
) {
    val counts = CurriculumCatalog.openingCounts(courses)
    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(Modifier.weight(1.1f), verticalArrangement = Arrangement.spacedBy(ZenythTheme.tokens.listGap)) {
            AtlasGroup(direct = true, counts, picked, onPick)
            AtlasGroup(direct = false, counts, picked, onPick)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(ZenythTheme.tokens.listGap)) {
            PickHead(picked, courses)
            if (picked != null) {
                val levels = CurriculumCatalog.byLevel(courses.filter { picked in CurriculumCatalog.courseOpenings(it) })
                for (lv in CourseLevel.entries) {
                    val list = levels.getValue(lv)
                    if (list.isEmpty()) continue
                    LevelLabel(lv)
                    list.forEach { c -> CourseCard(c, done, onClick = { onOpen(c.id) }) }
                }
            }
        }
    }
}

@Composable
private fun AtlasGroup(direct: Boolean, counts: List<Int>, picked: String?, onPick: (String?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.padding(horizontal = 4.dp)) {
            Text(
                if (direct) tr("직접 주형", "Direct openings", "直指开局", "直接珠型") else tr("간접 주형", "Indirect openings", "斜指开局", "間接珠型"),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                if (direct) {
                    tr("2수가 천원에 곧게 붙은 13주형", "13 openings with move 2 straight next to the center", "第 2 手直接贴在天元旁的 13 种开局", "2手目が天元にまっすぐ付いた13珠型")
                } else {
                    tr("2수가 천원에 비스듬히 붙은 13주형", "13 openings with move 2 diagonal to the center", "第 2 手斜贴在天元旁的 13 种开局", "2手目が天元に斜めに付いた13珠型")
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val indices = (0 until Opening26.abbr.size).filter { Opening26.isDirect(it) == direct }
        TileGrid(indices) { i, m ->
            val abbr = Opening26.abbr[i]
            AtlasTile(i, counts[i], selected = picked == abbr, onClick = { onPick(if (picked == abbr) null else abbr) }, modifier = m)
        }
    }
}

/** A grid of as many columns as fit (at least three) — plain rows, so it can sit in a lazy list. */
@Composable
private fun TileGrid(indices: List<Int>, tile: @Composable (Int, Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 8.dp
        val cols = ((maxWidth + gap) / (TileMin + gap)).toInt().coerceIn(3, 7)
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            indices.chunked(cols).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { tile(it, Modifier.weight(1f)) }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

private val TileMin = 68.dp

@Composable
private fun AtlasTile(index: Int, count: Int, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = if (selected) scheme.secondaryContainer else cardColor(),
        contentColor = if (selected) scheme.onSecondaryContainer else scheme.onSurface,
        modifier = modifier
            .alpha(if (count == 0 && !selected) 0.55f else 1f)
            .semantics { this.selected = selected },
    ) {
        Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            MiniBoard(
                stones = Opening26.representative(index),
                modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.small),
                showNumbers = false,
            )
            Text(
                Opening26.name(index),
                modifier = Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(Opening26.abbr[index], style = MaterialTheme.typography.labelSmall.tabular(), color = scheme.onSurfaceVariant)
                if (count > 0) {
                    Text(" · $count", style = MaterialTheme.typography.labelSmall.tabular(), color = scheme.primary)
                }
            }
        }
    }
}

/** The head of the picked opening's courses — or, before a pick, what the atlas is for. */
@Composable
private fun PickHead(picked: String?, courses: List<Course>) {
    if (picked == null) {
        Hint(
            tr(
                "주형을 고르면 그 주형의 코스를 수준별로 보여 줍니다.",
                "Pick an opening to see its courses by level.",
                "选择一个开局，按水平查看它的课程。",
                "珠型を選ぶと、そのコースをレベル別に表示します。",
            ),
            Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
        )
        return
    }
    val index = Opening26.abbr.indexOf(picked)
    val n = courses.count { picked in CurriculumCatalog.courseOpenings(it) }
    CardFace(MaterialTheme.shapes.large, Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                BoardThumb(Opening26.representative(index), 64.dp)
                Column {
                    Text(picked, style = MaterialTheme.typography.labelLarge.tabular(), color = MaterialTheme.colorScheme.primary)
                    Text(Opening26.name(index), style = MaterialTheme.typography.titleMedium)
                    Text(coursesText(n), style = MaterialTheme.typography.labelMedium.tabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (n == 0) {
                Hint(tr("이 주형의 코스는 아직 준비 중입니다.", "Courses for this opening are on the way.", "这个开局的课程正在准备中。", "この珠型のコースは準備中です。"))
            }
        }
    }
}

@Composable
private fun LevelLabel(level: CourseLevel) {
    Text(
        level.label,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

// ---- all courses -----------------------------------------------------------------

internal fun LazyListScope.allRows(
    courses: List<Course>,
    done: Set<String>,
    filter: CourseFilter,
    onQuery: (String) -> Unit,
    onFilter: (CourseFilter) -> Unit,
    onOpen: (String) -> Unit,
) {
    val found = CurriculumCatalog.filterCourses(courses, filter)
    item(key = "all-tools") { FilterTools(courses, filter, onQuery, onFilter) }
    item(key = "all-bar") {
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                coursesText(found.size),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (filter.active) {
                TextButton(onClick = { onQuery(""); onFilter(CourseFilter()) }) {
                    Text(tr("걸러 보기 지우기", "Clear filters", "清除筛选", "絞り込みを解除"))
                }
            }
        }
    }
    if (found.isEmpty()) {
        item(key = "all-empty") { Hint(tr("조건에 맞는 코스가 없습니다.", "No courses match these filters.", "没有符合条件的课程。", "条件に合うコースがありません。"), Modifier.padding(horizontal = 4.dp)) }
    } else {
        items(found, key = { "all-${it.id}" }) { c -> CourseCard(c, done, onClick = { onOpen(c.id) }) }
    }
}

@Composable
private fun FilterTools(courses: List<Course>, f: CourseFilter, onQuery: (String) -> Unit, onFilter: (CourseFilter) -> Unit) {
    val kinds = CurriculumCatalog.kindsIn(courses)
    val counts = CurriculumCatalog.openingCounts(courses)
    val ops = Opening26.abbr.filterIndexed { i, _ -> counts[i] > 0 }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SearchField(f.query, onQuery, tr("코스 · 레슨 제목에서 찾기", "Search course and lesson titles", "在课程和课的标题中搜索", "コース・レッスン名から探す"))
        FilterRow(tr("수준", "Level", "水平", "レベル")) {
            CourseLevel.entries.forEach { lv ->
                ZenythFilterChip(f.level == lv, { onFilter(f.copy(level = if (f.level == lv) null else lv)) }, { Text(lv.label) })
            }
        }
        if (kinds.isNotEmpty()) {
            FilterRow(tr("유형", "Type", "类型", "種類")) {
                kinds.forEach { k ->
                    ZenythFilterChip(f.kind == k, { onFilter(f.copy(kind = if (f.kind == k) null else k)) }, { Text(k.label) })
                }
            }
        }
        if (ops.isNotEmpty()) {
            FilterRow(tr("주형", "Opening", "开局", "珠型")) {
                ops.forEach { o ->
                    ZenythFilterChip(f.opening == o, { onFilter(f.copy(opening = if (f.opening == o) null else o)) }, { Text(openingName(o)) })
                }
            }
        }
        FilterRow(tr("관점", "Side", "视角", "立場")) {
            CourseSide.entries.forEach { s ->
                ZenythFilterChip(f.side == s, { onFilter(f.copy(side = if (f.side == s) null else s)) }, { Text(s.label) })
            }
        }
    }
}

/** A label and one line of chips that scrolls sideways. */
@Composable
private fun FilterRow(label: String, chips: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            modifier = Modifier.width(52.dp).padding(start = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        ChipRow(Modifier.weight(1f)) { chips() }
    }
}

/** The search, as the settings' — a filled pill with no outline. */
@Composable
internal fun SearchField(query: String, onQuery: (String) -> Unit, placeholder: String) {
    val face = MaterialTheme.colorScheme.surfaceContainerHigh
    TextField(
        value = query,
        onValueChange = onQuery,
        placeholder = { Text(placeholder, maxLines = 1) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(onClick = { onQuery("") }) {
                    Icon(Icons.Filled.Close, contentDescription = tr("지우기", "Clear", "清除", "消去"))
                }
            }
        } else {
            null
        },
        singleLine = true,
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = face,
            unfocusedContainerColor = face,
            disabledContainerColor = face,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
        ),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
    )
}
