package dev.gomoku.zenyth.core.designsystem.theme

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/** «내 글꼴» takes any file the picker gives: only a real single font may pass. */
class FontFileTest {
    private val fonts = File("src/main/res/font")

    @Test
    fun `the app's own fonts are fonts, and only the variable one has weights`() {
        val sans = File(fonts, "rapfi_sans.ttf").readBytes()
        assertThat(FontFile.looksLikeFont(sans)).isTrue()
        assertThat(FontFile.hasWeights(sans)).isTrue()
        val serif = File(fonts, "cover_serif.ttf").readBytes()
        assertThat(FontFile.looksLikeFont(serif)).isTrue()
        assertThat(FontFile.hasWeights(serif)).isFalse()
    }

    @Test
    fun `anything else is turned away without throwing`() {
        val sans = File(fonts, "rapfi_sans.ttf").readBytes()
        listOf(ByteArray(0), ByteArray(11), ByteArray(4096), "ttcf0000000000000000".toByteArray(), sans.copyOf(200), sans.copyOf(sans.size / 2))
            .forEach {
                assertThat(FontFile.looksLikeFont(it)).isFalse()
                assertThat(FontFile.hasWeights(it)).isFalse()
            }
    }
}
