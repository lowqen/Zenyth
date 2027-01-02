package dev.gomoku.zenyth.feature.settings

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.gomoku.zenyth.core.designsystem.component.BoardType
import dev.gomoku.zenyth.core.designsystem.component.ZenythMark
import dev.gomoku.zenyth.core.designsystem.component.drawStone
import dev.gomoku.zenyth.core.designsystem.theme.BoardSkin
import dev.gomoku.zenyth.core.designsystem.theme.LocalLook
import dev.gomoku.zenyth.core.designsystem.theme.RowNoteStyle
import dev.gomoku.zenyth.core.designsystem.theme.ZenythTheme
import dev.gomoku.zenyth.core.designsystem.theme.colorSchemeFor
import dev.gomoku.zenyth.core.i18n.AppLanguage
import dev.gomoku.zenyth.core.i18n.appLanguage
import dev.gomoku.zenyth.core.i18n.tr
import kotlin.math.atan2
import kotlin.math.sqrt

/*
 * The first settings page as tiles (user request, 2027-01-01, after Mornye's):
 * a page is known by its picture before its name is read. The pictures are the
 * app's own things — the board screen in both themes, its stones, the win-rate
 * curve — drawn here, so they follow the theme. TalkBack hears name and note only.
 */

private val TileRadius = 32.dp
private val TilePadding = 22.dp
private val ArtHeight = 124.dp

/** From here on two tiles no longer stand side by side. */
private const val STACK_FONT_SCALE = 1.5f

@Composable
private fun TileText(title: String, note: String, noteColor: Color, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold),
        )
        Text(note, style = RowNoteStyle, color = noteColor, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** A tile across the page: the words at the bottom left, the picture on the right. */
@Composable
internal fun WideTile(title: String, note: String, onClick: () -> Unit, art: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
        shape = RoundedCornerShape(TileRadius),
        color = scheme.surfaceContainer,
    ) {
        Row(Modifier.heightIn(min = 156.dp), verticalAlignment = Alignment.Bottom) {
            TileText(title, note, scheme.onSurfaceVariant, Modifier.weight(1f).padding(TilePadding))
            Box(Modifier.width(196.dp).height(156.dp)) { art() }
        }
    }
}

/** What a half-width tile shows. */
internal class HalfTile(val title: String, val note: String, val onClick: () -> Unit, val art: @Composable () -> Unit)

