package dev.gomoku.zenyth.data.library

import android.app.Application
import com.google.common.truth.Truth.assertThat
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.data.library.job.JobControl
import dev.gomoku.zenyth.data.library.job.JobIo
import dev.gomoku.zenyth.data.library.job.JobOutcome
import dev.gomoku.zenyth.data.library.job.LibraryJobRunner
import dev.gomoku.zenyth.data.library.job.SplitOutSpec
import dev.gomoku.zenyth.domain.library.LibraryCover
import dev.gomoku.zenyth.domain.library.LibraryEntries
import dev.gomoku.zenyth.domain.library.LibraryEntry
import dev.gomoku.zenyth.domain.library.LibraryManifest
import dev.gomoku.zenyth.domain.library.ZdbFiles
import dev.gomoku.zenyth.domain.library.yxdb.MergePolicy
import dev.gomoku.zenyth.domain.library.yxdb.SplitBuckets
import dev.gomoku.zenyth.domain.library.yxdb.SplitCriterion
import dev.gomoku.zenyth.domain.library.yxdb.SplitPlan
import dev.gomoku.zenyth.domain.library.yxdb.Yxdb
import dev.gomoku.zenyth.domain.library.yxdb.YxdbInput
import dev.gomoku.zenyth.domain.library.yxdb.YxdbKey
import dev.gomoku.zenyth.domain.library.yxdb.YxdbWriter
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream

