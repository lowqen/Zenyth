package dev.gomoku.zenyth.feature.board

import com.google.common.truth.Truth.assertThat
import dev.gomoku.zenyth.core.model.Move
import org.junit.Test

class LinkBackupTest {

    @Test
    fun `a backup comes back whole, whatever its title holds`() {
        val backup = LinkBackup(listOf(Move(7, 7), Move(0, 14), Move(14, 0)), 15, "«내 DB» | 이 국면")
        assertThat(LinkBackup.decode(backup.encode())).isEqualTo(backup)
    }

    @Test
    fun `anything else is no backup`() {
        listOf("", "15", "15|112", "x|112|t", "15||t", "15|225|t", "15|-1|t", "0|0|t").forEach {
            assertThat(LinkBackup.decode(it)).isNull()
        }
    }
}
