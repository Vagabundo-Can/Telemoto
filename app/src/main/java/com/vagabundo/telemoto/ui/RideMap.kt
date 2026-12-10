package com.vagabundo.telemoto.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.viewinterop.AndroidView
import com.vagabundo.telemoto.analysis.DriveEvent
import com.vagabundo.telemoto.analysis.EventType
import com.vagabundo.telemoto.data.Sample
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.TilesOverlay
import kotlin.math.abs

/** Haritada sabit etiket (maks yatış, maks hız). */
data class MapPin(val lat: Double, val lon: Double, val text: String, val color: androidx.compose.ui.graphics.Color, val fg: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.White)

/** Konum imleci + olay işaretleri + maksimum etiketleri + imleç bilgi balonu. */
private class MarkerOverlay(private val tm: TmColors, private val density: Float) : Overlay() {
    var pos: GeoPoint? = null
    var heading = 0f
    var pins: List<MapPin> = emptyList()
    var label: String? = null
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13f * density; typeface = android.graphics.Typeface.DEFAULT_BOLD }
    private val box = Paint(Paint.ANTI_ALIAS_FLAG)
    var events: List<DriveEvent> = emptyList()
    var showEvents = false
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 5f }
    private val pt = android.graphics.Point()

    override fun draw(c: Canvas, mv: MapView, shadow: Boolean) {
        if (shadow) return
        val proj = mv.projection
        if (showEvents) {
            events.forEach { e ->
                proj.toPixels(GeoPoint(e.lat, e.lon), pt)
                val x = pt.x.toFloat(); val y = pt.y.toFloat()
                when (e.type) {
                    EventType.ECO_ACCEL -> { fill.color = 0xFFFFB020.toInt(); c.drawPath(tri(x, y, true), fill) }
                    EventType.ECO_BRAKE -> { fill.color = tm.red.toArgb(); c.drawPath(tri(x, y, false), fill) }
                    EventType.STOP -> { fill.color = tm.mute.toArgb(); c.drawCircle(x, y, 12f, fill) }
                    EventType.MARK -> { fill.color = tm.ink.toArgb(); c.drawRect(x - 9, y - 9, x + 9, y + 9, fill) }
                    else -> {}
                }
            }
        } else {
            events.filter { it.type == EventType.BRAKE || it.type == EventType.HARD_BRAKE || it.type == EventType.MARK }.forEach { e ->
                proj.toPixels(GeoPoint(e.lat, e.lon), pt)
                stroke.color = if (e.type == EventType.MARK) tm.ink.toArgb() else tm.red.toArgb()
                c.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 13f, stroke)
            }
        }
        // İmleç balonu bir maks etiketinin üstüne binerse o etiketin yalnızca noktası çizilir
        val cp = pos?.let { proj.toPixels(it, null) }
        pins.forEach { pin ->
            proj.toPixels(GeoPoint(pin.lat, pin.lon), pt)
            val near = cp != null && abs(cp.x - pt.x) < 110f * density && abs(cp.y - pt.y) < 40f * density
            drawTag(c, pt.x.toFloat(), pt.y.toFloat(), pin.text, pin.color.toArgb(), pin.fg.toArgb(), dot = true, textOn = !near)
        }
        val p = pos ?: return
        proj.toPixels(p, pt)
        fill.color = 0x40FFB020
        c.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 34f, fill)
        c.save()
        c.rotate(heading, pt.x.toFloat(), pt.y.toFloat())
        val arrow = Path().apply {
            moveTo(pt.x.toFloat(), pt.y - 26f); lineTo(pt.x + 18f, pt.y + 18f); lineTo(pt.x.toFloat(), pt.y + 8f); lineTo(pt.x - 18f, pt.y + 18f); close()
        }
        fill.color = 0xFFFFB020.toInt()
        c.drawPath(arrow, fill)
        stroke.color = 0xFF0B0E11.toInt()
        c.drawPath(arrow, stroke)
        c.restore()
        label?.let { drawTag(c, pt.x.toFloat(), pt.y.toFloat() - 32f, it, if (tm.light) 0xF0FFFFFF.toInt() else 0xF0161B21.toInt(), tm.ink.toArgb(), dot = false) }
    }

    /** Noktanın üstünde, uçlu yuvarlak etiket. Ekran kenarına taşarsa içeri kaydırılır. */
    private fun drawTag(c: Canvas, x: Float, y: Float, s: String, bg: Int, fg: Int, dot: Boolean, textOn: Boolean = true) {
        if (!textOn) {
            box.color = bg; c.drawCircle(x, y, 5f * density, box)
            box.color = 0xFFFFFFFF.toInt(); c.drawCircle(x, y, 2.2f * density, box)
            return
        }
        val padH = 8f * density; val h = 24f * density; val tip = 6f * density
        val w = text.measureText(s) + 2 * padH
        val cw = c.width.toFloat()
        val left = (x - w / 2).coerceIn(4f, (cw - w - 4f).coerceAtLeast(4f))
        val bottom = y - tip - (if (dot) 4f * density else 0f)
        box.color = bg
        box.setShadowLayer(4f, 0f, 1f, 0x55000000)
        c.drawRoundRect(left, bottom - h, left + w, bottom, h / 2, h / 2, box)
        box.clearShadowLayer()
        val tri = Path().apply { moveTo(x - tip, bottom - 1); lineTo(x + tip, bottom - 1); lineTo(x, bottom + tip); close() }
        c.drawPath(tri, box)
        if (dot) {
            c.drawCircle(x, y, 5f * density, box)
            box.color = 0xFFFFFFFF.toInt(); c.drawCircle(x, y, 2.2f * density, box)
        }
        text.color = fg
        c.drawText(s, left + padH, bottom - h / 2 - (text.descent() + text.ascent()) / 2, text)
    }

    private fun tri(x: Float, y: Float, up: Boolean) = Path().apply {
        if (up) { moveTo(x, y - 14); lineTo(x + 13, y + 10); lineTo(x - 13, y + 10) } else { moveTo(x, y + 14); lineTo(x + 13, y - 10); lineTo(x - 13, y - 10) }
        close()
    }
}

