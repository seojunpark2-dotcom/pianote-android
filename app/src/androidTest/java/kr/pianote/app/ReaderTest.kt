package kr.pianote.app

import android.graphics.pdf.PdfDocument
import androidx.activity.compose.setContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.SavedStateHandle
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ReaderTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun twoPages() = ByteArrayOutputStream().also { bytes ->
        val pdf = PdfDocument()
        try {
            listOf(android.graphics.Color.RED, android.graphics.Color.BLUE).forEachIndexed { i, color ->
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(400, 600, i + 1).create())
                page.canvas.drawColor(color)
                pdf.finishPage(page)
            }
            pdf.writeTo(bytes)
        } finally { pdf.close() }
    }.toByteArray().inputStream()

    @Test fun tapReplacesPageAndSwipesSlideBrieflyInBothDirections() {
        val activity = ui.activity
        val model = ui.runOnIdle { PianoModel(activity.application, SavedStateHandle()) }
        ui.waitUntil(10_000) { model.library != null }
        val score = model.store.addPdf("turn.pdf", "", twoPages())
        try {
            ui.runOnIdle { activity.setContent { Reader(score, model, activity.window) } }
            fun label(n: Int) = "turn, 2쪽 중 ${n}쪽"
            fun page(n: Int) = ui.onNodeWithContentDescription(label(n))
            fun colors(n: Int): List<Color> {
                val pixels = page(n).captureToImage().toPixelMap()
                return (0 until pixels.width step 8).map { pixels[it, pixels.height / 2] }
                    .filter { it == Color.Red || it == Color.Blue }.distinct()
            }
            ui.waitUntil(10_000) { colors(1) == listOf(Color.Red) }
            // PDF rendering uses real IO. Start timing only when the new sheet is ready.
            val clock = ui.mainClock
            clock.autoAdvance = false
            fun awaitPage(n: Int) = ui.waitUntil(10_000) {
                clock.advanceTimeByFrame()
                ui.onAllNodesWithContentDescription(label(n)).fetchSemanticsNodes().isNotEmpty()
            }
            page(1).performTouchInput { click() }
            awaitPage(2)
            clock.advanceTimeByFrame()
            assertEquals(listOf(Color.Blue), colors(2))

            for (target in listOf(1, 2)) {
                page(3 - target).performTouchInput { if (target == 1) swipeRight() else swipeLeft() }
                awaitPage(target)
                clock.advanceTimeBy(64)
                assertEquals(listOf(Color.Red, Color.Blue), colors(target))
                clock.advanceTimeBy(80)
                assertEquals(listOf(if (target == 1) Color.Red else Color.Blue), colors(target))
            }
            page(2).performTouchInput { swipeRight() }
            awaitPage(1)
            clock.advanceTimeBy(64)
            page(1).performTouchInput { click() }
            awaitPage(2)
            clock.advanceTimeByFrame()
            assertEquals(listOf(Color.Blue), colors(2))
        } finally {
            ui.mainClock.autoAdvance = true
            ui.runOnIdle { activity.setContent {} }
            model.store.delete(score)
        }
    }
}
