package dev.gomoku.zenyth.data.engine

import dev.gomoku.zenyth.domain.engine.EngineVariantSelector
import okio.buffer
import okio.sink
import okio.source

/** Starts the bundled engine in the bots' own folder (see [LocalEngineInstaller.prepareForBots]). */
class BotEngineTransport(private val installer: LocalEngineInstaller) : EngineTransport {
    override val label: String get() = "bots"

    override suspend fun open(): EngineChannel {
        val variant = installer.variant()
        val dir = installer.prepareForBots(variant)
        val process = ProcessBuilder(listOf(installer.binaryFor(variant).absolutePath))
            .directory(dir)
            .redirectErrorStream(true)
            .start()
        // As in LocalEngineTransport: an illegal instruction means this phone needs the NEON build.
        Thread({
            val code = runCatching { process.waitFor() }.getOrNull() ?: return@Thread
            if (EngineVariantSelector.isIllegalInstruction(variant, code)) installer.markDotprodFailed(code)
        }, "bot-engine-exit-watch").apply { isDaemon = true }.start()
        // Nothing to save: this engine holds no database.
        return EngineChannel(process.inputStream.source().buffer(), process.outputStream.sink().buffer()) {
            process.destroyForcibly()
        }
    }
}
