package kr.pianote.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.PathParser
import kotlin.math.min

val Violet = Color(0xFF7145E8)
val Ink = Color(0xFF201D34)
val Slate = Color(0xFF706D83)
val Lilac = Color(0xFFF2EDFF)
val Line = Color(0xFFEAE7F2)
val folderColors = listOf(Violet, Color(0xFF278FCA), Color(0xFFE6864A),
    Color(0xFF1BA583), Color(0xFFDE618F), Color(0xFF6376D6))

enum class Glyph(val d: String) {
    Marker("M5 17L15 3l6 5 -10 13 -6 -4ZM4 17l-2 4h8M10 11l6 5"),
    Eraser("M3 13L13 3l8 8 -10 10H8l-5 -5Q2 14 3 13M7 9l8 8M10 21h11"),
    Undo("M9 4L3 10l6 6M3 10h11a7 7 0 0 1 7 7v3"),
    Library("M4 4v16M9 4v16M14 5l4 -1 3.5 15 -4 1Z"),
    Star("M12 2.6l3 6.1 6.8 1 -4.9 4.8 1.15 6.7L12 18l-6.05 3.2 1.15 -6.7 -4.9 -4.8 6.8 -1Z"),
    History("M3 4v5h5M3.4 9a9 9 0 1 1 -.1 5.8M12 7v5l3.5 2"),
    Folder("M2.5 7v-1q0 -2 2 -2H9l2.5 2.5h8q2 0 2 2V18q0 2 -2 2h-15q-2 0 -2 -2Z"),
    Search("M17.5 10.5a7 7 0 1 1 -14 0 7 7 0 1 1 14 0M16 16l5 5"),
    Plus("M12 4v16M4 12h16"), Close("M5 5l14 14M5 19L19 5"),
    Grid("M3 3h7v7H3ZM14 3h7v7h-7ZM3 14h7v7H3ZM14 14h7v7h-7Z"),
    List("M8 5h13M8 12h13M8 19h13M3 5h.5M3 12h.5M3 19h.5"),
    Sort("M6 3v18M2.5 17L6 21l3.5 -4M11 5h10M11 10h7M11 15h4"),
    More("M5 12h.1M12 12h.1M19 12h.1"),
    Left("M15 5l-7 7 7 7"), Right("M9 5l7 7 -7 7"), Back("M20 12H4M11 5l-7 7 7 7"),
    Down("M6 9l6 6 6 -6"), Check("M4 12l5 5L20 6"),
    Mark("M5.5 5Q5.5 3 7.5 3h9q2 0 2 2v16L12 17l-6.5 4Z"),
    Marks("M3 5h9M3 11h8M3 17h9M15 4h6v11l-3 -2 -3 2Z"),
    Edit("M4 16L16 4q1.5 -1.5 3 0l1 1q1.5 1.5 0 3L8 20l-5 1Z M14 6l4 4"),
    Trash("M3 6h18M9 6V3h6v3M5.5 6l1 15h11l1 -15M10 10v7M14 10v7"),
    Full("M3 9V3h6M15 3h6v6M21 15v6h-6M9 21H3v-6"),
    Exit("M9 3v6H3M15 3v6h6M21 15h-6v6M9 21v-6H3"),
    Zoom("M17.5 10.5a7 7 0 1 1 -14 0 7 7 0 1 1 14 0M16 16l5 5M7.5 10.5h6M10.5 7.5v6"),
    File("M14 2H6q-2 0 -2 2v16q0 2 2 2h12q2 0 2 -2V8L14 2V8h6M12 11v7M8.5 14.5h7"),
    Help("M21.5 12a9.5 9.5 0 1 1 -19 0 9.5 9.5 0 1 1 19 0M9.3 9a2.8 2.8 0 1 1 4.5 2.2Q12 12.3 12 14M12 17v.2"),
    Note("M9 17V6l11 -3v11M9 17a3.5 2.7 0 1 1 -7 0 3.5 2.7 0 1 1 7 0M20 14a3.5 2.7 0 1 1 -7 0 3.5 2.7 0 1 1 7 0")
}

private fun shape(d: String) = PathParser.createPathFromPathData(d)!!.asComposePath()

