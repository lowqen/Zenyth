package dev.gomoku.zenyth.core.designsystem.cover

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertWithMessage
import dev.gomoku.zenyth.core.designsystem.theme.ZenythColors
import dev.gomoku.zenyth.core.designsystem.theme.colorSchemeFor
import dev.gomoku.zenyth.core.designsystem.theme.contrastRatio
import dev.gomoku.zenyth.core.designsystem.theme.srgbToLinear
import dev.gomoku.zenyth.core.model.Opening26
import dev.gomoku.zenyth.domain.library.CoverKey
import org.junit.Test
import kotlin.math.cbrt
import kotlin.math.sqrt

/**
 * The cover palette's properties: every cover × light · dark · black page keeps
 * text at AA and stones at about 3:1, 月 and 星 a quiet step apart, the code and
 * the name clear of the stones, the tinted accent apart from the colours that
 * mean something.
 *
 * Each test walks its cases and reports every one that fails, not the first.
 */
class CoverPaletteTest {

    private class Failures {
        private val list = mutableListOf<String>()
        var cases = 0
            private set

        fun check(ok: Boolean, what: () -> String) {
            cases++
            if (!ok) list += what()
        }

        fun assertNone(name: String) {
            assertWithMessage("$name — ${list.size} of $cases failed:\n" + list.joinToString("\n")).that(list).isEmpty()
        }
    }

    private fun oklab(c: Color): FloatArray {
        val r = srgbToLinear(c.red)
        val g = srgbToLinear(c.green)
        val b = srgbToLinear(c.blue)
        val l = cbrt(0.4122214708f * r + 0.5363325363f * g + 0.0514459929f * b)
        val m = cbrt(0.2119034982f * r + 0.6806995451f * g + 0.1073969566f * b)
        val s = cbrt(0.0883024619f * r + 0.2817188376f * g + 0.6299787005f * b)
        return floatArrayOf(
            0.2104542553f * l + 0.7936177850f * m - 0.0040720468f * s,
            1.9779984951f * l - 2.4285922050f * m + 0.4505937099f * s,
            0.0259040371f * l + 0.7827717662f * m - 0.8086757660f * s,
        )
    }

    private fun dist(a: Color, b: Color): Float {
        val p = oklab(a)
        val q = oklab(b)
        val d0 = p[0] - q[0]
        val d1 = p[1] - q[1]
        val d2 = p[2] - q[2]
        return sqrt(d0 * d0 + d1 * d1 + d2 * d2)
    }

    private class Theme(val name: String, val base: ColorScheme, val dark: Boolean, val app: ZenythColors)

    private val themes = listOf(
        Theme("light", colorSchemeFor(dark = false, amoled = false, chromeHue = null), false, ZenythColors.Light),
        Theme("dark", colorSchemeFor(dark = true, amoled = false, chromeHue = null), true, ZenythColors.Dark),
        Theme("black", colorSchemeFor(dark = true, amoled = true, chromeHue = null), true, ZenythColors.Dark),
    )

    private fun name(k: CoverKey) = k.opening?.let { Opening26.korean[it] } ?: k.toString()

    // ── the hue table ──────────────────────────────────────────────────

    @Test
    fun `moon and star split as the opening names do`() {
        val f = Failures()
        for (i in 0 until Opening26.COUNT) {
            f.check(CoverPalette.isMoon(i) == Opening26.korean[i].endsWith("월")) { "${Opening26.korean[i]}: isMoon ${CoverPalette.isMoon(i)}" }
        }
        f.assertNone("moon/star")
    }

    @Test
    fun `moon is a step lighter than star, and only a step`() {
        val f = Failures()
        for (dark in listOf(false, true)) for ((moon, star) in listOf(3 to 0, 19 to 13)) {
            val d = oklab(CoverPalette.coverArt(CoverKey(moon), dark).face)[0] - oklab(CoverPalette.coverArt(CoverKey(star), dark).face)[0]
            f.check(d in 0.06f..0.14f) { "${if (dark) "dark" else "light"} ${Opening26.korean[moon]} − ${Opening26.korean[star]}: %.3f".format(d) }
        }
        f.assertNone("moon − star")
    }

