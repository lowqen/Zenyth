package dev.gomoku.zenyth.data.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * The engine process started last. A hang-up only closes its pipe, and it still
 * saves its database before it exits (the reaper allows 3 s) — whoever wants to
 * replace that file waits here first.
 */
object LocalEngineProcesses {
    @Volatile private var last: Process? = null

    fun started(p: Process) {
        last = p
    }

    /** Has the last engine gone, waiting up to [ms]? True when none was started. */
    suspend fun awaitExit(ms: Long): Boolean = withContext(Dispatchers.IO) {
        last?.waitFor(ms, TimeUnit.MILLISECONDS) ?: true
    }
}
