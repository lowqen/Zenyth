package dev.gomoku.zenyth.core.joseki

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import dev.gomoku.zenyth.core.i18n.AppLanguage
import dev.gomoku.zenyth.core.joseki.CurriculumCatalog.CourseFilter
import dev.gomoku.zenyth.core.joseki.CurriculumCatalog.CourseStats
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.Opening26
import org.junit.Test

/**
 * The joseki home's lists ([CurriculumCatalog]). The first half ports Zenyth Web
 * `core/curriculum/catalog.test.ts` case for case; the second runs the web's
 * sample curriculum (`scripts/fixtures/curriculum.json`, copied to
 * `resources/joseki/catalog-sample.json`) and expects what the web's
 * `catalog.ts` computes on it (written down 2026-12-06, P5-1).
 */
class CurriculumCatalogTest {

    private val d4 = 3 // 화월
    private val i2 = 14

    private fun line(moves: List<Move>): JosekiNode =
        moves.foldRight(null as JosekiNode?) { m, next -> JosekiNode(move = m, children = listOfNotNull(next)) }
            .let { JosekiNode(children = listOfNotNull(it)) }

    private fun lesson(id: String, moves: List<Move>, black: Boolean = true) =
        Lesson(id = id, title = "레슨", summary = "", blackLearner = black, root = line(moves))

    private fun course(
        id: String,
        moves: List<Move> = Opening26.representative(d4),
        level: CourseLevel = CourseLevel.BEGINNER,
        title: String = "코스 $id",
        kind: CourseKind? = null,
        openings: List<String>? = null,
        side: CourseSide? = null,
        lessons: List<Lesson> = listOf(lesson("$id-1", moves)),
    ) = Course(id, title, level, "", lessons, kind = kind, openings = openings, side = side)

    // ---- catalog.test.ts --------------------------------------------------------

    @Test
    fun `openings - the written ones first, else the first three moves of the lessons`() {
        assertThat(CurriculumCatalog.courseOpenings(course("a"))).containsExactly("D4")
        assertThat(CurriculumCatalog.courseOpenings(course("b", openings = listOf("I2", "D1")))).containsExactly("I2", "D1").inOrder()
        assertThat(CurriculumCatalog.courseOpenings(course("c", moves = listOf(Move(7, 7))))).isEmpty()
    }

    @Test
    fun `side - the written one, else the learners' colour in most lessons`() {
        val c = course("a")
        assertThat(CurriculumCatalog.courseSide(c)).isEqualTo(CourseSide.BLACK)
        val w = c.copy(lessons = c.lessons.map { it.copy(blackLearner = false) })
        assertThat(CurriculumCatalog.courseSide(w)).isEqualTo(CourseSide.WHITE)
        assertThat(CurriculumCatalog.courseSide(w.copy(side = CourseSide.BLACK))).isEqualTo(CourseSide.BLACK)
    }

    @Test
    fun `challenges are the learner's moves, time is 2 min a lesson and 30 s a challenge`() {
        // Black learner, three moves -> Black's moves 1 and 3.
        assertThat(CurriculumCatalog.courseStats(course("a"))).isEqualTo(CourseStats(lessons = 1, challenges = 2, minutes = 3))
    }

    @Test
    fun `by level, continue learning and courses per opening`() {
        val a = course("a")
        val b = course("b", moves = Opening26.representative(i2), level = CourseLevel.ADVANCED)
        val c0 = course("c", level = CourseLevel.INTERMEDIATE)
        val c = c0.copy(lessons = c0.lessons + c0.lessons[0].copy(id = "c-2"))
        val all = listOf(a, b, c)
        assertThat(CurriculumCatalog.byLevel(all).getValue(CourseLevel.ADVANCED)).containsExactly(b)
        assertThat(CurriculumCatalog.continueCourse(all, emptySet())).isNull()
        assertThat(CurriculumCatalog.continueCourse(all, setOf("a-1"))).isNull() // a finished course is not «continue»
        assertThat(CurriculumCatalog.continueCourse(all, setOf("a-1", "c-1"))?.id).isEqualTo("c")
        val n = CurriculumCatalog.openingCounts(all)
        assertThat(n[d4]).isEqualTo(2)
        assertThat(n[i2]).isEqualTo(1)
        assertThat(n.sum()).isEqualTo(3)
    }

