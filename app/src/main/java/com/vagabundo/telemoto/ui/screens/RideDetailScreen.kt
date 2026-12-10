package com.vagabundo.telemoto.ui.screens

import androidx.compose.foundation.gestures.draggable
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.zIndex
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import com.vagabundo.telemoto.ui.Condensed
import com.vagabundo.telemoto.ui.components.TmIcon
import kotlinx.coroutines.delay
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vagabundo.telemoto.TelemotoApp
import com.vagabundo.telemoto.analysis.Corner
import com.vagabundo.telemoto.analysis.EventType
import com.vagabundo.telemoto.analysis.FuelModel
import com.vagabundo.telemoto.analysis.RideAnalyzer
import com.vagabundo.telemoto.analysis.RideStats
import com.vagabundo.telemoto.data.RideLogFormat
import com.vagabundo.telemoto.data.RideMode
import com.vagabundo.telemoto.data.Sample
import com.vagabundo.telemoto.share.ShareCards
import com.vagabundo.telemoto.ui.Amber
import com.vagabundo.telemoto.ui.LocalTm
import com.vagabundo.telemoto.ui.MapPin
import com.vagabundo.telemoto.ui.RideMap
import com.vagabundo.telemoto.ui.components.BigValue
import com.vagabundo.telemoto.ui.components.Ico
import com.vagabundo.telemoto.ui.components.IconBtn
import com.vagabundo.telemoto.ui.components.Metric
import com.vagabundo.telemoto.ui.components.ModeBadge
import com.vagabundo.telemoto.ui.components.Panel
import com.vagabundo.telemoto.ui.components.Segmented
import com.vagabundo.telemoto.ui.components.SmallLabel
import com.vagabundo.telemoto.ui.components.durationText
import com.vagabundo.telemoto.ui.components.ecoLabel
import com.vagabundo.telemoto.ui.components.f1
import com.vagabundo.telemoto.ui.components.f2
import com.vagabundo.telemoto.ui.components.linePlot
import com.vagabundo.telemoto.ui.components.signedG
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max

private class Loaded(
    val parsed: RideLogFormat.Parsed,
    val stats: RideStats,
    /** Harita/grafik için seyreltilmiş indeksler (≈1 Hz, en çok 4000). */
    val idx: IntArray,
)

enum class DetailPanel(val label: String) { CORNERS("Virajlar"), CHART("Grafik"), GAUGE("Gösterge"), ECO("Ekonomi") }

private val SPEEDS = intArrayOf(1, 2, 4, 8, 16)

