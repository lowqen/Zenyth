package dev.gomoku.zenyth.data.prefs

import android.content.Context
import dev.gomoku.zenyth.BuildConfig
import dev.gomoku.zenyth.core.designsystem.theme.THEME_FOLLOW_KEY
import dev.gomoku.zenyth.feature.onboarding.Onboarding
import dev.gomoku.zenyth.feature.settings.WhatsNew
import java.io.File

/**
 * What a first launch decides, once: the setup is shown, the theme follows the
 * phone, and «새로워진 점» has nothing to tell. An update keeps what it had.
 *
 * A launch is the first when the app has left nothing on the phone yet. Android's
 * install times used to answer this, and they say «updated» for good once an APK
 * was installed over another — so an app whose data had been cleared opened
 * without the setup, in the old dark default (reported 2027-01-01).
 */
object FirstRun {
    /** Call before anything of the app's own is built: the stores write as they open. */
    fun settle(context: Context) {
        val prefs = context.getSharedPreferences(UiPrefs.FILE, Context.MODE_PRIVATE)
        val asksSetup = !prefs.contains(Onboarding.DONE_PREF)
        val asksTheme = !prefs.contains(THEME_FOLLOW_KEY)
        if (!asksSetup && !asksTheme) return
        // The settings store writes its file on every version's first start, and
        // the engine unpacks on it: either is there after any earlier run.
        val first = prefs.all.isEmpty() && LEFT_BEHIND.none { File(context.filesDir, it).exists() }
        prefs.edit().apply {
            if (asksSetup) putInt(Onboarding.DONE_PREF, if (first) 0 else Onboarding.VERSION)
            if (asksTheme) putBoolean(THEME_FOLLOW_KEY, first)
            if (first) putInt(WhatsNew.SEEN_PREF, BuildConfig.VERSION_CODE)
        }.apply()
    }

    private val LEFT_BEHIND = listOf("datastore", "engine")
}