@Composable
fun Symbol(glyph: Glyph, label: String? = null, color: Color = Ink, size: Dp = 22.dp, solid: Boolean = false) {
    val path = remember(glyph) { shape(glyph.d) }
    Canvas(Modifier.size(size).semantics { if (label != null) contentDescription = label }) {
        scale(this.size.width / 24f, pivot = Offset.Zero) {
            if (solid) drawPath(path, color)
            drawPath(path, color, style = Stroke(if (glyph == Glyph.More) 3.4f else 1.9f,
                cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
fun PianoArt(modifier: Modifier) {
    val paths = remember { mutableMapOf<String, Path>() }
    Canvas(modifier) {
        fun path(d: String) = paths.getOrPut(d) { shape(d) }
        fun fill(d: String, hex: Long) = drawPath(path(d), Color(hex))
        fun shade(d: String, a: Long, b: Long, x: Float, end: Float) =
            drawPath(path(d), Brush.horizontalGradient(listOf(Color(a), Color(b)), x, end))
        val unit = min(size.width / 230, size.height / 170)
        translate((size.width - 230 * unit) / 2, (size.height - 170 * unit) / 2) {
            scale(unit, pivot = Offset.Zero) {
                fill("M28 124L126 110L211 126Q221 129 205 133L115 161Q105 164 93 159L25 132Q16 128 28 124", 0x197346D8)
                for ((x, y) in listOf(55f to 93f, 127f to 116f, 188f to 80f)) {
                    translate(x, y) {
                        shade("M-5 0H6L3 36H-2Z", 0xFF251652, 0xFF6B4EA6, -4f, 5f)
                        fill("M-2 34H3V38H-2Z", 0xFFF4B64B)
                    }
                }
                fill("M100 101L115 104V129L109 131L101 128Z", 0xFF6341AA)
                fill("M106 126L112 128L105 132L97 130Z", 0xFFFFBD50)
                shade("M48 66L98 54Q184 33 200 58V77Q200 88 165 93L135 119L48 91Z",
                    0xFF8B59EA, 0xFF311B73, 108f, 194f)
                fill("M48 66L119 45Q186 32 199 56Q206 69 171 73Q148 76 135 99Z", 0xFFAC81FF)
                fill("M58 65L127 48Q189 37 194 57Q198 65 166 70Q143 73 134 91Z", 0xFFF4B966)
                for (i in 0..9) {
                    drawLine(Color(0xFFFFE8A8), Offset(80f + 6*i, 68f + i*1.5f),
                        Offset(141f + i*5, 48f + i*1.3f), 1f)
                }
                drawLine(Color(0xFF5A3294), Offset(157f, 30f), Offset(149f, 78f), 3.2f)
                shade("M47 62L116 16Q156 0 187 20Q214 42 169 46Q142 48 134 75L134 90Z",
                    0xFF43237E, 0xFF9964F4, 56f, 181f)
                shade("M47 60L113 14Q155 -2 187 16Q212 37 170 42Q144 43 133 68L133 85Z",
                    0xFFBCA1FF, 0xFF7140D8, 60f, 179f)
                fill("M47 61L113 14Q155 -2 187 16Q151 1 114 17Z", 0xFFDBC8FF)
                fill("M48 64L135 90V111L48 84Z", 0xFF39206C)
                fill("M48 67L135 93V96L48 70Z", 0xFFFFCC76)
                fill("M48 81L135 107L119 119L32 91Z", 0xFFFFFCFF)
                for (i in 1..24) {
                    val left = Offset(48f + i*3.48f, 81f + i*1.04f)
                    drawLine(Color(0xFF9589BC), left, left + Offset(-15f, 10f), .65f)
                    if (i%7 !in listOf(0,3)) drawLine(Color(0xFF2E1C54), left, left + Offset(-9f, 5.8f), 2f)
                }
                shade("M32 91L119 118V125L32 98Z", 0xFF553192, 0xFF8952EF, 32f, 119f)
                fill("M119 118L135 106V119L119 125Z", 0xFF392060)
                fill("M32 91L48 79V84L37 93Z M119 118L135 104V110L123 120Z", 0xFF6843B6)
                fill("M75 80L82 57Q94 58 99 65Q107 63 117 70L110 91Z", 0xFF523288)
                fill("M77 77L82 54Q93 55 99 62Q108 60 117 67L111 88Q103 82 94 83Q88 77 77 77Z", 0xFFFFFFFF)
                drawLine(Color(0xFFD9CAFB), Offset(99f,62f),Offset(94f,83f),1.4f)
                for (i in 0..3) {
                    for (x in listOf(84f,101f)) {
                        val point = Offset(x - i, 61f + i*3 + (x-84)*.32f)
                        drawLine(Color(0xFFAD94DE),point,point+Offset(10f,3f),.86f)
                    }
                }
                fill("M21 50V32L41 27V45C41 51 30 53 30 47Q30 42 38 42V33L24 37V50C24 57 12 59 12 53Q12 48 21 50", 0xFF9868F2)
                fill("M207 99V78Q223 86 215 94Q215 89 210 88V101C209 108 196 109 196 103Q196 97 207 99", 0xFF865FE9)
                for ((x,y) in listOf(65f to 25f, 19f to 105f, 211f to 54f, 169f to 119f)) {
                    translate(x,y) { fill("M0 -8Q1 -1 7 0Q1 1 0 8Q-1 1 -7 0Q-1 -1 0 -8", 0xFFFFFFFF) }
                }
            }
        }
    }
}