@Composable
fun RideDetailScreen(id: String, onBack: () -> Unit, initialFraction: Float = 0f, initialPanel: DetailPanel? = null) {
    val t = LocalTm.current
    val ctx = LocalContext.current
    val app = ctx.applicationContext as TelemotoApp
    var data by remember { mutableStateOf<Loaded?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var title by remember { mutableStateOf("") }

    LaunchedEffect(id) {
        withContext(Dispatchers.IO) {
            runCatching {
                val p = RideLogFormat.read(app.store.logFile(id))
                require(p.samples.size > 1) { "kayıtta veri yok" }
                val st = RideAnalyzer.analyze(p.samples, p.events.map { it.t }, app.prefs.value.th)
                val step = max(1, p.samples.size / 4000)
                val idx = (p.samples.indices step step).toList().toIntArray()
                Loaded(p, st, idx)
            }.onSuccess { data = it; title = it.parsed.header.name }
                .onFailure { error = "Kayıt açılamadı: ${it.message}" }
        }
    }

    val d = data
    if (d == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(error ?: "Yükleniyor…", color = t.mute)
        }
        return
    }

    val samples = d.parsed.samples
    val rideMode = d.parsed.header.mode
    var panel by remember { mutableStateOf(initialPanel ?: if (rideMode == RideMode.ECO) DetailPanel.ECO else DetailPanel.GAUGE) }
    val tab = if (panel == DetailPanel.ECO) RideMode.ECO else if (rideMode == RideMode.ECO && panel == DetailPanel.CHART) RideMode.ECO else RideMode.PERF
    var pos by remember { mutableIntStateOf((initialFraction * (d.idx.size - 1)).toInt()) }
    var menu by remember { mutableStateOf(false) }
    var showShare by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var speedIdx by remember { mutableIntStateOf(2) }
    val scope = rememberCoroutineScope()
    val last = (d.idx.size - 1).coerceAtLeast(0)

    val si = d.idx[pos.coerceIn(0, last)]
    val cur = samples.getOrNull(si)
    val mapPts = remember(d) { d.idx.map { samples[it] } }
    val heading = remember(si) {
        val a = samples.getOrNull((si - 12).coerceAtLeast(0)); val b = samples.getOrNull((si + 12).coerceAtMost(samples.size - 1))
        if (a != null && b != null) Math.toDegrees(atan2((b.lon - a.lon) * cos(Math.toRadians(a.lat)), b.lat - a.lat)).toFloat() else 0f
    }
    fun posOf(sampleIdx: Int): Int {
        val k = d.idx.binarySearch(sampleIdx)
        return (if (k >= 0) k else -k - 1).coerceIn(0, last)
    }
    val maxima = remember(d) { findMaxima(samples) }
    val pins = remember(maxima, tab, t) {
        buildList {
            if (tab == RideMode.PERF) {
                samples.getOrNull(maxima.l)?.let { add(MapPin(it.lat, it.lon, "Maks L ${abs(it.lean).toInt()}°", t.left)) }
                samples.getOrNull(maxima.r)?.let { add(MapPin(it.lat, it.lon, "Maks S ${it.lean.toInt()}°", t.right)) }
            }
            samples.getOrNull(maxima.v)?.let { add(MapPin(it.lat, it.lon, "Maks ${(it.speed * 3.6f).toInt()} km/h", Amber, Color(0xFF0B0E11))) }
        }
    }

    // Oynatıcı: gerçek zamanın SPEEDS katı hızında ilerler
    LaunchedEffect(playing, speedIdx) {
        if (!playing || last < 1) return@LaunchedEffect
        val msPer = (samples[d.idx[1]].t - samples[d.idx[0]].t).coerceAtLeast(1L).toDouble()
        var frac = 0.0
        if (pos >= last) pos = 0
        while (playing) {
            delay(40)
            frac += 40.0 * SPEEDS[speedIdx] / msPer
            val step = frac.toInt(); frac -= step
            if (step > 0) {
                val n = pos + step
                if (n >= last) { pos = last; playing = false } else pos = n
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        // Başlık
        Row(Modifier.fillMaxWidth().zIndex(1f).background(t.bg).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            IconBtn(Ico.BACK, "Geri", onBack)
            Column(Modifier.weight(1f).clickable { showRename = true }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(title, color = t.ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1, modifier = Modifier.weight(1f, false))
                    ModeBadge(rideMode)
                }
                Text(
                    SimpleDateFormat("d MMM HH:mm", Locale("tr", "TR")).format(Date(d.parsed.header.startEpochMs)) +
                        " · ${f1(d.stats.distanceM / 1000)} km · ${durationText(d.stats.durationS)}",
                    color = t.mute, fontSize = 12.sp,
                )
            }
            Box {
                IconBtn(Ico.DOTS, "Menü") { menu = true }
                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Adını değiştir") }, onClick = { menu = false; showRename = true })
                    DropdownMenuItem(text = { Text(".ridelog paylaş") }, onClick = { menu = false; ShareCards.shareFile(ctx, app.store.logFile(id), "text/plain") })
                    DropdownMenuItem(text = { Text("GPX dışa aktar") }, onClick = {
                        menu = false
                        scope.launch { val f = withContext(Dispatchers.IO) { app.store.exportGpx(d.parsed) }; ShareCards.shareFile(ctx, f, "application/gpx+xml") }
                    })
                    DropdownMenuItem(text = { Text("CSV dışa aktar") }, onClick = {
                        menu = false
                        scope.launch { val f = withContext(Dispatchers.IO) { app.store.exportCsv(d.parsed) }; ShareCards.shareFile(ctx, f, "text/csv") }
                    })
                    DropdownMenuItem(text = { Text("Sil", color = t.red) }, onClick = { menu = false; showDelete = true })
                }
            }
            IconBtn(Ico.SHARE, "Paylaş") { showShare = true }
        }

        // Harita + sürüklenebilir alt panel (Instagram yorumları gibi: tutamaçtan çek, üç konuma oturur)
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
        val full = constraints.maxHeight.toFloat()
        val dens = androidx.compose.ui.platform.LocalDensity.current
        val minPx = with(dens) { 200.dp.toPx() }.coerceAtMost(full)
        val anchors = listOf(minPx, (full * 0.615f).coerceAtLeast(minPx), full)
        val sheet = remember { androidx.compose.animation.core.Animatable(-1f) }
        LaunchedEffect(full) {
            sheet.snapTo(if (sheet.value < 0) anchors[1] else anchors.minBy { abs(it - sheet.value) })
        }
        val sheetPx = if (sheet.value < 0) anchors[1] else sheet.value
        fun settle(v: Float) = scope.launch {
            val proj = sheet.value - v * 0.12f
            sheet.animateTo(anchors.minBy { abs(it - proj) }, androidx.compose.animation.core.spring(dampingRatio = 0.85f, stiffness = 500f))
        }
        val dragState = androidx.compose.foundation.gestures.rememberDraggableState { dy ->
            scope.launch { sheet.snapTo((sheet.value - dy).coerceIn(minPx, full)) }
        }
        val dragMod = Modifier.draggable(dragState, androidx.compose.foundation.gestures.Orientation.Vertical, onDragStopped = { v -> settle(v) })
        Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(with(dens) { (full - sheetPx).coerceAtLeast(0f).toDp() }).clipToBounds()) {
            val label = cur?.let {
                val v = "${(it.speed * 3.6f).toInt()} km/h"
                if (tab == RideMode.PERF) "$v · ${abs(it.lean).toInt()}°${if (abs(it.lean) < 5) "" else if (it.lean > 0) " S" else " L"}"
                else "$v · ${signedG(it.gLon)} g"
            }
            RideMap(
                mapPts, d.stats.events, tab == RideMode.ECO, cur, heading, Modifier.fillMaxSize(),
                pins = pins, cursorLabel = label, onTapIndex = { pos = it; playing = false },
            )
            Row(Modifier.align(Alignment.TopStart).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (tab == RideMode.PERF) { Chip("● Sol (L)", t.left); Chip("● Sağ (S)", t.right); Chip("○ Fren", t.red) }
                else { Chip("● Duruş", t.mute); Chip("▲ Ani hızl.", t.accInk); Chip("▼ Ani fren", t.red) }
            }
        }

        // Alt panel (BMW tarzı sekmeli sayfa)
        Column(
            Modifier.fillMaxWidth().height(with(dens) { sheetPx.toDp() }).shadow(12.dp, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(t.surf),
        ) {
            // Tutamaç: sürükle ya da dokun (orta ↔ tam ekran)
            Box(
                Modifier.fillMaxWidth().height(24.dp).then(dragMod)
                    .clickable { scope.launch { sheet.animateTo(if (sheet.value < anchors[2] - 1f) anchors[2] else anchors[1]) } }
                    .semantics { contentDescription = "Paneli aç ya da kapat" },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.width(44.dp).height(5.dp).clip(RoundedCornerShape(3.dp)).background(t.mute.copy(alpha = 0.55f)))
            }
            Row(Modifier.fillMaxWidth().then(dragMod)) {
                listOf(DetailPanel.CORNERS to Ico.CURVE, DetailPanel.CHART to Ico.WAVE, DetailPanel.GAUGE to Ico.GAUGE, DetailPanel.ECO to Ico.LEAF).forEach { (p, ico) ->
                    val sel = p == panel
                    Column(
                        Modifier.weight(1f).clickable(role = Role.Tab) { panel = p }.semantics { contentDescription = p.label }.padding(top = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        TmIcon(ico, if (sel) t.accInk else t.mute, 26.dp)
                        Text(p.label, color = if (sel) t.accInk else t.mute, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp, bottom = 6.dp))
                        Box(Modifier.fillMaxWidth().height(3.dp).background(if (sel) t.accInk else t.line.copy(alpha = 0.5f)))
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (panel) {
                    DetailPanel.CORNERS -> CornerList(d.stats, si) { c -> pos = posOf(c.startIdx); playing = false }
                    DetailPanel.CHART -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Charts(d, samples, si, tab) { f -> pos = (f * last).toInt().coerceIn(0, last); playing = false }
                        PerfTiles(d.stats)
                    }
                    DetailPanel.GAUGE -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (cur != null) ReplayGauge(cur, d.stats, Modifier.fillMaxWidth().height(205.dp))
                        if (cur != null) GaugeInfo(d, cur, si)
                    }
                    DetailPanel.ECO -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        EcoSection(d.stats, app.prefs.baseConsumption())
                    }
                }
            }
            // Oynatıcı
            Column(Modifier.fillMaxWidth().background(t.surf).padding(horizontal = 12.dp).padding(bottom = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(clock(cur?.t ?: 0), color = t.mute, fontSize = 11.sp, modifier = Modifier.width(44.dp))
                    Slider(
                        value = pos.toFloat(), onValueChange = { pos = it.toInt(); playing = false },
                        valueRange = 0f..last.coerceAtLeast(1).toFloat(), modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(thumbColor = Amber, activeTrackColor = Amber),
                    )
                    Text("${f1(d.stats.cumDist[si] / 1000)} km", color = t.mute, fontSize = 11.sp, modifier = Modifier.width(56.dp), textAlign = TextAlign.End)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    val corners = d.stats.corners
                    PlayerBtn(Ico.PREV, "Önceki viraj") {
                        playing = false
                        corners.lastOrNull { it.startIdx < si - 5 }?.let { pos = posOf(it.startIdx) } ?: run { pos = 0 }
                    }
                    PlayerBtn(Ico.FF, "10 sn geri", mirrored = true) {
                        val back = (10_000.0 / (samples[d.idx[minOf(1, last)]].t - samples[d.idx[0]].t).coerceAtLeast(1L)).toInt()
                        pos = (pos - back).coerceAtLeast(0)
                    }
                    Box(
                        Modifier.size(60.dp).clip(CircleShape).border(2.dp, t.ink.copy(alpha = 0.7f), CircleShape)
                            .clickable(role = Role.Button) { playing = !playing }.semantics { contentDescription = if (playing) "Duraklat" else "Oynat" },
                        contentAlignment = Alignment.Center,
                    ) { TmIcon(if (playing) Ico.PAUSE else Ico.PLAY, t.ink, 28.dp) }
                    Box(contentAlignment = Alignment.TopEnd) {
                        PlayerBtn(Ico.FF, "Hız ${SPEEDS[speedIdx]}×") { speedIdx = (speedIdx + 1) % SPEEDS.size }
                        Text("${SPEEDS[speedIdx]}×", color = t.accInk, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    PlayerBtn(Ico.NEXT, "Sonraki viraj") {
                        playing = false
                        corners.firstOrNull { it.startIdx > si + 5 }?.let { pos = posOf(it.startIdx) } ?: run { pos = last }
                    }
                }
            }
        }
        }
        }
    }

    if (showRename) {
        var name by remember { mutableStateOf(title) }
        AlertDialog(
            onDismissRequest = { showRename = false },
            title = { Text("Sürüş adı") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = { TextButton({ app.store.rename(id, name.trim().ifEmpty { title }); title = name.trim().ifEmpty { title }; showRename = false }) { Text("Kaydet") } },
            dismissButton = { TextButton({ showRename = false }) { Text("Vazgeç") } },
        )
    }
    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text("Sürüş silinsin mi?") },
            text = { Text("Bu kayıt ve dışa aktarımları kalıcı olarak silinir.") },
            confirmButton = { TextButton({ app.store.delete(id); showDelete = false; onBack() }) { Text("Sil", color = t.red) } },
            dismissButton = { TextButton({ showDelete = false }) { Text("Vazgeç") } },
        )
    }
    if (showShare) {
        ShareSheet(
            rideId = id, initialTitle = title, mode = if (panel == DetailPanel.ECO) RideMode.ECO else rideMode, startMs = d.parsed.header.startEpochMs,
            samples = samples, stats = d.stats, onDismiss = { showShare = false },
        )
    }
}

