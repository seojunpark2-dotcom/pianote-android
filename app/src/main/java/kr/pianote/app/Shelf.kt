package kr.pianote.app

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight.Companion.Bold
import androidx.compose.ui.text.font.FontWeight.Companion.Medium
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun Tool(icon: Glyph, label: String, color: Color = Ink, solid: Boolean = false, click: () -> Unit) {
    IconButton(onClick = click) { Symbol(icon, label, color, solid = solid) }
}

@Composable
fun Shelf(lib: Library, model: PianoModel) {
    var tab by rememberSaveable { mutableStateOf(Tab.All) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val folder = lib.folders.find { it.id == selected }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var destination by rememberSaveable { mutableStateOf("") }
    var dialog by rememberSaveable { mutableStateOf("") }
    var target by rememberSaveable { mutableStateOf("") }
    var sorting by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            tab = Tab.All
            query = ""
            searching = false
            model.importPdfs(uris, destination)
        }
    }
    fun add() {
        if (!model.busy) {
            destination = folder?.id.orEmpty()
            launcher.launch(arrayOf("application/pdf"))
        }
    }
    fun go(next: Tab) {
        tab = next
        selected = null
        searching = false
        query = ""
    }
    fun back() {
        if (searching) { searching = false; query = "" } else go(Tab.All)
    }
    BackHandler(searching || tab != Tab.All || folder != null) { back() }

    val order = if (tab == Tab.Recent) Order.Viewed else lib.order
    val results = remember(lib, tab, folder, query) { lib.visible(order, tab, folder?.id, query) }
    val grid = rememberSaveable(tab, selected, query, order, lib.grid, saver = LazyGridState.Saver) {
        LazyGridState()
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(searching) { if (searching) focus.requestFocus() }
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().imePadding()
        .onPreviewKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when {
                e.isCtrlPressed && e.key == Key.F -> searching = true
                e.isCtrlPressed && e.key == Key.O -> add()
                e.isCtrlPressed && e.key == Key.N -> dialog = "new"
                e.isCtrlPressed && e.key == Key.One -> go(Tab.All)
                e.isCtrlPressed && e.key == Key.Two -> go(Tab.Stars)
                e.isCtrlPressed && e.key == Key.Three -> go(Tab.Recent)
                e.key == Key.Escape && searching -> back()
                else -> return@onPreviewKeyEvent false
            }
            true
        }.focusable()) {
        val wide = maxWidth >= 700.dp
        val pad = if (wide) 32.dp else 20.dp
        val folderWidth = if (wide) 165.dp else ((maxWidth - pad * 2 - 20.dp) / 3).coerceIn(90.dp, 140.dp)
        Row(Modifier.fillMaxSize()) {
            if (wide) {
                Navigation(tab, true, ::go)
                VerticalDivider(color = Line)
            }
            Column(Modifier.weight(1f)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = pad, vertical = 10.dp)
                    .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (searching) {
                        OutlinedTextField(value = query, onValueChange = { query = it },
                            singleLine = true, shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.weight(1f).focusRequester(focus),
                            placeholder = { Text("악보 제목 검색") },
                            leadingIcon = { Symbol(Glyph.Search) },
                            trailingIcon = { Tool(Glyph.Close, "검색 닫기") { back() } })
                    } else {
                        Image(painterResource(R.drawable.brand), null, Modifier.size(34.dp))
                        Spacer(Modifier.width(9.dp))
                        Text("피아노트", fontWeight = Bold, fontSize = 22.sp, color = Ink,
                            letterSpacing = (-.9).sp, modifier = Modifier.weight(1f), maxLines = 1)
                        Tool(Glyph.Search,"검색") { searching = true }
                        Spacer(Modifier.width(4.dp))
                        Button(onClick = ::add, enabled = !model.busy, shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp), modifier = Modifier.height(42.dp)) {
                            Symbol(Glyph.Plus, color = Color.White, size = 18.dp)
                            Text(" 악보 추가", fontSize = 14.sp, fontWeight = Bold)
                        }
                    }
                }
                if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                LazyVerticalGrid(
                    columns = if (lib.grid) GridCells.Adaptive(142.dp) else GridCells.Fixed(1),
                    state = grid, modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(start = pad, end = pad, top = 6.dp, bottom = 20.dp)
                ) {
                    if (tab == Tab.All && !searching && folder == null) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            val last = lib.scores.filter { it.viewed > 0 }.maxByOrNull { it.viewed }
                            Banner(last, wide) { if (last == null) dialog = "help" else model.open(last) }
                        }
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Row(Modifier.padding(top = 13.dp).heightIn(min = 50.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Section("폴더")
                                Spacer(Modifier.weight(1f))
                                TextButton(onClick = { dialog = "new" }, contentPadding = PaddingValues(0.dp)) {
                                    Symbol(Glyph.Plus, color = Violet, size = 17.dp)
                                    Text(" 새 폴더", fontWeight = Bold)
                                }
                            }
                        }
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(lib.folders, key = { it.id }) { f ->
                                    val tint = folderColors[f.color]
                                    val tile = Modifier.width(folderWidth)
                                        .clip(RoundedCornerShape(17.dp)).background(tint.copy(alpha = .095f))
                                        .clickable { selected = f.id }.padding(13.dp)
                                    Row(tile, verticalAlignment = Alignment.CenterVertically) {
                                        if (wide) {
                                            Symbol(Glyph.Folder, color = tint, size = 28.dp, solid = true)
                                            Spacer(Modifier.width(12.dp))
                                        }
                                        Column {
                                            if (!wide) {
                                                Symbol(Glyph.Folder, color = tint, size = 26.dp, solid = true)
                                                Spacer(Modifier.height(6.dp))
                                            }
                                            Text(f.name, fontWeight = Bold, fontSize = 15.sp,
                                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${lib.scores.count { it.folder == f.id }}개", color = Slate, fontSize = 12.sp)
                                        }
                                    }
                                }
                                if (lib.folders.isEmpty()) item {
                                    TextButton(onClick = { dialog = "new" }) { Text("첫 폴더 만들기") }
                                }
                            }
                        }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Row(Modifier.padding(top = 16.dp).heightIn(min = 54.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            if (folder != null) Tool(Glyph.Back, "폴더 나가기") { go(Tab.All) }
                            val heading = when {
                                searching -> "검색 결과"
                                folder != null -> folder.name
                                tab == Tab.All -> "전체 악보"
                                else -> tab.label
                            }
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                Section(heading, Modifier.weight(1f, fill = false))
                                if (folder == null) Text("  ${results.size}", fontWeight = Bold,
                                    color = Violet, fontSize = 16.sp)
                                else Tool(Glyph.More, "폴더 관리") { dialog = "folder" }
                            }
                            if (tab != Tab.Recent) Box {
                                TextButton(onClick = { sorting = true }, contentPadding = PaddingValues(3.dp)) {
                                    Symbol(Glyph.Sort, color = Slate, size = 17.dp)
                                    Text(" " + order.label, fontSize = 13.sp, color = Slate)
                                }
                                DropdownMenu(expanded = sorting, onDismissRequest = { sorting = false }) {
                                    Order.entries.forEach { opt ->
                                        DropdownMenuItem(text = { Text(opt.label) }, trailingIcon = {
                                            if (order == opt) Symbol(Glyph.Check, color = Violet)
                                        }, onClick = { model.edit { it.copy(order = opt) }; sorting = false })
                                    }
                                }
                            }
                            Tool(if (lib.grid) Glyph.List else Glyph.Grid,
                                if (lib.grid) "목록 보기" else "격자 보기", Slate) {
                                model.edit { it.copy(grid = !it.grid) }
                            }
                        }
                    }
                    if (results.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                        val canAdd = tab == Tab.All && !searching
                        Column(Modifier.fillMaxWidth().padding(top = 6.dp)
                            .clip(RoundedCornerShape(20.dp)).background(Color(0xFFFAF9FE))
                            .border(1.dp, Line, RoundedCornerShape(20.dp))
                            .clickable(enabled = canAdd) { add() }.padding(25.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Symbol(if (canAdd) Glyph.File else Glyph.Note, color = Violet, size = 33.dp)
                            Spacer(Modifier.height(11.dp))
                            Text(when {
                                searching -> "일치하는 악보가 없어요"
                                tab == Tab.Stars -> "별표를 누르면 여기에 모여요"
                                tab == Tab.Recent -> "최근에 본 악보가 없어요"
                                else -> "PDF 악보를 추가해 보세요"
                            }, fontWeight = Bold, fontSize = 16.sp)
                            if (canAdd) Text("여러 파일을 한 번에 선택할 수 있어요", color = Slate,
                                fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                    items(results, key = { it.id }) { score ->
                        ScoreCard(score, lib.grid, model.store.cover(score),
                            onOpen = { model.open(score) },
                            onStar = { model.edit { l -> l.change(score.id) { it.copy(favorite = !it.favorite) } } },
                            onMore = { target = score.id; dialog = "score" })
                    }
                }
                if (!wide) {
                    HorizontalDivider(color = Line)
                    Navigation(tab, false, ::go)
                }
            }
        }
    }
    if (dialog.isNotEmpty()) ShelfDialog(dialog, lib, model, folder, lib.scores.find { it.id == target }) {
        if (it == "removed") go(Tab.All)
        dialog = if (it == "removed") "" else it
    }
}

