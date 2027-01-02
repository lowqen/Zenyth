package dev.gomoku.zenyth.feature.settings

import android.content.Context
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.gomoku.zenyth.BuildConfig
import dev.gomoku.zenyth.core.designsystem.component.Button
import dev.gomoku.zenyth.core.designsystem.component.LocalUiPrefs
import dev.gomoku.zenyth.core.designsystem.component.LocalWaveFrames
import dev.gomoku.zenyth.core.designsystem.component.drawStone
import dev.gomoku.zenyth.core.designsystem.component.pressShape
import dev.gomoku.zenyth.core.designsystem.component.rememberCalmFling
import dev.gomoku.zenyth.core.designsystem.theme.LocalReducedMotion
import dev.gomoku.zenyth.core.designsystem.theme.ZenythTheme
import dev.gomoku.zenyth.core.i18n.AppLanguage
import dev.gomoku.zenyth.core.i18n.appLanguage
import dev.gomoku.zenyth.core.i18n.tr
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One version's notes: a sentence of welcome, then the changes in titled groups.
 * Groups without a title are allowed (a file with only `- ` items is one group).
 */
data class ReleaseNotes(val intro: String? = null, val groups: List<Group> = emptyList()) {
    data class Group(val title: String?, val items: List<String>)

    val isEmpty: Boolean get() = intro == null && groups.all { it.items.isEmpty() }
}

/**
 * What changed in this version, told once: the first time the app opens after
 * an update, in a sheet (user request, 2026-10-29). A
 * fresh install says nothing — there is no «before» to compare with — and the
 * same notes stay one tap away under 정보.
 *
 * The notes are `assets/whatsnew/<versionCode>.txt`, four languages in one
 * file (see the file's own header). A release that ships none simply shows
 * nothing; `WhatsNewTest` fails until the current versionCode has its file, so
 * that is a choice rather than an accident.
 */
object WhatsNew {
    /** The last versionCode whose notes were seen (or skipped); 0 = never. */
    const val SEEN_PREF = "whatsnew.seen"

    /** Every release's full notes, for the window's second button. */
    const val RELEASES_URL = "https://github.com/lowqen/Zenyth/releases"

    /**
     * Whether to show the notes now. Nothing seen yet means an update from a
     * version older than this feature: a first launch is marked as having seen
     * its own version ([dev.gomoku.zenyth.data.prefs.FirstRun]).
     */
    fun shouldShow(seen: Int, current: Int): Boolean = seen < current

    /**
     * `[ko]` / `[en]` / `[zh]` / `[ja]` sections. Inside one: `> ` is the welcome
     * sentence, `## ` starts a group, `- ` is an item. `#` comments and
     * anything else are ignored.
     */
    fun parse(text: String): Map<AppLanguage, ReleaseNotes> {
        class Draft {
            var intro: String? = null
            val groups = mutableListOf<Pair<String?, MutableList<String>>>()
        }
        val drafts = LinkedHashMap<AppLanguage, Draft>()
        var section: Draft? = null
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            val language = when (line) {
                "[ko]" -> AppLanguage.KOREAN
                "[en]" -> AppLanguage.ENGLISH
                "[zh]" -> AppLanguage.CHINESE
                "[ja]" -> AppLanguage.JAPANESE
                else -> null
            }
            if (language != null) {
                section = drafts.getOrPut(language) { Draft() }
                continue
            }
            val d = section ?: continue
            when {
                line.startsWith("> ") -> d.intro = listOfNotNull(d.intro, line.removePrefix("> ").trim()).joinToString(" ")
                line.startsWith("## ") -> d.groups += line.removePrefix("## ").trim() to mutableListOf()
                line.startsWith("- ") -> {
                    if (d.groups.isEmpty()) d.groups += null to mutableListOf()
                    d.groups.last().second += line.removePrefix("- ").trim()
                }
            }
        }
        return drafts.mapValues { (_, d) -> ReleaseNotes(d.intro, d.groups.map { ReleaseNotes.Group(it.first, it.second) }) }
    }

    /** This version's notes in the app's language (English if that one is missing), or empty ones. */
    fun load(context: Context, versionCode: Int = BuildConfig.VERSION_CODE): ReleaseNotes {
        val text = runCatching {
            context.assets.open("whatsnew/$versionCode.txt").use { it.readBytes().decodeToString() }
        }.getOrNull() ?: return ReleaseNotes()
        val notes = parse(text)
        return notes[appLanguage()] ?: notes[AppLanguage.ENGLISH] ?: ReleaseNotes()
    }

    /** Decides off the main thread; null = nothing to show (and the version is marked seen). */
    internal suspend fun pending(context: Context, seen: Int): ReleaseNotes? = withContext(Dispatchers.IO) {
        val current = BuildConfig.VERSION_CODE
        if (!shouldShow(seen, current)) return@withContext null
        load(context, current).takeUnless { it.isEmpty }
    }
}

