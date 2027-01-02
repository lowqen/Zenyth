package dev.gomoku.zenyth.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/**
 * Both schemes, **every role filled**.
 *
 * Material falls back to its own baseline — a purple — for any role a scheme
 * leaves out, and a scheme that names eleven of thirty roles is therefore two
 * palettes at once: the app's on the parts somebody thought about, and purple
 * on the rest (every card, the navigation bar, every divider, the big analyse
 * button). Filling the table is not thoroughness for its own sake; it is what
 * makes the app one colour system.
 *
 * The tones below are Material's own recipe, moved onto this app's ramps, and
 * since UI overhaul 2 (M1) set to the relations measured off Mornye's screens:
 * a near-white page (L* 99) with the faces one step **darker** (L* 95), no
 * borders; dark the same the other way (page 10, faces 18). `surfaceContainer`
 * is the face of every card and group row, and of the navigation bar.
 */
private fun darkColors(c: ChromeRamps, a: Accent = Accent.Default) = darkColorScheme(
    primary = a.primary.tone(80),
    onPrimary = a.primary.tone(20),
    primaryContainer = a.container.tone(30),
    onPrimaryContainer = a.container.tone(92),
    inversePrimary = a.primary.tone(40),

    secondary = a.secondary.tone(80),
    onSecondary = a.secondary.tone(20),
    secondaryContainer = a.secondary.tone(30),
    onSecondaryContainer = a.secondary.tone(92),

    tertiary = Clay.tone(80),
    onTertiary = Clay.tone(18),
    tertiaryContainer = Clay.tone(28),
    onTertiaryContainer = Clay.tone(92),

    error = Signal.tone(78),
    onError = Signal.tone(16),
    errorContainer = Signal.tone(28),
    onErrorContainer = Signal.tone(92),

    background = c.neutral.tone(10),
    onBackground = c.neutral.tone(92),
    surface = c.neutral.tone(10),
    onSurface = c.neutral.tone(92),
    surfaceVariant = c.neutralVariant.tone(26),
    onSurfaceVariant = c.neutralVariant.tone(80),
    surfaceTint = a.primary.tone(80),
    inverseSurface = c.neutral.tone(90),
    inverseOnSurface = c.neutral.tone(20),

    outline = c.neutralVariant.tone(60),
    outlineVariant = c.neutralVariant.tone(30),
    scrim = Color.Black,

    surfaceBright = c.neutral.tone(26),
    surfaceDim = c.neutral.tone(8),
    surfaceContainerLowest = c.neutral.tone(7),
    surfaceContainerLow = c.neutral.tone(14),
    surfaceContainer = c.neutral.tone(18),
    surfaceContainerHigh = c.neutral.tone(22),
    surfaceContainerHighest = c.neutral.tone(26),
)

private fun lightColors(c: ChromeRamps, a: Accent = Accent.Default) = lightColorScheme(
    primary = a.primary.tone(40),
    onPrimary = c.neutral.tone(100),
    primaryContainer = a.container.tone(90),
    onPrimaryContainer = a.container.tone(20),
    inversePrimary = a.primary.tone(80),

    secondary = a.secondary.tone(40),
    onSecondary = c.neutral.tone(100),
    secondaryContainer = a.secondary.tone(90),
    onSecondaryContainer = a.secondary.tone(20),

    tertiary = Clay.tone(38),
    onTertiary = c.neutral.tone(100),
    tertiaryContainer = Clay.tone(90),
    onTertiaryContainer = Clay.tone(20),

    error = Signal.tone(42),
    onError = c.neutral.tone(100),
    errorContainer = Signal.tone(92),
    onErrorContainer = Signal.tone(20),

    background = c.neutral.tone(99),
    onBackground = c.neutral.tone(10),
    surface = c.neutral.tone(99),
    onSurface = c.neutral.tone(10),
    surfaceVariant = c.neutralVariant.tone(90),
    onSurfaceVariant = c.neutralVariant.tone(30),
    surfaceTint = a.primary.tone(40),
    inverseSurface = c.neutral.tone(20),
    inverseOnSurface = c.neutral.tone(95),

    outline = c.neutralVariant.tone(50),
    outlineVariant = c.neutralVariant.tone(82),
    scrim = Color.Black,

    surfaceBright = c.neutral.tone(99),
    surfaceDim = c.neutral.tone(88),
    surfaceContainerLowest = c.neutral.tone(100),
    surfaceContainerLow = c.neutral.tone(96),
    surfaceContainer = c.neutral.tone(95),
    surfaceContainerHigh = c.neutral.tone(92),
    surfaceContainerHighest = c.neutral.tone(90),
)

