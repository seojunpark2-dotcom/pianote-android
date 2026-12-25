package kr.pianote.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import java.util.concurrent.Executors

// A load enqueued immediately after leaving a page must see its last completed gesture.
private val disk = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
private val writer = CoroutineScope(SupervisorJob() + disk)

enum class BrushMode(val glyph: Glyph, val label: String) {
    Pen(Glyph.Edit, "펜"), Highlight(Glyph.Marker, "형광펜"), Erase(Glyph.Eraser, "지우개")
}

class Pens {
    var mode by mutableStateOf(BrushMode.Pen)
    private val colors = mutableStateMapOf(BrushMode.Pen to 0xff292137.toInt(),
        BrushMode.Highlight to 0xffffdf00.toInt())
    private val widths = mutableStateMapOf(BrushMode.Pen to 4f, BrushMode.Highlight to 26f, BrushMode.Erase to 32f)
    var color: Int
        get() = colors[mode] ?: 0
        set(value) { colors[mode] = value }
    var width: Float
        get() = widths.getValue(mode)
        set(value) { widths[mode] = value }
    fun paint() = if (mode == BrushMode.Highlight) Color(color).copy(alpha = .38f).toArgb() else color
}

class InkPage(private val store: Store, private val id: String, val number: Int, initial: List<Trace>) {
    private val history = History(initial)
    var lines by mutableStateOf(initial)
        private set
    var undoable by mutableStateOf(false)
        private set
    var status by mutableStateOf("")
        private set
    private var revision = 0
    private val pending = mutableListOf<Dot>()
    private var remaining = initial
    private var brush = BrushMode.Pen
    private var color = 0
    private var width = 0f
    var damaged = false
        private set

    companion object {
        suspend fun load(store: Store, id: String, number: Int) = withContext(disk) {
            val pending = store.unsaved[id to number]
            try {
                InkPage(store, id, number, pending ?: store.readInk(id, number)).apply {
                    if (pending != null) status = "다시 저장"
                }
            } catch (e: Exception) {
                InkPage(store, id, number, emptyList()).apply { damaged = true }
            }
        }
    }

    fun start(pens: Pens, point: Dot?) {
        cancel()
        brush = pens.mode
        color = pens.paint()
        width = pens.width
        remaining = history.lines
        if (point != null) append(point)
    }

    fun append(point: Dot?) {
        if (point == null) {
            remaining = lines
            pending.clear()
            return
        }
        if (pending.lastOrNull() == point) return
        if (brush == BrushMode.Erase) {
            remaining = remaining.filterNot { it.hit(pending.lastOrNull() ?: point, point, width/2) }
            lines = remaining
        }
        pending.add(point)
        if (brush != BrushMode.Erase) lines = remaining + Trace(color, width, pending.toList())
    }

    fun cancel() {
        pending.clear()
        lines = history.lines
    }

    fun finish(notify: (String) -> Unit) {
        pending.clear()
        if (lines == history.lines) return
        history.replace(lines)
        save(notify)
    }

    fun undo(notify: (String) -> Unit) {
        if (!history.canUndo) return
        history.undo()
        cancel()
        save(notify)
    }

    fun save(notify: (String) -> Unit) {
        if (damaged) return
        val snapshot = history.lines
        val version = ++revision
        undoable = history.canUndo
        status = "저장 중"
        writer.launch {
            val success = runCatching { store.writeInk(id, number, snapshot) }.isSuccess
            if (success) store.unsaved.remove(id to number) else store.unsaved[id to number] = snapshot
            withContext(Dispatchers.Main) {
                if (version == revision) {
                    status = if (success) "저장됨" else "다시 저장"
                    if (!success) notify("${number}쪽 저장 실패 · 앱을 종료하기 전에 해당 쪽에서 다시 저장하세요")
                }
            }
        }
    }
}

