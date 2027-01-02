package dev.gomoku.zenyth.core.common

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.os.PowerManager

/**
 * «성능 모드»: asks for the display's highest refresh rate from a touch until the
 * screen has settled, then lets the phone choose again. A request, not an order:
 * the phone may refuse it. Nothing is asked in battery saver.
 */
class FastDisplay(private val activity: Activity) {
    private val handler = Handler(Looper.getMainLooper())
    private val rest = Runnable { ask(0f) }
    private var asked = 0f

    /** A finger came down: fast until it lifts and things have settled ([onLift]). */
    fun onTouch(enabled: Boolean) {
        handler.removeCallbacks(rest)
        val saving = activity.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
        if (!enabled || saving) {
            ask(0f)
            return
        }
        ask(highest())
    }

    fun onLift() {
        handler.removeCallbacks(rest)
        handler.postDelayed(rest, SETTLED_MS)
    }

    fun stop() {
        handler.removeCallbacks(rest)
        ask(0f)
    }

    /** At the resolution in use: another one would blank the screen for a moment. */
    private fun highest(): Float {
        @Suppress("DEPRECATION")
        val display = activity.windowManager.defaultDisplay ?: return 0f
        val now = display.mode
        return display.supportedModes
            .filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }
            .maxOfOrNull { it.refreshRate } ?: 0f
    }

    private fun ask(rate: Float) {
        if (rate == asked) return
        asked = rate
        activity.window.attributes = activity.window.attributes.apply { preferredRefreshRate = rate }
    }

    private companion object {
        /** Longer than a fling and the slowest page change. */
        const val SETTLED_MS = 2_500L
    }
}
