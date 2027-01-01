package dev.gomoku.zenyth.domain.engine

import com.google.common.truth.Truth.assertThat
import dev.gomoku.zenyth.core.model.Move
import org.junit.Test

class ResponseParserTest {

    private val coord = CoordMapper()

    @Test
    fun bestMoveIsRowCol() {
        // "row,col" 7,8 -> Move(x=8, y=7)
        val r = ResponseParser.parse("7,8", coord) as EngineResponse.BestMove
        assertThat(r.moves).containsExactly(Move(x = 8, y = 7))
    }

    @Test
    fun bestMoveDoublePair() {
        val r = ResponseParser.parse("7,7 8,8", coord) as EngineResponse.BestMove
        assertThat(r.moves).containsExactly(Move(x = 7, y = 7), Move(x = 8, y = 8)).inOrder()
    }

    @Test
    fun infoBlockTypes() {
        assertThat(ResponseParser.parse("INFO PV 0", coord))
            .isEqualTo(EngineResponse.InfoPvStart(0, "INFO PV 0"))
        assertThat(ResponseParser.parse("INFO PV DONE", coord))
            .isInstanceOf(EngineResponse.InfoPvDone::class.java)
        assertThat((ResponseParser.parse("INFO DEPTH 12-30", coord) as EngineResponse.InfoDepth).depth)
            .isEqualTo(12)
        assertThat((ResponseParser.parse("INFO WINRATE 0.62", coord) as EngineResponse.InfoWinRate).winRate)
            .isWithin(1e-9).of(0.62)
    }

    @Test
    fun runningCountersAreStats() {
        // R4 (P4-1): the engine reports its running totals every 0.5 s of a search.
        assertThat(ResponseParser.parse("INFO TOTALNODES 1234567", coord))
            .isEqualTo(EngineResponse.InfoStat("NODES", 1_234_567, "INFO TOTALNODES 1234567"))
        assertThat(ResponseParser.parse("INFO TOTALTIME 2500", coord))
            .isEqualTo(EngineResponse.InfoStat("TIME", 2_500, "INFO TOTALTIME 2500"))
        assertThat(ResponseParser.parse("INFO SPEED 493827", coord))
            .isEqualTo(EngineResponse.InfoStat("SPEED", 493_827, "INFO SPEED 493827"))
    }

    @Test
    fun evalMateAndCp() {
        assertThat((ResponseParser.parse("INFO EVAL +M5", coord) as EngineResponse.InfoEval).mate).isEqualTo(5)
        assertThat((ResponseParser.parse("INFO EVAL -M3", coord) as EngineResponse.InfoEval).mate).isEqualTo(-3)
        val cp = ResponseParser.parse("INFO EVAL 45", coord) as EngineResponse.InfoEval
        assertThat(cp.mate).isNull()
        assertThat(cp.cp).isEqualTo(45)
    }

    @Test
    fun bestlineIsMoveList() {
        val r = ResponseParser.parse("INFO BESTLINE 7,7 6,8", coord) as EngineResponse.InfoBestline
        assertThat(r.line).containsExactly(Move(x = 7, y = 7), Move(x = 8, y = 6)).inOrder()
    }

    @Test
    fun realtimeAndForbid() {
        val best = ResponseParser.parse("MESSAGE REALTIME BEST 7,7", coord) as EngineResponse.RealtimeBest
        assertThat(best.move).isEqualTo(Move(x = 7, y = 7))

        // "yyxx"* + '.': 0605 -> row 6, col 5 -> Move(5, 6). As Rapfi 0.45.3 prints it, space included.
        val forbid = ResponseParser.parse("FORBID 06050006.", coord) as EngineResponse.Forbid
        assertThat(forbid.cells).containsExactly(Move(x = 5, y = 6), Move(x = 6, y = 0)).inOrder()
        assertThat((ResponseParser.parse("FORBID .", coord) as EngineResponse.Forbid).cells).isEmpty()
    }

    @Test
    fun okErrorMessageAbout() {
        assertThat(ResponseParser.parse("OK", coord)).isInstanceOf(EngineResponse.Ok::class.java)
        assertThat((ResponseParser.parse("ERROR bad cmd", coord) as EngineResponse.Error).text).isEqualTo("bad cmd")
        assertThat((ResponseParser.parse("MESSAGE hi there", coord) as EngineResponse.Message).text).isEqualTo("hi there")
        val about = ResponseParser.parse("""name="Rapfi", version="0.43"""", coord) as EngineResponse.About
        assertThat(about.fields["name"]).isEqualTo("Rapfi")
    }
}
