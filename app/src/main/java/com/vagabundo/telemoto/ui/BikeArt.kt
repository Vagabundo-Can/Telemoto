package com.vagabundo.telemoto.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser

/**
 * Garaj ekranı için genel bir adventure motosiklet çizgi çizimi (marka/model değil).
 * 400 × 240 birimlik çizimden ölçeklenir.
 */
private enum class Tone { INK, MUTE, FAINT, ACC }

private class BikePart(val tone: Tone, val width: Float, val d: String)

private val PARTS = listOf(
    BikePart(Tone.INK, 7.0f, "M46,176 a50,50 0 1,0 100,0 a50,50 0 1,0 -100,0"),
    BikePart(Tone.MUTE, 2.5f, "M57,176 a39,39 0 1,0 78,0 a39,39 0 1,0 -78,0"),
    BikePart(Tone.INK, 3.0f, "M90,176 a6,6 0 1,0 12,0 a6,6 0 1,0 -12,0"),
    BikePart(Tone.FAINT, 1.6f, "M103.0,176.0 L133.8,185.6 M102.1,179.5 L123.9,203.2 M99.5,182.1 L106.5,213.5 M96.0,183.0 L86.4,213.8 M92.5,182.1 L68.8,203.9 M89.9,179.5 L58.5,186.5 M89.0,176.0 L58.2,166.4 M89.9,172.5 L68.1,148.8 M92.5,169.9 L85.5,138.5 M96.0,169.0 L105.6,138.2 M99.5,169.9 L123.2,148.1 M102.1,172.5 L133.5,165.5"),
    BikePart(Tone.INK, 7.0f, "M268,174 a54,54 0 1,0 108,0 a54,54 0 1,0 -108,0"),
    BikePart(Tone.MUTE, 2.5f, "M279,174 a43,43 0 1,0 86,0 a43,43 0 1,0 -86,0"),
    BikePart(Tone.INK, 3.0f, "M316,174 a6,6 0 1,0 12,0 a6,6 0 1,0 -12,0"),
    BikePart(Tone.FAINT, 1.6f, "M329.0,174.0 L363.7,184.6 M328.1,177.5 L352.8,204.0 M325.5,180.1 L333.6,215.4 M322.0,181.0 L311.4,215.7 M318.5,180.1 L292.0,204.8 M315.9,177.5 L280.6,185.6 M315.0,174.0 L280.3,163.4 M315.9,170.5 L291.2,144.0 M318.5,167.9 L310.4,132.6 M322.0,167.0 L332.6,132.3 M325.5,167.9 L352.0,143.2 M328.1,170.5 L363.4,162.4"),
    BikePart(Tone.INK, 6.0f, "M322,174 L283,74"),
    BikePart(Tone.MUTE, 3.0f, "M312,168 L274,78"),
    BikePart(Tone.INK, 4.0f, "M283,108 Q318,98 352,116"),
    BikePart(Tone.INK, 4.0f, "M268,92 L300,70 Q322,80 338,96 L306,104 Z"),
    BikePart(Tone.ACC, 4.0f, "M300,82 L316,90"),
    BikePart(Tone.INK, 4.0f, "M280,62 L296,22 Q300,18 310,22 L300,68"),
    BikePart(Tone.INK, 5.0f, "M262,58 L276,46 L292,48"),
    BikePart(Tone.MUTE, 3.0f, "M272,46 L266,30 M262,30 L272,28"),
    BikePart(Tone.INK, 4.0f, "M188,96 Q206,70 246,62 Q276,60 292,72 L282,92 Q270,112 238,116 L196,116 Z"),
    BikePart(Tone.ACC, 5.0f, "M206,98 Q236,80 276,78"),
    BikePart(Tone.INK, 5.0f, "M120,94 Q150,90 192,96"),
    BikePart(Tone.INK, 5.0f, "M60,82 Q90,80 124,90"),
    BikePart(Tone.INK, 4.0f, "M46,78 L64,74 L70,88"),
    BikePart(Tone.MUTE, 3.0f, "M60,118 Q84,104 118,112"),
    BikePart(Tone.INK, 4.0f, "M190,116 L170,150 L206,190 L262,186 L270,140 L250,116"),
    BikePart(Tone.MUTE, 3.0f, "M200,132 L254,132 M196,150 L262,150 M204,168 L258,168"),
    BikePart(Tone.INK, 4.0f, "M206,190 L262,186"),
    BikePart(Tone.MUTE, 4.0f, "M200,198 Q232,206 266,194"),
    BikePart(Tone.INK, 6.0f, "M96,176 L176,154"),
    BikePart(Tone.ACC, 4.0f, "M150,150 L172,108"),
    BikePart(Tone.INK, 4.0f, "M190,170 Q150,160 118,146 L66,128 L60,140 L112,158 Q152,172 192,180"),
    BikePart(Tone.MUTE, 4.0f, "M182,166 L204,166"),
    BikePart(Tone.MUTE, 3.0f, "M124,96 L172,112 L196,112"),
    BikePart(Tone.FAINT, 2.0f, "M20,232 L390,232"),
)

@Composable
fun BikeIllustration(modifier: Modifier = Modifier) {
    val t = LocalTm.current
    val paths = remember { PARTS.map { Triple(it.tone, it.width, PathParser().parsePathString(it.d).toPath()) } }
    Canvas(modifier) {
        val k = minOf(size.width / 400f, size.height / 240f)
        val ox = (size.width - 400f * k) / 2; val oy = (size.height - 240f * k) / 2
        translate(ox, oy) {
            scale(k, k, pivot = Offset.Zero) {
                paths.forEach { (tone, w, p) ->
                    val col = when (tone) { Tone.INK -> t.ink; Tone.MUTE -> t.mute; Tone.FAINT -> t.line; Tone.ACC -> Amber }
                    drawPath(p, col, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
        }
    }
}
