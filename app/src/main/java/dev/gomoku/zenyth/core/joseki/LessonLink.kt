package dev.gomoku.zenyth.core.joseki

import dev.gomoku.zenyth.core.model.Opening26
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Where a curriculum link points: a lesson (in browse or learn mode), a course,
 * or a view of the joseki home ([view], with the atlas's [opening]). A course
 * link may carry the view it was opened from, as the web's do, so its ← goes
 * back there.
 */
data class LessonTarget(
    val lessonId: String?,
    val courseId: String?,
    val learn: Boolean,
    val view: CatalogView? = null,
    val opening: String? = null,
)

/**
 * Zenyth Web's curriculum links (`core/curriculum/link.ts`):
 * `https://zenythweb.pages.dev/joseki?lesson=<id>` (`&mode=learn` to open in
 * learn mode), `…/joseki?course=<id>` and the home's views
 * `…/joseki?view=openings&opening=D4` · `…/joseki?view=all`. The app writes the same addresses,
 * so a lesson shared from the phone opens on the web and the other way round,
 * and the published curriculum both read lives at the same site. The site was
 * `rapfiweb.pages.dev` until 2026-11-02; that host now redirects every path
 * here, and [parse] never looked at the host, so old links still open.
 */
object LessonLink {
    const val SITE = "https://zenythweb.pages.dev"

    /** The published curriculum — the file the web app serves and the app syncs. */
    const val CURRICULUM_URL = "$SITE/joseki/curriculum.json"

    fun url(lessonId: String, learn: Boolean): String {
        val id = URLEncoder.encode(lessonId, "UTF-8")
        return "$SITE/joseki?lesson=$id" + if (learn) "&mode=learn" else ""
    }

    /** A curriculum link, or null when the address is not one (a board link, say). */
    fun parse(text: String): LessonTarget? {
        val uri = runCatching { URI(text.trim()) }.getOrNull() ?: return null
        if (uri.path?.trimEnd('/')?.endsWith("/joseki") != true) return null
        val query = HashMap<String, String>()
        for (part in uri.rawQuery.orEmpty().split('&')) {
            val i = part.indexOf('=')
            if (i <= 0) continue
            // URLDecoder throws on a broken escape (`%zz`). `URI` above refuses
            // those first today; this keeps the parse total even if that changes,
            // because any web page or app can hand the app such a link.
            query[part.substring(0, i)] = decode(part.substring(i + 1)) ?: return null
        }
        val lesson = query["lesson"]?.takeIf { it.isNotBlank() }
        val course = query["course"]?.takeIf { it.isNotBlank() }
        // A lesson link names no view: the web drops it when a lesson opens.
        val view = if (lesson == null) CatalogView.of(query["view"]) else null
        val opening = query["opening"]?.takeIf { view == CatalogView.OPENINGS && it in Opening26.abbr }
        if (lesson == null && course == null && view == null) return null
        return LessonTarget(lesson, course, learn = lesson != null && query["mode"] == "learn", view = view, opening = opening)
    }

    private fun decode(value: String): String? =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrNull()
}
