package dev.gomoku.zenyth.data.review

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.gomoku.zenyth.core.common.IoDispatcher
import dev.gomoku.zenyth.core.model.GameReport
import dev.gomoku.zenyth.core.model.GradingPreset
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.PositionRecord
import dev.gomoku.zenyth.core.model.ReviewBudget
import dev.gomoku.zenyth.core.model.ReviewCheckpoint
import dev.gomoku.zenyth.core.model.ReviewData
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Where finished reviews and the unfinished one survive the process (Zenyth
 * Web's `reviews` and `queue` tables). Reports used to live in memory only, so
 * minutes of engine time went with the app.
 */
interface ReviewStore {
    /** Every readable review, newest first. */
    suspend fun loadAll(preset: GradingPreset): List<GameReport>
    suspend fun save(report: GameReport)
    suspend fun delete(id: String)

    suspend fun loadCheckpoint(): ReviewCheckpoint?

    /** Null forgets it. */
    suspend fun saveCheckpoint(checkpoint: ReviewCheckpoint?)

    companion object {
        /** Keeps nothing — what the tests and a bare repository use. */
        val NONE: ReviewStore = object : ReviewStore {
            override suspend fun loadAll(preset: GradingPreset) = emptyList<GameReport>()
            override suspend fun save(report: GameReport) = Unit
            override suspend fun delete(id: String) = Unit
            override suspend fun loadCheckpoint(): ReviewCheckpoint? = null
            override suspend fun saveCheckpoint(checkpoint: ReviewCheckpoint?) = Unit
        }
    }
}

/** One position's record on disk; cells are `y * size + x`. */
@Serializable
internal data class SavedRecord(
    val winRate: Double? = null,
    val mate: Int = 0,
    val best: Int? = null,
    val gap: Double? = null,
) {
    fun toRecord(size: Int) = PositionRecord(winRate, mate, best?.let { cellToMove(it, size) }, gap)

    companion object {
        fun of(r: PositionRecord, size: Int) =
            SavedRecord(r.blackWinRate, r.blackMate, r.best?.let { it.y * size + it.x }, r.gap)
    }
}

private fun cellToMove(cell: Int, size: Int) = Move(cell % size, cell / size)

/** A finished review: what the engine said, not the grades — those are recomputed. */
@Serializable
internal data class SavedReview(
    val id: String,
    val title: String,
    val size: Int,
    val moves: List<Int>,
    val records: List<SavedRecord>,
    val seconds: Int,
    val byDepth: Boolean,
    val depth: Int,
    val skipOpening: Boolean,
    val createdAt: Long,
    val ruleName: String,
    val engineLog: List<String> = emptyList(),
) {
    fun toReport(preset: GradingPreset): GameReport = GameReport.of(
        title = title,
        data = ReviewData(moves.map { cellToMove(it, size) }, size, records.map { it.toRecord(size) }),
        budget = ReviewBudget(seconds, byDepth, depth),
        preset = preset,
        skipOpening = skipOpening,
        createdAt = createdAt,
        ruleName = ruleName,
        id = id,
        engineLog = engineLog,
    )

    companion object {
        fun of(r: GameReport) = SavedReview(
            id = r.id, title = r.title, size = r.size,
            moves = r.data.moves.map { it.y * r.size + it.x },
            records = r.data.records.map { SavedRecord.of(it, r.size) },
            seconds = r.budget.seconds, byDepth = r.budget.byDepth, depth = r.budget.depth,
            skipOpening = r.skipOpening, createdAt = r.createdAt, ruleName = r.ruleName,
            engineLog = r.engineLog,
        )
    }
}

@Serializable
internal data class SavedCheckpoint(
    val title: String,
    val size: Int,
    val moves: List<Int>,
    val records: List<SavedRecord>,
    val index: Int,
    val seconds: Int,
    val byDepth: Boolean,
    val depth: Int,
    val skipOpening: Boolean,
    val rule: Int,
    val engineLog: List<String> = emptyList(),
) {
    fun toCheckpoint(): ReviewCheckpoint? = ReviewCheckpoint(
        title = title,
        size = size,
        moves = moves.map { cellToMove(it, size) },
        records = records.map { it.toRecord(size) },
        index = index,
        budget = ReviewBudget(seconds, byDepth, depth),
        skipOpening = skipOpening,
        rule = rule,
        engineLog = engineLog,
    ).takeIf { it.records.size == it.moves.size + 1 && it.index in 1..it.moves.size }

    companion object {
        fun of(c: ReviewCheckpoint) = SavedCheckpoint(
            title = c.title, size = c.size,
            moves = c.moves.map { it.y * c.size + it.x },
            records = c.records.map { SavedRecord.of(it, c.size) },
            index = c.index,
            seconds = c.budget.seconds, byDepth = c.budget.byDepth, depth = c.budget.depth,
            skipOpening = c.skipOpening, rule = c.rule,
            engineLog = c.engineLog,
        )
    }
}

/**
 * One JSON file per review under `files/reviews/`, so a damaged file costs only
 * itself and deleting one rewrites nothing. The checkpoint is a file of its
 * own beside them.
 */
@Singleton
class FileReviewStore(private val dir: File, private val io: CoroutineDispatcher) : ReviewStore {

    @Inject
    constructor(@ApplicationContext context: Context, @IoDispatcher io: CoroutineDispatcher) :
        this(File(context.filesDir, "reviews"), io)

    private val json = Json { ignoreUnknownKeys = true }
    private val checkpointFile get() = File(dir, "checkpoint.json")

    override suspend fun loadAll(preset: GradingPreset): List<GameReport> = withContext(io) {
        dir.listFiles { f -> f.name.startsWith(PREFIX) && f.name.endsWith(".json") }.orEmpty()
            .mapNotNull { f ->
                runCatching { json.decodeFromString(SavedReview.serializer(), f.readText()).toReport(preset) }.getOrNull()
            }
            .sortedByDescending { it.createdAt }
    }

    override suspend fun save(report: GameReport) = withContext(io) {
        write(fileOf(report.id), json.encodeToString(SavedReview.serializer(), SavedReview.of(report)))
    }

    override suspend fun delete(id: String) = withContext(io) {
        fileOf(id).delete()
        Unit
    }

    override suspend fun loadCheckpoint(): ReviewCheckpoint? = withContext(io) {
        runCatching {
            json.decodeFromString(SavedCheckpoint.serializer(), checkpointFile.readText()).toCheckpoint()
        }.getOrNull()
    }

    override suspend fun saveCheckpoint(checkpoint: ReviewCheckpoint?) = withContext(io) {
        if (checkpoint == null) {
            checkpointFile.delete()
        } else {
            write(checkpointFile, json.encodeToString(SavedCheckpoint.serializer(), SavedCheckpoint.of(checkpoint)))
        }
        Unit
    }

    private fun fileOf(id: String) = File(dir, "$PREFIX$id.json")

    /** Beside, then moved: a process killed half way leaves the old file whole. */
    private fun write(file: File, text: String) {
        dir.mkdirs()
        val part = File(dir, "${file.name}.part")
        part.writeText(text)
        if (!part.renameTo(file)) {
            file.writeText(text)
            part.delete()
        }
    }

    private companion object {
        const val PREFIX = "review-"
    }
}