@Composable
private fun PlayerBtn(icon: Ico, desc: String, mirrored: Boolean = false, onClick: () -> Unit) {
    val t = LocalTm.current
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = desc }
            .graphicsLayer { if (mirrored) scaleX = -1f },
        contentAlignment = Alignment.Center,
    ) { TmIcon(icon, t.ink, 28.dp) }
}

@Composable
private fun Chip(text: String, color: Color) {
    val t = LocalTm.current
    Text(text, color = color, fontSize = 11.sp, modifier = Modifier.clip(RoundedCornerShape(50)).background(t.bg.copy(alpha = 0.85f)).padding(horizontal = 8.dp, vertical = 4.dp))
}

private fun clock(ms: Long): String { val m = ms / 60000; return "%02d:%02d".format(m / 60, m % 60) }

@Composable
private fun Charts(d: Loaded, samples: List<Sample>, si: Int, tab: RideMode, onScrub: (Float) -> Unit) {
    val t = LocalTm.current
    val n = d.idx.size
    val xs = remember(d) { FloatArray(n) { it / (n - 1f).coerceAtLeast(1f) } }
    val lean = remember(d) { FloatArray(n) { samples[d.idx[it]].lean } }
    val gl = remember(d) { FloatArray(n) { samples[d.idx[it]].gLon } }
    val spd = remember(d) { FloatArray(n) { samples[d.idx[it]].speed * 3.6f } }
    val vmax = remember(d) { max(60f, spd.maxOrNull() ?: 60f) }
    val brakes = remember(d, tab) {
        d.stats.events.filter { if (tab == RideMode.PERF) it.type == EventType.BRAKE || it.type == EventType.HARD_BRAKE else it.type == EventType.STOP }
            .map { it.idx.toFloat() / (samples.size - 1).coerceAtLeast(1) }
    }
    val cursorX = si.toFloat() / (samples.size - 1).coerceAtLeast(1)
    val rows = if (tab == RideMode.PERF) listOf("Yatış (°)  ◀ sol · sağ ▶", "Hız (km/h)", "Boyuna g  ▼ fren · gaz ▲") else listOf("Boyuna g  ▼ fren · gaz ▲", "Hız (km/h)")
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row { SmallLabel(rows.joinToString("  ·  ") { it.substringBefore("  ") }); Spacer(Modifier.weight(1f)); SmallLabel("dokun / sürükle") }
        Canvas(
            Modifier.fillMaxWidth().height(if (tab == RideMode.PERF) 210.dp else 150.dp)
                .pointerInput(Unit) { detectTapGestures { o -> onScrub((o.x / size.width).coerceIn(0f, 1f)) } }
                .pointerInput(Unit) { detectHorizontalDragGestures { ch, _ -> onScrub((ch.position.x / size.width).coerceIn(0f, 1f)) } },
        ) {
            val k = rows.size
            val gap = 10.dp.toPx()
            val h = (size.height - gap * (k - 1)) / k
            fun band(i: Int) = i * (h + gap)
            for (i in 0 until k) drawRect(t.well, Offset(0f, band(i)), Size(size.width, h))
            brakes.forEach { x -> drawRect((if (tab == RideMode.PERF) t.red else t.mute).copy(alpha = 0.18f), Offset(x * size.width - 3, 0f), Size(6f, size.height)) }
            if (tab == RideMode.PERF) {
                drawLine(t.line, Offset(0f, band(0) + h / 2), Offset(size.width, band(0) + h / 2), 1f)
                linePlot(xs, lean, -55f, 55f, t.ink, band(0), h, 1.4.dp.toPx())
                linePlot(xs, spd, 0f, vmax, Amber, band(1), h, 1.6.dp.toPx())
                drawLine(t.line, Offset(0f, band(2) + h / 2), Offset(size.width, band(2) + h / 2), 1f)
                linePlot(xs, gl, -0.6f, 0.6f, t.green, band(2), h, 1.2.dp.toPx())
            } else {
                drawLine(t.line, Offset(0f, band(0) + h / 2), Offset(size.width, band(0) + h / 2), 1f)
                linePlot(xs, gl, -0.5f, 0.5f, t.ink, band(0), h, 1.4.dp.toPx())
                linePlot(xs, spd, 0f, vmax, Amber, band(1), h, 1.6.dp.toPx())
            }
            drawLine(t.accInk, Offset(cursorX * size.width, 0f), Offset(cursorX * size.width, size.height), 2.dp.toPx())
        }
    }
}

