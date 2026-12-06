package dev.gomoku.zenyth.feature.joseki

import android.app.Application
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import dev.gomoku.zenyth.core.designsystem.component.LocalWaveFrames
import dev.gomoku.zenyth.core.designsystem.theme.LocalReducedMotion
import dev.gomoku.zenyth.core.designsystem.theme.ZenythTheme
import dev.gomoku.zenyth.core.i18n.AppLanguage
import dev.gomoku.zenyth.core.joseki.CatalogView
import dev.gomoku.zenyth.core.joseki.CourseLevel
import dev.gomoku.zenyth.core.joseki.CurriculumCatalog.CourseFilter
import dev.gomoku.zenyth.core.joseki.CurriculumJson
import dev.gomoku.zenyth.data.joseki.CurriculumSource
import dev.gomoku.zenyth.data.joseki.CurriculumSync
import dev.gomoku.zenyth.data.joseki.LessonProgress
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The joseki home and the course page (P5-2 · P5-3), photographed as the other
 * screens are: light · dark at 100 % and 130 %. The data is Zenyth Web's sample
 * curriculum (`joseki/catalog-sample.json`, the P5-1 fixture — six courses,
 * three levels, five kinds), with one course finished and one started, so
 * «continue learning», a ✓ thumbnail, a done lesson and the next lesson's
 * outline are all in the pictures.
 *
 * Motion is reduced: the cards' stagger would otherwise be caught mid-way.
 * The capture stops at the window, so each test sets the window's height to
 * its picture's.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "ko-rKR-w420dp-h900dp-xhdpi")
class JosekiHomeScreenshotTest(private val variant: Variant) {

    data class Variant(val dark: Boolean, val fontScale: Float) {
        val tag: String get() = (if (dark) "dark" else "light") + "_" + (fontScale * 100).toInt()
        override fun toString(): String = tag
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants(): List<Array<Any>> = listOf(
            Variant(dark = false, fontScale = 1f),
            Variant(dark = true, fontScale = 1f),
            Variant(dark = false, fontScale = 1.3f),
            Variant(dark = true, fontScale = 1.3f),
        ).map { arrayOf(it) }
    }

    /** The learning path, «continue learning» on top. */
    @Test
    @Config(qualifiers = "+h1400dp")
    fun path() = screen("joseki_home_path", 411.dp, 1400.dp) { Home(ui()) }

    /** The atlas at D4 (Kagetsu) — the maps, then its courses by level. */
    @Test
    @Config(qualifiers = "+h2700dp")
    fun atlas() = screen("joseki_home_atlas", 411.dp, 2700.dp) {
        Home(ui(JosekiNav(homeView = CatalogView.OPENINGS, opening = "D4")))
    }

    /** All courses with one chip on. */
    @Test
    @Config(qualifiers = "+h1300dp")
    fun all() = screen("joseki_home_all", 411.dp, 1300.dp) {
        Home(ui(JosekiNav(homeView = CatalogView.ALL, filter = CourseFilter(level = CourseLevel.INTERMEDIATE))))
    }

    /** A started course: one lesson done, the next outlined, related courses, the info table under them. */
    @Test
    @Config(qualifiers = "+h2500dp")
    fun course() = screen("joseki_course", 411.dp, 2500.dp) { Course(ui(JosekiNav(courseId = STARTED))) }

    /** 840dp and wider: the info, progress and related courses beside the lessons. */
    @Test
    @Config(qualifiers = "+w1000dp-h900dp-land")
    fun courseWide() {
        assumeTrue(variant.fontScale == 1f)
        screen("joseki_course_wide", 960.dp, 860.dp) { Course(ui(JosekiNav(courseId = STARTED))) }
    }

    // ---- data -------------------------------------------------------------------

    private val curriculum = requireNotNull(
        CurriculumJson.parse(
            requireNotNull(javaClass.classLoader?.getResourceAsStream("joseki/catalog-sample.json"))
                .bufferedReader(Charsets.UTF_8).use { it.readText() },
            AppLanguage.KOREAN,
        ),
    )

    /** The first course finished, the Kagetsu course started. */
    private val progress = mapOf(
        "first-three-moves" to LessonProgress(best = 100, runs = 1, completedAt = 0),
        "direct-and-indirect" to LessonProgress(best = 80, runs = 2, completedAt = 0),
        "hogetsu-shape" to LessonProgress(best = 90, runs = 1, completedAt = 0),
        "kagetsu-main" to LessonProgress(best = 75, runs = 1, completedAt = 0),
    )

    private fun ui(nav: JosekiNav = JosekiNav()) = JosekiUiState(
        nav = nav,
        curriculum = curriculum,
        sync = CurriculumSync(source = CurriculumSource.ONLINE),
        progress = progress,
    )

    @Composable
    private fun Home(ui: JosekiUiState) = CurriculumHome(ui, {}, {}, {}, {}, {})

    @Composable
    private fun Course(ui: JosekiUiState) = CoursePage(ui, ui.course!!, {}, {}, {}, {}, {})

    // ---- helpers ----------------------------------------------------------------

    private fun screen(name: String, width: Dp, height: Dp, content: @Composable () -> Unit) {
        captureRoboImage("src/test/screenshots/${name}_${variant.tag}.png") {
            ZenythTheme(darkTheme = variant.dark) {
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density, variant.fontScale),
                    LocalWaveFrames provides false,
                    LocalReducedMotion provides true,
                ) {
                    Surface(Modifier.size(width, height), color = MaterialTheme.colorScheme.background) { content() }
                }
            }
        }
    }
}

/** The started course in the pictures. */
private const val STARTED = "sample-kagetsu-win"