@Composable
private fun Section(title: String, modifier: Modifier = Modifier) {
    Text(title, modifier, fontWeight = Bold, fontSize = 19.sp, letterSpacing = (-.6).sp,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun Navigation(tab: Tab, wide: Boolean, select: (Tab) -> Unit) {
    @Composable fun Entry(item: Tab, modifier: Modifier) {
        val active = item == tab
        val color = if (active) Violet else Slate
        Column(modifier.clip(RoundedCornerShape(16.dp)).clickable { select(item) }.padding(vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            val icon = when (item) { Tab.All -> Glyph.Library; Tab.Stars -> Glyph.Star; Tab.Recent -> Glyph.History }
            Symbol(icon, color = color, solid = item == Tab.Stars && active, size = 23.dp)
            Text(item.label, Modifier.padding(top = 4.dp), fontWeight = if (active) Bold else Medium,
                fontSize = 12.sp, color = color)
        }
    }
    if (wide) Column(Modifier.width(94.dp).fillMaxHeight().verticalScroll(rememberScrollState())
        .padding(horizontal = 6.dp, vertical = 22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Tab.entries.forEach { Entry(it, Modifier.fillMaxWidth().background(
            if (it == tab) Lilac else Color.Transparent, RoundedCornerShape(16.dp))) }
    } else Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Tab.entries.forEach { Entry(it, Modifier.weight(1f)) }
    }
}

@Composable
private fun Banner(last: Score?, wide: Boolean, click: () -> Unit) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(23.dp))
        .background(Brush.linearGradient(listOf(Color(0xFFF2EDFF), Color(0xFFE6DDFF), Color(0xFFD2BFFF))))
        .clickable(onClick = click)) {
        PianoArt(Modifier.align(Alignment.CenterEnd).fillMaxWidth(if (wide) .45f else .5f)
            .height(if (wide) 146.dp else 140.dp).padding(end = 4.dp))
        Column(Modifier.align(Alignment.CenterStart).fillMaxWidth(.54f)
            .padding(start = if (wide) 30.dp else 18.dp, top = 18.dp, bottom = 18.dp)) {
            Text(if (last == null) "연주 가이드" else "이어서 보기", fontWeight = Bold,
                color = Color(0xFF6234C7), fontSize = 13.sp)
            Text(last?.title ?: if (wide) "한 번 톡, 다음 장으로" else "한 번 톡,\n다음 장으로",
                Modifier.padding(vertical = 7.dp), fontSize = if (wide) 26.sp else 20.sp, fontWeight = Bold, maxLines = 2,
                overflow = TextOverflow.Ellipsis, letterSpacing = (-.6).sp, color = Color(0xFF302056))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (last == null) "사용법 보기" else "${last.page} / ${last.pages}쪽",
                    color = Color(0xFF6132C5), fontSize = 13.sp, fontWeight = Bold)
                Symbol(Glyph.Right, color = Color(0xFF6132C5), size = 15.dp)
            }
        }
    }
}

