package dev.gomoku.zenyth.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * The colour of the controls, chosen by the user (2027-01-02; it supersedes D1's
 * «no dynamic colour» for the accent). Only the accent and the paper's hue
 * follow it: the board, the three result colours, «good», «caution» and errors
 * never do, so a colour that carries a value still means what it meant.
 *
 * [hue] and [chroma] are OKLCH. Tones come from [TonalRamp], whose tone *is* the
 * lightness, so every accent has the contrast the violet was checked for
 * (`ThemeContrastTest` walks them all).
 */
@Immutable
data class Accent(val hue: Float, val chroma: Float, val style: PaletteStyle = PaletteStyle.CALM) {

    /** How much of a colour it is: 0 for a grey, which every style must leave grey. */
    private val body: Float get() = (chroma / 0.05f).coerceIn(0f, 1f)

    internal val primary: TonalRamp
        get() = when (style) {
            PaletteStyle.CALM -> TonalRamp(hue, Violet.chroma * body)
            PaletteStyle.VIVID -> TonalRamp(hue, 0.150f * body)
            PaletteStyle.COLOURFUL -> TonalRamp(hue, 0.110f * body)
            PaletteStyle.FAITHFUL -> TonalRamp(hue, chroma.coerceAtMost(0.2f))
        }

    /** The large faces (`primaryContainer`): a strong accent over a whole card glows, so they stay pastel. */
    internal val container: TonalRamp
        get() = if (isDefault) primary else TonalRamp(hue, primary.chroma.coerceAtMost(0.062f))

    internal val secondary: TonalRamp
        get() = when (style) {
            PaletteStyle.CALM -> TonalRamp(hue, Lilac.chroma * body)
            PaletteStyle.VIVID -> TonalRamp(turned(20f), 0.060f * body)
            PaletteStyle.COLOURFUL -> TonalRamp(turned(110f), 0.065f * body)
            PaletteStyle.FAITHFUL -> TonalRamp(turned(-50f), 0.050f * body)
        }

    private fun turned(by: Float): Float = (hue + by + 360f) % 360f

    /** The app's own violet: the schemes it shipped with, to the last digit. */
    internal val isDefault: Boolean get() = style == PaletteStyle.CALM && hue == Violet.hue && body == 1f

    /** As a pref keeps it. The style is a pref of its own. */
    fun code(): String = "$hue,$chroma"

    companion object {
        val Default = Accent(hue = 298f, chroma = 0.11f)

        /** The swatches offered, the app's own first. The last is a graphite. */
        val Presets: List<Accent> = listOf(
            Default,
            Accent(272f, 0.11f),
            Accent(240f, 0.10f),
            Accent(195f, 0.09f),
            Accent(150f, 0.10f),
            Accent(85f, 0.10f),
            Accent(35f, 0.11f),
            Accent(355f, 0.11f),
            Accent(298f, 0f),
        )

        /** Null for anything that is not two sane numbers: a pref can hold anything. */
        fun parse(code: String): Accent? {
            val parts = code.split(',').mapNotNull { it.trim().toFloatOrNull() }
            val (hue, chroma) = parts.takeIf { it.size == 2 } ?: return null
            return if (hue in 0f..360f && chroma in 0f..0.3f) Accent(hue, chroma) else null
        }

        fun parseList(codes: String): List<Accent> = codes.split(';').mapNotNull(::parse)
    }
}

/** «팔레트»: how much of the chosen colour the controls take, and what stands beside it. */
enum class PaletteStyle(val key: String) {
    CALM("calm"),
    VIVID("vivid"),
    COLOURFUL("colourful"),
    FAITHFUL("faithful");

    companion object {
        fun of(key: String): PaletteStyle = entries.firstOrNull { it.key == key } ?: CALM
    }
}

/** What the theme was painted with, for a part that has to paint the other brightness too. */
@Immutable
data class Look(
    val chromeHue: Float? = null,
    val accent: Accent? = null,
    val soft: Boolean = false,
    /** «Cupertino»: iOS-like groups, switches, tab bar and page pushes. */
    val cupertino: Boolean = false,
)

val LocalLook = staticCompositionLocalOf { Look() }
