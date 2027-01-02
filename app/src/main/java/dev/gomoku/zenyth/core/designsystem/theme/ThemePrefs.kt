package dev.gomoku.zenyth.core.designsystem.theme

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.gomoku.zenyth.core.common.AppIcon
import androidx.compose.material3.dynamicLightColorScheme
import dev.gomoku.zenyth.data.prefs.UiPrefs

/**
 * The theme choices that have no line in `settings.txt`.
 *
 * Light or dark *is* a desktop setting (line 27) and stays one: picking «라이트»
 * or «다크» writes it, so an exported settings file still carries the choice.
 * What the desktop cannot express — follow the phone, black for OLED, the
 * wallpaper's tone — is the app's own and lives with the other UI choices.
 */

/**
 * «기기 설정»: light or dark follows the phone instead of settings.txt line 27.
 *
 * Its default is settled once, by [dev.gomoku.zenyth.data.prefs.FirstRun]: a
 * first launch follows the phone (user request, 2026-10-31), an update keeps
 * the old default — off — so nobody's theme changes under them.
 * It is switched off again when a desktop settings file is imported, because
 * the point of importing one is that the app looks like the PC (decision D4).
 */
val UiPrefs.themeFollowsSystem: UiPrefs.BoolPref get() = bool(THEME_FOLLOW_KEY, false)

internal const val THEME_FOLLOW_KEY = "theme.followSystem"

/** Black page and containers in the dark theme, for OLED screens. */
val UiPrefs.themeAmoled: UiPrefs.BoolPref get() = bool("theme.amoled", false)

/** The wallpaper's hue on the chrome ramps (Android 12+). Off by default (D1). */
val UiPrefs.themeWallpaperTone: UiPrefs.BoolPref get() = bool("theme.wallpaperTone", false)

// ---- the design page (2027-01-02) ------------------------------------------------------

/**
 * «동적 색상»: the accent from the phone's wallpaper. On wherever the phone has one
 * (Android 12+) until the user picks a colour, which stores a no.
 */
val UiPrefs.accentDynamic: UiPrefs.BoolPref get() = bool("look.dynamic", wallpaperToneAvailable)

/** The chosen accent ([Accent.code]); empty is the app's violet. */
val UiPrefs.accentSeed: UiPrefs.StringPref get() = string("look.seed", "")

/** The user's own accents, `;` between them. */
val UiPrefs.accentOwn: UiPrefs.StringPref get() = string("look.seeds", "")

/** [PaletteStyle.key]. */
val UiPrefs.accentStyle: UiPrefs.StringPref get() = string("look.palette", PaletteStyle.CALM.key)

/** «부드러운 바탕», the light theme only. */
val UiPrefs.themeSoft: UiPrefs.BoolPref get() = bool("look.soft", false)

/** «Cupertino» instead of «Material». */
val UiPrefs.styleCupertino: UiPrefs.BoolPref get() = bool("look.cupertino", false)

/** The launcher icon ([dev.gomoku.zenyth.core.common.AppIcon.key]), and whether it follows the accent. */
val UiPrefs.iconKey: UiPrefs.StringPref get() = string("icon.key", "")
val UiPrefs.iconMatches: UiPrefs.BoolPref get() = bool("icon.match", false)

val UiPrefs.fontSystem: UiPrefs.BoolPref get() = bool("font.system", false)

/** The user's own font: its file under `files/fonts`, and the name it came with. */
val UiPrefs.fontFile: UiPrefs.StringPref get() = string("font.file", "")
val UiPrefs.fontName: UiPrefs.StringPref get() = string("font.name", "")

/** [MotionMode.key], then the four switches CHOSEN offers. */
val UiPrefs.motionMode: UiPrefs.StringPref get() = string("motion.mode", MotionMode.AUTO.key)
val UiPrefs.motionTabs: UiPrefs.BoolPref get() = bool("motion.tabs", true)
val UiPrefs.motionPages: UiPrefs.BoolPref get() = bool("motion.pages", true)
val UiPrefs.motionLists: UiPrefs.BoolPref get() = bool("motion.lists", true)
val UiPrefs.motionSprings: UiPrefs.BoolPref get() = bool("motion.springs", true)
val UiPrefs.motionHero: UiPrefs.BoolPref get() = bool("motion.hero", true)

