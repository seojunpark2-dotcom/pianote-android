package kr.pianote.app

import java.text.Collator
import java.util.Locale
import kotlin.math.abs

enum class Order(val label: String) {
    Title("제목순"), Created("생성일순"), Viewed("최근 조회일순")
}
enum class Tab(val label: String) {
    All("보관함"), Stars("즐겨찾기"), Recent("최근 본 악보")
}
data class Folder(val id: String, val name: String, val color: Int)

data class Score(
    val id: String, val title: String, val pages: Int, val created: Long,
    val viewed: Long = 0, val folder: String = "", val favorite: Boolean = false,
    val page: Int = 1, val marks: Set<Int> = emptySet()
) {
    fun rename(value: String) = copy(title = value.trim().ifBlank { title })
    fun seek(target: Int) = copy(page = target.coerceIn(1, pages))
    fun toggleMark() = copy(marks = if (page in marks) marks - page else marks + page)
}

data class Library(
    val scores: List<Score> = emptyList(),
    val folders: List<Folder> = listOf(
        Folder("practice", "연습곡", 0), Folder("classic", "클래식", 1), Folder("stage", "연주회", 2)
    ),
    val order: Order = Order.Created, val grid: Boolean = true
) {
    fun visible(
        order: Order = this.order, tab: Tab = Tab.All, folder: String? = null, query: String = ""
    ): List<Score> {
        val collation = Collator.getInstance(Locale.KOREAN).apply { strength = Collator.SECONDARY }
        val byTitle = Comparator<Score> { a, b -> collation.compare(a.title, b.title) }
        val sort = when (order) {
            Order.Title -> byTitle
            Order.Created -> compareByDescending<Score> { it.created }.then(byTitle)
            Order.Viewed -> compareByDescending<Score> { it.viewed }.then(byTitle)
        }
        val keyword = query.trim()
        return scores.filter {
            (tab != Tab.Stars || it.favorite) && (tab != Tab.Recent || it.viewed > 0) &&
                (folder == null || it.folder == folder) && it.title.contains(keyword, ignoreCase = true)
        }.sortedWith(sort)
    }

    fun change(id: String, update: (Score) -> Score) =
        copy(scores = scores.map { if (it.id == id) update(it) else it })

    fun removeFolder(id: String) = copy(
        folders = folders.filterNot { it.id == id },
        scores = scores.map { if (it.folder == id) it.copy(folder = "") else it }
    )
}

data class PageTurn(val delta: Int, val slideMillis: Int)

// Distances are in dp. A drag that returns to its starting point is not a tap.
fun pageTurn(dx: Float, dy: Float, maxDistance: Float, multi: Boolean, zoomed: Boolean): PageTurn? = when {
    multi -> null
    maxDistance <= 10f -> PageTurn(1, 0)
    zoomed || abs(dx) < 36f || abs(dx) <= abs(dy) * 1.25f -> null
    else -> PageTurn(if (dx < 0) 1 else -1, 120)
}
