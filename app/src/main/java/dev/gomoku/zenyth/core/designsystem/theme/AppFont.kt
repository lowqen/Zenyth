package dev.gomoku.zenyth.core.designsystem.theme

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import dev.gomoku.zenyth.data.prefs.UiPrefs
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer

/**
 * The face the app's text is set in: the user's own file, the phone's font, or
 * ours ([BundledSans]) — in that order. The board's numbers and the covers'
 * names keep the faces they were drawn for.
 *
 * Snapshot state, so every style that reads [family] in a composition changes
 * with it.
 */
object AppFont {
    var family: FontFamily by mutableStateOf(BundledSans)
        private set

    /** Sets [family] from the prefs. A file that no longer loads falls through to the next. */
    fun apply(context: Context, prefs: UiPrefs) {
        family = customFile(context, prefs)?.let(::familyOf)
            ?: if (prefs.fontSystem.value) FontFamily.Default else BundledSans
    }

    private fun customFile(context: Context, prefs: UiPrefs): File? =
        prefs.fontFile.value.takeIf { it.isNotEmpty() }
            ?.let { File(folder(context), File(it).name) }
            ?.takeIf { it.isFile && loads(it) }

    /** Compose throws on a file it cannot read, in the middle of a frame: ask Android first. */
    private fun loads(file: File): Boolean = runCatching { Typeface.Builder(file).build() }.getOrNull() != null

    private var built: Pair<String, FontFamily>? = null

    @OptIn(ExperimentalTextApi::class)
    private fun familyOf(file: File): FontFamily {
        built?.let { (path, made) -> if (path == file.path) return made }
        // A file with a weight axis is set to each weight; one without is
        // declared Regular alone, and Compose thickens it for the bold titles.
        val variable = file.name.endsWith(WEIGHTS)
        val made = if (variable) {
            FontFamily(
                listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold, FontWeight.ExtraBold).map {
                    Font(file, it, variationSettings = FontVariation.Settings(FontVariation.weight(it.weight)))
                },
            )
        } else {
            FontFamily(Font(file))
        }
        built = file.path to made
        return made
    }

    enum class ImportError { TOO_LARGE, NOT_A_FONT, UNREADABLE }

    /** Copies the picked file in, checks it, and puts it to use. Blocking: call off the main thread. */
    fun store(context: Context, uri: Uri, prefs: UiPrefs): ImportError? {
        val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use(::readCapped) }.getOrNull()
            ?: return ImportError.UNREADABLE
        if (bytes.size > MAX_BYTES) return ImportError.TOO_LARGE
        if (!FontFile.looksLikeFont(bytes)) return ImportError.NOT_A_FONT
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()
        val dir = folder(context).apply { mkdirs() }
        val file = File(dir, "font-${System.currentTimeMillis()}" + if (FontFile.hasWeights(bytes)) WEIGHTS else ".ttf")
        val kept = runCatching { file.writeBytes(bytes) }.isSuccess
        if (!kept || !loads(file)) {
            file.delete()
            return if (kept) ImportError.NOT_A_FONT else ImportError.UNREADABLE
        }
        dir.listFiles()?.forEach { if (it != file) it.delete() }
        prefs.fontName.set(name?.substringBeforeLast('.')?.take(60).orEmpty())
        prefs.fontFile.set(file.name)
        return null
    }

    fun remove(context: Context, prefs: UiPrefs) {
        prefs.fontFile.set("")
        prefs.fontName.set("")
        folder(context).listFiles()?.forEach { it.delete() }
    }

    private fun folder(context: Context) = File(context.filesDir, "fonts")

    /** One byte past the limit at most: a picked file can be of any size. */
    private fun readCapped(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (out.size() <= MAX_BYTES) {
            val n = input.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    /** How a stored file says it has a weight axis, so a launch need not read it. */
    private const val WEIGHTS = "-wght.ttf"

    const val MAX_BYTES = 10 * 1024 * 1024
}

/** What a TTF/OTF says about itself in its table directory. */
internal object FontFile {
    fun looksLikeFont(bytes: ByteArray): Boolean {
        val tables = tables(bytes) ?: return false
        return "cmap" in tables && "head" in tables && ("glyf" in tables || "CFF " in tables || "CFF2" in tables)
    }

    /** Whether it is a variable font with a `wght` axis. */
    fun hasWeights(bytes: ByteArray): Boolean = runCatching {
        val at = tables(bytes)?.get("fvar") ?: return false
        val buffer = ByteBuffer.wrap(bytes)
        val axes = at + (buffer.getShort(at + 4).toInt() and 0xFFFF)
        val count = buffer.getShort(at + 8).toInt() and 0xFFFF
        val size = buffer.getShort(at + 10).toInt() and 0xFFFF
        (0 until count).any { tag(bytes, axes + it * size) == "wght" }
    }.getOrDefault(false)

    /** Table tags and where each begins, or null when this is not a single font. */
    private fun tables(bytes: ByteArray): Map<String, Int>? {
        if (bytes.size < 12) return null
        val buffer = ByteBuffer.wrap(bytes)
        if (buffer.getInt(0) != 0x00010000 && tag(bytes, 0) !in listOf("OTTO", "true")) return null
        val count = buffer.getShort(4).toInt() and 0xFFFF
        if (12 + count * 16 > bytes.size) return null
        return (0 until count).associate { i ->
            val entry = 12 + i * 16
            val offset = buffer.getInt(entry + 8)
            val length = buffer.getInt(entry + 12)
            if (offset < 0 || length < 0 || offset.toLong() + length > bytes.size) return null
            tag(bytes, entry) to offset
        }
    }

    private fun tag(bytes: ByteArray, at: Int) = String(bytes, at, 4, Charsets.ISO_8859_1)
}
