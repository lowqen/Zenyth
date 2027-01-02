package dev.gomoku.zenyth.core.designsystem.cover

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import dev.gomoku.zenyth.core.designsystem.theme.TonalRamp
import dev.gomoku.zenyth.core.model.Opening26
import dev.gomoku.zenyth.domain.library.CoverKey

/**
 * The library covers' colour — «두 갈래» (2027-01-02): two quiet hues instead of
 * one per opening. **直 = sage, 間 = lavender**; 月 stands one step lighter than
 * 星 (by name: 월 · 성), close enough that a shelf reads as one surface and no
 * card looks chosen. The stones, the code and the name tell openings apart.
 *
 * Two kinds of token:
 * - **art** ([coverArt]): what [DbCover] draws;
 * - **tint** ([coverScheme]): the detail page re-coloured from the cover. An
 *   eclipse or an empty cover is not tinted — they are neutral.
 *
 * `CoverPaletteTest` holds the contrasts. The web still draws one hue per
 * opening; the sidecar stores only the opening number, so a folder carries over.
 */
object CoverPalette {
    /** 星 openings — the names ending in «성» (`Opening26.korean`; the test checks it). */
    private val STARS = setOf(0, 2, 6, 10, 12, 13, 15, 17, 22, 25)

    fun isMoon(i: Int): Boolean = i !in STARS

    private const val SAGE = 172f
    private const val LAVENDER = 304f

    private fun art(face: Long, grid: Long, badge: Long, code: Long, name: Long, bar: Long) =
        CoverArt(Color(face), Color(grid), Color(badge), Color(code), Color(name), Color(bar))

    // face · grid · badge · code · name · bar
    private val LIGHT = listOf(
        art(0xFFE2E9E6, 0xFFA3B0AB, 0xFFCDD8D3, 0xFF26302D, 0xFF4B5954, 0xFF7C8F88), // 月 直
        art(0xFFE8E4ED, 0xFFB0A9BA, 0xFFD7D1DF, 0xFF2D2835, 0xFF5A5266, 0xFF8B7F9B), // 月 間
        art(0xFFBECBC6, 0xFF8B9A94, 0xFFA9B8B2, 0xFF1D2624, 0xFF37443F, 0xFF7C8F88), // 星 直
        art(0xFFC9C1D3, 0xFF978EA3, 0xFFB5ACC1, 0xFF231F2B, 0xFF443C50, 0xFF8B7F9B), // 星 間
        art(0xFFECEBEF, 0xFFBDBBC4, 0xFFD9D7DE, 0xFF6F6C7A, 0xFFA9A6B2, 0xFF8A8893), // eclipse · empty
    )
    private val DARK = listOf(
        art(0xFF576460, 0xFF77847F, 0xFF485450, 0xFFF0F5F3, 0xFFDBE4E0, 0xFF8A9D96),
        art(0xFF5F5A69, 0xFF80798C, 0xFF4F4A58, 0xFFF4F1F8, 0xFFE1DCE9, 0xFF9A8FAA),
        art(0xFF3A4441, 0xFF63706B, 0xFF4E5955, 0xFFEAF0ED, 0xFFBFCAC5, 0xFF8A9D96),
        art(0xFF403C49, 0xFF6C6577, 0xFF544F5E, 0xFFEFECF4, 0xFFC6BFD0, 0xFF9A8FAA),
        art(0xFF313135, 0xFF5B5A61, 0xFF45444B, 0xFFC9C6D1, 0xFF77747F, 0xFF92909B),
    )

    /** The art tokens of [k] in a light or dark theme. */
    fun coverArt(k: CoverKey, dark: Boolean): CoverArt {
        val i = k.opening
        val slot = if (i == null) 4 else (if (isMoon(i)) 0 else 2) + if (Opening26.isDirect(i)) 0 else 1
        return (if (dark) DARK else LIGHT)[slot]
    }