/**
 * App-storage databases as ZDB ([ZdbStore]) over a stand-in for the engine: its
 * «ZDB» is the magic and then the yixindb it was given. Robolectric only for
 * `android.util.Log`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ZdbStoreTest {

    @get:Rule val tmp = TemporaryFolder()

    private val magic = "ZDB1".toByteArray()

    /** Converts and exports as the engine does; [export] and [during] spoil it. */
    private inner class FakeEngine : ZdbRunner {
        var runs = 0
        var export: (ByteArray) -> ByteArray = { it }
        var during: () -> Unit = {}

        override suspend fun run(dir: File, url: String, commands: List<String>, timeoutMs: Long) {
            runs++
            during()
            val f = File(dir, url)
            if (commands.any { it == "YXCOMPACTDATABASE" }) {
                val old = f.readBytes()
                check(f.renameTo(File(f.path + ".yixindb")))
                f.writeBytes(magic + old)
            }
            commands.firstOrNull { it.startsWith("YXEXPORTDATABASE\n") }?.let { c ->
                check(ZdbFiles.hasMagic(f))
                File(dir, c.substringAfter('\n')).writeBytes(export(f.readBytes().drop(magic.size).toByteArray()))
            }
        }
    }

    private val app by lazy { AppDirSource(tmp.newFolder("library")) }
    private val engine = FakeEngine()
    private var memory = Long.MAX_VALUE
    private val zdb by lazy { ZdbStore(app, engine, { memory }) }

    private fun key(moves: List<Move>) = YxdbKey.keyOfMoves(Yxdb.RULE_RENJU, 15, moves)

    private fun value(label: Char?): ByteArray = ByteArray(5).also {
        if (label != null) it[0] = label.code.toByte()
        it[3] = 3
    }

    private fun prefixes(line: List<Move>, last: Char?) =
        (1..line.size).map { n -> key(line.take(n)) to value(if (n == line.size) last else null) }

    private fun db(recs: List<Pair<ByteArray, ByteArray>>, sort: Boolean = true): ByteArray {
        val distinct = recs.distinctBy { YxdbKey.toHex(it.first) }
        val list = if (sort) distinct.sortedWith { a, b -> Yxdb.compareKeys(a.first, 0, a.first.size, b.first, 0, b.first.size) } else distinct
        val all = listOf(Yxdb.metaRecord()) + list
        val out = ByteArrayOutputStream()
        val w = YxdbWriter(all.size.toLong(), { b, o, l -> out.write(b, o, l) }, compress = true, blockKB = 64)
        for ((k, v) in all) w.recordKV(k, 0, k.size, v, 0, v.size)
        w.finish()
        return out.toByteArray()
    }

    private val lineA = listOf(Move(7, 7), Move(8, 6), Move(9, 7), Move(6, 8))
    private val lineB = listOf(Move(7, 7), Move(8, 6), Move(9, 7), Move(10, 6))
    private val recsA = prefixes(lineA, 'W')
    private val recsB = prefixes(lineB, 'L')
    private val dbA by lazy { db(recsA) }
    private val dbB by lazy { db(recsB) }

    private val stats = JsonObject(mapOf("records" to JsonPrimitive(4)))

    private suspend fun entry(title: String, bytes: ByteArray): LibraryEntry {
        val id = LibraryEntries.newId()
        val name = AppDirSource.fileNameOf(id)
        app.fileOf(name).writeBytes(bytes)
        val e = LibraryEntries.newEntry(title, name, now = 1)
            .copy(id = id, fingerprint = app.fingerprint(name), statsJson = stats)
        val m = app.readManifest()
        app.writeManifest(LibraryManifest(m.entries + e))
        return e
    }

    private fun names() = app.dir.list()!!.filter { !it.startsWith(".") && it != LibraryEntries.MANIFEST_FILE }.sorted()

    /** [recsA] as an uncompressed yixindb. */
    private fun plainA(): ByteArray {
        val all = listOf(Yxdb.metaRecord()) + recsA
        val out = ByteArrayOutputStream()
        val w = YxdbWriter(all.size.toLong(), { b, o, l -> out.write(b, o, l) }, compress = false)
        for ((k, v) in all) w.recordKV(k, 0, k.size, v, 0, v.size)
        w.finish()
        return out.toByteArray()
    }

    /** The same file with a header that claims [records]. */
    private fun claims(name: String, records: Int) = File(tmp.root, name).apply {
        writeBytes(plainA().also { b -> for (i in 0..3) b[i] = (records shr (8 * i)).toByte() })
    }

    @Test
    fun `a try that never ended is given two more, across starts`() = runBlocking<Unit> {
        val e = entry("A", dbA)
        repeat(3) { n ->
            engine.during = { throw java.io.IOException("killed") }
            assertThat(ZdbStore(app, engine, { memory }).upgrade(e)).isEqualTo(e)
            assertThat(engine.runs).isEqualTo(n + 1)
        }
        engine.during = {}
        assertThat(ZdbStore(app, engine, { memory }).upgrade(e)).isEqualTo(e)
        assertThat(engine.runs).isEqualTo(3)
        assertThat(zdb.isPending(e)).isFalse()
    }

    @Test
    fun `packing keeps every record`() = runBlocking<Unit> {
        val plain = File(tmp.root, "plain.db").apply { writeBytes(plainA()) }
        val packed = File(tmp.root, "packed.db")
        assertThat(ZdbFiles.isPacked(plain)).isFalse()
        ZdbFiles.pack(plain, packed)
        assertThat(ZdbFiles.isPacked(packed)).isTrue()
        assertThat(ZdbFiles.sameRecords(plain, packed)).isTrue()
    }

    @Test
    fun `a yixindb too large for the free memory is turned down, a ZDB of as many is not`() {
        val big = claims("big.db", 8_000_000)
        val zdbFile = File(tmp.root, "big.zdb").apply {
            writeBytes(magic + byteArrayOf(1, 0, 0, 0) + big.readBytes().take(4) + ByteArray(48))
        }
        assertThat(ZdbFiles.zdbRecordCount(zdbFile)).isEqualTo(8_000_000)
        memory = 500_000_000
        assertThat(zdb.hasRoomFor(big)).isFalse()
        assertThat(zdb.hasRoomFor(zdbFile)).isTrue()
        memory = 0
        assertThat(zdb.hasRoomFor(claims("small.db", 100_000))).isTrue()
    }

    @Test
    fun `a start leaves out a database there is no room for, and keeps it in the library`() = runBlocking<Unit> {
        val small = entry("작은 DB", dbA)
        val big = entry("큰 DB", dbB)
        val left = ArrayList<String>()
        val bigFile = app.fileOf(big.file)
        val store = AttachedDbStore(app, tmp.newFolder("engine2"), hasRoom = { it != bigFile }, onLeftOut = { left += it })
        store.setAttached(AttachedDb(big.id, app.id, bigFile.absolutePath))

        assertThat(store.bootPath()).isEqualTo(app.fileOf(small.file).absolutePath)
        assertThat(store.attached()!!.entryId).isEqualTo(small.id)
        assertThat(left).containsExactly("큰 DB")
        assertThat(app.readManifest().entries.map { it.id }).containsExactly(small.id, big.id)
    }

    @Test
    fun `the bundled database goes in once and stays deleted`() = runBlocking<Unit> {
        val none = DefaultDb(app, { throw java.io.FileNotFoundException() })
        assertThat(none.install("기본 DB")).isFalse()
        val bundled = DefaultDb(app, { (magic + dbA).inputStream() })
        assertThat(bundled.install("기본 DB")).isTrue()
        val e = app.readManifest().entries.single()
        assertThat(e.title).isEqualTo("기본 DB")
        assertThat(app.fileOf(e.file).readBytes()).isEqualTo(magic + dbA)
        app.writeManifest(LibraryManifest(emptyList()))
        app.fileOf(e.file).delete()
        assertThat(bundled.install("기본 DB")).isFalse()
        assertThat(app.readManifest().entries).isEmpty()
    }

    // ── converting ─────────────────────────────────────────────────────

    @Test
    fun `an entry becomes a ZDB — stats stay, the old file and its backups go`() = runBlocking<Unit> {
        val e = entry("A", dbA)
        File(app.dir, "${e.id}.db.journal").writeBytes(ByteArray(32)) // a header, no saves
        File(app.dir, "${e.id}_bak1.db").writeText("backup")

        val up = zdb.upgrade(e)

        assertThat(up.file).isEqualTo("${e.id}.zdb")
        assertThat(names()).containsExactly("${e.id}.zdb")
        assertThat(app.fileOf(up.file).readBytes()).isEqualTo(magic + dbA)
        val saved = app.readManifest().entries.single()
        assertThat(saved.file).isEqualTo(up.file)
        assertThat(saved.statsJson).isEqualTo(stats)
        assertThat(saved.fingerprint!!.sameFile(app.fingerprint(up.file)!!)).isTrue()
        // already one: nothing runs again
        val runs = engine.runs
        assertThat(zdb.upgrade(up)).isEqualTo(up)
        assertThat(engine.runs).isEqualTo(runs)
        // the next sync knows it for the same entry
        assertThat(LibrarySync.sync(app).map { it.id to it.file }).containsExactly(e.id to up.file)
    }

    @Test
    fun `another program's record order is no difference, a lost record is`() = runBlocking<Unit> {
        val a = entry("A", db(recsA.reversed(), sort = false))
        engine.export = { dbA }
        assertThat(zdb.upgrade(a).file).endsWith(".zdb")

        val b = entry("B", dbB)
        engine.export = { db(recsB.drop(1)) }
        assertThat(zdb.upgrade(b)).isEqualTo(b)
        assertThat(app.fileOf(b.file).readBytes()).isEqualTo(dbB)
        assertThat(app.fileOf("${b.id}.zdb").exists()).isFalse()
        // not tried again, by the next run of the app either
        val runs = engine.runs
        engine.export = { it }
        assertThat(ZdbStore(app, engine, { memory }).upgrade(b)).isEqualTo(b)
        assertThat(engine.runs).isEqualTo(runs)
    }

    @Test
    fun `a file saved meanwhile is kept, and converted the next time`() = runBlocking<Unit> {
        val e = entry("A", dbA)
        engine.during = { app.fileOf(e.file).writeBytes(dbB) }
        assertThat(zdb.upgrade(e)).isEqualTo(e)
        assertThat(names()).containsExactly(e.file)
        assertThat(app.fileOf(e.file).readBytes()).isEqualTo(dbB)

        engine.during = {}
        assertThat(zdb.upgrade(e).file).endsWith(".zdb")
        assertThat(app.fileOf("${e.id}.zdb").readBytes()).isEqualTo(magic + dbB)
    }

    @Test
    fun `saves in the journal, too little memory or a file just written leave it alone`() = runBlocking<Unit> {
        val e = entry("A", dbA)
        val journal = File(app.dir, "${e.id}.db.journal").apply { writeBytes(ByteArray(33)) }
        assertThat(zdb.upgrade(e)).isEqualTo(e)
        journal.delete()
        memory = 1 shl 20
        assertThat(zdb.upgrade(e)).isEqualTo(e)
        memory = Long.MAX_VALUE
        assertThat(zdb.upgrade(e, quietMs = 60_000)).isEqualTo(e)
        assertThat(engine.runs).isEqualTo(0)
        app.fileOf(e.file).setLastModified(1_600_000_000_000)
        assertThat(zdb.upgrade(e, quietMs = 60_000).file).endsWith(".zdb")
    }

    @Test
    fun `a conversion cut short keeps the file the sidecar names`() = runBlocking<Unit> {
        val before = entry("before", dbA)   // the sidecar was not written yet
        app.fileOf("${before.id}.zdb").writeText("ZDB1")
        val after = entry("after", dbB)     // it was: only the old file is left over
        app.fileOf("${after.id}.zdb").writeBytes(magic + dbB)
        val m = app.readManifest()
        app.writeManifest(LibraryManifest(m.entries.map { if (it.id == after.id) it.copy(file = "${after.id}.zdb") else it }))

        val rows = LibrarySync.sync(app)

        assertThat(rows.map { it.title }).containsExactly("before", "after")
        assertThat(names()).containsExactly("${before.id}.db", "${after.id}.zdb")
    }

    // ── attaching ──────────────────────────────────────────────────────

    @Test
    fun `the engine boots on the converted file, whatever path was stored`() = runBlocking<Unit> {
        val e = entry("A", dbA)
        File(app.dir, ".migrated").writeText("")
        val store = AttachedDbStore(app, tmp.newFolder("engine"), upgrade = { zdb.upgrade(it) })
        val old = AttachedDb(e.id, app.id, app.fileOf(e.file).absolutePath)
        store.setAttached(old)

        val path = store.bootPath("내 DB")
        assertThat(path).isEqualTo(app.fileOf("${e.id}.zdb").absolutePath)
        assertThat(store.attached()!!.path).isEqualTo(path)

        store.setAttached(old) // cut before the attachment was written
        assertThat(store.bootPath("내 DB")).isEqualTo(path)
    }

    // ── reading back ───────────────────────────────────────────────────

    private inner class LocalRunner : LibraryOpRunner {
        override suspend fun run(job: dev.gomoku.zenyth.data.library.job.LibraryJob, inputs: List<OpFile>, outputs: List<StagedFile>): JobOutcome {
            val io = object : JobIo {
                override fun input(i: Int): YxdbInput = inputs[i].let { f -> YxdbInput(f.size) { runBlocking { f.source.openRead(f.name)!! } } }
                override fun output(i: Int): OutputStream = outputs[i].openOutput()
                override fun verify(i: Int): YxdbInput = YxdbInput.of(outputs[i].openInput().use { it.readBytes() })
                override val spillDir: File = tmp.newFolder()
            }
            return JobOutcome.Done(LibraryJobRunner(io, JobControl()).run(job))
        }
    }

    private val ops by lazy { LibraryOps(LocalRunner(), { null }, unpack = zdb::unpack) }

    private fun <T> done(r: OpResult<T>): T {
        assertThat(r).isInstanceOf(OpResult.Done::class.java)
        return (r as OpResult.Done<T>).value
    }

    private fun records(bytes: ByteArray) = Yxdb.read(bytes.inputStream(), 0, { _, _, _, _, _, _ -> true }, verify = true).count

    @Test
    fun `a merge reads ZDB entries and leaves nothing unpacked behind`() = runBlocking<Unit> {
        val a = zdb.upgrade(entry("a", dbA))
        val b = entry("b", dbB)

        val prep = done(ops.previewMerge(listOf(OpInput(app, a), OpInput(app, b)), MergePolicy.BASE, joinComments = false))
        val made = done(ops.commitMerge(prep, "a + b", a.cover, app, listOf(a, b)))

        assertThat(made.file).isEqualTo("${made.id}.db")
        assertThat(records(app.fileOf(made.file).readBytes())).isEqualTo(records(db(recsA + recsB)))
        assertThat(File(app.dir, ".zdb-work").list().orEmpty()).isEmpty()
    }

    @Test
    fun `moving out of a ZDB entry leaves the rest as a yixindb under its id`() = runBlocking<Unit> {
        val e = zdb.upgrade(entry("a", db(recsA + recsB)))
        val prep = done(ops.previewSplit(OpInput(app, e), null, Long.MAX_VALUE))
        val spec = SplitOutSpec(names = listOf(SplitBuckets.SOLVED), count = prep.counts.solved)
        val plan = SplitPlan(SplitCriterion.SOLVED, listOf(spec.toOutput()), rest = prep.counts.total - spec.count)
        val out = done(
            ops.commitSplit(
                prep, plan, listOf(SplitResultSpec(spec, "풀린 국면", LibraryCover(LibraryCover.AUTO, seed = 1))),
                move = true, taken = listOf(e), maxIndexBytes = Long.MAX_VALUE, attachedId = null,
            ),
        )

        assertThat(out.replaced!!.file).isEqualTo("${e.id}.db")
        assertThat(app.fileOf(out.replaced!!.file).isFile).isTrue()
        assertThat(app.fileOf(e.file).exists()).isFalse()
        // the original waits in the trash as the ZDB it was
        assertThat(out.backup!!.file).isEqualTo("${out.backup!!.id}.zdb")
        app.restore(out.backup!!.trashFile!!, out.backup!!.file)
        assertThat(ZdbFiles.hasMagic(app.fileOf(out.backup!!.file))).isTrue()
    }

    @Test
    fun `a copy to a folder is a yixindb`() = runBlocking<Unit> {
        val e = zdb.upgrade(entry("화월 연구", dbA))
        val tree = FakeDocTree()
        val folder = TreeSource("saf-1", SourceKind.SAF, "연구DB", tree, verifier = ReplaceVerifier { _, _ -> true })

        val r = zdb.unpack(app, e.file)!!.use { LibraryTransfer.transfer(e, app, folder, emptyList(), move = false, unpacked = it) }

        assertThat(r.entry.file).isEqualTo("화월 연구.db")
        assertThat(tree.bytes("화월 연구.db")).isEqualTo(dbA)
        assertThat(r.entry.statsJson).isEqualTo(stats)
        assertThat(zdb.unpack(folder, "화월 연구.db")).isNull()
        assertThat(app.fileOf(e.file).isFile).isTrue()
    }
}