/**
 * Shows [WhatsNewDialog] once after an update. Sits beside the app's root, so
 * it opens over whichever screen the app starts on.
 */
@Composable
fun WhatsNewOnUpdate() {
    val prefs = LocalUiPrefs.current ?: return
    val context = LocalContext.current
    val seen = remember(prefs) { prefs.int(WhatsNew.SEEN_PREF, 0) }
    var notes by remember { mutableStateOf<ReleaseNotes?>(null) }
    LaunchedEffect(seen) {
        if (seen.value >= BuildConfig.VERSION_CODE) return@LaunchedEffect
        notes = WhatsNew.pending(context, seen.value)
        if (notes == null) seen.set(BuildConfig.VERSION_CODE)
    }
    notes?.let {
        WhatsNewDialog(it) {
            seen.set(BuildConfig.VERSION_CODE)
            notes = null
        }
    }
}

/** [WhatsNewCard] in a sheet from the bottom. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhatsNewDialog(notes: ReleaseNotes, onDismiss: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = Color.Transparent,
        dragHandle = null,
        // The card runs to the screen's edge and keeps clear of the bar itself.
        contentWindowInsets = { WindowInsets(0) },
    ) {
        WhatsNewCard(
            notes,
            modifier = Modifier.statusBarsPadding(),
            onDismiss = { scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss() } },
        )
    }
}

/**
 * The card, after Mornye's own (user request, 2027-01-01): a band of colour with
 * the app's two stones in slow ripples, a large line saying what is out, a few
 * short friendly lines, one wide key to start, and the full history under it.
 * Where the text runs on below the fold it fades into the card.
 */
@Composable
fun WhatsNewCard(notes: ReleaseNotes, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val uri = LocalUriHandler.current
    val scroll = rememberScrollState()
    val low = LocalConfiguration.current.screenHeightDp < 520
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp),
        color = scheme.surfaceContainerLow,
    ) {
        Column(Modifier.navigationBarsPadding()) {
            Ripples(Modifier.fillMaxWidth().height(if (low) 84.dp else 164.dp))
            Text(
                whatsNewTitle(BuildConfig.VERSION_NAME),
                modifier = Modifier.padding(start = 28.dp, end = 28.dp, top = 26.dp).semantics { heading() },
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 29.sp, lineHeight = 37.sp, lineBreak = LineBreak.Heading,
                ),
            )
            Box(Modifier.padding(start = 28.dp, end = 28.dp, top = 12.dp).weight(1f, fill = false)) {
                NotesBody(notes, scroll)
                if (scroll.canScrollForward) {
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(56.dp)
                            .background(Brush.verticalGradient(listOf(scheme.surfaceContainerLow.copy(alpha = 0f), scheme.surfaceContainerLow))),
                    )
                }
            }
            val interaction = remember { MutableInteractionSource() }
            Surface(
                onClick = onDismiss,
                modifier = Modifier
                    .padding(start = 28.dp, end = 28.dp, top = 18.dp)
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
                    .semantics { role = Role.Button },
                shape = pressShape(interaction),
                color = scheme.secondaryContainer,
                contentColor = scheme.onSecondaryContainer,
                interactionSource = interaction,
            ) {
                Box(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
                    Text(
                        tr("시작하기", "Get started", "开始使用", "始める"),
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                    )
                }
            }
            TextButton(
                onClick = { runCatching { uri.openUri(WhatsNew.RELEASES_URL) } },
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp, bottom = 12.dp).heightIn(min = 48.dp),
            ) {
                Text(tr("전체 변경 기록", "All releases", "全部更新记录", "すべての変更履歴"), style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp))
            }
        }
    }
}