private class MapHolder(val view: MapView, val marker: MarkerOverlay)

/**
 * Rota haritası. Performans: yatışa göre renkli çizgi (mavi sol, turuncu sağ). Ekonomi: olay işaretleri.
 * pts: harita için seyreltilmiş örnekler (≈1 Hz).
 */
@Composable
fun RideMap(
    pts: List<Sample>,
    events: List<DriveEvent>,
    ecoMode: Boolean,
    cursor: Sample?,
    cursorHeading: Float,
    modifier: Modifier = Modifier,
    pins: List<MapPin> = emptyList(),
    cursorLabel: String? = null,
    /** Haritaya/çizgiye dokunulunca en yakın rota noktasının pts içindeki indeksi. */
    onTapIndex: ((Int) -> Unit)? = null,
) {
    val tm = LocalTm.current
    if (androidx.compose.ui.platform.LocalInspectionMode.current) {
        // Önizleme / ekran görüntüsü testi: harita karosu yok, rota çizimi
        RoutePreview(pts, events, ecoMode, cursor, modifier, pins, cursorLabel)
        return
    }
    val holder = remember(tm.light) { arrayOfNulls<MapHolder>(1) }
    val tapRef = remember { arrayOfNulls<(Int) -> Unit>(1) }
    tapRef[0] = onTapIndex
    AndroidView(
        // Harita kendi kutusunun dışına taşıp üstteki başlığı (geri, menü, paylaş) örtmesin
        modifier = modifier.clipToBounds(),
        factory = { ctx ->
            val mv = MapView(ctx)
            mv.setTileSource(TileSourceFactory.MAPNIK)
            mv.setMultiTouchControls(true)
            mv.zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
            if (!tm.light) mv.overlayManager.tilesOverlay.setColorFilter(TilesOverlay.INVERT_COLORS)
            val marker = MarkerOverlay(tm, ctx.resources.displayMetrics.density)
            holder[0] = MapHolder(mv, marker)
            // Dokunma: çizgiye ya da haritaya — en yakın rota noktası (60 dp içinde) seçilir.
            val touch = 60f * ctx.resources.displayMetrics.density
            val onTap: (GeoPoint) -> Boolean = { gp -> nearestIndex(mv, pts, gp, touch)?.let { i -> tapRef[0]?.invoke(i); true } ?: false }
            mv.overlays.add(org.osmdroid.views.overlay.MapEventsOverlay(object : org.osmdroid.events.MapEventsReceiver {
                override fun singleTapConfirmedHelper(p: GeoPoint) = onTap(p)
                override fun longPressHelper(p: GeoPoint) = false
            }))
            buildRoute(mv, pts, tm) { gp -> onTap(gp) }
            mv.overlays.add(marker)
            val good = pts.filter { it.lat != 0.0 }
            if (good.size > 1) {
                val box = BoundingBox.fromGeoPoints(good.map { GeoPoint(it.lat, it.lon) })
                mv.addOnFirstLayoutListener { _, _, _, _, _ -> mv.zoomToBoundingBox(box.increaseByScale(1.15f), false) }
            }
            mv
        },
        update = { mv ->
            val h = holder[0] ?: return@AndroidView
            h.marker.events = events
            h.marker.showEvents = ecoMode
            h.marker.pos = cursor?.takeIf { it.lat != 0.0 }?.let { GeoPoint(it.lat, it.lon) }
            h.marker.heading = cursorHeading
            h.marker.pins = pins
            h.marker.label = cursorLabel
            mv.invalidate()
        },
        onRelease = { it.onDetach() },
    )
}

