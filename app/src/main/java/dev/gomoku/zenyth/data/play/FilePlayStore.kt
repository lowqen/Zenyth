package dev.gomoku.zenyth.data.play

import dev.gomoku.zenyth.domain.play.PLAY_SIZE
import dev.gomoku.zenyth.domain.play.PlayGame
import dev.gomoku.zenyth.domain.play.PlayOpening
import dev.gomoku.zenyth.domain.play.PlayRecord
import dev.gomoku.zenyth.domain.play.PlaySetup
import dev.gomoku.zenyth.domain.play.PlayStore
import dev.gomoku.zenyth.domain.play.ReferenceState
import dev.gomoku.zenyth.domain.play.SavedPlay
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * `setup.json`, `game.json` (only while there is a game) and `records.jsonl`, one
 * finished game a line: appending never rewrites older results, and a damaged line costs
 * only itself. `reference.json` is for the reference games. The lock keeps writes in the order they were asked for.
 */
class FilePlayStore(private val dir: File, private val io: CoroutineDispatcher) : PlayStore {
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()
    private val setupFile = File(dir, "setup.json")
    private val gameFile = File(dir, "game.json")
    private val recordsFile = File(dir, "records.jsonl")
    private val referenceFile = File(dir, "reference.json")

    override suspend fun load(): SavedPlay = onDisk {
        val setup = runCatching { json.decodeFromString<PlaySetup>(setupFile.readText()) }.getOrNull() ?: PlaySetup()
        if (!gameFile.isFile) return@onDisk SavedPlay(setup)
        val game = runCatching { json.decodeFromString<PlayGame>(gameFile.readText()) }.getOrNull()
            ?.takeIf { it.cells.soundLine() && it.soundOpening() }
        SavedPlay(setup, game, damaged = game == null)
    }

    override suspend fun save(setup: PlaySetup, game: PlayGame?) = onDisk {
        // A full disk must not end the game on screen; the next move tries again.
        runCatching {
            replace(setupFile, json.encodeToString(setup))
            if (game == null) gameFile.delete() else replace(gameFile, json.encodeToString(game))
        }
        Unit
    }

    override suspend fun records(): List<PlayRecord> = onDisk {
        if (!recordsFile.isFile) return@onDisk emptyList()
        recordsFile.readLines().mapNotNull { line ->
            try {
                json.decodeFromString<PlayRecord>(line).takeIf { it.cells.soundLine() }
            } catch (_: SerializationException) {
                null
            }
        }.sortedBy { it.date }
    }

    override suspend fun append(record: PlayRecord): Boolean = onDisk {
        try {
            dir.mkdirs()
            // A line cut short by a killed process must not swallow this one.
            val lead = if (recordsFile.length() > 0 && !recordsFile.endsWithNewline()) "\n" else ""
            recordsFile.appendText(lead + json.encodeToString(record) + "\n")
            true
        } catch (_: IOException) {
            false
        }
    }

    override suspend fun addAll(records: List<PlayRecord>): Boolean = onDisk {
        try {
            val old = if (recordsFile.isFile) recordsFile.readText() else ""
            val lead = if (old.isEmpty() || old.endsWith("\n")) "" else "\n"
            replace(recordsFile, old + lead + records.joinToString("") { json.encodeToString(it) + "\n" })
            true
        } catch (_: IOException) {
            false
        }
    }

    override suspend fun reference(): ReferenceState = onDisk {
        runCatching { json.decodeFromString<ReferenceState>(referenceFile.readText()) }.getOrNull()
            ?.takeIf { it.round >= 0 && it.profile?.valid != false } ?: ReferenceState()
    }

    override suspend fun saveReference(state: ReferenceState) = onDisk {
        runCatching { replace(referenceFile, json.encodeToString(state)) }
        Unit
    }

    private suspend fun <T> onDisk(block: () -> T): T = lock.withLock { withContext(io) { block() } }

    private fun File.endsWithNewline(): Boolean =
        java.io.RandomAccessFile(this, "r").use { it.seek(it.length() - 1); it.read() == '\n'.code }

    private fun List<Int>.soundLine() = all { it in 0 until PLAY_SIZE * PLAY_SIZE } && distinct().size == size

    private fun PlayGame.soundOpening() =
        (setup.opening == PlayOpening.TARAGUCHI10) == (t10 != null) && t10?.offers.orEmpty().soundLine()

    /** Beside, then moved: a process killed half way leaves the old file whole. */
    private fun replace(file: File, text: String) {
        dir.mkdirs()
        val part = File(dir, "${file.name}.part")
        part.writeText(text)
        if (!part.renameTo(file)) throw IOException("cannot replace ${file.name}")
    }
}
