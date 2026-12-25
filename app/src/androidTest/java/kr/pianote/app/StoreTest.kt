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
    @Test fun gesturesSaveWithoutExplicitWrite() = runBlocking {
        File(root,"score.pdf").createNewFile()
        suspend fun reload() = InkPage.load(store,"score",1)
        val page = reload()
        val pen = Pens()
        page.start(pen,Dot(10f,10f))
        page.append(null)
        page.append(Dot(80f,80f))
        page.finish { error(it) }
        assertEquals(2,reload().lines.size)
        pen.mode = BrushMode.Highlight
        pen.width = 19f
        page.start(pen,Dot(20f,50f))
        page.finish { error(it) }
        val highlight = reload().lines.last()
        assertEquals(19f,highlight.width)
        assertTrue((highlight.color ushr 24) in 80..110)
        pen.mode = BrushMode.Erase
        page.start(pen,Dot(20f,50f))
        page.finish { error(it) }
        assertEquals(2,reload().lines.size)
        page.undo { error(it) }
        assertEquals(highlight,reload().lines.last())
        File(root,"score.1.ink").writeText("broken")
        assertTrue(reload().damaged)
        store.recover()
        assertFalse(File(root,"score.1.ink").exists())
        root.deleteRecursively()
        Unit
    }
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
        val marks = listOf(Trace(0x55ffff00,12f,listOf(Dot(11f,22f), Dot(50f,60f))))
        store.writeInk(score.id, 2, marks)
        assertEquals(marks, Store(root).readInk(score.id, 2))
        assertTrue(store.readInk(score.id, 1).isEmpty())
        store.writeInk(score.id, 3, marks)
        store.writeInk(score.id, 3, emptyList())
        assertTrue(store.readInk(score.id, 3).isEmpty())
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
        assertTrue(store.readInk(score.id, 2).isEmpty())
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