internal fun whatsNewTitle(version: String): String = tr(
    "Zenyth $version${subjectParticle(version)} 나왔어요!",
    "Zenyth $version is here!",
    "Zenyth $version 来了！",
    "Zenyth $version が出ました！",
)

/** 이 or 가, by how the last digit is read: 영 일 삼 육 칠 팔 end in a consonant. */
internal fun subjectParticle(version: String): String =
    if (version.lastOrNull { it.isDigit() } in setOf('2', '4', '5', '9')) "가" else "이"

/** The two stones of the app's mark on a scalloped seal, its rings turning slowly. */
@Composable
private fun Ripples(modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val skin = ZenythTheme.board
    val still = LocalReducedMotion.current || !LocalWaveFrames.current
    val turn: State<Float> = if (still) {
        remember { mutableFloatStateOf(0f) }
    } else {
        rememberInfiniteTransition(label = "ripples").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(36_000, easing = LinearEasing), RepeatMode.Restart),
            label = "ripples",
        )
    }
    Canvas(modifier.background(scheme.primaryContainer).clipToBounds()) {
        val unit = size.height / 164f
        listOf(142f to 0.10f, 112f to 0.18f, 84f to 0.32f).forEachIndexed { i, (radius, alpha) ->
            // Neighbours turn against each other.
            val angle = (if (i % 2 == 0) 36f else -36f) * turn.value
            drawPath(
                scallop(center, radius * unit, angle + 12f * i), scheme.primary, alpha = alpha,
                style = Stroke(7f * unit, join = StrokeJoin.Round),
            )
        }
        drawPath(scallop(center, 58f * unit, -36f * turn.value), scheme.primary)
        val black = Offset(center.x - 8f * unit, center.y)
        drawStone(center.x + 11f * unit, center.y, 23f * unit, false, "", 1f, skin, 0.8.dp.toPx(), null)
        drawCircle(scheme.primary, 24f * unit, black)
        drawStone(black.x, black.y, 20.5f * unit, true, "", 1f, skin, 0.8.dp.toPx(), null)
    }
}

/** A circle with ten soft waves along its edge. */
private fun scallop(center: Offset, radius: Float, degrees: Float): Path = Path().apply {
    for (i in 0 until 180) {
        val a = Math.toRadians(i * 2.0)
        val r = radius * (1 + 0.045f * cos(a * 10).toFloat())
        val at = a + Math.toRadians(degrees.toDouble())
        val x = center.x + r * cos(at).toFloat()
        val y = center.y + r * sin(at).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

@Composable
private fun NotesBody(notes: ReleaseNotes, scroll: ScrollState) {
    val scheme = MaterialTheme.colorScheme
    val body = MaterialTheme.typography.bodyLarge.copy(
        lineHeight = 25.sp,
        // Whole words: Korean otherwise breaks anywhere.
        lineBreak = LineBreak(LineBreak.Strategy.HighQuality, LineBreak.Strictness.Strict, LineBreak.WordBreak.Phrase),
    )
    Column(
        Modifier.verticalScroll(scroll, flingBehavior = rememberCalmFling()),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        notes.intro?.let { Text(it, style = body, color = scheme.onSurfaceVariant) }
        notes.groups.forEach { group ->
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                group.title?.let {
                    Text(it, style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold))
                }
                group.items.forEach { Text(it, style = body, color = scheme.onSurfaceVariant) }
            }
        }
        // Room for the fade to pass over before the last line.
        Box(Modifier.height(2.dp))
    }
}
