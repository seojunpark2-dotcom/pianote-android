package kr.pianote.app
import org.junit.Assert.*
import org.junit.Test

class InkTest {
    private val line = Trace(0xff122433.toInt(),4f,listOf(Dot(0f,50f),Dot(100f,50f)))
    @Test fun erasesAcrossSparseSamples() {
        assertTrue(line.hit(Dot(50f,0f),Dot(50f,100f),3f))
        assertFalse(line.hit(Dot(50f,56f),Dot(50f,80f),3f))
        assertTrue(line.hit(Dot(50f,55f),Dot(50f,55f),3f))
        assertFalse(line.hit(Dot(120f,50f),Dot(150f,50f),3f))
    }
    @Test fun dotsCanBeErased() {
        assertTrue(line.copy(points=listOf(Dot(50f,50f))).hit(Dot(40f,50f),Dot(60f,50f),1f))
    }
    @Test fun undoRestoresErasedAndAdded() {
        val h = History(listOf(line))
        h.replace(emptyList())
        h.replace(listOf(line.copy(width=8f)))
        h.undo()
        assertTrue(h.lines.isEmpty())
        h.undo()
        assertEquals(listOf(line),h.lines)
        assertFalse(h.canUndo)
    }
    @Test fun transformedInputFollowsPage() {
        val frame=Paper(100f,200f,500f,700f)
        assertEquals(Dot(500f,700f),frame.map(350f,550f))
        assertNull(frame.map(90f,250f))
    }
}
