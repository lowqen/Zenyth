package dev.gomoku.zenyth.data.play.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.gomoku.zenyth.core.common.IoDispatcher
import dev.gomoku.zenyth.core.model.OpeningTables
import dev.gomoku.zenyth.data.engine.BotEngineProcess
import dev.gomoku.zenyth.data.engine.BotEngineTransport
import dev.gomoku.zenyth.data.engine.LocalEngineInstaller
import dev.gomoku.zenyth.data.play.FilePlayStore
import dev.gomoku.zenyth.domain.bots.BotCatalog
import dev.gomoku.zenyth.domain.bots.BotOpenings
import dev.gomoku.zenyth.domain.play.PlayData
import dev.gomoku.zenyth.domain.play.PlayEngine
import dev.gomoku.zenyth.domain.play.PlayStore
import dev.gomoku.zenyth.domain.play.RatingTables
import dev.gomoku.zenyth.domain.play.ReferenceOpening
import java.io.File
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** Reads the bots from the assets. */
fun interface PlayDataSource {
    suspend fun load(): PlayData
}

/** A new engine for the bots; the caller closes it. */
fun interface PlayEngines {
    fun open(): PlayEngine
}

@Module
@InstallIn(SingletonComponent::class)
object PlayModule {

    @Provides
    @Singleton
    fun store(@ApplicationContext context: Context, @IoDispatcher io: CoroutineDispatcher): PlayStore =
        FilePlayStore(File(context.filesDir, "play"), io)

    @Provides
    fun engines(installer: LocalEngineInstaller, @IoDispatcher io: CoroutineDispatcher): PlayEngines =
        PlayEngines { BotEngineProcess(BotEngineTransport(installer), io) }

    @Provides
    fun data(@ApplicationContext context: Context, @IoDispatcher io: CoroutineDispatcher): PlayDataSource =
        PlayDataSource {
            withContext(io) {
                fun asset(name: String) = context.assets.open(name).use { it.readBytes().decodeToString() }
                PlayData(
                    BotCatalog.parse(
                        roster = asset("bots/roster.json"),
                        engineLevels = asset("bots/engine-levels.json"),
                        chinese = asset("bots/zh.json"),
                        japanese = asset("bots/ja.json"),
                        adaptive = asset("bots/adaptive.json"),
                    ),
                    BotOpenings(
                        asset("bots/human-openings.json"),
                        asset("bots/joseki-book.json"),
                        // The bundled table, not the user's copy: the ratings were measured with it.
                        OpeningTables.parseEvalLines(asset("opening_evals.txt")),
                    ),
                    RatingTables.parse(asset("bots/arena-scale.json"), asset("bots/color-advantage.json")),
                    ReferenceOpening.parse(asset("bots/reference-openings.json")),
                )
            }
        }
}