/** Ekran pikselinde dokunulan noktaya en yakın rota örneği; maxPx'ten uzaksa null. */
private fun nearestIndex(mv: MapView, pts: List<Sample>, gp: GeoPoint, maxPx: Float): Int? {
    val proj = mv.projection
    val tp = proj.toPixels(gp, null)
    val q = android.graphics.Point()
    var best = -1; var bestD = Float.MAX_VALUE
    pts.forEachIndexed { i, s ->
        if (s.lat == 0.0) return@forEachIndexed
        proj.toPixels(GeoPoint(s.lat, s.lon), q)
        val dx = (q.x - tp.x).toFloat(); val dy = (q.y - tp.y).toFloat()
        val d = dx * dx + dy * dy
        if (d < bestD) { bestD = d; best = i }
    }
    return if (best >= 0 && bestD <= maxPx * maxPx) best else null
}

private fun buildRoute(mv: MapView, pts: List<Sample>, tm: TmColors, onTap: (GeoPoint) -> Boolean) {
    if (pts.size < 2) return
    fun colorOf(lean: Float): Int {
        val k = (abs(lean) / 45f).coerceIn(0f, 1f)
        val base = when { abs(lean) < 5f -> tm.neutral; lean > 0 -> tm.right; else -> tm.left }
        val a = if (abs(lean) < 5f) 1f else 0.45f + 0.55f * k
        return base.copy(alpha = a).toArgb()
    }
    var cur = ArrayList<GeoPoint>()
    var curColor = colorOf(pts[0].lean)
    fun flush() {
        if (cur.size >= 2) {
            val line = Polyline(mv)
            line.setPoints(cur)
            line.outlinePaint.color = curColor
            line.outlinePaint.strokeWidth = 10f
            line.outlinePaint.strokeCap = Paint.Cap.ROUND
            line.infoWindow = null                     // boş baloncuk yerine imleç o noktaya gider
            line.setOnClickListener { _, _, p -> onTap(p) }
            mv.overlays.add(line)
        }
    }
    for (s in pts) {
        if (s.lat == 0.0) continue
        val c = colorOf((s.lean / 5).toInt() * 5f)
        val g = GeoPoint(s.lat, s.lon)
        if (c != curColor && cur.isNotEmpty()) {
            cur.add(g); flush()
            cur = arrayListOf(g)
            curColor = c
        } else cur.add(g)
    }
    flush()
}

