package kr.pianote.app

import kotlin.math.hypot

data class Dot(val x: Float, val y: Float) {
    fun distance(a: Dot, b: Dot): Float {
        val dx = b.x-a.x
        val dy = b.y-a.y
        val length = dx*dx + dy*dy
        val t = if (length == 0f) 0f else (((x-a.x)*dx + (y-a.y)*dy)/length).coerceIn(0f,1f)
        return hypot(x-a.x-t*dx, y-a.y-t*dy)
    }
    fun side(a: Dot, b: Dot) = (x-a.x)*(b.y-a.y) - (y-a.y)*(b.x-a.x)
}

// Units are thousandths of the visible PDF width, independent of screen density and zoom.
data class Paper(val left: Float, val top: Float, val width: Float, val height: Float) {
    fun map(x: Float, y: Float): Dot? {
        if (width <= 0 || x !in left..left+width || y !in top..top+height) return null
        return Dot((x-left)*1000f/width, (y-top)*1000f/width)
    }
}

data class Trace(val color: Int, val width: Float, val points: List<Dot>) {
    fun hit(a: Dot, b: Dot, radius: Float): Boolean {
        val limit = radius + width/2
        var p = points.first()
        for (q in points) {
            if (q.distance(a,b) <= limit || a.distance(p,q) <= limit || b.distance(p,q) <= limit ||
                (a.side(p,q)*b.side(p,q) < 0f && p.side(a,b)*q.side(a,b) < 0f)) return true
            p = q
        }
        return false
    }
}

class History(initial: List<Trace>) {
    private val previous = ArrayDeque<List<Trace>>()
    var lines = initial
        private set
    val canUndo get() = previous.isNotEmpty()

    fun replace(next: List<Trace>) {
        if (lines == next) return
        if (previous.size == 40) previous.removeFirst()
        previous.addLast(lines)
        lines = next
    }
    fun undo() {
        if (canUndo) lines = previous.removeLast()
    }
}
