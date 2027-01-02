package dev.gomoku.zenyth.core.designsystem.component

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import dev.gomoku.zenyth.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext
import kotlin.random.Random

/**
 * A stone set down on the board: the user's and the engine's or the bot's, one
 * sound a stone. Moves that are only looked at again — redo, a jump, a loaded
 * game — are silent.
 *
 * A system sound to Android: it is mute when the phone is, and music plays on.
 * The sample is made by `tools/stone_sound.py`.
 */
class StoneSound internal constructor() {
    /** Plays the loaded sample; null until it is loaded, and then a stone is silent. */
    @Volatile
    internal var player: (() -> Unit)? = null

    fun play() {
        player?.invoke()
    }
}

/** Silent unless the activity provides one (previews, tests). */
val LocalStoneSound = staticCompositionLocalOf { StoneSound() }

/** Loaded off the main thread while [enabled], and let go of when it is not. */
@Composable
fun rememberStoneSound(enabled: Boolean): StoneSound {
    val context = LocalContext.current.applicationContext
    val sound = remember { StoneSound() }
    LaunchedEffect(enabled) {
        if (enabled) withContext(Dispatchers.Default) { sound.hold(context) }
    }
    return sound
}

private suspend fun StoneSound.hold(context: Context) {
    val pool = SoundPool.Builder()
        .setMaxStreams(2)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()
    try {
        pool.setOnLoadCompleteListener { p, id, status ->
            // No two stones land quite alike.
            if (status == 0) player = { p.play(id, VOLUME, VOLUME, 1, 0, 0.97f + Random.nextFloat() * 0.06f) }
        }
        pool.load(context, R.raw.stone, 1)
        awaitCancellation()
    } finally {
        player = null
        pool.release()
    }
}

private const val VOLUME = 0.8f
