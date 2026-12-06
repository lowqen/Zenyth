package dev.gomoku.zenyth.core.joseki

import dev.gomoku.zenyth.core.model.Opening26
import java.util.Locale

/**
 * The joseki home's lists — the learning path (by level), the opening atlas (the
 * 26 openings) and all courses (filtered). Pure functions only, a port of Zenyth
 * Web `core/curriculum/catalog.ts`; `CurriculumCatalogTest` checks both give
 * the same answers on the web's sample curriculum.
 *
 * A course's optional fields (`kind`, `openings`, `side`) may be missing, and
 * the home must not fall apart then, so the missing ones are **derived from the
 * lessons**: the openings from the first three moves of each main line, the
 * point of view from the learners' colour.
 *
 * One difference from the web: the app folds every text to one language when
 * the file is read, so [filterCourses] searches the app's language only (the
 * web searches both).
 */
object CurriculumCatalog {

    /** The openings a course covers — the written ones, else those of its lessons. */
    fun courseOpenings(c: Course): List<String> = c.openings ?: lessonOpenings(c)

    /** The openings of the lessons' main lines (ignores the written `openings`), in [Opening26] order. */
    fun lessonOpenings(c: Course): List<String> =
        c.lessons
            .map { Opening26.classify(JosekiOps.mainLine(it.root).take(3)) }
            .filter { it != Opening26.NONSTD }
            .distinct()
            .sorted()
            .map { Opening26.abbr[it] }

    /** The written point of view, else the learners' colour in most lessons (black on a tie). */
    fun courseSide(c: Course): CourseSide {
        c.side?.let { return it }
        val white = c.lessons.count { !it.blackLearner }
        return if (white * 2 > c.lessons.size) CourseSide.WHITE else CourseSide.BLACK
    }

    data class CourseStats(
        val lessons: Int,
        /** Moves to find in learn mode — the learner's moves on each main line. */
        val challenges: Int,
        /** An estimate in minutes: 2 per lesson and 30 s per challenge, rounded up. */
        val minutes: Int,
    )

    fun courseStats(c: Course): CourseStats {
        val challenges = c.lessons.sumOf { CurriculumJson.learnerMoves(it.root, it.blackLearner) }
        val lessons = c.lessons.size
        // ceil(2 · lessons + challenges / 2), in integers.
        return CourseStats(lessons, challenges, maxOf(1, (4 * lessons + challenges + 1) / 2))
    }

    /** Lessons of the course finished, given the ids of the finished lessons. */
    fun doneCount(c: Course, done: Set<String>): Int = c.lessons.count { it.id in done }

    /** By level — each level in file order (the order the studio's «up · down» set). */
    fun byLevel(courses: List<Course>): Map<CourseLevel, List<Course>> =
        CourseLevel.entries.associateWith { lv -> courses.filter { it.level == lv } }

    /**
     * «Continue learning» — the first course on the learning path that was
     * started and not finished; null when there is none (a newcomer sees no card).
     */
    fun continueCourse(courses: List<Course>, done: Set<String>): Course? {
        val levels = byLevel(courses)
        for (lv in CourseLevel.entries) {
            for (c in levels.getValue(lv)) {
                val d = doneCount(c, done)
                if (d > 0 && d < c.lessons.size) return c
            }
        }
        return null
    }

    /** Courses per opening — 26 counts in [Opening26.abbr] order. */
    fun openingCounts(courses: List<Course>): List<Int> {
        val out = IntArray(Opening26.abbr.size)
        for (c in courses) {
            for (o in courseOpenings(c)) {
                val i = Opening26.abbr.indexOf(o)
                if (i >= 0) out[i]++
            }
        }
        return out.toList()
    }

    data class CourseFilter(
        val query: String = "",
        val level: CourseLevel? = null,
        val kind: CourseKind? = null,
        val opening: String? = null,
        val side: CourseSide? = null,
    ) {
        val active: Boolean get() = query.isNotBlank() || level != null || kind != null || opening != null || side != null
    }

    /** Filtered, order kept. The query looks in titles, summaries and lesson titles, case ignored. */
    fun filterCourses(courses: List<Course>, f: CourseFilter): List<Course> {
        val q = f.query.trim().lowercase(Locale.ROOT)
        return courses.filter { c ->
            when {
                f.level != null && c.level != f.level -> false
                f.kind != null && c.kind != f.kind -> false
                f.side != null && courseSide(c) != f.side -> false
                f.opening != null && f.opening !in courseOpenings(c) -> false
                q.isEmpty() -> true
                else -> (listOf(c.title, c.summary) + c.lessons.map { it.title })
                    .any { it.lowercase(Locale.ROOT).contains(q) }
            }
        }
    }

    /** The kinds to offer as filter chips — only those some course has, in [CourseKind] order. */
    fun kindsIn(courses: List<Course>): List<CourseKind> {
        val have = courses.mapNotNull { it.kind }.toSet()
        return CourseKind.entries.filter { it in have }
    }

    /** Related courses — those sharing an opening first, then the same level; never itself, at most [max]. */
    fun relatedCourses(courses: List<Course>, c: Course, max: Int = 3): List<Course> {
        val mine = courseOpenings(c).toSet()
        fun score(x: Course) = (if (courseOpenings(x).any { it in mine }) 2 else 0) + (if (x.level == c.level) 1 else 0)
        return courses
            .filter { it.id != c.id }
            .map { it to score(it) }
            .filter { it.second > 0 }
            // A stable sort: equal scores keep the file order.
            .sortedByDescending { it.second }
            .take(max)
            .map { it.first }
    }
}

/**
 * The joseki home's three views (Zenyth Web `?view=`): the learning path, the
 * opening atlas, all courses.
 */
enum class CatalogView(val key: String) {
    PATH("path"),
    OPENINGS("openings"),
    ALL("all"),
    ;

    companion object {
        fun of(key: String?): CatalogView? = entries.firstOrNull { it.key == key }
    }
}
