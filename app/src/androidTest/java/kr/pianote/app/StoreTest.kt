package kr.pianote.app

import android.graphics.pdf.PdfDocument
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking

class StoreTest {
    private val root = File(ApplicationProvider.getApplicationContext<Context>().cacheDir, UUID.randomUUID().toString())
    private val store = Store(root)
    @Test fun privateCopySurvivesRemovalOfOriginal() {
        val original = File(root, "test.PDF")
        val document = PdfDocument()
        try {
            for (page in 1..3) {
                val info = PdfDocument.PageInfo.Builder(400,600,page).create()
                val canvas = document.startPage(info)
                canvas.canvas.drawColor(if (page == 3) android.graphics.Color.BLUE else android.graphics.Color.RED)
                document.finishPage(canvas)
            }
            original.outputStream().use { document.writeTo(it) }
        } finally { document.close() }
        val score = store.addPdf(original.name, "f", original.inputStream())
        assertTrue(original.delete())
        assertEquals(3, score.pages)
        assertEquals("test", score.title)
        assertEquals("f", score.folder)
        val lib = Library(listOf(score.seek(3).toggleMark().rename("겨울")), listOf(Folder("f","솔로",0)))
        store.write(lib)
        assertEquals(lib, Store(root).read())
        assertTrue(store.cover(score).isFile)
        assertEquals(android.graphics.Color.RED, store.render(score, 1, 400).getPixel(50, 50))
        val bitmap = store.render(score, 3, 800)
        assertEquals(800, bitmap.height)
        assertEquals(android.graphics.Color.BLUE, bitmap.getPixel(120,120))
        val orphan = File(root, "detached.pdf").apply { writeText("unfinished") }
        store.recover()
        assertFalse(orphan.exists())
        assertTrue(store.cover(score).isFile)
        store.delete(score)
        assertFalse(store.cover(score).exists())
        assertTrue(runCatching { store.render(score, 1, 800) }.isFailure)
        root.deleteRecursively()
    }
    @Test fun invalidMiddleFileDoesNotAbortBatch() = runBlocking {
        val document = PdfDocument()
        val bytes = java.io.ByteArrayOutputStream()
        try {
            document.finishPage(document.startPage(PdfDocument.PageInfo.Builder(250, 380, 1).create()))
            document.writeTo(bytes)
        } finally { document.close() }
        val received = mutableListOf<Score>()
        val count = importBatch(listOf("First", "Broken", "Last"), "classic",
            load = { name, folder ->
                val input = if (name == "Broken") "bad".byteInputStream() else bytes.toByteArray().inputStream()
                store.addPdf(name, folder, input)
            }, save = { received.add(it) })
        assertEquals(2, count)
        assertEquals(listOf("First","Last"), received.map { it.title })
        assertEquals(listOf("classic","classic"), received.map { it.folder })
        root.deleteRecursively()
        Unit
    }
    @Test fun invalidImportDoesNotLeaveFiles() {
        assertTrue(runCatching { store.addPdf("bad.pdf", "", "bad file".byteInputStream()) }.isFailure)
        assertTrue(root.listFiles()!!.isEmpty())
        root.deleteRecursively()
    }
}