    @Test
    fun `filters, kind chips and related courses`() {
        val a = course("a", kind = CourseKind.WINNING)
        val b = course("b", moves = Opening26.representative(i2), level = CourseLevel.ADVANCED, kind = CourseKind.GUIDE)
        val c = course("c", title = "Kagetsu traps 화월 함정", kind = CourseKind.TRAP)
        val all = listOf(a, b, c)
        assertThat(CurriculumCatalog.filterCourses(all, CourseFilter(level = CourseLevel.ADVANCED))).containsExactly(b)
        assertThat(CurriculumCatalog.filterCourses(all, CourseFilter(opening = "D4")).map { it.id }).containsExactly("a", "c").inOrder()
        assertThat(CurriculumCatalog.filterCourses(all, CourseFilter(query = "KAGETSU"))).containsExactly(c)
        assertThat(CurriculumCatalog.filterCourses(all, CourseFilter(query = "함정", kind = CourseKind.WINNING))).isEmpty()
        assertThat(CurriculumCatalog.filterCourses(all, CourseFilter(side = CourseSide.WHITE))).isEmpty()
        assertThat(CurriculumCatalog.kindsIn(all)).containsExactly(CourseKind.GUIDE, CourseKind.WINNING, CourseKind.TRAP).inOrder()
        assertThat(CurriculumCatalog.relatedCourses(all, a).map { it.id }).containsExactly("c")
        assertThat(CourseFilter().active).isFalse()
        assertThat(CourseFilter(query = "  ").active).isFalse()
        assertThat(CourseFilter(side = CourseSide.BLACK).active).isTrue()
    }

    // ---- the web's sample curriculum ----------------------------------------------

    private fun sample(lang: AppLanguage): Curriculum {
        val text = requireNotNull(javaClass.classLoader?.getResourceAsStream("joseki/catalog-sample.json")) {
            "joseki/catalog-sample.json is missing — copy Zenyth Web scripts/fixtures/curriculum.json"
        }.bufferedReader(Charsets.UTF_8).use { it.readText() }
        return requireNotNull(CurriculumJson.parse(text, lang))
    }

