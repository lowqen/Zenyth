package dev.gomoku.zenyth.core.common

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import dev.gomoku.zenyth.core.designsystem.theme.Accent
import org.junit.Test
import java.io.File

/** The icons are named in three places — the enum, the manifest, the colours — and must agree. */
class AppIconTest {
    private val manifest = File("src/main/AndroidManifest.xml").readText()

    @Test
    fun `every icon has its alias, and one alone starts enabled`() {
        val aliases = Regex("<activity-alias[\\s\\S]*?</activity-alias>").findAll(manifest).map { it.value }.toList()
        assertThat(aliases).hasSize(AppIcon.entries.size)
        AppIcon.entries.forEach { icon ->
            val alias = aliases.single { "android:name=\"${icon.alias}\"" in it }
            val on = icon == AppIcon.MAPLE
            assertWithMessage(icon.key).that(alias).contains("android:enabled=\"$on\"")
            assertThat(alias).contains("android.intent.category.LAUNCHER")
        }
        // A second entry on the activity itself would put two icons on the home screen.
        assertThat(Regex("category.LAUNCHER").findAll(manifest).count()).isEqualTo(AppIcon.entries.size)
    }

    @Test
    fun `the grounds are the ones on the page`() {
        val colours = File("src/main/res/values/colors.xml").readText()
        AppIcon.entries.filter { it != AppIcon.MAPLE }.forEach {
            assertThat(colours).contains("<color name=\"icon_${it.key}\">#%06X</color>".format(it.ground and 0xFFFFFF))
            assertThat(File("src/main/res/mipmap-anydpi-v26/ic_launcher_${it.key}.xml").isFile).isTrue()
        }
    }

    @Test
    fun `the nearest icon goes by hue, around the wheel too`() {
        assertThat(AppIcon.near(Accent.Default)).isEqualTo(AppIcon.VIOLET)
        assertThat(AppIcon.near(Accent(150f, 0.1f))).isEqualTo(AppIcon.SAGE)
        assertThat(AppIcon.near(Accent(5f, 0.1f))).isEqualTo(AppIcon.ROSE)
        assertThat(AppIcon.near(Accent(150f, 0f))).isEqualTo(AppIcon.STONE)
        assertThat(AppIcon.of("nonsense")).isEqualTo(AppIcon.MAPLE)
    }
}