@Composable
private fun PerfTiles(st: RideStats) {
    val t = LocalTm.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Panel(Modifier.weight(1f), 8.dp) { Metric("Maks sol", "${st.maxLeanLeft.toInt()}°", valueColor = t.left, size = 24.sp) }
        Panel(Modifier.weight(1f), 8.dp) { Metric("Maks sağ", "${st.maxLeanRight.toInt()}°", valueColor = t.right, size = 24.sp) }
        Panel(Modifier.weight(1f), 8.dp) { Metric("Maks hız", "${(st.maxSpeed * 3.6f).toInt()}", sub = "km/h", size = 24.sp) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Panel(Modifier.weight(1f), 8.dp) { Metric("Maks fren", signedG(st.maxBrakeG), valueColor = t.red, sub = "${st.perfBrakeCount} fren · ${st.hardBrakeCount} sert", size = 24.sp) }
        Panel(Modifier.weight(1f), 8.dp) { Metric("Maks gaz", signedG(st.maxAccelG), valueColor = t.green, sub = "${st.perfAccelCount} ani gaz", size = 24.sp) }
        Panel(Modifier.weight(1f), 8.dp) { Metric("Viraj", "${st.cornerCount}", size = 24.sp) }
    }
}

/** Viraj listesi: sırayla ya da yatışa göre. Şu anki viraj vurgulu; dokununca oraya gider. */
@Composable
private fun CornerList(st: RideStats, si: Int, onPick: (Corner) -> Unit) {
    val t = LocalTm.current
    var byLean by remember { mutableStateOf(false) }
    val list = remember(st, byLean) { if (byLean) st.corners.sortedByDescending { it.maxLean } else st.corners }
    val curNo = st.corners.firstOrNull { si in it.startIdx..it.endIdx }?.no
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${st.cornerCount} viraj · en derin ${maxOf(st.maxLeanLeft, st.maxLeanRight).toInt()}°", color = t.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Segmented(listOf(false to "Sıra", true to "En derin"), byLean, Modifier.width(170.dp)) { byLean = it }
        }
        if (list.isEmpty()) { Text("Bu sürüşte viraj yok (yatış < ${7}°).", color = t.mute, fontSize = 13.sp, modifier = Modifier.padding(14.dp)); return@Column }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(list, key = { it.no }) { c ->
                val col = if (c.right) t.right else t.left
                val now = c.no == curNo
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (now) Amber.copy(alpha = 0.14f) else t.well)
                        .clickable { onPick(c) }.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("#${c.no}", color = col, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.width(44.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${if (c.right) "Sağ" else "Sol"} · km ${f1(c.startDistM / 1000)}${if (c.braked) " · frenli" else ""}", color = t.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("${(c.vIn * 3.6f).toInt()} → ${(c.vApex * 3.6f).toInt()} → ${(c.vOut * 3.6f).toInt()} km/h", color = t.mute, fontSize = 12.sp)
                    }
                    // yatış çubuğu
                    Box(Modifier.width(54.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(t.line)) {
                        Box(Modifier.fillMaxWidth((c.maxLean / 50f).coerceIn(0f, 1f)).height(6.dp).background(col))
                    }
                    BigValue("${c.maxLean.toInt()}°", 22.sp, if (now) t.accInk else t.ink)
                }
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
    }
}

