package dev.gomoku.zenyth.core.common

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import dev.gomoku.zenyth.core.designsystem.theme.Accent
import kotlin.math.abs
import kotlin.math.min

/**
 * The launcher icons: one eclipse on seven grounds. Each is an `activity-alias`
 * of the one real activity, and exactly one is enabled.
 *
 * The maple's alias is named `.MainActivity` — the activity's own name until
 * 0.17 — so a shortcut already on a home screen keeps pointing at something.
 * [ground] is the same colour as `@color/icon_*` (`AppIconTest`).
 */
enum class AppIcon(val key: String, internal val alias: String, val ground: Long, private val hue: Float?) {
    MAPLE("maple", ".MainActivity", 0xFFDDB27C, 70f),
    VIOLET("violet", ".IconViolet", 0xFFB8A9DD, 298f),
    INDIGO("indigo", ".IconIndigo", 0xFFA0AFE2, 272f),
    SKY("sky", ".IconSky", 0xFF84B7DB, 240f),
    TEAL("teal", ".IconTeal", 0xFF72BDBC, 195f),
    SAGE("sage", ".IconSage", 0xFF8CBC95, 150f),
    CORAL("coral", ".IconCoral", 0xFFDEA293, 35f),
    ROSE("rose", ".IconRose", 0xFFDBA0B6, 355f),
    STONE("stone", ".IconStone", 0xFFB3B1B8, null);

    companion object {
        fun of(key: String): AppIcon = entries.firstOrNull { it.key == key } ?: MAPLE

        /** The icon nearest the accent's hue; a grey accent gets the grey one. */
        fun near(accent: Accent): AppIcon =
            if (accent.chroma < 0.02f) STONE
            else entries.filter { it.hue != null }.minBy { apart(it.hue!!, accent.hue) }

        private fun apart(a: Float, b: Float): Float = abs(a - b).let { min(it, 360f - it) }

        /**
         * Puts [icon] on the home screen. The new alias goes on before the old one
         * goes off, so the app is never without an entry. Called as the app leaves
         * the screen: some launchers redraw, and a few close the app, on a change.
         */
        fun apply(context: Context, icon: AppIcon) {
            val packages = context.packageManager
            fun set(which: AppIcon, on: Boolean) {
                // The alias names are relative to the code's package, not the debug app's id.
                val name = ComponentName(context.packageName, "dev.gomoku.zenyth" + which.alias)
                val wanted = when {
                    on == (which == MAPLE) -> PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
                    on -> PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                    else -> PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                }
                if (packages.getComponentEnabledSetting(name) != wanted) {
                    packages.setComponentEnabledSetting(name, wanted, PackageManager.DONT_KILL_APP)
                }
            }
            runCatching {
                set(icon, true)
                entries.forEach { if (it != icon) set(it, false) }
            }
        }
    }
}