@Composable
fun InkTools(pens: Pens, page: InkPage?, model: PianoModel, done: () -> Unit) {
    var settings by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().background(Lilac).horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically) {
        BrushMode.entries.forEach { mode ->
            val active = mode == pens.mode
            Box(Modifier.background(if (active) Violet else Color.Transparent, RoundedCornerShape(14.dp))) {
                Tool(mode.glyph, mode.label, if (active) Color.White else Ink) {
                    if (active) settings = true else pens.mode = mode
                }
            }
        }
        Row(Modifier.height(48.dp).clickable { settings = true }.padding(horizontal = 6.dp)
            .semantics { contentDescription = "색상과 굵기" }, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(24.dp).background(Color.White, CircleShape), contentAlignment = Alignment.Center) {
                Box(Modifier.size((6 + pens.width/3).coerceAtMost(24f).dp)
                    .background(if (pens.mode == BrushMode.Erase) Slate else Color(pens.color), CircleShape))
            }
            Symbol(Glyph.Down, size = 15.dp)
        }
        IconButton(enabled = page?.undoable == true, onClick = { page?.undo(model::message) }) {
            Symbol(Glyph.Undo,"실행취소", if (page?.undoable == true) Ink else Slate.copy(alpha=.35f))
        }
        TextButton(onClick = done) { Text("완료") }
    }
    if (settings) AlertDialog(onDismissRequest = { settings = false }, title = { Text(pens.mode.label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (pens.mode != BrushMode.Erase) {
                    Text("색상")
                    val options = listOf(0xff292137,0xff7844ec,0xff1463ed,0xffef354f,0xffef8210,
                        0xffffdf00,0xff4ee780,0xff22c8ed,0xffff72c2,0xffbd82ff)
                    val names = listOf("검정","보라","파랑","빨강","주황","노랑","초록","하늘","분홍","연보라")
                    for (row in 0..1) Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.SpaceBetween) {
                        for (i in row*5 until row*5+5) {
                            val c = options[i].toInt()
                            Box(Modifier.weight(1f).height(48.dp).clickable { pens.color = c }
                                .semantics { contentDescription = names[i]; selected = pens.color == c },
                                contentAlignment = Alignment.Center) {
                                Box(Modifier.size(34.dp).background(Color(c),CircleShape),
                                    contentAlignment = Alignment.Center) {
                                    if (pens.color == c) Symbol(Glyph.Check,color = if(i in 4..9) Ink else Color.White)
                                }
                            }
                        }
                    }
                }
                Text("굵기  ${pens.width.toInt()}",Modifier.padding(top = 14.dp))
                val range = when (pens.mode) {
                    BrushMode.Pen -> 1f..20f
                    BrushMode.Highlight -> 6f..68f
                    BrushMode.Erase -> 10f..100f
                }
                Slider(pens.width,{ pens.width = it.toInt().toFloat() },valueRange = range)
                Text(if(pens.mode == BrushMode.Erase) "닿은 획 전체를 지워요." else "악보 너비의 1/1000 단위", color = Slate, fontSize = 13.sp)
            }
        }, confirmButton = { TextButton(onClick = { settings = false }) { Text("확인") } })
}

@Composable
fun InkSheet(image: ImageBitmap, page: InkPage, zoom: Float, x: Float, y: Float) {
    Box(Modifier.fillMaxSize().graphicsLayer {
        scaleX = zoom
        scaleY = zoom
        translationX = x
        translationY = y
    }) {
        Image(image, null, Modifier.fillMaxSize())
        Canvas(Modifier.fillMaxSize()) {
            val fit = minOf(size.width/image.width, size.height/image.height)
            val w = image.width*fit
            val h = image.height*fit
            translate((size.width-w)/2,(size.height-h)/2) {
                clipRect(0f,0f,w,h) {
                    scale(w/1000f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
                        for (line in page.lines) {
                            val first = line.points.first()
                            val path = Path().apply {
                                moveTo(first.x, first.y)
                                for (p in line.points) lineTo(p.x,p.y)
                            }
                            if (line.points.size == 1) drawCircle(Color(line.color),line.width/2,
                                androidx.compose.ui.geometry.Offset(first.x, first.y))
                            else drawPath(path, Color(line.color), style = Stroke(line.width,
                                cap = StrokeCap.Round, join = StrokeJoin.Round))
                        }
                    }
                }
            }
        }
    }
}
