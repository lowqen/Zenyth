package dev.gomoku.zenyth.domain.library

import dev.gomoku.zenyth.domain.library.yxdb.Yxdb
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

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

    fun isZdb(name: String): Boolean = name.endsWith(EXT, ignoreCase = true)

    /** `<stem>.db` → `<stem>.zdb` and back; null for any other name. */
    fun twinOf(name: String): String? = when {
        isZdb(name) -> name.dropLast(EXT.length) + ".db"
        name.endsWith(".db", ignoreCase = true) -> name.dropLast(3) + EXT
        else -> null
    }

    fun hasMagic(f: File): Boolean = f.isFile && FileInputStream(f).use { s ->
        val b = ByteArray(MAGIC.length)
        var n = 0
        while (n < b.size) {
            val r = s.read(b, n, b.size - n)
            if (r < 0) break
            n += r
        }
        n == b.size && String(b, Charsets.US_ASCII) == MAGIC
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

    private fun sameBytes(a: File, b: File): Boolean {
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