/** Percent, one of [AppMotionScale.Steps]. */
val UiPrefs.motionSpeed: UiPrefs.IntPref get() = int("motion.speed", 100)

/** «성능 모드»: the display's highest refresh rate while something moves. */
val UiPrefs.motionFast: UiPrefs.BoolPref get() = bool("motion.fast", true)

/** «블러 효과»: lists run on under a frosted tab bar. */
val UiPrefs.effectBlur: UiPrefs.BoolPref get() = bool("effect.blur", false)

/**
 * «진동» — the board's and the toolbar's haptics (P3) on or off. On by default:
 * they only answer the user's own hand, at a threshold. Read by the activity
 * into `LocalHapticsEnabled`.
 */
val UiPrefs.hapticsEnabled: UiPrefs.BoolPref get() = bool("haptics.enabled", true)

/** «착수 소리»: a stone is heard when it lands, unless the phone is muted. */
val UiPrefs.stoneSound: UiPrefs.BoolPref get() = bool("sound.stone", true)

/** See [UiPrefs.proMode]. True outside the activity (previews, tests): show everything. */
val LocalProMode = androidx.compose.runtime.staticCompositionLocalOf { true }

/** Whether this phone has wallpaper colours to offer at all. */
val wallpaperToneAvailable: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * The hue to lay on the chrome, or null for the app's own paper.
 *
 * Read off the primary of the phone's wallpaper scheme. A grey wallpaper has a
 * primary with almost no chroma, whose hue is noise; that gives null, not a
 * random tint.
 */
fun wallpaperHue(context: Context): Float? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val (_, chroma, hue) = oklchOf(dynamicLightColorScheme(context).primary)
    return if (chroma < 0.02f) null else hue
}

/**
 * The accent the wallpaper gives, or null without one. A grey wallpaper gives a
 * grey: its hue is noise, and [Accent] keeps a grey grey.
 */
fun wallpaperAccent(context: Context): Accent? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val (_, chroma, hue) = oklchOf(dynamicLightColorScheme(context).primary)
    return if (chroma < 0.02f) Accent(Violet.hue, 0f) else Accent(hue, chroma)
}

/** The accent the prefs say, or null for the app's own. */
@Composable
fun chosenAccent(prefs: UiPrefs): Accent? {
    val dynamic by prefs.accentDynamic.state.collectAsStateWithLifecycle()
    val seed by prefs.accentSeed.state.collectAsStateWithLifecycle()
    val style by prefs.accentStyle.state.collectAsStateWithLifecycle()
    // Re-read when the wallpaper changes: Android recreates the activity.
    val context = LocalContext.current
    return remember(dynamic, seed, style, context) {
        val base = (if (dynamic) wallpaperAccent(context) else null) ?: Accent.parse(seed) ?: Accent.Default
        base.copy(style = PaletteStyle.of(style)).takeUnless { it.isDefault }
    }
}

/** What moves, from the three modes and the switches. */
@Composable
fun chosenMotion(prefs: UiPrefs): MotionPlan {
    val mode by prefs.motionMode.state.collectAsStateWithLifecycle()
    val tabs by prefs.motionTabs.state.collectAsStateWithLifecycle()
    val pages by prefs.motionPages.state.collectAsStateWithLifecycle()
    val lists by prefs.motionLists.state.collectAsStateWithLifecycle()
    val springs by prefs.motionSprings.state.collectAsStateWithLifecycle()
    val hero by prefs.motionHero.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    return remember(mode, tabs, pages, lists, springs, hero, context) {
        val plan = when (MotionMode.of(mode)) {
            MotionMode.AUTO -> if (movesWell(context)) MotionPlan() else MotionPlan.Light
            MotionMode.ALL -> MotionPlan()
            MotionMode.CHOSEN -> MotionPlan(tabs, pages, lists, springs)
        }
        plan.copy(hero = plan.hero && hero)
    }
}

/** The launcher icon the prefs ask for; «앱 색에 맞추기» goes by the accent the app wears. */
fun UiPrefs.icon(context: Context): AppIcon {
    if (!iconMatches.value) return AppIcon.of(iconKey.value)
    val accent = (if (accentDynamic.value) wallpaperAccent(context) else null) ?: Accent.parse(accentSeed.value)
    return AppIcon.near(accent ?: Accent.Default)
}
