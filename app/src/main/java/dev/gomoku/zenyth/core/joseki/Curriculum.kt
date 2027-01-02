package dev.gomoku.zenyth.core.joseki

import dev.gomoku.zenyth.core.i18n.AppLanguage
import dev.gomoku.zenyth.core.i18n.appLanguage
import dev.gomoku.zenyth.core.joseki.JosekiJson.obj
import dev.gomoku.zenyth.core.joseki.JosekiJson.str
import dev.gomoku.zenyth.core.model.Move
import dev.gomoku.zenyth.core.model.Opening26
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/**
 * The official joseki curriculum (Zenyth Web `core/curriculum/schema.ts`): courses
 * of lessons, each lesson a joseki tree read-only, learned by browsing or by
 * guessing the moves. The file is the same `curriculum.json` the web app
 * serves; the app ships a copy in its assets.
 *
 * Comments may come in two languages; the tree is resolved to the app's
 * language when the file is read, so every screen works on plain [JosekiNode]s.
 * Validation follows the joseki import: bad branches are dropped, ids must be
 * well-formed and unique, and a lesson the learner has no move in is dropped.
 */
enum class CourseLevel(val key: String, val ko: String, val en: String, val zh: String, val ja: String) {
    BEGINNER("beginner", "입문", "Beginner", "入门", "入門"),
    INTERMEDIATE("intermediate", "중급", "Intermediate", "中级", "中級"),
    ADVANCED("advanced", "고급", "Advanced", "高级", "上級"),
}

data class Lesson(
    val id: String,
    val title: String,
    val summary: String,
    /** The colour the learner plays in learn mode. */
    val blackLearner: Boolean,
    val root: JosekiNode,
)

/**
 * What kind of course it is — the joseki home's filter chips and tags (Zenyth
 * Web `CourseKind`). Unknown values are dropped (no kind).
 */
enum class CourseKind(val key: String, val ko: String, val en: String, val zh: String, val ja: String) {
    GUIDE("guide", "초보 가이드", "Beginner guide", "新手指南", "初心者ガイド"),
    WINNING("winning", "필승 주형", "Winning line", "必胜开局", "必勝珠型"),
    BALANCED("balanced", "동등 주형", "Balanced line", "均势开局", "互角の珠型"),
    TRAP("trap", "함정·응징", "Traps and punishment", "陷阱与反击", "わなととがめ"),
    DEFENSE("defense", "백 방어", "White defense", "白方防守", "白の防御"),
    // «자유» alone is already freestyle's name.
    FREE("free", "자유 주제", "Other topics", "自由主题", "自由テーマ"),
    ;

    companion object {
        fun of(key: String): CourseKind? = entries.firstOrNull { it.key == key }
    }
}

/** Whose point of view a course takes. */
enum class CourseSide(val key: String, val ko: String, val en: String, val zh: String, val ja: String) {
    BLACK("black", "흑 관점", "Black's view", "黑方视角", "黒の視点"),
    WHITE("white", "백 관점", "White's view", "白方视角", "白の視点"),
    ;

    companion object {
        fun of(key: String): CourseSide? = entries.firstOrNull { it.key == key }
    }
}

data class Course(
    val id: String,
    val title: String,
    val level: CourseLevel,
    val summary: String,
    val lessons: List<Lesson>,
    /**
     * The four below are **optional** fields Zenyth Web added within schema 1
     * for its joseki home (P1). When missing, the screens derive them from the
     * lessons ([CurriculumCatalog]).
     */
    val kind: CourseKind? = null,
    /** 26-opening abbreviations (`"D4"`, `"I2"` …) in [Opening26] order. */
    val openings: List<String>? = null,
    val side: CourseSide? = null,
    /** The day the content last changed, `YYYY-MM-DD`. */
    val updated: String? = null,
)

data class Curriculum(val version: String, val courses: List<Course>, val problems: List<String> = emptyList()) {
    fun findLesson(id: String): Pair<Course, Lesson>? {
        for (c in courses) c.lessons.firstOrNull { it.id == id }?.let { return c to it }
        return null
    }
}

object CurriculumJson {
    const val FORMAT = "rapfiweb-curriculum"
    private const val MAX_COMMENT = 20_000
    private const val MAX_TITLE = 200
    private const val MAX_SUMMARY = 4_000
    private val ID = Regex("^[a-z0-9][a-z0-9-]{0,63}$")
    private val DATE = Regex("^\\d{4}-\\d{2}-\\d{2}$")

