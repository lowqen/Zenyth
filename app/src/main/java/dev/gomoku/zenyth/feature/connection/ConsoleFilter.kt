package dev.gomoku.zenyth.feature.connection

import dev.gomoku.zenyth.core.model.ConsoleLine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/*
 * The console's views, filter and file, as Zenyth Web has them
 * (`consoleMessages.ts`, `consoleInput.ts`).
 */

private val message = Regex("""^MESSAGE\s+""", RegexOption.IGNORE_CASE)

/** `MESSAGE` lines the app itself reads: overlays, database answers, abilities, opening talks. */
private val machine = Regex("""^MESSAGE\s+(REALTIME|DATABASE|INFO|SWAP2|SOOSORV)\b""", RegexOption.IGNORE_CASE)

/** Whether the engine said this to a person. */
internal fun isHumanMessage(line: ConsoleLine): Boolean =
    !line.outbound && message.containsMatchIn(line.text) && !machine.containsMatchIn(line.text)

/** Lines holding [query], any case. A leading `>` keeps only what was sent, `<` only what came back. */
internal fun filterConsole(lines: List<ConsoleLine>, query: String): List<ConsoleLine> {
    val q = query.trim()
    if (q.isEmpty()) return lines
    val outbound = when (q.first()) {
        '>' -> true
        '<' -> false
        else -> null
    }
    val needle = if (outbound == null) q else q.drop(1).trim()
    return lines.filter { (outbound == null || it.outbound == outbound) && it.text.contains(needle, ignoreCase = true) }
}

/** The lines as a file: what was sent is headed `> `. */
internal fun consoleFileText(lines: List<ConsoleLine>): String =
    lines.joinToString("") { (if (it.outbound) "> " else "") + it.text + "\n" }

/** `rapfi-console-YYYYMMDD-hhmmss.log`. */
internal fun consoleFileName(at: Date = Date()): String =
    "rapfi-console-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(at)}.log"