    @Test
    fun `the web's sample curriculum gives what the web computes`() {
        val cur = sample(AppLanguage.KOREAN)
        assertThat(cur.problems).isEmpty()
        val cs = cur.courses
        assertThat(cs.map { it.id }).containsExactly(
            "renju-opening-basics", "sample-opening-tour", "sample-kagetsu-win",
            "sample-hogetsu-balance", "sample-white-defense", "sample-kagetsu-traps",
        ).inOrder()
        val byId = cs.associateBy { it.id }

        data class Want(val openings: List<String>, val side: CourseSide, val stats: CourseStats, val related: List<String>)
        val want = mapOf(
            "renju-opening-basics" to Want(listOf("D4", "I7"), CourseSide.BLACK, CourseStats(3, 5, 9),
                listOf("sample-opening-tour", "sample-kagetsu-win", "sample-hogetsu-balance")),
            "sample-opening-tour" to Want(listOf("D1", "D4", "I2", "I7"), CourseSide.BLACK, CourseStats(2, 6, 7),
                listOf("renju-opening-basics", "sample-kagetsu-win", "sample-hogetsu-balance")),
            "sample-kagetsu-win" to Want(listOf("D4"), CourseSide.BLACK, CourseStats(3, 12, 12),
                listOf("renju-opening-basics", "sample-opening-tour", "sample-kagetsu-traps")),
            "sample-hogetsu-balance" to Want(listOf("I7"), CourseSide.BLACK, CourseStats(1, 4, 4),
                listOf("renju-opening-basics", "sample-opening-tour", "sample-kagetsu-win")),
            "sample-white-defense" to Want(listOf("I2", "I8"), CourseSide.WHITE, CourseStats(2, 8, 8),
                listOf("sample-opening-tour", "sample-kagetsu-traps")),
            "sample-kagetsu-traps" to Want(listOf("D4"), CourseSide.BLACK, CourseStats(1, 4, 4),
                listOf("renju-opening-basics", "sample-opening-tour", "sample-kagetsu-win")),
        )
        for ((id, w) in want) {
            val c = byId.getValue(id)
            assertWithMessage("$id openings").that(CurriculumCatalog.courseOpenings(c)).containsExactlyElementsIn(w.openings).inOrder()
            assertWithMessage("$id side").that(CurriculumCatalog.courseSide(c)).isEqualTo(w.side)
            assertWithMessage("$id stats").that(CurriculumCatalog.courseStats(c)).isEqualTo(w.stats)
            assertWithMessage("$id related").that(CurriculumCatalog.relatedCourses(cs, c).map { it.id })
                .containsExactlyElementsIn(w.related).inOrder()
        }

        // The written fields as the file has them.
        assertThat(byId.getValue("renju-opening-basics").kind).isEqualTo(CourseKind.GUIDE)
        assertThat(byId.getValue("renju-opening-basics").updated).isEqualTo("2026-10-11")
        assertThat(byId.getValue("sample-opening-tour").openings).containsExactly("D1", "D4", "I2", "I7").inOrder()
        assertThat(byId.getValue("sample-white-defense").side).isEqualTo(CourseSide.WHITE)
        assertThat(byId.getValue("sample-hogetsu-balance").updated).isNull()

        val levels = CurriculumCatalog.byLevel(cs).mapValues { (_, v) -> v.map { it.id } }
        assertThat(levels.getValue(CourseLevel.BEGINNER)).containsExactly("renju-opening-basics", "sample-opening-tour").inOrder()
        assertThat(levels.getValue(CourseLevel.INTERMEDIATE)).containsExactly("sample-kagetsu-win", "sample-hogetsu-balance").inOrder()
        assertThat(levels.getValue(CourseLevel.ADVANCED)).containsExactly("sample-white-defense", "sample-kagetsu-traps").inOrder()

        assertThat(CurriculumCatalog.openingCounts(cs))
            .containsExactly(1, 0, 0, 4, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 2, 0, 0, 0, 0, 3, 1, 0, 0, 0, 0, 0).inOrder()
        assertThat(CurriculumCatalog.kindsIn(cs)).containsExactly(
            CourseKind.GUIDE, CourseKind.WINNING, CourseKind.BALANCED, CourseKind.TRAP, CourseKind.DEFENSE,
        ).inOrder()

        fun ids(f: CourseFilter) = CurriculumCatalog.filterCourses(cs, f).map { it.id }
        assertThat(ids(CourseFilter(opening = "D4")))
            .containsExactly("renju-opening-basics", "sample-opening-tour", "sample-kagetsu-win", "sample-kagetsu-traps").inOrder()
        assertThat(ids(CourseFilter(side = CourseSide.WHITE))).containsExactly("sample-white-defense")
        assertThat(ids(CourseFilter(kind = CourseKind.TRAP))).containsExactly("sample-kagetsu-traps")
        assertThat(ids(CourseFilter(query = "화월"))).containsExactly("sample-kagetsu-win", "sample-kagetsu-traps").inOrder()

        assertThat(CurriculumCatalog.continueCourse(cs, setOf("first-three-moves"))?.id).isEqualTo("renju-opening-basics")
        assertThat(CurriculumCatalog.continueCourse(cs, setOf("kagetsu-main"))?.id).isEqualTo("sample-kagetsu-win")
    }

    @Test
    fun `search looks in the app's language only`() {
        // The web finds «kagetsu» in a Korean screen too (it searches both
        // languages); the app folded the file to one language when reading it.
        val en = sample(AppLanguage.ENGLISH).courses
        assertThat(CurriculumCatalog.filterCourses(en, CourseFilter(query = "kagetsu")).map { it.id })
            .containsExactly("sample-kagetsu-win", "sample-kagetsu-traps").inOrder()
    }
}
