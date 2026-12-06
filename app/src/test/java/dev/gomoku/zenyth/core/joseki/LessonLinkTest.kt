package dev.gomoku.zenyth.core.joseki

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LessonLinkTest {
    @Test
    fun `writes the addresses Zenyth Web writes`() {
        assertThat(LessonLink.url("first-three-moves", learn = false))
            .isEqualTo("https://zenythweb.pages.dev/joseki?lesson=first-three-moves")
        assertThat(LessonLink.url("a-b", learn = true))
            .isEqualTo("https://zenythweb.pages.dev/joseki?lesson=a-b&mode=learn")
        assertThat(LessonLink.CURRICULUM_URL).isEqualTo("https://zenythweb.pages.dev/joseki/curriculum.json")
    }

    @Test
    fun `reads lesson and course links, in either mode`() {
        assertThat(LessonLink.parse("https://rapfiweb.pages.dev/joseki?lesson=first-three-moves"))
            .isEqualTo(LessonTarget("first-three-moves", null, learn = false))
        assertThat(LessonLink.parse("https://rapfiweb.pages.dev/joseki/?mode=learn&lesson=a-b"))
            .isEqualTo(LessonTarget("a-b", null, learn = true))
        assertThat(LessonLink.parse("https://rapfiweb.pages.dev/joseki?course=renju-opening-basics"))
            .isEqualTo(LessonTarget(null, "renju-opening-basics", learn = false))
        // The site moved to zenythweb.pages.dev (2026-11-02); links shared before
        // that still carry the old host and must still open — the host is not read.
        assertThat(LessonLink.parse("https://zenythweb.pages.dev/joseki?lesson=first-three-moves&mode=learn"))
            .isEqualTo(LessonTarget("first-three-moves", null, learn = true))
        // A round trip through what the app itself copies.
        assertThat(LessonLink.parse(LessonLink.url("x-1", learn = true))).isEqualTo(LessonTarget("x-1", null, true))
    }

    @Test
    fun `reads the joseki home's view links`() {
        // Zenyth Web's home addresses (P1): `?view=openings&opening=D4`, `?view=all`.
        assertThat(LessonLink.parse("https://zenythweb.pages.dev/joseki?view=openings&opening=D4"))
            .isEqualTo(LessonTarget(null, null, learn = false, view = CatalogView.OPENINGS, opening = "D4"))
        assertThat(LessonLink.parse("https://zenythweb.pages.dev/joseki?view=openings"))
            .isEqualTo(LessonTarget(null, null, learn = false, view = CatalogView.OPENINGS))
        assertThat(LessonLink.parse("https://zenythweb.pages.dev/joseki?view=all"))
            .isEqualTo(LessonTarget(null, null, learn = false, view = CatalogView.ALL))
        assertThat(LessonLink.parse("https://zenythweb.pages.dev/joseki?view=path")?.view).isEqualTo(CatalogView.PATH)
        // A course opened from the atlas keeps the view, so its ← goes back there.
        assertThat(LessonLink.parse("https://zenythweb.pages.dev/joseki?course=d4-winning&view=openings&opening=D4"))
            .isEqualTo(LessonTarget(null, "d4-winning", learn = false, view = CatalogView.OPENINGS, opening = "D4"))
        // An unknown opening is dropped; an opening outside the atlas means nothing.
        assertThat(LessonLink.parse("https://zenythweb.pages.dev/joseki?view=openings&opening=Z9")?.opening).isNull()
        assertThat(LessonLink.parse("https://zenythweb.pages.dev/joseki?view=all&opening=D4")?.opening).isNull()
        // A lesson link carries no view.
        assertThat(LessonLink.parse("https://zenythweb.pages.dev/joseki?lesson=a&view=all"))
            .isEqualTo(LessonTarget("a", null, learn = false))
    }

    @Test
    fun `anything else is not a lesson link`() {
        assertThat(LessonLink.parse("https://zenythweb.pages.dev/joseki?view=nope")).isNull()
        assertThat(LessonLink.parse("https://zenythweb.pages.dev/joseki?opening=D4")).isNull()
        assertThat(LessonLink.parse("https://rapfiweb.pages.dev/board?p=h8i9")).isNull()
        assertThat(LessonLink.parse("https://rapfiweb.pages.dev/joseki")).isNull()
        assertThat(LessonLink.parse("https://rapfiweb.pages.dev/joseki?lesson=")).isNull()
        assertThat(LessonLink.parse("not a url at all %%")).isNull()
    }
}
