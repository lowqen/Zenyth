package dev.gomoku.zenyth.data.library

import dev.gomoku.zenyth.data.engine.LocalEngineInstaller
import dev.gomoku.zenyth.domain.engine.EngineVariant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException

/** Runs one-shot database commands on the file `[url]` in [dir], in a process of its own. Throws when any fails. */
fun interface ZdbRunner {
    suspend fun run(dir: File, url: String, commands: List<String>, timeoutMs: Long)
}

/**
 * The shipped engine as a file converter: it reads both formats, so nothing here
 * has to know ZDB's inside. It starts in [dir] with a config of its own — no
 * weights, a 1 MB table, nothing saved on close — and the plain NEON build, which
 * runs on every arm64 phone.
 */
class EngineZdbRunner(private val installer: LocalEngineInstaller) : ZdbRunner {
    override suspend fun run(dir: File, url: String, commands: List<String>, timeoutMs: Long) {
        File(dir, "config.toml").writeText(config(url))
        val process = ProcessBuilder(installer.binaryFor(EngineVariant.NEON).absolutePath)
            .directory(dir).redirectErrorStream(true).start()
        // Not a child of the caller: a cancelled caller kills the process, which ends the read.
        val output = CoroutineScope(Dispatchers.IO).async {
            process.outputStream.use { it.write((commands + "END").joinToString("\n", postfix = "\n").toByteArray()) }
            val error = process.inputStream.bufferedReader().useLines { lines ->
                var first: String? = null
                for (l in lines) if (first == null && l.startsWith("ERROR")) first = l
                first
            }
            error to process.waitFor()
        }
        try {
            val (error, code) = withTimeoutOrNull(timeoutMs) { output.await() } ?: throw IOException("the converter took too long")
            if (error != null) throw IOException(error)
            if (code != 0) throw IOException("the converter stopped ($code)")
        } finally {
            process.destroyForcibly()
        }
    }

    companion object {
        fun config(url: String) = """
            [general]
            default_tt_size_kb = 1024
            default_thread_num = 1

            [database]
            enable_by_default = false
            type = "yixindb"
            url = "$url"

            [database.yixindb]
            compressed_save = true
            save_on_close = false
            num_backups_on_save = 0
        """.trimIndent() + "\n"
    }
}