    // ── the art ────────────────────────────────────────────────────────

    @Test
    fun `words on a cover clear AA and the stones stand out`() {
        val f = Failures()
        for (k in CoverKey.ALL) for (dark in listOf(false, true)) {
            val art = CoverPalette.coverArt(k, dark)
            val s = CoverPalette.stones(dark)
            val t = "${name(k)} ${if (dark) "dark" else "light"}"
            fun at(what: String, a: Color, b: Color, least: Float) =
                f.check(contrastRatio(a, b) >= least) { "$t $what %.2f".format(contrastRatio(a, b)) }
            if (k.opening != null) {
                at("code/badge", art.code, art.badge, 4.5f)
                at("name/face", art.name, art.face, 4.5f)
                at("black rim/face", s.blackRim, art.face, 2.95f)
                // Light 星 faces are mid grey: the white body and its darker rim share the work.
                at("white rim/body or face", s.whiteRim, if (dark) art.face else s.white, 3f)
            } else {
                at("symbol/face", art.code, art.face, 3f)
            }
        }
        f.assertNone("art")
    }

    @Test
    fun `code and name keep clear of every opening's stones`() {
        val f = Failures()
        for (i in 0 until Opening26.COUNT) {
            f.check(markClearance(i) > 4f) { "${Opening26.abbr[i]} %.1f".format(markClearance(i)) }
            f.check(coverStones(i).all { it.x in 18f..82f && it.y in 18f..82f }) { "${Opening26.abbr[i]} leaves the board" }
        }
        // The name steps aside only where the third stone is at the lower left.
        val right = (0 until Opening26.COUNT).filter { nameBox(it).left > 50f }.map { Opening26.abbr[it] }
        assertWithMessage("names at the right").that(right).containsExactly("I11", "I12", "I13")
        f.assertNone("clearance")
    }

    // ── the tinted page ────────────────────────────────────────────────

    @Test
    fun `tinted text pairs clear AA on every cover and page`() {
        val f = Failures()
        for (k in CoverKey.ALL) for (th in themes) {
            val s = CoverPalette.coverScheme(th.base, k)
            val pairs = listOf(
                "onSurface / background" to (s.onSurface to s.background),
                "onSurface / surfaceContainer" to (s.onSurface to s.surfaceContainer),
                "onSurfaceVariant / surfaceContainer" to (s.onSurfaceVariant to s.surfaceContainer),
                "onSurface / surfaceContainerHigh" to (s.onSurface to s.surfaceContainerHigh),
                "onSurfaceVariant / surfaceContainerHigh" to (s.onSurfaceVariant to s.surfaceContainerHigh),
                "onPrimary / primary" to (s.onPrimary to s.primary),
                "onSecondaryContainer / secondaryContainer" to (s.onSecondaryContainer to s.secondaryContainer),
            )
            for ((label, p) in pairs) {
                val r = contrastRatio(p.first, p.second)
                f.check(r >= 4.5f) { "${name(k)} ${th.name} $label %.2f".format(r) }
            }
        }
        f.assertNone("tinted text")
    }

    @Test
    fun `tinted cards lift off the page and the accent keeps clear of meaning colours`() {
        val f = Failures()
        for (i in 0 until Opening26.COUNT) for (th in themes) {
            val s = CoverPalette.coverScheme(th.base, CoverKey(i))
            val lift = contrastRatio(s.surfaceContainer, s.background)
            f.check(lift >= 1.06f) { "${Opening26.korean[i]} ${th.name} card/page %.3f".format(lift) }
            val meanings = listOf(
                "resultBlack" to th.app.resultBlack,
                "resultWhite" to th.app.resultWhite,
                "error" to s.error,
                "positive" to th.app.positive,
                "caution" to th.app.caution,
            )
            for ((m, c) in meanings) {
                val d = dist(s.primary, c)
                f.check(d >= 0.08f) { "${Opening26.korean[i]} ${th.name} primary↔$m %.3f".format(d) }
            }
        }
        f.assertNone("faces and accents")
    }
}
