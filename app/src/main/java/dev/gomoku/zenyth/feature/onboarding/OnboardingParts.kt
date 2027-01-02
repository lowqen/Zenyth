package dev.gomoku.zenyth.feature.onboarding

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.gomoku.zenyth.core.designsystem.component.IconTile
import dev.gomoku.zenyth.core.designsystem.theme.LocalReducedMotion
import dev.gomoku.zenyth.core.designsystem.theme.RowNoteStyle
import dev.gomoku.zenyth.core.designsystem.theme.RowTitleStyle
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.feature.settings.CheckMark

/*
 * What the tour, the game-data prompt and the first-run setup share, after
 * Mornye's (docs/engineering-notes.md §6): the icon in a pale circle, the big
 * heavy title, and the card a done step turns into. Colours are this app's
 * roles in the places Mornye uses its own; the setup itself stands
 * on a board of its own ([SetupBoard]).
 */

/**
 * Korean broken between words, not syllables (the first shots split «상태/가»
 * and «엔진/이»). Phrase breaking is Android 13's; older phones keep their
 * usual breaks, which is no worse than before.
 */
internal val WordBreaks = LineBreak(
    strategy = LineBreak.Strategy.HighQuality,
    strictness = LineBreak.Strictness.Normal,
    wordBreak = LineBreak.WordBreak.Phrase,
)

/** A step's title: the page title's weight, a size smaller (Mornye ~24 – 26sp). */
@Composable
internal fun stepTitleStyle(): TextStyle =
    MaterialTheme.typography.headlineMedium.copy(fontSize = 26.sp, lineHeight = 34.sp, lineBreak = LineBreak.Heading)

/** The tour's titles: a step larger than [stepTitleStyle] (Mornye ~30 – 34sp there). */
@Composable
internal fun tourTitleStyle(): TextStyle =
    MaterialTheme.typography.headlineMedium.copy(fontSize = 30.sp, lineHeight = 38.sp, lineBreak = LineBreak.Heading)

/**
 * The grey sentence under a title. Centred, so its lines are balanced too:
 * no last line holding a single word.
 */
@Composable
internal fun stepBodyStyle(): TextStyle =
    MaterialTheme.typography.bodyLarge.copy(lineBreak = LineBreak.Heading)

/** A step's icon: 96dp pale circle, the strong accent inside. */
@Composable
internal fun HeroIcon(icon: ImageVector, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier.size(96.dp).clip(CircleShape).background(scheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(44.dp))
    }
}

/** What a step did, said once it is done: a full-width pale card with the check. */
@Composable
internal fun DoneCard(text: String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(scheme.secondaryContainer)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CheckMark(true)
        Spacer(Modifier.width(16.dp))
        Text(
            text,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = scheme.onSecondaryContainer,
        )
    }
}

/**
 * The page's last lines fade into it while there is more below — a page cut
 * off at a large font gave no sign it scrolled (2.0 shot). The same fade as
 * the «새로워진 점» window.
 */
@Composable
internal fun BoxScope.MoreBelowFade(scroll: ScrollState) {
    if (!scroll.canScrollForward) return
    val surface = MaterialTheme.colorScheme.surface
    Box(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .height(40.dp)
            .background(Brush.verticalGradient(listOf(Color.Transparent, surface))),
    )
}

/**
 * One thing the app does: the icon tile, then a sentence at row size — or,
 * with a [title], the name in bold over a quieter line (the tour, where each
 * row is a feature with a name).
 */
@Composable
internal fun FeatureRow(icon: ImageVector, text: String, modifier: Modifier = Modifier, title: String? = null) {
    val scheme = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconTile(icon)
        Spacer(Modifier.width(20.dp))
        if (title == null) {
            Text(text, style = RowTitleStyle.copy(lineBreak = WordBreaks), color = scheme.onSurface)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = RowTitleStyle.copy(fontWeight = FontWeight.SemiBold, lineBreak = WordBreaks), color = scheme.onSurface)
                Text(text, style = RowNoteStyle.copy(lineBreak = WordBreaks), color = scheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * Which page of the tour: a dot each, the current one stretched into a pill
 * in the strong accent, on a spring. A dot takes a tap to its page; TalkBack
 * hears «4쪽 중 2쪽» once for the row.
 */
@Composable
internal fun PageDots(count: Int, current: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val reduced = LocalReducedMotion.current
    val said = tr("${count}쪽 중 ${current + 1}쪽", "Page ${current + 1} of $count", "第 ${current + 1} 页，共 $count 页", "${count}ページ中 ${current + 1}ページ")
    Row(
        modifier.semantics(mergeDescendants = true) { contentDescription = said },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { i ->
            val on = i == current
            val width by animateDpAsState(
                targetValue = if (on) 32.dp else 8.dp,
                animationSpec = if (reduced) snap() else spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow),
                label = "dotWidth",
            )
            val color by animateColorAsState(if (on) scheme.primary else scheme.outlineVariant, label = "dotColor")
            // The dot is 8dp; the place to tap is 24dp around it.
            Box(
                Modifier
                    .height(24.dp)
                    .clickable(interactionSource = null, indication = null) { onSelect(i) }
                    .padding(horizontal = 4.dp)
                    .clearAndSetSemantics {},
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(width, 8.dp).clip(CircleShape).background(color))
            }
        }
    }
}