/**
 * Oynatma göstergesi: ortada hız, üstte yatış yayı (maks işaretli), solda fren g, sağda gaz g çubuğu.
 */
@Composable
private fun ReplayGauge(s: Sample, st: RideStats, modifier: Modifier) {
    val t = LocalTm.current
    val measurer = rememberTextMeasurer()
    Canvas(modifier) {
        val cx = size.width / 2; val cy = size.height * 0.52f
        val r = minOf(size.width * 0.27f, size.height * 0.46f)
        // gövde
        drawCircle(t.well, r, Offset(cx, cy))
        // yatış yayı: ±60° → ±100° yay (üst tarafta)
        val arcR = r * 0.86f; val sw = r * 0.11f
        val tl = Offset(cx - arcR, cy - arcR); val sz = Size(2 * arcR, 2 * arcR)
        val sweep = { deg: Float -> deg.coerceIn(-60f, 60f) / 60f * 100f }
        drawArc(t.line, -90f - 100f, 200f, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
        val l = s.lean
        if (abs(l) > 0.5f) drawArc(if (l > 0) t.right else t.left, -90f, sweep(l), false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
        fun at(deg: Float, rr: Float): Offset { val a = Math.toRadians((-90f + sweep(deg)).toDouble()); return Offset(cx + rr * cos(a).toFloat(), cy + rr * kotlin.math.sin(a).toFloat()) }
        // maks işaretleri
        listOf(-st.maxLeanLeft to t.left, st.maxLeanRight to t.right).forEach { (m, c) ->
            if (abs(m) > 1f) { drawLine(c, at(m, arcR - sw), at(m, arcR + sw), 3.dp.toPx(), StrokeCap.Round) }
        }
        drawCircle(Color.White, sw * 0.42f, at(l, arcR))
        // yazılar
        fun txt(str: String, x: Float, y: Float, sizeSp: Float, color: Color, bold: Boolean = false) {
            val lay = measurer.measure(str, TextStyle(fontSize = sizeSp.sp, color = color, fontFamily = Condensed, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal))
            drawText(lay, topLeft = Offset(x - lay.size.width / 2, y - lay.size.height / 2))
        }
        txt("${abs(l).toInt()}°${if (abs(l) < 1) "" else if (l > 0) " S" else " L"}", cx, cy - r * 0.42f, 22f, if (abs(l) < 5) t.ink else if (l > 0) t.right else t.left, true)
        txt("${(s.speed * 3.6f).toInt()}", cx, cy + r * 0.02f, 50f, t.ink, true)
        txt("km/h", cx, cy + r * 0.38f, 14f, t.mute)
        txt("${st.maxLeanLeft.toInt()}°", cx - r * 0.55f, cy + r * 0.28f, 16f, t.left)
        txt("${st.maxLeanRight.toInt()}°", cx + r * 0.55f, cy + r * 0.28f, 16f, t.right)
        // fren (sol) ve gaz (sağ) çubukları
        val bw = size.width * 0.07f; val bh = r * 1.7f; val top = cy - bh / 2
        val brake = (-s.gLon).coerceIn(0f, 0.8f) / 0.8f
        val acc = s.gLon.coerceIn(0f, 0.6f) / 0.6f
        val lx = cx - r - bw * 2.2f; val rx = cx + r + bw * 1.2f
        // basamaklı çubuk (BMW gibi çizgili)
        val steps = 14
        for (k in 0 until steps) {
            val y = top + k * bh / steps
            val hk = bh / steps * 0.55f
            val onB = k < (brake * steps).toInt() + (if (brake > 0.02f) 1 else 0)
            drawRect(if (onB) t.red else t.line, Offset(lx, y), Size(bw, hk))
            val kk = steps - 1 - k
            val onA = kk < (acc * steps).toInt() + (if (acc > 0.02f) 1 else 0)
            drawRect(if (onA) t.green else t.line, Offset(rx, y), Size(bw, hk))
        }
        txt("0,0", lx - bw * 0.9f, top + 4f, 11f, t.mute); txt("0,8", lx - bw * 0.9f, top + bh - 6f, 11f, t.mute)
        txt("0,6", rx + bw * 1.9f, top + 4f, 11f, t.mute); txt("0,0", rx + bw * 1.9f, top + bh - 6f, 11f, t.mute)
    }
}

@Composable
private fun GaugeInfo(d: Loaded, s: Sample, si: Int) {
    val t = LocalTm.current
    Row(Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            BigValue("${if (s.gLon < 0) signedG(s.gLon) else "0,00"} g", 24.sp, if (s.gLon < -0.05f) t.red else t.ink)
            Text("Fren", color = t.mute, fontSize = 12.sp)
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            BigValue("${f2(abs(s.gLat))} g", 24.sp)
            Text("Yanal", color = t.mute, fontSize = 12.sp)
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            BigValue("${if (s.gLon > 0) signedG(s.gLon) else "0,00"} g", 24.sp, if (s.gLon > 0.05f) t.green else t.ink)
            Text("Gaz", color = t.mute, fontSize = 12.sp)
        }
    }
    val corner = d.stats.corners.firstOrNull { si in it.startIdx..it.endIdx }
    Panel(Modifier.fillMaxWidth(), 10.dp) {
        if (corner != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigValue("#${corner.no}", 22.sp, if (corner.right) t.right else t.left)
                Column {
                    Text("Bu viraj · ${if (corner.right) "sağ" else "sol"} · maks ${corner.maxLean.toInt()}°", color = t.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    val apexHr = d.parsed.hrAt(d.parsed.samples[corner.apexIdx].t)
                    Text("Giriş ${(corner.vIn * 3.6f).toInt()} · apeks ${(corner.vApex * 3.6f).toInt()} · çıkış ${(corner.vOut * 3.6f).toInt()} km/h" + (apexHr?.let { " · ♥ $it" } ?: ""), color = t.mute, fontSize = 12.sp)
                }
            }
        } else {
            val bpm = d.parsed.hrAt(s.t)
            Text("Düzlük" + (bpm?.let { " · ♥ $it bpm" } ?: "") + " — oynat ya da bir viraja atla.", color = t.mute, fontSize = 12.sp)
        }
    }
}

@Composable
private fun EcoSection(st: RideStats, base: Double?) {
    val t = LocalTm.current
    Panel(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(96.dp)) {
                BigValue(st.ecoScore?.toString() ?: "—", 58.sp, t.green)
                Text(ecoLabel(st.ecoScore), color = t.ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                SmallLabel("Puan kaybı")
                LossBar("Ani hızlanma", st.ecoLoss.accel, t.accInk)
                LossBar("Ani fren", st.ecoLoss.brake, t.red)
                LossBar("Dur-kalk", st.ecoLoss.stops, t.mute)
                LossBar("Hız dalgalanması", st.ecoLoss.variation, t.mute)
                LossBar("Sert gaz/fren %${f1(st.harshPct)}", st.ecoLoss.harsh, t.accInk)
            }
        }
    }
    val km = st.distanceM / 1000.0
    val movingS = (st.durationS - st.stoppedS).coerceAtLeast(1.0)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Panel(Modifier.weight(1f), 8.dp) { Metric("Dur-kalk", "${st.stops}", sub = if (km > 0.1) "${f2(st.stops / km)} / km" else null, size = 24.sp) }
        Panel(Modifier.weight(1f), 8.dp) { Metric("Duruş", "${(st.stoppedS / 60).toInt()}:${"%02d".format((st.stoppedS % 60).toInt())}", sub = "sürenin %${(st.stoppedS / st.durationS.coerceAtLeast(1.0) * 100).toInt()}’i", size = 24.sp) }
        Panel(Modifier.weight(1f), 8.dp) { Metric("Hareketli ort.", "${(st.distanceM / movingS * 3.6).toInt()}", sub = "km/h", size = 24.sp) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Panel(Modifier.weight(1f), 8.dp) { Metric("▲ Ani hızl.", "${st.ecoAccelCount}", valueColor = t.accInk, size = 24.sp) }
        Panel(Modifier.weight(1f), 8.dp) { Metric("▼ Ani fren", "${st.ecoBrakeCount}", valueColor = t.red, size = 24.sp) }
        Panel(Modifier.weight(1f), 8.dp) { Metric("PKE", f2(st.pke), sub = "m/s²", size = 24.sp) }
    }
    val fuel = FuelModel.estimate(base, st.pke, st.stoppedS / st.durationS.coerceAtLeast(1.0))
    Panel(Modifier.fillMaxWidth()) {
        SmallLabel("Tahmini yakıt")
        if (fuel != null) {
            BigValue("${f1(fuel)} L/100 km · ${f2(fuel * km / 100)} L", 24.sp)
            Text("Depo kayıtlarından kalibre edilmiş tahmin; ölçüm değildir.", color = t.mute, fontSize = 12.sp)
        } else Text("Özet › Yakıt kalibrasyonu'ndan en az bir depo (litre + km) ekle.", color = t.mute, fontSize = 13.sp)
    }
}

