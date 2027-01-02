package dev.gomoku.zenyth.data.library

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/** What is being done to a database before it can be used. */
enum class DbStep {
    /** Into ZDB. */
    CONVERT,

    /** The new file against the old, record by record. */
    VERIFY,

    /** The engine is reading it. */
    LOAD,
}

data class DbWork(val title: String, val step: DbStep, val records: Long? = null)

/** How the last piece of work ended; [seq] tells two alike apart. */
data class DbNews(val seq: Long, val title: String, val ready: Boolean, val message: String? = null)

/**
 * The one place that says what a database is waiting for. Opening a large one
 * takes from seconds to a minute, in three different classes, and the engine
 * answers nothing meanwhile — unsaid, that reads as a fault.
 */
@Singleton
class DbActivity @Inject constructor() {
    private val _work = MutableStateFlow<DbWork?>(null)
    val work: StateFlow<DbWork?> = _work.asStateFlow()

    private val _news = MutableStateFlow<DbNews?>(null)
    val news: StateFlow<DbNews?> = _news.asStateFlow()

    fun at(title: String, step: DbStep, records: Long? = null) {
        _work.value = DbWork(title, step, records)
    }

    fun idle() {
        _work.value = null
    }

    fun ready(title: String) = tell(title, ready = true, message = null)

    /** Something the user has to know: the DB was not opened. */
    fun problem(title: String, message: String) = tell(title, ready = false, message = message)

    private fun tell(title: String, ready: Boolean, message: String?) =
        _news.update { DbNews((it?.seq ?: 0) + 1, title, ready, message) }
}
