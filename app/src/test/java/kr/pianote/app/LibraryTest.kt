package kr.pianote.app

import org.junit.Assert.*
import org.junit.Test

class LibraryTest {
    private val a = Score("1", "가을", 3, 200, viewed = 70, folder = "f", marks = setOf(2))
    private val b = Score("2", "나비", 5, 300)
    private val c = Score("3", "봄", 4, 100, viewed = 90, favorite = true)
    private val lib = Library(listOf(c,b,a), listOf(Folder("f", "연습", 1)))

    @Test fun titleUsesKoreanOrder() = assertEquals(listOf(a,b,c), lib.visible(Order.Title))
    @Test fun latestImportFirst() = assertEquals(listOf(b,a,c), lib.visible(Order.Created))
    @Test fun unopenedLast() = assertEquals(listOf(c,a,b), lib.visible(Order.Viewed))
    @Test fun tiesUseTitle() {
        val tied = lib.copy(scores = listOf(c,b,a).map { it.copy(created = 1, viewed = 2) })
        for (by in listOf(Order.Created, Order.Viewed)) {
            assertEquals(listOf("가을","나비","봄"), tied.visible(by).map { it.title })
        }
    }
    @Test fun filterBeforeSorting() {
        assertEquals(listOf(c), lib.visible(Order.Title, Tab.Stars))
        assertEquals(listOf(c,a), lib.visible(Order.Viewed, Tab.Recent))
        assertEquals(listOf(a), lib.visible(Order.Title, folder = "f", query = " 가 "))
        assertTrue(lib.visible(Order.Title, folder = "f", query = "봄").isEmpty())
    }
    @Test fun removingFolderOnlyUnfiles() {
        val next = lib.removeFolder("f")
        assertTrue(next.folders.isEmpty())
        assertEquals(listOf(c,b,a.copy(folder = "")), next.scores)
    }
    @Test fun renameKeepsBookmarksAndRejectsBlank() {
        assertEquals(a, a.rename("  "))
        assertEquals(a.copy(title = "연습"), a.rename(" 연습  "))
    }
    @Test fun movesAndBookmarksAreBounded() {
        assertEquals(1, a.seek(-1).page)
        assertEquals(3, a.seek(4).page)
        assertEquals(setOf(1,2), a.toggleMark().marks)
        assertTrue(a.seek(2).toggleMark().marks.isEmpty())
    }
    @Test fun tapAdvancesWithoutSlidingEvenWhenZoomed() {
        assertEquals(PageTurn(1, 0), pageTurn(0f,0f,2f,false,false))
        assertEquals(PageTurn(1, 0), pageTurn(1f,0f,10f,false,true))
    }
    @Test fun swipesKeepDirectionAndFinishWithin150Millis() {
        val back = requireNotNull(pageTurn(57f,-3f,57f,false,false))
        val forward = requireNotNull(pageTurn(-59f,3f,59f,false,false))
        assertEquals(-1, back.delta)
        assertEquals(1, forward.delta)
        assertTrue(back.slideMillis in 1..150)
        assertTrue(forward.slideMillis in 1..150)
    }
    @Test fun accidentalGesturesDoNotTurn() {
        assertNull(pageTurn(50f,70f,86f,false,false))
        assertNull(pageTurn(85f,0f,85f,true,false))
        assertNull(pageTurn(80f,0f,80f,false,true))
        assertNull(pageTurn(0f,0f,63f,false,false))
        assertNull(pageTurn(0f,0f,1f,true,false))
    }
}
