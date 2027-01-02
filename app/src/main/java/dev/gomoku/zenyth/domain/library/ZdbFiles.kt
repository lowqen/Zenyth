package dev.gomoku.zenyth.domain.library

import dev.gomoku.zenyth.domain.library.yxdb.Lz4
import dev.gomoku.zenyth.domain.library.yxdb.Yxdb
import dev.gomoku.zenyth.domain.library.yxdb.YxdbWriter
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile

/**
 * ZDB — the engine's compact database format (Zenyth-web `core/database/zdbfile.ts`;
 * the engine side is `tools/patches/6d448614/zdb-storage.patch`). The engine picks
 * the format by name: `*.zdb` is ZDB, anything else a yixindb.
 *
 * Only app storage holds ZDB files. Folders keep `.db`, which other programs read.
 */
object ZdbFiles {
    const val EXT = ".zdb"
    private const val MAGIC = "ZDB1"
    private const val YXDB_RECORD_BYTES = 100L
    private const val ZDB_RECORD_BYTES = 16L

    fun isZdb(name: String): Boolean = name.endsWith(EXT, ignoreCase = true)

    /** `<stem>.db` → `<stem>.zdb` and back; null for any other name. */
    fun twinOf(name: String): String? = when {
        isZdb(name) -> name.dropLast(EXT.length) + ".db"
        name.endsWith(".db", ignoreCase = true) -> name.dropLast(3) + EXT
        else -> null
    }

    fun hasMagic(f: File): Boolean = f.isFile && FileInputStream(f).use { hasMagic(it) }

    fun hasMagic(s: InputStream): Boolean {
        val b = ByteArray(MAGIC.length)
        var n = 0
        while (n < b.size) {
            val r = s.read(b, n, b.size - n)
            if (r < 0) break
            n += r
        }
        return n == b.size && String(b, Charsets.US_ASCII) == MAGIC
    }

    /** Records a ZDB says it holds, from its header (magic · version · nodes); null when it is not one. */
    fun zdbRecordCount(f: File): Long? = runCatching {
        if (!hasMagic(f)) return@runCatching null
        RandomAccessFile(f, "r").use { r ->
            r.seek(8)
            Integer.reverseBytes(r.readInt()).toLong() and 0xffffffffL
        }
    }.getOrNull()

    /**
     * What the engine holds for this database once open, in bytes — measured on
     * 8 M and 20 M positions (2027-01-02): 100 a record for a yixindb, 15.5 for a
     * ZDB. Null when the file's head does not say how many it has.
     */
    fun engineBytes(f: File): Long? =
        if (isZdb(f.name)) zdbRecordCount(f)?.let { it * ZDB_RECORD_BYTES } else recordCount(f)?.let { it * YXDB_RECORD_BYTES }

    /** LZ4-framed already? An uncompressed yixindb starts with its record count instead. */
    fun isPacked(f: File): Boolean = f.length() >= 4 &&
        RandomAccessFile(f, "r").use { Integer.reverseBytes(it.readInt()) } == Lz4.MAGIC

    /**
     * [from] again as an LZ4 yixindb. The converter reads the whole file into
     * memory, so an uncompressed 411 MB one is packed first — a stream, a few MB here.
     */
    fun pack(from: File, to: File, isCancelled: () -> Boolean = { false }) {
        val count = recordCount(from) ?: throw IOException("not a yixindb")
        FileOutputStream(to).use { out ->
            val w = YxdbWriter(count, { b, o, l -> out.write(b, o, l) }, compress = true)
            val r = FileInputStream(from).use { s ->
                Yxdb.read(
                    s, from.length(),
                    { buf, ko, kl, vo, vl, _ ->
                        w.recordKV(buf, ko, kl, buf, vo, vl)
                        true
                    },
                    isCancelled = isCancelled,
                )
            }
            if (r.read != count) throw IOException("the file is cut short")
            w.finish()
        }
    }

    /** Records a yixindb says it holds, from its header; null when it is not one. */
    fun recordCount(f: File): Long? = runCatching {
        FileInputStream(f).use { s -> Yxdb.read(s, f.length(), { _, _, _, _, _, _ -> false }).count }
    }.getOrNull()?.takeIf { it >= 0 }

    /**
     * Do two yixindbs hold the same records? Byte for byte first — what the
     * engine wrote comes back identical. Otherwise by a sum over the records, so
     * another program's order does not matter; the metadata record is left out
     * (each writer has its own). Both must read whole.
     */
    fun sameRecords(a: File, b: File, isCancelled: () -> Boolean = { false }): Boolean =
        sameBytes(a, b) || Digest.of(a, isCancelled).let { it != null && it == Digest.of(b, isCancelled) }

    /** [sameRecords]'s sum on its own, to take one file's while the other is still being written. */
    fun digest(f: File, isCancelled: () -> Boolean = { false }): Any? = Digest.of(f, isCancelled)

    fun sameBytes(a: File, b: File): Boolean {
        if (a.length() != b.length()) return false
        FileInputStream(a).use { x ->
            FileInputStream(b).use { y ->
                val p = ByteArray(1 shl 16)
                val q = ByteArray(1 shl 16)
                while (true) {
                    val n = fill(x, p)
                    if (n != fill(y, q)) return false
                    for (i in 0 until n) if (p[i] != q[i]) return false
                    if (n < p.size) return true
                }
            }
        }
    }

    private fun fill(s: InputStream, b: ByteArray): Int {
        var n = 0
        while (n < b.size) {
            val r = s.read(b, n, b.size - n)
            if (r < 0) break
            n += r
        }
        return n
    }

    private data class Digest(val records: Long, val sum1: Long, val sum2: Long) {
        companion object {
            fun of(f: File, isCancelled: () -> Boolean): Digest? {
                var n = 0L
                var s1 = 0L
                var s2 = 0L
                val r = FileInputStream(f).use { s ->
                    Yxdb.read(
                        s, f.length(),
                        { buf, ko, kl, vo, vl, _ ->
                            if (!Yxdb.isMetaKey(buf, ko, kl)) {
                                // The key's length goes in too, so bytes cannot move between key and value.
                                var h = FNV_BASIS xor kl.toLong()
                                for (i in ko until ko + kl) h = (h xor (buf[i].toLong() and 0xff)) * FNV_PRIME
                                for (i in vo until vo + vl) h = (h xor (buf[i].toLong() and 0xff)) * FNV_PRIME
                                n++
                                s1 += mix(h)
                                s2 += mix(h xor SECOND)
                            }
                            true
                        },
                        verify = true,
                        isCancelled = isCancelled,
                    )
                }
                return if (r.count >= 0 && r.read == r.count) Digest(n, s1, s2) else null
            }

            /** splitmix64's finaliser. */
            private fun mix(x: Long): Long {
                var z = x
                z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
                z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
                return z xor (z ushr 31)
            }

            private const val FNV_BASIS = -0x340d631b7bdddcdbL
            private const val FNV_PRIME = 0x100000001b3L
            private const val SECOND = 0x5bd1e9955bd1e995L
        }
    }
}