    fun stones(dark: Boolean): CoverStones = if (dark) STONES_DARK else STONES_LIGHT

    private val STONES_LIGHT = CoverStones(
        black = Color(0xFF1B1A1F), blackLit = Color(0xFF35333B), blackRim = Color(0xFF1B1A1F),
        white = Color(0xFFFFFFFF), whiteShade = Color(0xFFEEEDF1), whiteRim = Color(0xFF85828D),
    )
    private val STONES_DARK = CoverStones(
        black = Color(0xFF17161A), blackLit = Color(0xFF2D2B32), blackRim = Color(0xFFB4B2BB),
        white = Color(0xFFF7F6F9), whiteShade = Color(0xFFE0DEE5), whiteRim = Color(0xFFF7F6F9),
    )

    /**
     * [base] re-coloured from opening [k]'s hue — web `coverTint`, on the same
     * frame (paper · ink · pale). The accent is ink, low in
     * chroma, so it never passes for a colour that means something. An eclipse
     * returns [base]; a black (AMOLED) page keeps its black faces and takes
     * only the accents.
     */
    fun coverScheme(base: ColorScheme, k: CoverKey): ColorScheme {
        val i = k.opening ?: return base
        val dark = base.surface.luminance() < 0.5f
        val black = base.surface.luminance() < 0.001f
        val h = if (Opening26.isDirect(i)) SAGE else LAVENDER
        val paper = TonalRamp(h, if (dark) 0.012f else 0.014f)
        val ink = TonalRamp(h, 0.018f)
        val pale = TonalRamp(h, 0.035f)
        val accents = if (dark) {
            base.copy(
                primary = paper.tone(92), onPrimary = ink.tone(12),
                primaryContainer = paper.tone(30), onPrimaryContainer = paper.tone(92),
                secondaryContainer = pale.tone(28), onSecondaryContainer = paper.tone(92),
                onSurfaceVariant = ink.tone(78), outlineVariant = paper.tone(32),
            )
        } else {
            base.copy(
                primary = ink.tone(22), onPrimary = paper.tone(99),
                primaryContainer = pale.tone(88), onPrimaryContainer = ink.tone(20),
                secondaryContainer = pale.tone(89), onSecondaryContainer = ink.tone(24),
                onSurfaceVariant = ink.tone(38), outlineVariant = paper.tone(84),
            )
        }
        if (black) return accents
        return if (dark) {
            accents.copy(
                background = paper.tone(10), surface = paper.tone(10), surfaceVariant = paper.tone(26),
                surfaceContainerLowest = paper.tone(7), surfaceContainerLow = paper.tone(14),
                surfaceContainer = paper.tone(18), surfaceContainerHigh = paper.tone(22),
                surfaceContainerHighest = paper.tone(26),
            )
        } else {
            accents.copy(
                background = paper.tone(98), surface = paper.tone(98), surfaceVariant = paper.tone(90),
                surfaceContainerLowest = paper.tone(100), surfaceContainerLow = paper.tone(96),
                surfaceContainer = paper.tone(94), surfaceContainerHigh = paper.tone(91),
                surfaceContainerHighest = paper.tone(89),
            )
        }
    }
}

/** What a cover is drawn with. */
data class CoverArt(
    val face: Color,
    /** The middle lines; the outer ones are lighter and every line fades at its ends. */
    val grid: Color,
    /** The pill behind the code. */
    val badge: Color,
    /** «D4»; the lines of the eclipse and the empty ring. */
    val code: Color,
    /** 花月; the eclipse's front stone. */
    val name: Color,
    /** The opening's bar in the distribution list, on the page rather than on the cover. */
    val bar: Color,
)

/** Flat stones with a breath of light; the rim keeps black apart from a dark face. */
data class CoverStones(
    val black: Color,
    val blackLit: Color,
    val blackRim: Color,
    val white: Color,
    val whiteShade: Color,
    val whiteRim: Color,
)
