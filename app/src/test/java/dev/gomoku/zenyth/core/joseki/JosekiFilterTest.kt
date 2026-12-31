package dev.gomoku.zenyth.core.joseki

import com.google.common.truth.Truth.assertThat
import dev.gomoku.zenyth.core.model.Move
import org.junit.Test

class JosekiFilterTest {

    private val row = JosekiRow(
        JosekiTree(
            title = "Flower opening",
            category = "화월",
            tags = listOf("공격", "연습"),
            root = JosekiNode(children = listOf(JosekiNode(move = Move.fromLabel("H8"), comment = "여기서 **VCF** 가 있다"))),
        ),
    )

    @Test
    fun `finds by title, class, tag and note, whatever the case`() {
        listOf("", "flower", "화월", "연습", "vcf", "FLOWER vcf").forEach {
            assertThat(row.matches(JosekiFilter(it))).isTrue()
        }
        assertThat(row.matches(JosekiFilter("flower 포월"))).isFalse()
    }

    @Test
    fun `the class and the tag narrow together`() {
        assertThat(row.matches(JosekiFilter(category = "화월", tag = "공격"))).isTrue()
        assertThat(row.matches(JosekiFilter(category = "화월", tag = "수비"))).isFalse()
        assertThat(row.matches(JosekiFilter(category = "포월"))).isFalse()
    }

    @Test
    fun `tags are split on commas, cleaned and kept once`() {
        assertThat(JosekiOps.parseTags(" 공격, #수비,, 공격 ,두 단어")).containsExactly("공격", "수비", "두 단어").inOrder()
        assertThat(JosekiOps.parseTags("  ")).isEmpty()
    }
}
