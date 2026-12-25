package kr.pianote.app

import android.app.Application
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

class MainActivity : ComponentActivity() {
    private val model by viewModels<PianoModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(
                primary = Violet, secondary = Violet, surface = Color.White, background = Color.White,
                surfaceContainer = Color.White, surfaceContainerHigh = Color.White,
                onSurface = Ink, onBackground = Ink, onSurfaceVariant = Slate, outline = Slate
            )) {
                Surface(Modifier.fillMaxSize()) {
                    val lib = model.library
                    val score = lib?.scores?.find { it.id == model.openId }
                    if (lib == null) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            if (model.failed) Text("보관함을 읽을 수 없어요. 앱을 다시 열어 주세요.")
                            else CircularProgressIndicator()
                        }
                    } else {
                        val state = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                        if (score == null) state.SaveableStateProvider("shelf") {
                            Shelf(lib, model)
                        } else key(score.id) { Reader(score, model, window) }
                    }
                }
            }
        }
    }
}

class PianoApp : Application() {
    val collection by lazy { CollectionStore(this) }
}

class PianoModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {
    private val collection = (app as PianoApp).collection
    val store get() = collection.store
    val library get() = collection.library
    val failed get() = collection.failed
    val busy get() = collection.busy
    var openId by mutableStateOf(saved.get<String>("open"))
        private set

    fun message(text: String) = collection.message(text)
    fun edit(change: (Library) -> Library) = collection.edit(change)
    fun delete(score: Score) = collection.delete(score)
    fun importPdfs(uris: List<Uri>, folder: String) = collection.importPdfs(uris, folder)

    fun open(score: Score) {
        openId = score.id
        saved["open"] = score.id
        edit { it.change(score.id) { current -> current.copy(viewed = System.currentTimeMillis()) } }
    }

    fun close() {
        openId = null
        saved.remove<String>("open")
    }
}

// One writer per application, including while an Activity is being recreated.
class CollectionStore(private val app: Application) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val writes = Mutex()
    lateinit var store: Store
        private set
    var library by mutableStateOf<Library?>(null)
        private set
    var failed by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set
    init {
        scope.launch {
            try {
                library = withContext(Dispatchers.IO) {
                    store = Store(File(app.filesDir, "scores"))
                    store.recover()
                }
            } catch (e: Exception) { failed = true }
        }
    }

    fun message(text: String) = Toast.makeText(app, text, Toast.LENGTH_SHORT).show()

    // Serialize read-modify-write operations, including changes made during a long import.
    private suspend fun persist(change: (Library) -> Library): Boolean = writes.withLock {
        val before = library ?: return false
        val next = change(before)
        if (next == before) return true
        try {
            withContext(Dispatchers.IO + NonCancellable) { store.write(next) }
            library = next
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            message("저장하지 못했어요. 남은 저장 공간을 확인해 주세요.")
            false
        }
    }

    fun edit(change: (Library) -> Library) {
        scope.launch { persist(change) }
    }

    fun delete(score: Score) {
        scope.launch {
            val removed = persist { lib -> lib.copy(scores = lib.scores.filterNot { it.id == score.id }) }
            if (removed) withContext(Dispatchers.IO) { store.delete(score) }
        }
    }

    fun importPdfs(uris: List<Uri>, folder: String) {
        if (busy || uris.isEmpty()) return
        busy = true
        scope.launch {
            try {
                val added = importBatch(uris, folder, load = { uri, requested ->
                        withContext(Dispatchers.IO) {
                            val resolver = app.contentResolver
                            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME),
                                null, null, null)?.use {
                                if (it.moveToFirst()) it.getString(0) else null
                            } ?: "악보.pdf"
                            store.addPdf(name, requested, checkNotNull(resolver.openInputStream(uri)))
                        }
                }, save = { score ->
                    val ok = persist { lib ->
                        val actual = if (lib.folders.any { it.id == folder }) score else score.copy(folder = "")
                        lib.copy(scores = lib.scores + actual)
                    }
                    if (!ok) withContext(Dispatchers.IO) { store.delete(score) }
                    ok
                })
                message(if (added == uris.size) "악보 ${added}개를 추가했어요"
                    else "${added}개 추가 · ${uris.size - added}개 실패\n파일의 암호, 손상 여부와 저장 공간을 확인해 주세요.")
            } finally { busy = false }
        }
    }
}