private val DarkColors = darkColors(ChromeRamps.Standard)
private val LightColors = lightColors(ChromeRamps.Standard)

/**
 * The two ramps the page is drawn from — the paper and the outlines.
 *
 * Decision D1 of docs/engineering-notes.md §2 let nothing else follow the
 * wallpaper; since 2027-01 the accent may too, when the user says so ([Accent]). The wallpaper tone swaps their **hue** and keeps
 * their chroma, which is a few thousandths: the paper leans toward the
 * wallpaper, and nothing on screen starts to mean something. Sage, Clay, Signal, the result
 * colours and the board are not chrome and never move.
 */
internal class ChromeRamps(val neutral: TonalRamp, val neutralVariant: TonalRamp) {
    companion object {
        val Standard = ChromeRamps(Mist, MistVariant)

        fun ofHue(hue: Float) = ChromeRamps(
            TonalRamp(hue, Mist.chroma),
            TonalRamp(hue, MistVariant.chroma),
        )
    }
}

/**
 * Black instead of near-black, for OLED screens — Mornye's AMOLED pass, on this
 * app's warm paper.
 *
 * Only the page goes to tone 0. The containers keep Material's dark spacing
 * between them (tones 6 · 10 · 14 · 19 — one step above Mornye's 5 · 7 since the
 * faces lost their borders and carry the edge alone) so a card still stands off
 * the page where no shadow can show, and
 * the navigation bar keeps its container tier instead of dissolving into the
 * black. The board keeps its dark wood: it is drawn on the page, not by it.
 */
internal fun ColorScheme.amoled(neutral: TonalRamp): ColorScheme = copy(
    background = neutral.tone(0),
    surface = neutral.tone(0),
    surfaceDim = neutral.tone(0),
    surfaceContainerLowest = neutral.tone(0),
    surfaceContainerLow = neutral.tone(6),
    surfaceContainer = neutral.tone(10),
    surfaceContainerHigh = neutral.tone(14),
    surfaceContainerHighest = neutral.tone(19),
    surfaceBright = neutral.tone(24),
)

/**
 * «부드러운 바탕»: the light theme a few steps down — page 95, faces 92 — for a
 * white that is too bright to read on. Only the paper moves, and the one result
 * colour that needs it ([ZenythColors.Soft]).
 */
internal fun ColorScheme.softened(c: ChromeRamps): ColorScheme = copy(
    background = c.neutral.tone(95),
    surface = c.neutral.tone(95),
    surfaceBright = c.neutral.tone(95),
    surfaceDim = c.neutral.tone(84),
    surfaceVariant = c.neutralVariant.tone(87),
    outlineVariant = c.neutralVariant.tone(79),
    surfaceContainerLowest = c.neutral.tone(97),
    surfaceContainerLow = c.neutral.tone(93),
    surfaceContainer = c.neutral.tone(92),
    surfaceContainerHigh = c.neutral.tone(89),
    surfaceContainerHighest = c.neutral.tone(86),
)

/**
 * The scheme for one theme choice. [chromeHue] null leaves the paper on the
 * accent's own hue, [accent] null is the app's violet.
 */
