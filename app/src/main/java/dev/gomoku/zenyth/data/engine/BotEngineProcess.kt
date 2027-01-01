package dev.gomoku.zenyth.data.engine

import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.Placement
import dev.gomoku.zenyth.domain.bots.BotCandidate
import dev.gomoku.zenyth.domain.bots.BotSearchReader
import dev.gomoku.zenyth.domain.engine.CoordMapper
import dev.gomoku.zenyth.domain.engine.EngineCommand
import dev.gomoku.zenyth.domain.engine.EngineResponse
import dev.gomoku.zenyth.domain.engine.ResponseParser
import dev.gomoku.zenyth.domain.play.PlayEngine
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The engine bots play with: a process of its own, apart from the analysis engine.
 * Bot ratings hold only under the conditions they were measured in — one thread, a
 * 16 MB table cleared before every search, no database, the default style — and the
 * user's analysis settings and attached library must not reach them, nor the other
 * way round. About 70 MB while a game is on; [close] it when the game ends.
 *
 * Every call waits until the engine is idle first: Rapfi drops whatever arrives while
 * it thinks, even right after it has printed its move. So each query starts with an
 * unknown `INFO` key, which an idle engine always answers.
 */
class BotEngineProcess(
    private val transport: EngineTransport,
    private val io: CoroutineDispatcher,
) : PlayEngine {

    private val coord = CoordMapper()
    private val scope = CoroutineScope(SupervisorJob() + io)
    private val lock = Mutex()
    @Volatile private var session: Session? = null
    @Volatile private var closed = false
    private var syncs = 0

    private class Session(val channel: EngineChannel, val lines: Channel<String>) {
        var nodes = 0
    }

    override suspend fun search(stones: List<Placement>, nodes: Int, lines: Int): List<BotCandidate> =
        ask { session ->
            if (session.nodes != nodes) {
                session.send(EngineCommand.Info("max_node", nodes.toString()))
                session.nodes = nodes
            }
            session.send(EngineCommand.YxHashClear)
            session.send(EngineCommand.YxBoard(stones))
            session.send(EngineCommand.YxNbest(lines))
            val reader = BotSearchReader()
            val best = session.await<EngineResponse.BestMove>(reader::consume).moves.firstOrNull()
            reader.candidates(best)
        }

    override suspend fun forbidden(moves: List<Move>): List<Move> = ask { session ->
        // Forbidden points are Black's, also after White's trial move.
        session.send(EngineCommand.YxBoard(moves.mapIndexed { i, m -> Placement(m, own = i % 2 == 0) }))
        session.send(EngineCommand.YxShowForbid)
        session.await<EngineResponse.Forbid>().cells
    }

    private suspend fun <T : Any> ask(block: suspend (Session) -> T): T = lock.withLock {
        withContext(io) {
            check(!closed) { "bot engine closed" }
            // An engine the system killed between two moves is started again once.
            try {
                attempt(block)
            } catch (e: IOException) {
                drop()
                if (closed) throw e
                attempt(block)
            }
        }
    }

    private suspend fun <T : Any> attempt(block: suspend (Session) -> T): T =
        withTimeoutOrNull(QUERY_MS) { block(ready()) } ?: throw IOException("bot engine hangs")

    /** A running, idle engine. */
    private suspend fun ready(): Session {
        val session = session ?: start().also { session = it }
        session.settle()
        return session
    }

    private suspend fun start(): Session {
        val channel = transport.open()
        if (closed) {
            channel.close()
            throw IOException("bot engine closed")
        }
        val lines = Channel<String>(Channel.UNLIMITED)
        scope.launch {
            val end = runCatching {
                while (true) lines.send(channel.source.readUtf8Line() ?: break)
            }.exceptionOrNull()
            lines.close(IOException("bot engine stopped", end))
        }
        return Session(channel, lines).apply {
            send(EngineCommand.ShowDetail(3))
            for ((key, value) in SETTINGS) {
                // START fixes the rule.
                if (key == "thread_num") send(EngineCommand.Start(Move.DEFAULT_SIZE))
                send(EngineCommand.Info(key, value))
            }
        }
    }

    private fun Session.send(command: EngineCommand) {
        channel.sink.writeUtf8(command.serialize(coord)).writeUtf8("\n").flush()
    }

    private suspend inline fun <reified R : EngineResponse> Session.await(
        each: (EngineResponse) -> Unit = {},
    ): R {
        while (true) {
            val r = ResponseParser.parse(lines.receive(), coord)
            if (r is R) return r
            each(r)
        }
    }

    /** Stop a search a cancelled query left behind, and wait until commands are heard. */
    private suspend fun Session.settle() {
        send(EngineCommand.YxStop)
        while (true) {
            val token = "ZSYNC${++syncs}"
            send(EngineCommand.Info(token, ""))
            val heard = withTimeoutOrNull(SYNC_MS) {
                do {
                    val line = lines.receive().trim()
                } while (!line.endsWith(token))
                true
            }
            if (heard == true) return
        }
    }

    private fun drop() {
        session?.channel?.close()
        session = null
    }

    /** Ends the process; a query still waiting fails. */
    override fun close() {
        closed = true
        drop()
        scope.cancel()
    }

    private companion object {
        const val SYNC_MS = 200L

        /** 50,000 nodes take about two seconds on a slow phone; this only catches a hang. */
        const val QUERY_MS = 60_000L

        /** `BOT_ENGINE` in the web's `engine-port.ts`. Changing one means measuring every bot again. */
        val SETTINGS = listOf(
            "rule" to "2",
            "thread_num" to "1",
            "hash_size" to "16384",
            "caution_factor" to "3",
            "vcthread" to "0",
            "max_depth" to (Move.DEFAULT_SIZE * Move.DEFAULT_SIZE).toString(),
            "timeout_turn" to "600000",
            "timeout_match" to "0",
        )
    }
}
