package kr.pianote.app

import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight.Companion.Bold
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.*

private const val DEFAULT_SLIDE_MILLIS = 310
private class Sheet(val bitmap: ImageBitmap, val ink: InkPage, val slideMillis: Int)

@Composable
fun Reader(entry: Score, model: PianoModel, window: Window) {
    var position by rememberSaveable(entry.id) { mutableIntStateOf(entry.page) }
    var slideMillis by remember { mutableIntStateOf(0) }
    val score = entry.seek(position)
    var full by rememberSaveable { mutableStateOf(false) }
    var writing by rememberSaveable { mutableStateOf(false) }
    val pens = remember { Pens() }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    val active = sheet?.ink?.takeIf { it.number == position }
    val displayedPage = sheet?.ink?.number ?: position
    var popup by rememberSaveable { mutableStateOf("") }
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val focus = remember { FocusRequester() }
    fun setScale(value: Float) {
        zoom = value.coerceIn(1f, 4f)
        offset = Offset.Zero
    }
    fun update(change: (Score) -> Score) = model.edit { it.change(score.id, change) }
    fun jump(page: Int, duration: Int = DEFAULT_SLIDE_MILLIS) {
        if (page !in 1..score.pages) return
        slideMillis = duration
        position = page
        setScale(1f)
        update { it.seek(page) }
    }
    fun turn(delta: Int, duration: Int = DEFAULT_SLIDE_MILLIS) {
        val next = position + delta
        if (next in 1..score.pages) jump(next, duration)
        else model.message(if (delta > 0) "마지막 장이에요" else "첫 장이에요")
    }
    BackHandler { if (writing) writing = false else if (full) full = false else model.close() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    DisposableEffect(window) {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    DisposableEffect(window, full) {
        val bars = WindowInsetsCompat.Type.systemBars()
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (full) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(bars)
        }
        onDispose {
            if (full) {
                controller.show(bars)
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            }
        }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().onPreviewKeyEvent { e ->
        if (e.type != KeyEventType.KeyDown || e.nativeKeyEvent.repeatCount > 0) return@onPreviewKeyEvent false
        when {
            e.key == Key.DirectionRight || e.key == Key.PageDown || e.key == Key.Spacebar -> turn(1)
            e.key == Key.DirectionLeft || e.key == Key.PageUp -> turn(-1)
            e.isCtrlPressed && e.key == Key.Zero -> setScale(1f)
            e.isCtrlPressed && e.key == Key.Minus -> setScale(zoom - .5f)
            e.isCtrlPressed && (e.key == Key.Plus || e.key == Key.Equals) -> setScale(zoom + .5f)
            e.key == Key.Escape && full -> full = false
            else -> return@onPreviewKeyEvent false
        }
        true
    }.focusRequester(focus).focusable()) {
        if (!full) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Tool(Glyph.Back, "보관함으로") { model.close() }
                Text(score.title, Modifier.weight(1f), fontSize = 17.sp, fontWeight = Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                val marked = displayedPage in score.marks
                Tool(Glyph.Edit, if (writing) "필기 종료" else "필기", if (writing) Violet else Ink) {
                    writing = !writing
                }
                Tool(Glyph.Mark, if (marked) "북마크 해제" else "북마크 추가",
                    if (marked) Violet else Ink, marked) {
                    if (active != null) update { it.seek(score.page).toggleMark() }
                }
                Tool(Glyph.Marks, "북마크 목록") { popup = "marks" }
                Tool(Glyph.Full, "전체 화면") {
                    writing = false
                    full = true
                    model.message("길게 누르면 도구가 다시 보여요")
                }
            }
            HorizontalDivider(color = Line)
            if (writing) InkTools(pens, active, model) { writing = false }
            if (active?.damaged == true) Text("필기를 읽을 수 없어 이 쪽의 편집을 중지했어요")
            if (active?.status == "다시 저장") TextButton(onClick = { active.save(model::message) }) {
                Text("필기 저장 실패 · 다시 저장")
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().background(Color(0xFFF5F4F9)).clipToBounds(),
            contentAlignment = Alignment.Center) {
            val w = constraints.maxWidth.toFloat()
            val h = constraints.maxHeight.toFloat()
            val limit = if (Runtime.getRuntime().maxMemory() < 240L * 1024 * 1024) 1760 else 2560
            val side = (max(w,h) * 1.55f).roundToInt().coerceIn(1100,limit)
            val serial = remember { Mutex() }
            var problem by remember { mutableStateOf(false) }
            var retry by remember { mutableIntStateOf(0) }
            var transitionId by remember { mutableIntStateOf(0) }
            val requestedSlide = slideMillis
            LaunchedEffect(score.page, side, retry) {
                problem = false
                try {
                    val bitmap = serial.withLock {
                        withContext(Dispatchers.IO) {
                            model.store.render(score,score.page,side).asImageBitmap()
                        }
                    }
                    sheet = Sheet(bitmap, active ?: InkPage.load(model.store, score.id, score.page), requestedSlide)
                    // A tap must also discard any outgoing page from an unfinished swipe.
                    if (requestedSlide == 0) transitionId++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    sheet = null
                    problem = true
                }
            }
            val visible = sheet
            val image = visible?.bitmap
            val ratio = image?.let { min(w / it.width, h / it.height) } ?: 1f
            val visibleW = (image?.width ?: 0) * ratio
            val visibleH = (image?.height ?: 0) * ratio
            fun bound(point: Offset, scale: Float): Offset {
                val maxX = max(0f, (visibleW * scale - w)/2)
                val maxY = max(0f, (visibleH * scale - h)/2)
                return Offset(point.x.coerceIn(-maxX, maxX),point.y.coerceIn(-maxY,maxY))
            }
            val moving = if (visible != null) key(transitionId) {
                val transition = updateTransition(visible, label = "페이지 전환")
                transition.AnimatedContent(modifier = Modifier.fillMaxSize(),
                    contentKey = { it.ink.number }, transitionSpec = {
                        val direction = if (targetState.ink.number > initialState.ink.number) 1 else -1
                        val duration = targetState.slideMillis
                        slideInHorizontally(tween(duration)) { it * direction } togetherWith
                            slideOutHorizontally(tween(duration)) { -it * direction }
                    }) { frame ->
                    val translation = bound(offset,zoom)
                    InkSheet(frame.bitmap, frame.ink, zoom, translation.x, translation.y)
                }
                transition.isRunning || transition.currentState != visible
            } else {
                if (!problem) CircularProgressIndicator()
                false
            }
            Box(Modifier.matchParentSize().semantics {
                contentDescription = "${score.title}, ${score.pages}쪽 중 ${displayedPage}쪽"
                onClick("다음 장") { turn(1, 0); true }
                onLongClick("전체 화면 전환") { writing = false; full = !full; true }
                customActions = listOf(CustomAccessibilityAction("이전 장") { turn(-1); true })
            }.pointerInput(w,h,image,full,writing,active,writing && moving) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (writing && (moving || active == null || active.damaged)) return@awaitEachGesture
                    val draw = writing
                    val shift = bound(offset,zoom)
                    val paper = Paper((w-visibleW*zoom)/2 + shift.x, (h-visibleH*zoom)/2 + shift.y,
                        visibleW*zoom,visibleH*zoom)
                    if (draw) active?.start(pens,paper.map(down.position.x, down.position.y))
                    try {
                        val start = down.position
                        val enlarged = zoom > 1f
                        var maxDistance = 0f
                        var multi = false
                        var moved: Offset
                        var duration: Long
                        do {
                            val event = awaitPointerEvent()
                            val point = event.changes.first()
                            if (event.changes.any { it.isConsumed }) return@awaitEachGesture
                            multi = multi || event.changes.size > 1
                            moved = point.position - start
                            maxDistance = max(maxDistance, moved.getDistance() / density)
                            duration = point.uptimeMillis - down.uptimeMillis
                            if (draw && !multi) {
                                active?.append(paper.map(point.position.x,point.position.y))
                            } else if (multi || enlarged) {
                                if (draw) active?.cancel()
                                val old = zoom
                                val next = (old * event.calculateZoom()).coerceIn(1f,4f)
                                val center = event.calculateCentroid(useCurrent = false)
                                if (center.isSpecified) {
                                    val relative = center - Offset(w/2,h/2)
                                    offset = bound((offset - relative) * (next/old) + relative + event.calculatePan(),next)
                                    zoom = next
                                }
                            }
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                        if (writing) {
                            if (!multi) active?.finish(model::message)
                        } else if (!multi && maxDistance <= 10 && duration >= 500L) {
                            full = !full
                        } else {
                            pageTurn(moved.x / density, moved.y / density, maxDistance, multi, enlarged)
                                ?.let { turn(it.delta, it.slideMillis) }
                        }
                    } finally {
                        if (draw) active?.cancel()
                    }
                }
            })
            if (problem) Button(onClick = { retry++ }) { Text("이 페이지를 다시 불러오기") }
        }
        if (!full) {
            HorizontalDivider(color = Line)
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp),
                horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                Tool(Glyph.Help,"사용법", Slate) { popup = "help" }
                Tool(Glyph.Left,"이전 장", Violet) { turn(-1) }
                TextButton(onClick = { popup = "page" }) {
                    Text("$displayedPage / ${score.pages}", fontSize = 16.sp, fontWeight = Bold)
                }
                Tool(Glyph.Right,"다음 장", Violet) { turn(1) }
                if (zoom > 1f) TextButton(onClick = { setScale(1f) }) { Text("원본") }
                else Tool(Glyph.Zoom,"확대", Slate) { setScale(2f) }
            }
        }
    }
    if (popup == "help") ShelfDialog("help", model.library!!,model,null,null) { popup = "" }
    else if (popup.isNotEmpty()) {
        val marks = popup == "marks"
        var text by rememberSaveable { mutableStateOf("") }
        val page = text.toIntOrNull() ?: 0
        AlertDialog(onDismissRequest = { popup = "" }, title = { Text(if (marks) "북마크" else "페이지 이동") },
            text = {
                if (marks) {
                    if (score.marks.isEmpty()) Text("위쪽의 북마크 아이콘으로 연습할 쪽을 표시해 두세요.")
                    else LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(score.marks.sorted()) { p ->
                            TextButton(onClick = { popup = ""; jump(p) }, modifier = Modifier.fillMaxWidth()) {
                                Symbol(Glyph.Mark, color = Violet, solid = true)
                                Text("   ${p}쪽", modifier = Modifier.weight(1f))
                                Symbol(Glyph.Right, color = Slate, size = 16.dp)
                            }
                        }
                    }
                } else OutlinedTextField(text, { text = it.filter(Char::isDigit).take(8) },
                    singleLine = true, label = { Text("1 ~ ${score.pages}쪽") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            },
            confirmButton = {
                if (!marks) Button(enabled = page in 1..score.pages, onClick = { popup = ""; jump(page) }) {
                    Text("이동")
                }
            }, dismissButton = { TextButton(onClick = { popup = "" }) { Text("닫기") } })
    }
}
