package com.vagabundo.telemoto.ui.screens

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.vagabundo.telemoto.TelemotoApp
import com.vagabundo.telemoto.data.RideMode
import com.vagabundo.telemoto.data.RideSummary
import com.vagabundo.telemoto.ui.Amber
import com.vagabundo.telemoto.ui.LocalTm
import com.vagabundo.telemoto.ui.components.Ico
import com.vagabundo.telemoto.ui.components.TmIcon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.TilesOverlay
import kotlin.math.cos

private class Trk(val ride: RideSummary, val pts: List<Pair<Double, Double>>)

/**
 * Harita sekmesi: tüm sürüşler üst üste. Performans turuncu, ekonomi yeşil.
 * Bir ize dokununca altta sürüş kartı açılır.
 */
@Composable
fun MapScreen(onOpenRide: (String) -> Unit) {
    val t = LocalTm.current
    val app = LocalContext.current.applicationContext as TelemotoApp
    val preview = LocalInspectionMode.current
    var tracks by remember { mutableStateOf<List<Trk>>(emptyList()) }
    var selected by remember { mutableStateOf<String?>(null) }
    var filter by remember { mutableStateOf<RideMode?>(null) }
    var fitKey by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        tracks = if (preview) app.store.list().map { Trk(it, app.store.track(it.id)) }.filter { it.pts.size > 1 }
        else withContext(Dispatchers.IO) { app.store.list().map { Trk(it, app.store.track(it.id)) }.filter { it.pts.size > 1 } }
    }
    val shown = tracks.filter { filter == null || it.ride.mode == filter }

    Box(Modifier.fillMaxSize()) {
        if (preview) TracksPreview(shown, selected, Modifier.fillMaxSize())
        else TracksMap(shown, selected, fitKey, Modifier.fillMaxSize()) { selected = it }

        // Üstte filtre
        Row(Modifier.align(Alignment.TopStart).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf<Pair<RideMode?, String>>(null to "Tümü (${tracks.size})", RideMode.PERF to "Performans", RideMode.ECO to "Ekonomi").forEach { (m, label) ->
                val sel = m == filter
                Text(
                    label, color = if (sel) Color(0xFF15120A) else t.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.shadow(4.dp, RoundedCornerShape(50)).clip(RoundedCornerShape(50)).background(if (sel) Amber else t.surf)
                        .clickable { filter = m; selected = null; fitKey++ }.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
        // Sağda: tümünü sığdır
        Column(Modifier.align(Alignment.TopEnd).padding(top = 64.dp, end = 12.dp).shadow(6.dp, RoundedCornerShape(12.dp)).clip(RoundedCornerShape(12.dp)).background(t.surf)) {
            Box(Modifier.size(48.dp).clickable { selected = null; fitKey++ }, contentAlignment = Alignment.Center) { TmIcon(Ico.GPS, t.ink, 22.dp) }
        }
        // Seçili sürüş kartı
        val sel = tracks.firstOrNull { it.ride.id == selected }
        if (sel != null) {
            Box(Modifier.align(Alignment.BottomCenter).padding(12.dp).fillMaxWidth().shadow(10.dp, RoundedCornerShape(16.dp))) {
                RideRow(sel.ride) { onOpenRide(sel.ride.id) }
            }
        } else if (tracks.isEmpty()) {
            Text(
                "Henüz sürüş yok — kaydettiğin her sürüş burada üst üste görünür.",
                color = t.ink, fontSize = 13.sp,
                modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp).clip(RoundedCornerShape(12.dp)).background(t.surf).border(1.dp, t.line, RoundedCornerShape(12.dp)).padding(12.dp),
            )
        }
    }
}

@Composable
private fun TracksMap(tracks: List<Trk>, selected: String?, fitKey: Int, modifier: Modifier, onSelect: (String?) -> Unit) {
    val t = LocalTm.current
    val holder = remember { arrayOfNulls<MapView>(1) }
    val selRef = remember { arrayOfNulls<(String?) -> Unit>(1) }
    selRef[0] = onSelect
    val lastFit = remember { intArrayOf(-1) }
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            MapView(ctx).apply {
                setTileSource(TileSourceFactory.MAPNIK)
                setMultiTouchControls(true)
                zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
                if (!t.light) overlayManager.tilesOverlay.setColorFilter(TilesOverlay.INVERT_COLORS)
                overlays.add(org.osmdroid.views.overlay.MapEventsOverlay(object : org.osmdroid.events.MapEventsReceiver {
                    override fun singleTapConfirmedHelper(p: GeoPoint): Boolean { selRef[0]?.invoke(null); return true }
                    override fun longPressHelper(p: GeoPoint) = false
                }))
                holder[0] = this
            }
        },
        update = { mv ->
            // İzleri yeniden kur (sürüş sayısı küçük, ~400 nokta/iz)
            mv.overlays.removeAll { it is Polyline }
            val ordered = tracks.sortedBy { it.ride.id == selected }   // seçili en üstte
            ordered.forEach { tr ->
                val line = Polyline(mv)
                line.setPoints(tr.pts.map { GeoPoint(it.first, it.second) })
                val base = if (tr.ride.mode == RideMode.ECO) t.green else Amber
                val isSel = tr.ride.id == selected
                line.outlinePaint.color = base.copy(alpha = if (selected == null || isSel) 0.9f else 0.35f).toArgb()
                line.outlinePaint.strokeWidth = if (isSel) 14f else 8f
                line.outlinePaint.strokeCap = Paint.Cap.ROUND
                line.infoWindow = null
                line.setOnClickListener { _, _, _ -> selRef[0]?.invoke(tr.ride.id); true }
                mv.overlays.add(line)
            }
            if (lastFit[0] != fitKey && tracks.isNotEmpty()) {
                lastFit[0] = fitKey
                val all = tracks.flatMap { it.pts }.map { GeoPoint(it.first, it.second) }
                val box = BoundingBox.fromGeoPoints(all).increaseByScale(1.2f)
                if (mv.width > 0) mv.zoomToBoundingBox(box, true) else mv.addOnFirstLayoutListener { _, _, _, _, _ -> mv.zoomToBoundingBox(box, false) }
            }
            mv.invalidate()
        },
        onRelease = { it.onDetach() },
    )
}

