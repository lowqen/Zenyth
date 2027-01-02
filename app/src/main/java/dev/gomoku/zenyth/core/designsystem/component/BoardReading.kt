package dev.gomoku.zenyth.core.designsystem.component

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.Move
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/*
 * The board without sight or without touch. It is one canvas, so a screen
 * reader found nothing on it and a keyboard could not reach it: here are the
 * words for each point, the nodes TalkBack reads and presses, and the cursor
 * the arrow keys move (Zenyth Web's W10).
 */

/** What is on each point and how the board stands, in words. Rows from the top, left to right. */
internal object BoardWords {

    fun board(size: Int, stones: Int): String =
        tr("$size×$size 오목판, 돌 ${stones}개", "$size×$size board, $stones stones", "$size×$size 棋盘，$stones 子", "${size}×${size} の盤、石 ${stones}個")

    fun move(index: Int, move: Move, size: Int): String {
        val at = move.label(size)
        return if (index % 2 == 0) tr("$at 흑 ${index + 1}수", "$at Black, move ${index + 1}", "$at 黑 第${index + 1}手", "${at} 黒 ${index + 1}手目")
        else tr("$at 백 ${index + 1}수", "$at White, move ${index + 1}", "$at 白 第${index + 1}手", "${at} 白 ${index + 1}手目")
    }

    fun cells(render: BoardRender): List<String> {
        val n = render.size
        val at = HashMap<Move, Int>()
        render.stones.forEachIndexed { i, m -> if (i >= render.hiddenBefore) at[m] = i }
        // In a blindfold game «empty» would either lie about a hidden stone or,
        // by its absence, point at one: such a point is only its name.
        val blind = render.hiddenBefore > 0
        val forbidden = render.forbidden.toHashSet()
        return List(n * n) { i ->
            val m = Move(i % n, i / n)
            val stone = at[m]
            val words = when {
                stone != null -> move(stone, m, n)
                blind -> m.label(n)
                m in forbidden -> tr("${m.label(n)} 금수", "${m.label(n)} forbidden", "${m.label(n)} 禁手", "${m.label(n)} 禁手")
                else -> tr("${m.label(n)} 빈 칸", "${m.label(n)} empty", "${m.label(n)} 空", "${m.label(n)} 空点")
            }
            val zone = render.zone
            val outside = zone != null && stone == null && max(abs(m.x - n / 2), abs(m.y - n / 2)) > zone
            words +
                (render.marks[m]?.let { ", ${it.text}" } ?: "") +
                (if (outside) tr(", 둘 수 없는 자리", ", out of bounds", "，不可落子", "、打てない場所") else "")
        }
    }
}

/** Where an arrow key takes the cursor; null = off the edge, so the key may leave the board. */
internal fun boardCursorStep(from: Move, key: Key, size: Int): Move? {
    val to = when (key) {
        Key.DirectionLeft -> Move(from.x - 1, from.y)
        Key.DirectionRight -> Move(from.x + 1, from.y)
        Key.DirectionUp -> Move(from.x, from.y - 1)
        Key.DirectionDown -> Move(from.x, from.y + 1)
        else -> return null
    }
    return to.takeIf { it.isInside(size) }
}

/** Whether a screen reader is being moved by touch (TalkBack). */
@Composable
internal fun rememberTouchExploration(): Boolean {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager }
    var on by remember(manager) { mutableStateOf(manager?.isTouchExplorationEnabled == true) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { on = it }
        manager?.addTouchExplorationStateChangeListener(listener)
        onDispose { manager?.removeTouchExplorationStateChangeListener(listener) }
    }
    return on
}

/**
 * One node per point over the canvas, and the last move said as it lands.
 * Composed only under a screen reader. The words are remembered on what they
 * read, so the several renders a second of a running analysis do not touch
 * these 225 nodes.
 */
@Composable
internal fun BoardReading(
    render: BoardRender,
    modifier: Modifier,
    onTap: State<((Move) -> Unit)?>,
    onLongPress: State<((Move) -> Unit)?>,
) {
    val words = remember(render.size, render.stones, render.hiddenBefore, render.forbidden, render.zone, render.marks) {
        BoardWords.cells(render)
    }
    BoardCells(render.size, words, modifier, onTap, onLongPress)
    val last = render.stones.lastOrNull()
    Box(
        Modifier.size(1.dp).semantics {
            liveRegion = LiveRegionMode.Polite
            contentDescription =
                if (last == null) BoardWords.board(render.size, 0) else BoardWords.move(render.stones.lastIndex, last, render.size)
        },
    )
}

@Composable
private fun BoardCells(
    n: Int,
    words: List<String>,
    modifier: Modifier,
    onTap: State<((Move) -> Unit)?>,
    onLongPress: State<((Move) -> Unit)?>,
) {
    val canTap = onTap.value != null
    val canHold = onLongPress.value != null
    Layout(
        modifier = modifier,
        content = {
            words.forEachIndexed { i, text ->
                val m = Move(i % n, i / n)
                Box(
                    Modifier.semantics {
                        contentDescription = text
                        if (canTap) {
                            onClick(label = tr("두기", "play", "落子", "打つ")) {
                                onTap.value?.invoke(m)
                                true
                            }
                        }
                        if (canHold) {
                            onLongClick(label = tr("칸 글자 쓰기", "edit the board text", "编辑棋盘文字", "マスの文字を書く")) {
                                onLongPress.value?.invoke(m)
                                true
                            }
                        }
                    },
                )
            }
        },
    ) { measurables, constraints ->
        val side = constraints.maxWidth
        val g = BoardGeometry(side.toFloat(), n)
        val cell = g.step.toInt().coerceAtLeast(1)
        val placed = measurables.map { it.measure(Constraints.fixed(cell, cell)) }
        layout(side, side) {
            placed.forEachIndexed { i, p ->
                p.place((g.cx(i % n) - cell / 2f).roundToInt(), (g.cy(i / n) - cell / 2f).roundToInt())
            }
        }
    }
}
