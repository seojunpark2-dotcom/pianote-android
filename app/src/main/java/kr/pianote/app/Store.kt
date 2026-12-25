package kr.pianote.app

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.AtomicFile
import androidx.core.graphics.createBitmap
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlin.math.max
import kotlin.math.roundToInt

suspend fun <T> importBatch(
    sources: List<T>, folder: String,
    load: suspend (T, String) -> Score,
    save: suspend (Score) -> Boolean
): Int {
    var added = 0
    for (source in sources) {
        val score = try {
            load(source, folder)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) { continue }
        if (save(score)) added++
    }
    return added
}

class Store(private val dir: File) {
    init { check(dir.isDirectory || dir.mkdirs()) }

    private val catalog = AtomicFile(File(dir, "library.json"))
    private fun pdf(score: Score) = File(dir, score.id + ".pdf")
    fun cover(score: Score) = File(dir, score.id + ".jpg")

    // Only called on startup, before imports can start, in the app's private scores directory.
    fun recover(): Library {
        val library = read()
        val ids = library.scores.mapTo(hashSetOf()) { it.id }
        dir.listFiles()?.forEach { file ->
            if (file.name.matches(Regex("""[^.]+\.\d+\.ink(\.new|\.bak)?""")) &&
                file.name.substringBefore('.') !in ids) file.delete()
            if ((file.extension == "pdf" || file.extension == "jpg") && file.nameWithoutExtension !in ids) {
                file.delete()
            }
        }
        return library
    }

    fun read(): Library {
        val bytes = try {
            catalog.readFully()
        } catch (e: java.io.FileNotFoundException) {
            if (catalog.baseFile.exists()) throw e
            return Library()
        }
        val json = JSONObject(String(bytes, Charsets.UTF_8))
        val folders = json.getJSONArray("folders")
        val scores = json.getJSONArray("scores")
        return Library(
            List(scores.length()) { index ->
                val s = scores.getJSONObject(index)
                val marks = s.getJSONArray("marks")
                Score(s.getString("id"), s.getString("title"), s.getInt("pages"),
                    s.getLong("created"), s.getLong("viewed"), s.getString("folder"),
                    s.getBoolean("favorite"), s.getInt("page"),
                    List(marks.length()) { marks.getInt(it) }.toSet())
            },
            List(folders.length()) { index ->
                val f = folders.getJSONObject(index)
                Folder(f.getString("id"), f.getString("name"), f.getInt("color"))
            },
            Order.valueOf(json.getString("order")), json.getBoolean("grid")
        )
    }

    fun write(library: Library) {
        val bytes = JSONObject()
            .put("grid", library.grid).put("order", library.order.name)
            .put("folders", JSONArray(library.folders.map {
                JSONObject().put("id", it.id).put("name", it.name).put("color", it.color)
            }))
            .put("scores", JSONArray(library.scores.map {
                JSONObject().put("id", it.id).put("title", it.title).put("created", it.created)
                    .put("viewed", it.viewed).put("folder", it.folder).put("favorite", it.favorite)
                    .put("page", it.page).put("pages", it.pages).put("marks", JSONArray(it.marks))
            })).toString().toByteArray()
        val stream = catalog.startWrite()
        try {
            stream.write(bytes)
            catalog.finishWrite(stream)
        } catch (e: Exception) {
            catalog.failWrite(stream)
            throw e
        }
    }

    fun addPdf(name: String, folder: String, input: InputStream): Score {
        val title = name.replace(Regex("(?i)\\.pdf$"), "").trim().take(160).ifBlank { "제목 없는 악보" }
        val score = Score(UUID.randomUUID().toString(), title, 1, System.currentTimeMillis(), folder = folder)
        try {
            input.use { source -> pdf(score).outputStream().use { source.copyTo(it) } }
            val count = withPdf(score) { it.pageCount }
            require(count > 0)
            val thumbnail = render(score, 1, 540)
            try {
                cover(score).outputStream().use {
                    check(thumbnail.compress(Bitmap.CompressFormat.JPEG, 88, it))
                }
            } finally { thumbnail.recycle() }
            return score.copy(pages = count)
        } catch (e: Exception) {
            delete(score)
            throw e
        }
    }

    private fun <T> withPdf(score: Score, block: (PdfRenderer) -> T): T {
        val descriptor = ParcelFileDescriptor.open(pdf(score), ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = try { PdfRenderer(descriptor) } catch (e: Exception) {
            descriptor.close()
            throw e
        }
        return renderer.use(block)
    }

    fun render(score: Score, page: Int, longSide: Int): Bitmap = withPdf(score) { pdf ->
        pdf.openPage(page - 1).use { sheet ->
            require(sheet.width > 0 && sheet.height > 0)
            val scale = longSide.coerceIn(1, 2800).toFloat() / max(sheet.width, sheet.height)
            val bmp = createBitmap(max(1, (sheet.width * scale).roundToInt()),
                max(1, (sheet.height * scale).roundToInt()), Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.WHITE)
            sheet.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bmp
        }
    }

    private fun ink(id: String, page: Int) = AtomicFile(File(dir, "$id.$page.ink"))
    val unsaved = java.util.concurrent.ConcurrentHashMap<Pair<String,Int>, List<Trace>>()

    @Synchronized
    fun readInk(id: String, page: Int): List<Trace> {
        val file = ink(id, page)
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return emptyList()
        return file.openRead().buffered().let { java.io.DataInputStream(it) }.use { input ->
            check(input.readInt() == 1)
            List(input.readInt().also { require(it in 0..input.available()/20) }) {
                Trace(input.readInt(), input.readFloat(), List(input.readInt().also { require(it in 1..input.available()/8) }) {
                    Dot(input.readFloat(), input.readFloat())
                })
            }
        }
    }

    @Synchronized
    fun writeInk(id: String, page: Int, lines: List<Trace>) {
        if (!File(dir, "$id.pdf").isFile) return
        val file = ink(id, page)
        val stream = file.startWrite()
        try {
            val out = java.io.DataOutputStream(stream.buffered())
            out.writeInt(1)
            out.writeInt(lines.size)
            lines.forEach { line ->
                out.writeInt(line.color)
                out.writeFloat(line.width)
                out.writeInt(line.points.size)
                line.points.forEach { out.writeFloat(it.x); out.writeFloat(it.y) }
            }
            out.flush()
            stream.fd.sync()
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
    }

    @Synchronized
    fun delete(score: Score) {
        unsaved.keys.removeIf { it.first == score.id }
        dir.listFiles()?.filter { it.name.startsWith(score.id + ".") && ".ink" in it.name }
            ?.forEach { it.delete() }
        pdf(score).delete()
        cover(score).delete()
    }
}