@Composable
private fun ScoreCard(score: Score, grid: Boolean, file: File, onOpen: () -> Unit,
                      onStar: () -> Unit, onMore: () -> Unit) {
    val bitmap by produceState<ImageBitmap?>(null, score.id) {
        value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.path)?.asImageBitmap() }
    }
    @Composable fun Preview(modifier: Modifier) {
        Box(modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xFFF5F3FA))
            .border(1.dp, Line, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
            bitmap?.let { Image(it, null, Modifier.fillMaxSize().padding(9.dp), contentScale = ContentScale.Fit) }
        }
    }
    @Composable fun Star() {
        Box(Modifier.clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = .90f))) {
            Tool(Glyph.Star, if (score.favorite) "즐겨찾기 해제" else "즐겨찾기 추가",
                if (score.favorite) Violet else Slate, score.favorite, onStar)
        }
    }
    @Composable fun Details(modifier: Modifier) {
        Column(modifier) {
            Text(score.title, fontSize = 15.sp, fontWeight = Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(if (score.viewed == 0L) "${score.pages}쪽" else "${score.page} / ${score.pages}쪽",
                color = Slate, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        }
    }
    val surface = Modifier.padding(vertical = 6.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onOpen)
    if (grid) Column(surface.padding(bottom = 5.dp)) {
        Box {
            Preview(Modifier.fillMaxWidth().aspectRatio(.87f))
            Box(Modifier.align(Alignment.TopEnd).padding(5.dp)) { Star() }
        }
        Row(Modifier.padding(top = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Details(Modifier.weight(1f))
            Tool(Glyph.More, score.title + " 관리", Slate, click = onMore)
        }
    } else Row(surface, verticalAlignment = Alignment.CenterVertically) {
        Preview(Modifier.size(64.dp,82.dp))
        Details(Modifier.weight(1f).padding(start = 14.dp))
        Star()
        Tool(Glyph.More, score.title + " 관리", Slate, click = onMore)
    }
}
