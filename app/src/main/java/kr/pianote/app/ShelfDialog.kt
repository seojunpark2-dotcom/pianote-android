package kr.pianote.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight.Companion.Bold
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.UUID

private val danger = Color(0xFFBB3548)

@Composable
private fun Action(icon: Glyph, text: String, tint: Color = Violet, checked: Boolean = false, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = click)
        .padding(vertical = 15.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Symbol(icon, color = tint, solid = icon == Glyph.Folder)
        Text(text, Modifier.weight(1f).padding(start = 14.dp), color = if (tint == danger) tint else Ink)
        if (checked) Symbol(Glyph.Check, color = Violet)
    }
}

@Composable
fun ShelfDialog(kind: String, lib: Library, model: PianoModel, folder: Folder?, score: Score?,
                show: (String) -> Unit) {
    val editing = kind in listOf("new", "editFolder", "rename")
    val removing = kind.startsWith("delete")
    val name = when (kind) {
        "folder", "editFolder", "deleteFolder" -> folder?.name
        "score", "rename", "move", "delete" -> score?.title
        else -> ""
    }
    if (name == null) {
        LaunchedEffect(Unit) { show("") }
        return
    }
    var draft by rememberSaveable(kind) { mutableStateOf(name) }
    var color by rememberSaveable(kind) { mutableIntStateOf(if (kind == "new") lib.folders.size % folderColors.size else folder?.color ?: 0) }
    val duplicate = editing && kind != "rename" && lib.folders.any {
        it.name.equals(draft.trim(), true) && (kind == "new" || it.id != folder?.id)
    }
    val title = when (kind) {
        "new" -> "새 폴더"
        "rename" -> "악보 제목 편집"
        "editFolder" -> "폴더 편집"
        "move" -> "폴더로 이동"
        "delete" -> "악보를 삭제할까요?"
        "deleteFolder" -> "폴더를 삭제할까요?"
        "help" -> "연주 중 사용법"
        else -> name
    }
    fun save() {
        when (kind) {
            "rename" -> model.edit { lib -> lib.change(score!!.id) { it.rename(draft) } }
            "new" -> model.edit { it.copy(folders = it.folders + Folder(UUID.randomUUID().toString(),draft.trim(),color)) }
            "editFolder" -> model.edit { l -> l.copy(folders = l.folders.map {
                if (it.id == folder!!.id) it.copy(name = draft.trim(), color = color) else it
            }) }
            "delete" -> model.delete(score!!)
            "deleteFolder" -> model.edit { it.removeFolder(folder!!.id) }
        }
        show(if (kind == "deleteFolder") "removed" else "")
    }
    AlertDialog(onDismissRequest = { show("") }, title = {
        Text(title, fontSize = 21.sp, fontWeight = Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            when {
                kind == "help" -> Text("악보나 여백을 한 번 누르거나 왼쪽으로 밀면 다음 장으로 넘어가요. 오른쪽으로 밀면 이전 장으로 돌아가요.\n\n연필을 누르면 필기를 시작해요. 필기 중에는 아래쪽 화살표로 장을 넘기고 두 손가락으로 화면을 움직여요.\n\n두 손가락으로 확대하고 한 손가락으로 움직여 보세요. 읽기 모드에서는 확대 중에도 한 번 누르면 다음 장이 열려요.\n\n전체 화면에서는 길게 누르거나 뒤로 가면 도구가 다시 보여요. 마지막으로 본 쪽은 자동 저장돼요.", lineHeight = 24.sp)
                editing -> {
                    OutlinedTextField(value = draft, onValueChange = { draft = it.take(if (kind == "rename") 160 else 40) },
                        label = { Text(if (kind == "rename") "제목" else "폴더 이름") },
                        singleLine = true, isError = duplicate, shape = RoundedCornerShape(14.dp))
                    if (duplicate) Text("이미 있는 폴더 이름이에요", color = danger)
                    if (kind != "rename") Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                        .padding(top = 18.dp)) {
                        folderColors.forEachIndexed { i, tint ->
                            Box(Modifier.size(41.dp).clickable { color = i }.padding(5.dp)
                                .clip(CircleShape).background(tint).semantics {
                                    contentDescription = listOf("보라", "파랑", "주황", "초록", "분홍", "남색")[i]
                                    selected = i == color
                                }, contentAlignment = Alignment.Center) {
                                if (color == i) Symbol(Glyph.Check, color = Color.White, size = 18.dp)
                            }
                        }
                    }
                }
                kind == "folder" -> {
                    Action(Glyph.Edit, "폴더 편집") { show("editFolder") }
                    Action(Glyph.Trash, "폴더 삭제", danger) { show("deleteFolder") }
                }
                kind == "score" -> {
                    Action(Glyph.Edit, "제목 편집") { show("rename") }
                    Action(Glyph.Folder, "폴더로 이동") { show("move") }
                    Action(Glyph.Trash, "악보 삭제", danger) { show("delete") }
                }
                kind == "move" -> {
                    (listOf(Folder("", "미분류", 0)) + lib.folders).forEach { f ->
                        Action(Glyph.Folder, f.name, if (f.id.isEmpty()) Slate else folderColors[f.color],
                            score!!.folder == f.id) {
                            model.edit { l -> l.change(score.id) { it.copy(folder = f.id) } }
                            show("")
                        }
                    }
                }
                kind == "delete" -> Text("‘$name’의 앱 내 복사본과 북마크가 삭제돼요. 원본 PDF는 기기에 남아요.")
                kind == "deleteFolder" -> Text("‘$name’의 악보는 그대로 두고 미분류로 옮겨요.")
            }
        }
    }, confirmButton = {
        if (editing || removing) Button(onClick = ::save, enabled = !editing || (draft.isNotBlank() && !duplicate),
            colors = ButtonDefaults.buttonColors(containerColor = if (removing) danger else Violet)) {
            Text(if (removing) "삭제" else if (kind == "new") "만들기" else "저장")
        } else TextButton(onClick = { show("") }) { Text("닫기") }
    }, dismissButton = {
        if (editing || removing) TextButton(onClick = { show("") }) { Text("취소") }
    })
}