@Composable
private fun RoutePreview(pts: List<Sample>, events: List<DriveEvent>, ecoMode: Boolean, cursor: Sample?, modifier: Modifier, pins: List<MapPin>, cursorLabel: String?) {
    val tm = LocalTm.current
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val style = androidx.compose.ui.text.TextStyle(fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
    androidx.compose.foundation.Canvas(modifier) {
        drawRect(if (tm.light) androidx.compose.ui.graphics.Color(0xFFE6EBEF) else androidx.compose.ui.graphics.Color(0xFF11161B))
        val grid = if (tm.light) androidx.compose.ui.graphics.Color(0xFFD6DDE3) else androidx.compose.ui.graphics.Color(0xFF1A2128)
        var gx = 0f; while (gx < size.width) { drawLine(grid, androidx.compose.ui.geometry.Offset(gx, 0f), androidx.compose.ui.geometry.Offset(gx, size.height), 1f); gx += 60f }
        var gy = 0f; while (gy < size.height) { drawLine(grid, androidx.compose.ui.geometry.Offset(0f, gy), androidx.compose.ui.geometry.Offset(size.width, gy), 1f); gy += 60f }
        val g = pts.filter { it.lat != 0.0 }
        if (g.size < 2) return@Canvas
        val k = kotlin.math.cos(Math.toRadians(g[0].lat))
        val minX = g.minOf { it.lon * k }; val maxX = g.maxOf { it.lon * k }
        val minY = g.minOf { it.lat }; val maxY = g.maxOf { it.lat }
        val pad = 30f
        val s = minOf((size.width - 2 * pad) / (maxX - minX).coerceAtLeast(1e-9), (size.height - 2 * pad) / (maxY - minY).coerceAtLeast(1e-9))
        val ox = (size.width - ((maxX - minX) * s).toFloat()) / 2; val oy = (size.height - ((maxY - minY) * s).toFloat()) / 2
        fun p(a: Double, b: Double) = androidx.compose.ui.geometry.Offset((ox + (b * k - minX) * s).toFloat(), (oy + (maxY - a) * s).toFloat())
        for (i in 1 until g.size) {
            val l = g[i].lean
            val col = when { ecoMode -> if (tm.light) androidx.compose.ui.graphics.Color(0xFF3E7C59) else androidx.compose.ui.graphics.Color(0xFF3F8F63)
                abs(l) < 5f -> tm.neutral; l > 0 -> tm.right; else -> tm.left }
            val a = (if (ecoMode || abs(l) < 5f) 1f else 0.45f + 0.55f * (abs(l) / 45f).coerceIn(0f, 1f))
            drawLine(col.copy(alpha = a), p(g[i - 1].lat, g[i - 1].lon), p(g[i].lat, g[i].lon), 9f, androidx.compose.ui.graphics.StrokeCap.Round)
        }
        events.forEach { e ->
            val c = p(e.lat, e.lon)
            when {
                ecoMode && e.type == EventType.ECO_ACCEL -> drawCircle(androidx.compose.ui.graphics.Color(0xFFFFB020), 11f, c)
                ecoMode && e.type == EventType.ECO_BRAKE -> drawCircle(tm.red, 11f, c)
                ecoMode && e.type == EventType.STOP -> drawCircle(tm.mute, 10f, c)
                !ecoMode && (e.type == EventType.BRAKE || e.type == EventType.HARD_BRAKE) -> drawCircle(tm.red, 12f, c, style = androidx.compose.ui.graphics.drawscope.Stroke(4f))
                else -> {}
            }
        }
        fun tag(at: androidx.compose.ui.geometry.Offset, s: String, bg: androidx.compose.ui.graphics.Color, fg: androidx.compose.ui.graphics.Color) {
            val lay = measurer.measure(s, style.copy(color = fg))
            val w = lay.size.width + 16.dp.toPx(); val h = 22.dp.toPx()
            val left = (at.x - w / 2).coerceIn(4f, (size.width - w - 4f).coerceAtLeast(4f))
            val top = at.y - h - 10.dp.toPx()
            drawRoundRect(bg, androidx.compose.ui.geometry.Offset(left, top), androidx.compose.ui.geometry.Size(w, h), androidx.compose.ui.geometry.CornerRadius(h / 2))
            drawText(lay, topLeft = androidx.compose.ui.geometry.Offset(left + 8.dp.toPx(), top + (h - lay.size.height) / 2))
        }
        val cc = cursor?.let { p(it.lat, it.lon) }
        pins.forEach { pin ->
            val c = p(pin.lat, pin.lon)
            drawCircle(pin.color, 5.dp.toPx(), c); drawCircle(androidx.compose.ui.graphics.Color.White, 2.dp.toPx(), c)
            val near = cc != null && abs(cc.x - c.x) < 110.dp.toPx() && abs(cc.y - c.y) < 40.dp.toPx()
            if (!near) tag(c, pin.text, pin.color, pin.fg)
        }
        cursor?.let {
            val c = p(it.lat, it.lon)
            drawCircle(androidx.compose.ui.graphics.Color(0x40FFB020), 30f, c)
            drawCircle(androidx.compose.ui.graphics.Color(0xFFFFB020), 14f, c)
            drawCircle(androidx.compose.ui.graphics.Color(0xFF0B0E11), 14f, c, style = androidx.compose.ui.graphics.drawscope.Stroke(3f))
            cursorLabel?.let { l -> tag(c, l, if (tm.light) androidx.compose.ui.graphics.Color(0xF0FFFFFF) else androidx.compose.ui.graphics.Color(0xF0161B21), tm.ink) }
        }
    }
}
