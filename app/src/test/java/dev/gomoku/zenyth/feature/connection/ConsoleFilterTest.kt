package dev.gomoku.zenyth.feature.connection

import com.google.common.truth.Truth.assertThat
import dev.gomoku.zenyth.core.model.ConsoleLine
import org.junit.Test
import java.util.GregorianCalendar

class ConsoleFilterTest {

    private fun sent(text: String) = ConsoleLine(outbound = true, text = text)
    private fun got(text: String) = ConsoleLine(outbound = false, text = text)

    private val lines = listOf(
        sent("START 15"), got("OK"), got("MESSAGE Depth 2-4 | Eval 14"), got("MESSAGE REALTIME POS 7,7"), got("7,7"),
    )

    @Test
    fun `messages are what the engine said to a person`() {
        assertThat(lines.filter(::isHumanMessage)).containsExactly(lines[2])
        assertThat(isHumanMessage(got("message database x"))).isFalse()
        assertThat(isHumanMessage(sent("MESSAGE Depth 2"))).isFalse()
    }

    @Test
    fun `the filter takes words and a direction`() {
        assertThat(filterConsole(lines, "  ")).isEqualTo(lines)
        assertThat(filterConsole(lines, "depth")).containsExactly(lines[2])
        assertThat(filterConsole(lines, ">")).containsExactly(lines[0])
        assertThat(filterConsole(lines, "< 7,7")).containsExactly(lines[3], lines[4]).inOrder()
        assertThat(filterConsole(lines, "> depth")).isEmpty()
    }

    @Test
    fun `the file marks what was sent`() {
        assertThat(consoleFileText(lines.take(2))).isEqualTo("> START 15\nOK\n")
        assertThat(consoleFileName(GregorianCalendar(2027, 0, 2, 3, 4, 5).time)).isEqualTo("rapfi-console-20270102-030405.log")
    }

    /** A long search writes hundreds of machine lines after one message. */
    @Test
    fun `machine lines do not push the messages out`() {
        var buffer = ConsoleBuffer().plus(got("MESSAGE Load config"))
        repeat(700) { buffer = buffer.plus(got("MESSAGE REALTIME POS $it")) }
        assertThat(buffer.lines).hasSize(500)
        assertThat(buffer.messages).containsExactly(got("MESSAGE Load config"))
    }
}