/** Ekran görüntüsü testleri için harita karosuz çizim. */
@Composable
private fun TracksPreview(tracks: List<Trk>, selected: String?, modifier: Modifier) {
    val t = LocalTm.current
    Canvas(modifier) {
        drawRect(if (t.light) Color(0xFFE6EBEF) else Color(0xFF11161B))
        val grid = if (t.light) Color(0xFFD6DDE3) else Color(0xFF1A2128)
        var gx = 0f; while (gx < size.width) { drawLine(grid, Offset(gx, 0f), Offset(gx, size.height), 1f); gx += 60f }
        var gy = 0f; while (gy < size.height) { drawLine(grid, Offset(0f, gy), Offset(size.width, gy), 1f); gy += 60f }
        val all = tracks.flatMap { it.pts }
        if (all.size < 2) return@Canvas
        val k = cos(Math.toRadians(all[0].first))
        val minX = all.minOf { it.second * k }; val maxX = all.maxOf { it.second * k }
        val minY = all.minOf { it.first }; val maxY = all.maxOf { it.first }
        val pad = 60f
        val s = minOf((size.width - 2 * pad) / (maxX - minX).coerceAtLeast(1e-9), (size.height - 2 * pad) / (maxY - minY).coerceAtLeast(1e-9))
        val ox = (size.width - (maxX - minX) * s) / 2; val oy = (size.height - (maxY - minY) * s) / 2
        tracks.forEach { tr ->
            val p = Path()
            tr.pts.forEachIndexed { i, (la, lo) ->
                val x = (ox + (lo * k - minX) * s).toFloat(); val y = (oy + (maxY - la) * s).toFloat()
                if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
            }
            val c = if (tr.ride.mode == RideMode.ECO) t.green else Amber
            drawPath(p, c.copy(alpha = 0.9f), style = Stroke(if (tr.ride.id == selected) 14f else 8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
