package dev.gomoku.zenyth.domain.repository

import dev.gomoku.zenyth.core.model.AnalysisSnapshot
import dev.gomoku.zenyth.core.model.AnalyzeParams
import dev.gomoku.zenyth.core.model.ConnectionState
import dev.gomoku.zenyth.core.model.ConsoleLine
import dev.gomoku.zenyth.core.model.EngineCapabilities
import dev.gomoku.zenyth.core.model.EngineParams
import dev.gomoku.zenyth.core.model.EngineTarget
import dev.gomoku.zenyth.core.model.LinkHealth
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.Position
import dev.gomoku.zenyth.domain.engine.EngineCommand
import dev.gomoku.zenyth.domain.engine.EngineResponse
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Domain-facing engine access. Owns the socket + parser; kept alive across
 * config changes by the foreground service.
 */
interface EngineRepository {
    val state: StateFlow<ConnectionState>
    val responses: SharedFlow<EngineResponse>
    val console: SharedFlow<ConsoleLine>

    /** Limits the engine reported (thread/hash maxima); empty until it does. */
    val capabilities: StateFlow<EngineCapabilities>

    /** Whether the link dropped and what the repository is doing about it. */
    val health: StateFlow<LinkHealth>

    /**
     * Whether `YXSAVEDATABASE` may go out while the engine searches. True only for
     * the on-device engine, which carries the DB1 · DB4 patches (tools/patches/):
     * the save writes `<file>.tmp` beside the search and swaps it in, so it neither
     * stops the search nor waits for it. Upstream Rapfi — the server across
     * Tailscale — stops the search for a save, or drops the command mid-search.
     */
    val savesDuringSearch: Boolean get() = false

    /** The engine in front of us is the on-device one (the library attaches only there — L5-4). */
    val isLocal: Boolean get() = false

    /**
     * This engine process holds a database (`usedatabase 1` or `YXSETDATABASE`
     * went out since it started). Switching entries detaches it first.
     */
    val holdsDatabase: Boolean get() = false

    /**
     * The user wants a session: true from [connect] until [disconnect] (or a
     * connect that failed). The foreground service lives by this rather than by
     * [state], which reads `Disconnected` for a moment at the start of every
     * connect — the moment a service that went by [state] stopped itself in
     * (L5-6 field check: the engine then ran in a cached app, and the system
     * killed it for the engine's CPU).
     */
    val sessionWanted: StateFlow<Boolean> get() = NO_SESSION

    /**
     * An analysis ([analyze]) is searching right now — not a game move, a
     * balance, a review or a proof. What the background auto-stop watches.
     */
    val analysisRunning: StateFlow<Boolean> get() = NO_SESSION

    /** Open a session with [target] — the server across Tailscale, or this phone. */
    suspend fun connect(target: EngineTarget)
    suspend fun send(command: EngineCommand)

    /**
     * Hang up for good. Unlike a dropped socket this is the user's decision, so
     * no reconnect is attempted until [connect] is called again.
     */
    fun disconnect()

    /** Give up waiting for the backoff and try the endpoint again right now. */
    suspend fun retryNow()

    /**
     * The threads the on-device engine is held to by heat or battery saver (T1),
     * or null when it runs what the user chose — or is not the engine in use.
     */
    val thermalThreads: StateFlow<Int?>

    /**
     * Hang up an idle session the user is not looking at, remembering it so
     * [resumeParked] can bring it back. The same clean hang-up as [disconnect]
     * (the local engine saves its database on the way out).
     */
    fun park()

    /** Reconnect the session [park] hung up; nothing when none is parked. */
    suspend fun resumeParked()

    /**
     * Push engine parameters (rule, level, threads, hash, …) and remember them
     * for later reconnects. They are also sent automatically on connect and
     * whenever the settings change, since without them Rapfi analyses with its
     * own config instead of the user's.
     */
    suspend fun applyParams(params: EngineParams)

    /**
     * Analyze [position]: streams [AnalysisSnapshot]s as the search deepens.
     * Collecting starts the search (yxboard + yxnbest); cancelling the
     * collection sends YXSTOP.
     */
    fun analyze(position: Position, params: AnalyzeParams): Flow<AnalysisSnapshot>

    /** Renju forbidden points for [position] (empty if none / not renju). */
    suspend fun forbidden(position: Position): List<Move>

    /**
     * Balance search (desktop `balance1` / `balance2`): the move — or move pair,
     * when [two] — that brings the position closest to [bias]. Suspends until the
     * engine answers; [stop] makes it answer with its current best, and the
     * result is empty if it never does.
     */
    suspend fun balance(position: Position, two: Boolean, bias: Int = 0): List<Move>

    /**
     * Read [position] for at most [nodes] nodes and return the search's last
     * state with up to [lines] best moves, or null when the engine did not
     * answer. The game's own level is back in place when this returns.
     */
    suspend fun evaluate(position: Position, lines: Int, nodes: Long): AnalysisSnapshot? = null

    /** YXSTOP: ends the running search, which then reports its best move. */
    suspend fun stop()

    /**
     * Stop whatever search is running and wait until Rapfi reports it has
     * ended. Rapfi drops every other command while it searches, so a board
     * sent before that moment is lost.
     */
    suspend fun awaitIdle() = Unit
}

private val NO_SESSION: StateFlow<Boolean> = kotlinx.coroutines.flow.MutableStateFlow(false)