/** Two tiles side by side, as tall as the taller; one under the other at the largest fonts. */
@Composable
internal fun TilePair(first: HalfTile, second: HalfTile) {
    val gap = Arrangement.spacedBy(ZenythTheme.tokens.listGap)
    if (LocalDensity.current.fontScale > STACK_FONT_SCALE) {
        Column(verticalArrangement = gap) {
            HalfTileBox(first, Modifier.fillMaxWidth())
            HalfTileBox(second, Modifier.fillMaxWidth())
        }
    } else {
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = gap) {
            HalfTileBox(first, Modifier.weight(1f).fillMaxHeight())
            HalfTileBox(second, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun HalfTileBox(tile: HalfTile, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = tile.onClick,
        modifier = modifier.semantics { role = Role.Button },
        shape = RoundedCornerShape(TileRadius),
        color = scheme.surfaceContainer,
    ) {
        Column {
            Box(Modifier.fillMaxWidth().height(ArtHeight)) { tile.art() }
            TileText(
                tile.title, tile.note, scheme.onSurfaceVariant,
                Modifier.padding(start = TilePadding, end = 14.dp, top = 10.dp, bottom = 20.dp),
            )
        }
    }
}

// ---- 디자인 ----------------------------------------------------------------------------

/** 0 the phone's · 1 light · 2 dark — what [ThemeButtons] and the tile's button choose. */
internal fun themeChoice(follow: Boolean, dark: Boolean): Int = when {
    follow -> 0
    dark -> 2
    else -> 1
}

private val ThemeKey = 68.dp

/**
 * The design page's tile: the board screen, half in the theme as it is and half
 * in the other one. The round key in its corner goes through the three choices
 * without opening the page.
 */
@Composable
internal fun DesignTile(choice: Int, onClick: () -> Unit, onTheme: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val names = listOf(
        tr("기기 설정에 맞춤", "Follows the phone", "跟随系统", "端末の設定に合わせる"),
        tr("밝은 테마", "Light theme", "浅色主题", "明るいテーマ"),
        tr("어두운 테마", "Dark theme", "深色主题", "暗いテーマ"),
    )
    val next = (choice + 1) % names.size
    Box(Modifier.fillMaxWidth()) {
        Surface(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
            shape = CarvedCorner(TileRadius, ThemeKey, gap = 9.dp, fillet = 12.dp),
            color = scheme.primaryContainer,
            contentColor = scheme.onPrimaryContainer,
        ) {
            Row(Modifier.heightIn(min = 216.dp), verticalAlignment = Alignment.Bottom) {
                TileText(
                    SettingsPage.Design.title, names[choice],
                    scheme.onPrimaryContainer.copy(alpha = 0.78f),
                    Modifier.weight(1f).padding(start = TilePadding, end = 8.dp, bottom = TilePadding),
                )
                BothThemes(Modifier.size(width = 152.dp, height = 192.dp))
                Spacer(Modifier.width(ThemeKey * 0.68f))
            }
        }
        val action = tr("테마 바꾸기: ${names[next]}", "Change the theme: ${names[next]}", "更改主题：${names[next]}", "テーマを変える: ${names[next]}")
        Surface(
            onClick = { onTheme(next) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(ThemeKey)
                .semantics { role = Role.Button; contentDescription = action },
            shape = CircleShape,
            color = scheme.primary,
            contentColor = scheme.onPrimary,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    when (choice) {
                        0 -> Icons.Outlined.BrightnessAuto
                        1 -> Icons.Outlined.LightMode
                        else -> Icons.Outlined.DarkMode
                    },
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
    }
}

/**
 * A rounded card with a round bite out of its bottom right corner, where a
 * [button] sits with [gap] of page around it; [fillet] rounds the bite's two ends.
 */
private class CarvedCorner(val radius: Dp, val button: Dp, val gap: Dp, val fillet: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = with(density) {
        val r = radius.toPx()
        val half = button.toPx() / 2
        val bite = half + gap.toPx()
        val f = fillet.toPx()
        val w = size.width
        val h = size.height
        val cx = w - half
        val cy = h - half
        // The fillet touches the card's edge and the bite's circle both.
        val reach = sqrt((bite + f) * (bite + f) - (f - half) * (f - half))
        val turn = Math.toDegrees(atan2(reach, f - half).toDouble()).toFloat()
        fun around(x: Float, y: Float, radius: Float) = Rect(Offset(x, y), radius)
        Outline.Generic(
            Path().apply {
                moveTo(0f, r)
                arcTo(around(r, r, r), 180f, 90f, false)
                arcTo(around(w - r, r, r), 270f, 90f, false)
                arcTo(around(w - f, cy - reach, f), 0f, turn, false)
                arcTo(around(cx, cy, bite), 180f + turn, 90f - 2 * turn, false)
                arcTo(around(cx - reach, h - f, f), 90f - turn, turn, false)
                arcTo(around(r, h - r, r), 90f, 90f, false)
                close()
            },
        )
    }
}

@Composable
private fun BothThemes(modifier: Modifier) {
    val now = MaterialTheme.colorScheme
    val skin = ZenythTheme.board
    val dark = now.surface.luminance() < 0.5f
    val look = LocalLook.current
    val other = remember(dark, look) { colorSchemeFor(!dark, amoled = false, look.chromeHue, look.accent, look.soft) }
    val otherSkin = if (dark) BoardSkin.Light else BoardSkin.Dark
    Canvas(modifier) { drawBothThemes(now, skin, other, otherSkin) }
}

/** The board's screen as a phone running off the bottom edge, [right] cut in along a slant. */
internal fun DrawScope.drawBothThemes(left: ColorScheme, leftSkin: BoardSkin, right: ColorScheme, rightSkin: BoardSkin) {
    val round = CornerRadius(22.dp.toPx())
    val phone = Path().apply {
        addRoundRect(RoundRect(Rect(Offset.Zero, size), topLeft = round, topRight = round, bottomRight = CornerRadius.Zero, bottomLeft = CornerRadius.Zero))
    }
    clipPath(phone) {
        drawBoardScreen(left, leftSkin)
        val slant = Path().apply {
            moveTo(size.width * 0.66f, 0f)
            lineTo(size.width, 0f)
            lineTo(size.width, size.height)
            lineTo(size.width * 0.40f, size.height)
            close()
        }
        clipPath(slant) { drawBoardScreen(right, rightSkin) }
    }
}

/** The board tab in small: its title, the board with a few stones, the move bar. */
private fun DrawScope.drawBoardScreen(scheme: ColorScheme, skin: BoardSkin) {
    drawRect(scheme.surface)
    val pad = 13.dp.toPx()
    fun pill(color: Color, x: Float, y: Float, w: Float, h: Float) =
        drawRoundRect(color, Offset(x, y), Size(w, h), CornerRadius(h / 2))
    pill(scheme.onSurface, pad, 16.dp.toPx(), 42.dp.toPx(), 9.dp.toPx())
    pill(scheme.surfaceContainerHighest, size.width - pad - 30.dp.toPx(), 14.dp.toPx(), 30.dp.toPx(), 13.dp.toPx())
    val side = size.width - 2 * pad
    val top = 38.dp.toPx()
    drawRoundRect(skin.wood, Offset(pad, top), Size(side, side), CornerRadius(12.dp.toPx()))
    val cell = side / 7
    fun at(i: Int) = cell * (i + 0.5f)
    for (i in 0..6) {
        drawLine(skin.line, Offset(pad + at(0), top + at(i)), Offset(pad + at(6), top + at(i)), 0.8.dp.toPx())
        drawLine(skin.line, Offset(pad + at(i), top + at(0)), Offset(pad + at(i), top + at(6)), 0.8.dp.toPx())
    }
    listOf(3 to 3, 3 to 2, 5 to 1, 4 to 2, 2 to 2, 4 to 4, 4 to 1).forEachIndexed { k, (x, y) ->
        drawStone(pad + at(x), top + at(y), cell * 0.44f, k % 2 == 0, "", 1f, skin, 0.8.dp.toPx(), null)
    }
    val bar = top + side + 9.dp.toPx()
    val middle = size.width / 2
    pill(scheme.inverseSurface, middle - 19.dp.toPx(), bar, 38.dp.toPx(), 19.dp.toPx())
    pill(scheme.secondaryContainer, middle - 45.dp.toPx(), bar, 21.dp.toPx(), 19.dp.toPx())
    pill(scheme.secondaryContainer, middle + 24.dp.toPx(), bar, 21.dp.toPx(), 19.dp.toPx())
}

// ---- the other pictures ---------------------------------------------------------------

/** 일반: hello in the app's languages, its own first. */
@Composable
internal fun LanguageArt() {
    val hello = mapOf(
        AppLanguage.KOREAN to "안녕하세요",
        AppLanguage.ENGLISH to "Hello",
        AppLanguage.CHINESE to "你好",
        AppLanguage.JAPANESE to "こんにちは",
    )
    val mine = appLanguage()
    val order = listOf(mine) + AppLanguage.entries.filter { it != mine }
    // A picture: as large at every font size.
    val size = with(LocalDensity.current) { 18.dp.toSp() }
    val line = with(LocalDensity.current) { 25.dp.toSp() }
    Column(
        Modifier.fillMaxSize().padding(start = TilePadding, top = 18.dp).clearAndSetSemantics {},
    ) {
        order.forEachIndexed { i, language ->
            Text(
                hello.getValue(language),
                style = MaterialTheme.typography.titleLarge.copy(fontSize = size, lineHeight = line, fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = listOf(0.92f, 0.46f, 0.28f, 0.16f)[i]),
                maxLines = 1,
            )
        }
    }
}

/** 데이터: cards of small positions, running off the tile. */
@Composable
internal fun DataArt() {
    val scheme = MaterialTheme.colorScheme
    val skin = ZenythTheme.board
    val faces = listOf(scheme.secondaryContainer, scheme.primaryContainer, scheme.surfaceContainerHighest)
    val page = scheme.surfaceContainer
    Canvas(Modifier.fillMaxSize()) {
        val side = 54.dp.toPx()
        val step = side + 8.dp.toPx()
        clipRect {
            for (row in 0..2) for (col in 0..(size.width / step).toInt() + 1) {
                val x = col * step - (if (row % 2 == 0) 0.25f else 0.7f) * side
                val y = row * step - 0.42f * side
                translate(x, y) { drawPosition(Positions[(row * 2 + col) % Positions.size], faces[(row + col) % 3], scheme.onSurface, skin, side) }
            }
            // Into the tile where the words begin.
            drawRect(Brush.verticalGradient(0.62f to page.copy(alpha = 0f), 1f to page))
        }
    }
}

/** Openings on a 5 × 5 corner of the board, black first. */
private val Positions = listOf(
    listOf(2 to 2, 2 to 1, 3 to 1),
    listOf(2 to 2, 3 to 1, 1 to 2, 3 to 3),
    listOf(2 to 2, 2 to 1, 2 to 3, 1 to 1, 3 to 2),
    listOf(2 to 2, 3 to 1, 3 to 2, 1 to 3),
)

private fun DrawScope.drawPosition(stones: List<Pair<Int, Int>>, face: Color, line: Color, skin: BoardSkin, side: Float) {
    drawRoundRect(face, size = Size(side, side), cornerRadius = CornerRadius(14.dp.toPx()))
    val cell = side / 6
    for (i in 1..5) {
        drawLine(line, Offset(cell, cell * i), Offset(cell * 5, cell * i), 0.7.dp.toPx(), alpha = 0.16f)
        drawLine(line, Offset(cell * i, cell), Offset(cell * i, cell * 5), 0.7.dp.toPx(), alpha = 0.16f)
    }
    stones.forEachIndexed { k, (x, y) ->
        drawStone(cell * (x + 1), cell * (y + 1), cell * 0.46f, k % 2 == 0, "", 1f, skin, 0.6.dp.toPx(), null)
    }
}

/** 엔진: a win-rate curve, read up to the gold point where the game turned. */
@Composable
internal fun EngineArt() {
    val scheme = MaterialTheme.colorScheme
    val gold = ZenythTheme.board.best
    Canvas(Modifier.fillMaxSize().padding(top = 30.dp, bottom = 30.dp, end = TilePadding)) {
        val points = listOf(0.52f, 0.56f, 0.47f, 0.60f, 0.55f, 0.24f, 0.33f, 0.14f, 0.20f)
            .mapIndexed { i, y -> Offset(size.width * i / 8f, size.height * y) }
        val curve = Path().apply {
            moveTo(points[0].x, points[0].y)
            points.zipWithNext { a, b -> val m = (a.x + b.x) / 2; cubicTo(m, a.y, m, b.y, b.x, b.y) }
        }
        val under = Path().apply {
            addPath(curve)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        val turn = points[5]
        val stroke = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round)
        drawPath(under, Brush.verticalGradient(listOf(scheme.primary.copy(alpha = 0.30f), scheme.primary.copy(alpha = 0f))))
        drawLine(scheme.outlineVariant, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1.dp.toPx())
        drawPath(curve, scheme.primary.copy(alpha = 0.38f), style = stroke)
        clipRect(left = -4.dp.toPx(), top = -8.dp.toPx(), right = turn.x, bottom = size.height + 8.dp.toPx()) {
            drawPath(curve, scheme.primary, style = stroke)
        }
        drawLine(scheme.onSurface, turn, Offset(turn.x, size.height), 2.dp.toPx(), StrokeCap.Round, alpha = 0.55f)
        drawCircle(scheme.surfaceContainer, 9.dp.toPx(), turn)
        drawCircle(gold, 6.5.dp.toPx(), turn)
    }
}

/** 둘러보기: the tour's four pages as four moves. */
@Composable
internal fun TourArt() {
    val context = LocalContext.current
    val line = MaterialTheme.colorScheme.onSurface
    val skin = ZenythTheme.board
    val paint = remember(context) {
        BoardType.ensure(context)
        Paint().apply { isAntiAlias = true; textAlign = Paint.Align.CENTER; BoardType.apply(this, 650) }
    }
    Canvas(Modifier.fillMaxSize()) {
        val cell = 34.dp.toPx()
        val left = 30.dp.toPx()
        val top = 28.dp.toPx()
        clipRect {
            for (i in -1..8) drawLine(line, Offset(left + cell * i, 0f), Offset(left + cell * i, size.height), 1.dp.toPx(), alpha = 0.09f)
            for (i in -1..4) drawLine(line, Offset(0f, top + cell * i), Offset(size.width, top + cell * i), 1.dp.toPx(), alpha = 0.09f)
            paint.textSize = cell * 0.40f
            listOf(0 to 2, 1 to 1, 2 to 1, 3 to 0).forEachIndexed { k, (x, y) ->
                drawStone(left + cell * x, top + cell * y, cell * 0.44f, k % 2 == 0, "${k + 1}", 1f, skin, 1.dp.toPx(), paint)
            }
        }
    }
}

/** 정보: the app's mark. */
@Composable
internal fun MarkArt() {
    Box(Modifier.fillMaxSize().padding(start = TilePadding, top = 24.dp)) { ZenythMark(Modifier.size(76.dp)) }
}
