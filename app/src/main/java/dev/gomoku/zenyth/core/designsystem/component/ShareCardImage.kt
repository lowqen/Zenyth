package dev.gomoku.zenyth.core.designsystem.component

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import dev.gomoku.zenyth.core.designsystem.theme.BoardSkin
import dev.gomoku.zenyth.core.i18n.tr
import dev.gomoku.zenyth.core.model.ShareCard
import java.io.ByteArrayOutputStream

const val SHARE_CARD_WIDTH = 1200
const val SHARE_CARD_HEIGHT = 675

/**
 * Paints a [ShareCard]: the board on the left, the game's numbers on the
 * right, always dark so it reads the same in any chat. The layout and colours
 * are Zenyth Web's `drawShareCard`. Like [renderBoardPng] it needs no
 * composition and may run off the main thread.
 */
fun renderShareCardPng(card: ShareCard, render: BoardRender, skin: BoardSkin = BoardSkin.Light): ByteArray {
    val bitmap = Bitmap.createBitmap(SHARE_CARD_WIDTH, SHARE_CARD_HEIGHT, Bitmap.Config.ARGB_8888)
    ShareCardPainter(Canvas(bitmap)).draw(card, renderBoardBitmap(render, skin, BOARD_SIDE))
    return ByteArrayOutputStream().use { out ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        out.toByteArray()
    }
}

private const val BOARD_SIDE = SHARE_CARD_HEIGHT - 48

private class ShareCardPainter(private val canvas: Canvas) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val type = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)

    fun draw(card: ShareCard, board: Bitmap) {
        val left = 24f
        val top = 24f
        val side = BOARD_SIDE.toFloat()
        val x = left + side + 30
        val width = SHARE_CARD_WIDTH - x - 24

        canvas.drawColor(0xFF1E2125.toInt())
        box(left - 6, top - 6, side + 12, side + 12, 10f, 0xFF2A2E33)
        canvas.drawBitmap(board, null, RectF(left, top, left + side, top + side), Paint(Paint.FILTER_BITMAP_FLAG))

        var y = top - 4
        y += text(card.title, x, y, 30f, 0xFFE8EAED, bold = true, maxWidth = width) + 2
        y += text(card.meta, x, y, 16f, 0xFF9AA0A6, maxWidth = width) + 12

        card.accuracy?.let { (black, white) ->
            val w = (width - 12) / 2
            val second = x + w + 12
            box(x, y, w, 76f, 8f, 0xFF16181B)
            text(black, x + 14, y + 8, 28f, 0xFFE8EAED, bold = true)
            text(tr("흑 정확도", "Black accuracy", "黑 准确度", "黒の正確度"), x + 14, y + 50, 13f, 0xFF9AA0A6)
            box(second, y, w, 76f, 8f, 0xFFE5E7EA)
            text(white, second + 14, y + 8, 28f, 0xFF202124, bold = true)
            text(tr("백 정확도", "White accuracy", "白 准确度", "白の正確度"), second + 14, y + 50, 13f, 0xFF5F6368)
            y += 76 + 14
        }

        card.winRates?.let { rates ->
            graph(rates, x, y, width, 90f)
            y += 90 + 14
        }

        if (card.grades.isNotEmpty()) {
            val w = (width - 12) / 2
            card.grades.forEachIndexed { i, g ->
                val gx = x + (i % 2) * (w + 12)
                val gy = y + (i / 2) * 28
                fill.color = android.graphics.Color.parseColor(g.colorHex)
                canvas.drawCircle(gx + 8, gy + 10, 7f, fill)
                text(g.label, gx + 22, gy, 15f, 0xFFC8CCD2, maxWidth = w - 22)
            }
            y += (card.grades.size + 1) / 2 * 28 + 10
        }
        card.hint?.let { y += text(it, x, y, 15f, 0xFF9AA0A6, maxWidth = width) + 10 }

        // The moves take what room is left above the footer.
        val lines = ((SHARE_CARD_HEIGHT - 46 - y) / LINE).toInt()
        if (lines > 0) {
            face(12f, bold = false, mono = true)
            wrapChars(card.moves, width, lines) { type.measureText(it) }.forEachIndexed { i, line ->
                text(line, x, y + i * LINE, 12f, 0xFF8F959C, mono = true)
            }
        }
        text("Zenyth", x, SHARE_CARD_HEIGHT - 40f, 13f, 0xFF7D838A)
    }

    /** Black's win rate; the dashed line is 50 %. */
    private fun graph(rates: List<Double>, x: Float, y: Float, w: Float, h: Float) {
        box(x, y, w, h, 8f, 0xFF25282C)
        stroke.color = 0x2EFFFFFF
        stroke.strokeWidth = 1f
        stroke.pathEffect = DashPathEffect(floatArrayOf(4f, 4f), 0f)
        canvas.drawLine(x + 6, y + h / 2, x + w - 6, y + h / 2, stroke)
        stroke.pathEffect = null
        stroke.color = 0xFF8CBFF2.toInt()
        stroke.strokeWidth = 2f
        val path = Path()
        rates.forEachIndexed { i, v ->
            val px = x + 8 + (w - 16) * i / (rates.size - 1)
            val py = y + h - 8 - (h - 16) * v.toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        canvas.drawPath(path, stroke)
    }

    private fun box(x: Float, y: Float, w: Float, h: Float, r: Float, color: Long) {
        fill.color = color.toInt()
        canvas.drawRoundRect(RectF(x, y, x + w, y + h), r, r, fill)
    }

    /** The app's face, or the monospaced one for the moves. */
    private fun face(size: Float, bold: Boolean, mono: Boolean) {
        type.textSize = size
        if (mono) {
            type.fontVariationSettings = null
            type.typeface = Typeface.MONOSPACE
        } else {
            BoardType.apply(type, if (bold) 700 else 400)
        }
    }

    /** One line from its top edge, cut with «…» at [maxWidth]; returns the line's height. */
    private fun text(
        s: String,
        x: Float,
        y: Float,
        size: Float,
        color: Long,
        bold: Boolean = false,
        maxWidth: Float = 0f,
        mono: Boolean = false,
    ): Float {
        face(size, bold, mono)
        type.color = color.toInt()
        var out = s
        if (maxWidth > 0 && type.measureText(out) > maxWidth) {
            while (out.length > 1 && type.measureText("$out…") > maxWidth) out = out.dropLast(1)
            out += "…"
        }
        canvas.drawText(out, x, y - type.fontMetrics.ascent, type)
        return size * 1.3f
    }

    private companion object {
        const val LINE = 16f
    }
}

/** Breaks [text] at any character so each line fits [width]; what passes [maxLines] is dropped. */
internal fun wrapChars(text: String, width: Float, maxLines: Int, measure: (String) -> Float): List<String> {
    val out = ArrayList<String>()
    var line = ""
    for (c in text) {
        if (line.isNotEmpty() && measure(line + c) > width) {
            out += line
            if (out.size >= maxLines) return out
            line = c.toString()
        } else {
            line += c
        }
    }
    if (line.isNotEmpty() && out.size < maxLines) out += line
    return out
}