@Composable
private fun LossBar(name: String, v: Double, color: Color) {
    val t = LocalTm.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(name, color = t.ink, fontSize = 12.sp, modifier = Modifier.width(110.dp))
        Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(t.well)) {
            Box(Modifier.fillMaxWidth((v / 25.0).toFloat().coerceIn(0f, 1f)).height(8.dp).background(color))
        }
        Text("−${v.toInt()}", color = t.ink, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(30.dp))
    }
}

/** Maks sol/sağ yatış ve maks hızın örnek indeksleri (analizle aynı aktif pencere ve makullük sınırı). */
private class MaxIdx(val l: Int, val r: Int, val v: Int)

private fun findMaxima(samples: List<Sample>): MaxIdx {
    if (samples.size < 2) return MaxIdx(-1, -1, -1)
    val w = RideAnalyzer.activeWindow(samples)
    var l = -1; var r = -1; var v = -1
    samples.forEachIndexed { i, s ->
        if (s.t !in w || s.lat == 0.0) return@forEachIndexed
        if (s.speed > 2f && abs(s.lean) <= RideAnalyzer.MAX_PLAUSIBLE_LEAN) {
            if (s.lean < 0 && (l < 0 || s.lean < samples[l].lean)) l = i
            if (s.lean > 0 && (r < 0 || s.lean > samples[r].lean)) r = i
        }
        if (v < 0 || s.speed > samples[v].speed) v = i
    }
    return MaxIdx(l, r, v)
}