internal fun colorSchemeFor(
    dark: Boolean,
    amoled: Boolean,
    chromeHue: Float?,
    accent: Accent? = null,
    soft: Boolean = false,
): ColorScheme {
    val own = accent?.takeUnless { it.isDefault }
    val hue = chromeHue ?: own?.hue
    val chrome = hue?.let(ChromeRamps::ofHue) ?: ChromeRamps.Standard
    val plain = hue == null && own == null
    val ink = own ?: Accent.Default
    return if (dark) {
        val scheme = if (plain) DarkColors else darkColors(chrome, ink)
        if (amoled) scheme.amoled(chrome.neutral) else scheme
    } else {
        val scheme = if (plain) LightColors else lightColors(chrome, ink)
        if (soft) scheme.softened(chrome) else scheme
    }
}

/** The app's own colours, alongside Material's. See [ZenythColors]. */
val LocalZenythColors = staticCompositionLocalOf { ZenythColors.Light }

/**
 * Everything the theme offers that MaterialTheme has no name for.
 *
 *     Text(label, color = ZenythTheme.colors.resultBlack)
 *     GomokuBoard(render, skin = ZenythTheme.board)
 *     Spacer(Modifier.height(ZenythTheme.spacing.l))
 *     Modifier.padding(ZenythTheme.tokens.screenPadding)
 */
object ZenythTheme {
    val colors: ZenythColors
        @Composable @ReadOnlyComposable get() = LocalZenythColors.current

    /** Shorthand for the board's skin — by far the most-read entry here. */
    val board: BoardSkin
        @Composable @ReadOnlyComposable get() = LocalZenythColors.current.board

    val spacing: Spacing get() = Spacing

    /** Corners, spacing and touch size; see [ZenythTokens]. */
    val tokens: ZenythTokens
        @Composable @ReadOnlyComposable get() = LocalZenythTokens.current
}

/**
 * @param darkTheme settings.txt line 27 by default — the desktop setting is the
 *   oracle, and a user who imported their PC settings expects the app to look
 *   like their PC — or the phone's own setting when the user chose «기기 설정»
 *   ([themeFollowsSystem]). The activity decides; this only paints.
 * @param amoled black page and containers in the dark theme ([amoled]).
 * @param chromeHue the wallpaper's hue for the chrome ramps, or null.
 * @param accent the colour of the controls, or null for the app's violet. It may
 *   come from the wallpaper («동적 색상»). Until 2027-01 that was not offered, for
 *   fear of a green button beside a green that means «even»; the user asked for
 *   it, so the choice is theirs and the colours that mean something stay fixed.
 * @param soft the light theme a few steps darker ([softened]).
 * @param cupertino iOS-like shapes and parts ([Look.cupertino]).
 */
@Composable
fun ZenythTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    amoled: Boolean = false,
    chromeHue: Float? = null,
    accent: Accent? = null,
    soft: Boolean = false,
    cupertino: Boolean = false,
    content: @Composable () -> Unit,
) {
    val scheme = remember(darkTheme, amoled, chromeHue, accent, soft) { colorSchemeFor(darkTheme, amoled, chromeHue, accent, soft) }
    val look = remember(chromeHue, accent, soft, cupertino) { Look(chromeHue, accent, soft, cupertino) }
    val tokens = if (cupertino) ZenythTokens.Cupertino else ZenythTokens.Standard
    val context = LocalContext.current
    val reduced = remember(context) { reducedMotion(context) }
    CompositionLocalProvider(
        LocalZenythColors provides when {
            darkTheme -> ZenythColors.Dark
            soft -> ZenythColors.Soft
            else -> ZenythColors.Light
        },
        LocalZenythTokens provides tokens,
        LocalReducedMotion provides reduced,
        LocalLook provides look,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = Typography,
            shapes = if (cupertino) CupertinoShapes else Shapes,
            content = content,
        )
    }
}

/** The two schemes, for the theme's own contrast test — not for screens. */
internal val DarkColorsForTest = DarkColors
internal val LightColorsForTest = LightColors
