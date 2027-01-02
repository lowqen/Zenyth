package dev.gomoku.zenyth.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.gomoku.zenyth.core.designsystem.theme.BoardSkin
import dev.gomoku.zenyth.core.designsystem.theme.ZenythTheme
import dev.gomoku.zenyth.core.model.Move

/**
 * A board that can be tapped also takes the keyboard — arrows move a cursor,
 * Enter or Space plays — and under TalkBack every point is a node of its own
 * ([BoardReading]).
 *
 * @param skin how the board is painted in the current theme; see [BoardSkin].
 *   A parameter rather than a field of [BoardRender] because a render comes from
 *   a view model, which has no theme.
 * @param onLongPress the desktop opens its "board text" dialog on Ctrl+click or
 *   a middle click (main.c:2677); on a phone a long press is the natural stand-in.
 */
@androidx.compose.runtime.Composable
fun GomokuBoard(
    render: BoardRender,
    modifier: Modifier = Modifier,
    skin: BoardSkin = ZenythTheme.board,
    onTap: ((Move) -> Unit)? = null,
    onLongPress: ((Move) -> Unit)? = null,
    reviewPulse: (() -> Boolean)? = null,
) {
    val n = render.size
    BoardType.ensure(androidx.compose.ui.platform.LocalContext.current)
    // The handlers are read through state: keyed on the lambdas themselves, the
    // gesture detector restarted on every recomposition — several times a second
    // while an analysis streams — and a tap landing in that gap was lost.
    val tap = androidx.compose.runtime.rememberUpdatedState(onTap)
    val longPress = androidx.compose.runtime.rememberUpdatedState(onLongPress)
    val interactive = onTap != null || onLongPress != null
    var cursor by remember(n) { mutableStateOf<Move?>(null) }
    var focused by remember { mutableStateOf(false) }
    val inputMode = LocalInputModeManager.current
    val stones = render.stones
    // Asked for at each key, not once a composition: a held arrow key sends
    // several between two frames.
    fun at(): Move = cursor ?: stones.lastOrNull() ?: Move(n / 2, n / 2)
    val keyboard = if (onTap == null) {
        Modifier
    } else {
        Modifier
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { e ->
                if (e.isAltPressed || e.isCtrlPressed || e.isMetaPressed) return@onKeyEvent false
                val play = e.key == Key.Enter || e.key == Key.NumPadEnter || e.key == Key.Spacebar || e.key == Key.DirectionCenter
                val step = if (play) null else boardCursorStep(at(), e.key, n)
                if (!play && step == null) return@onKeyEvent false
                if (e.type == KeyEventType.KeyDown) {
                    val to = step ?: at()
                    cursor = to
                    if (play) tap.value?.invoke(to)
                }
                true
            }
            .focusable()
    }
    val reading = rememberTouchExploration()
    Box(modifier.fillMaxWidth().aspectRatio(1f)) {
        Canvas(
            modifier = Modifier
                .matchParentSize()
                .semantics { contentDescription = BoardWords.board(n, stones.size) }
                .then(keyboard)
                .then(
                    if (interactive) {
                        Modifier.pointerInput(n, onLongPress != null) {
                            fun cellAt(offset: Offset): Move =
                                BoardGeometry(this.size.width.toFloat(), n).cellAt(offset.x, offset.y)
                            detectTapGestures(
                                onTap = { offset -> tap.value?.invoke(cellAt(offset)) },
                                // Only when there is one: otherwise a slow tap would be
                                // taken for a long press and do nothing.
                                onLongPress = if (onLongPress != null) {
                                    { offset -> longPress.value?.invoke(cellAt(offset)) }
                                } else {
                                    null
                                },
                            )
                        }
                    } else {
                        Modifier
                    },
                ),
        ) {
            drawBoard(render, skin, reviewPulse?.invoke() ?: render.reviewPulse)
            // Only for a keyboard: a finger on the board needs no cursor.
            if (focused && inputMode.inputMode == InputMode.Keyboard) drawCursor(at(), n)
        }
        if (reading) BoardReading(render, Modifier.matchParentSize(), tap, longPress)
    }
}

/** The keyboard's point: a light square on a dark one, so it reads on a stone of either colour. */
private fun DrawScope.drawCursor(at: Move, n: Int) {
    val g = BoardGeometry(size.width, n)
    val corner = Offset(g.cx(at.x) - g.step / 2, g.cy(at.y) - g.step / 2)
    val cell = Size(g.step, g.step)
    drawRect(Color.Black, corner, cell, alpha = 0.7f, style = Stroke(4.dp.toPx()))
    drawRect(Color.White, corner, cell, style = Stroke(2.dp.toPx()))
}