    /**
     * A text in the app's language. The file carries Korean and English, and may
     * carry Chinese (`zh`) and Japanese (`ja`); a language that is missing falls back
     * to English, then to Korean — most readers of either are better served by English.
     */
    fun text(e: JsonElement?, max: Int, lang: AppLanguage = appLanguage()): String {
        if (e is JsonPrimitive) return e.str(max)
        val o = e.obj() ?: return ""
        val ko = o["ko"].str(max)
        val en = o["en"].str(max)
        val zh = o["zh"].str(max)
        val ja = o["ja"].str(max)
        return when (lang) {
            AppLanguage.KOREAN -> ko
            AppLanguage.CHINESE -> zh.ifEmpty { en.ifEmpty { ko } }
            AppLanguage.JAPANESE -> ja.ifEmpty { en.ifEmpty { ko } }
            AppLanguage.ENGLISH -> en.ifEmpty { ko }
        }
    }

    /** Learner moves on the main line. */
    fun learnerMoves(root: JosekiNode, black: Boolean): Int {
        var n = root
        var ply = 0
        var count = 0
        while (n.children.isNotEmpty()) {
            if ((ply % 2 == 0) == black) count++
            n = n.children[0]
            ply++
        }
        return count
    }

    fun parse(text: String, lang: AppLanguage = appLanguage()): Curriculum? {
        val raw = runCatching { Json.parseToJsonElement(text) }.getOrNull().obj() ?: return null
        if (raw["format"].str(64) != FORMAT) return null
        if ((raw["schema"] as? JsonPrimitive)?.intOrNull != 1) return null
        val problems = ArrayList<String>()
        val seenCourse = HashSet<String>()
        val seenLesson = HashSet<String>()
        val courses = ArrayList<Course>()
        for (rc in (raw["courses"] as? JsonArray).orEmpty().take(100)) {
            val c = rc.obj() ?: continue
            val id = c["id"].str(64)
            if (!ID.matches(id) || !seenCourse.add(id)) {
                problems.add("course $id: bad or duplicate id")
                continue
            }
            val level = CourseLevel.entries.firstOrNull { it.key == c["level"].str(20) } ?: CourseLevel.BEGINNER
            val lessons = ArrayList<Lesson>()
            for (rl in (c["lessons"] as? JsonArray).orEmpty().take(200)) {
                val l = rl.obj() ?: continue
                val lid = l["id"].str(64)
                if (!ID.matches(lid) || lid in seenLesson) {
                    problems.add("lesson $lid: bad or duplicate id")
                    continue
                }
                val black = (l["quiz"].obj()?.get("side")).str(8) != "white"
                val drop = IntArray(1)
                val root = JosekiJson.cleanNode(l["root"], HashSet<Move>(), Move.DEFAULT_SIZE, drop, 0) {
                    text(it, MAX_COMMENT, lang)
                }
                if (drop[0] > 0) problems.add("lesson $lid: ${drop[0]} branches dropped")
                if (learnerMoves(root, black) == 0) {
                    problems.add("lesson $lid: no learner move on the main line")
                    continue
                }
                seenLesson.add(lid)
                lessons.add(
                    Lesson(
                        id = lid,
                        title = text(l["title"], MAX_TITLE, lang),
                        summary = text(l["summary"], MAX_SUMMARY, lang),
                        blackLearner = black,
                        root = root,
                    ),
                )
            }
            // The optional course fields, by the web's rules (`cleanCurriculum`):
            // an unknown kind and unknown or repeated openings are dropped with
            // a reason; a bad side or date is dropped quietly.
            val kind = c["kind"]?.let { e ->
                CourseKind.of(e.str(20)).also { if (it == null) problems.add("course $id: unknown kind dropped") }
            }
            val openings = (c["openings"] as? JsonArray)?.let { arr ->
                val known = arr.map { it.str(8) }.filter { it in Opening26.abbr }.distinct()
                if (known.size < arr.size) problems.add("course $id: unknown or repeated openings dropped")
                known.sortedBy { Opening26.abbr.indexOf(it) }
            }
            val side = CourseSide.of(c["side"].str(8))
            val updated = c["updated"].str(20).takeIf { DATE.matches(it) }
            courses.add(
                Course(
                    id = id,
                    title = text(c["title"], MAX_TITLE, lang),
                    level = level,
                    summary = text(c["summary"], MAX_SUMMARY, lang),
                    lessons = lessons,
                    kind = kind,
                    openings = openings,
                    side = side,
                    updated = updated,
                ),
            )
        }
        return Curriculum(raw["version"].str(40), courses, problems)
    }
}
