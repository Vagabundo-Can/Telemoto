package com.vagabundo.telemoto.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.vagabundo.telemoto.TelemotoApp
import com.vagabundo.telemoto.data.RideMode
import com.vagabundo.telemoto.data.RideSummary
import com.vagabundo.telemoto.data.Weather
import com.vagabundo.telemoto.data.WeatherNow
import com.vagabundo.telemoto.service.RecordingService
import com.vagabundo.telemoto.ui.Amber
import com.vagabundo.telemoto.ui.BikeIllustration
import com.vagabundo.telemoto.ui.Condensed
import com.vagabundo.telemoto.ui.LocalTm
import com.vagabundo.telemoto.ui.components.BigValue
import com.vagabundo.telemoto.ui.components.GhostButton
import com.vagabundo.telemoto.ui.components.Ico
import com.vagabundo.telemoto.ui.components.ModeBadge
import com.vagabundo.telemoto.ui.components.Panel
import com.vagabundo.telemoto.ui.components.PrimaryButton
import com.vagabundo.telemoto.ui.components.Segmented
import com.vagabundo.telemoto.ui.components.SmallLabel
import com.vagabundo.telemoto.ui.components.TmIcon
import com.vagabundo.telemoto.ui.components.durationText
import com.vagabundo.telemoto.ui.components.ecoLabel
import com.vagabundo.telemoto.ui.components.f1
import com.vagabundo.telemoto.ui.components.signedG
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.cos

private val TR = Locale("tr", "TR")

fun requiredPermissions(): Array<String> {
    val p = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    if (Build.VERSION.SDK_INT >= 33) p += Manifest.permission.POST_NOTIFICATIONS
    return p.toTypedArray()
}

private fun weekStart(): Long = Calendar.getInstance().apply {
    firstDayOfWeek = Calendar.MONDAY
    set(Calendar.DAY_OF_WEEK, Calendar.MONDAY); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

// =================================================================================================
// GARAJ
// =================================================================================================

@Composable
fun GarageScreen(onStartLive: () -> Unit, onOpenRide: (String) -> Unit, onOpenRides: () -> Unit) {
    val t = LocalTm.current
    val ctx = LocalContext.current
    val app = ctx.applicationContext as TelemotoApp
    val settings by app.prefs.flow.collectAsState()
    var mode by remember { mutableStateOf(settings.lastMode) }
    val rides = remember { app.store.list() }
    var permMsg by remember { mutableStateOf<String?>(null) }
    val live by com.vagabundo.telemoto.service.RideSession.flow.collectAsState()
    val active = live.phase != com.vagabundo.telemoto.service.Phase.IDLE
    var bikeName by remember { mutableStateOf(app.prefs.bikeName) }
    var editName by remember { mutableStateOf(false) }

    fun start() {
        app.prefs.update { it.copy(lastMode = mode) }
        RecordingService.send(ctx, RecordingService.ACTION_PREPARE, mode)
        onStartLive()
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res[Manifest.permission.ACCESS_FINE_LOCATION] == true) { permMsg = null; start() }
        else permMsg = "Konum izni olmadan hız ve rota kaydedilemez."
    }

    val ws = weekStart()
    val weekKm = rides.filter { it.startEpochMs >= ws }.sumOf { it.distanceM } / 1000.0
    val totalKm = rides.sumOf { it.distanceM } / 1000.0

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Başlık: motor adı ortada (dokun → değiştir)
        item {
            Column(Modifier.fillMaxWidth().padding(top = 14.dp).clickable { editName = true }, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(bikeName.ifBlank { "Motosikletim" }, color = t.ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(if (active) "kayıt sürüyor" else "${rides.size} sürüş · ${f1(totalKm)} km", color = if (active) t.red else t.accInk, fontSize = 12.sp)
            }
        }
        // Kahraman: solda bu hafta, ortada motor, sağda toplam
        item {
            Box(Modifier.fillMaxWidth().height(170.dp).padding(horizontal = 8.dp)) {
                BikeIllustration(Modifier.fillMaxSize().padding(horizontal = 44.dp, vertical = 6.dp))
                Column(Modifier.align(Alignment.TopStart).padding(start = 8.dp)) {
                    TmIcon(Ico.PEAKS, t.mute, 18.dp)
                    BigValue("${weekKm.toInt()}", 26.sp)
                    Text("km bu hafta", color = t.mute, fontSize = 11.sp)
                }
                Column(Modifier.align(Alignment.TopEnd).padding(end = 8.dp), horizontalAlignment = Alignment.End) {
                    TmIcon(Ico.MAP, t.mute, 18.dp)
                    BigValue("${totalKm.toInt()}", 26.sp)
                    Text("km toplam", color = t.mute, fontSize = 11.sp)
                }
            }
        }
        // Kayıt
        item {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ModeCard("Performans", "Viraj, yatış, fren ve gaz", RideMode.PERF, mode == RideMode.PERF, Modifier.weight(1f)) { mode = RideMode.PERF }
                    ModeCard("Ekonomi", "Akıcılık, dur-kalk, yakıt", RideMode.ECO, mode == RideMode.ECO, Modifier.weight(1f)) { mode = RideMode.ECO }
                }
                if (active) {
                    PrimaryButton("Kayıt ekranına dön", Modifier.fillMaxWidth(), height = 60.dp, color = t.redFill, textColor = Color.White) { onStartLive() }
                } else {
                    PrimaryButton("Kalibre et ve başlat · ${mode.label}", Modifier.fillMaxWidth(), height = 60.dp) {
                        val missing = requiredPermissions().filter { ContextCompat.checkSelfPermission(ctx, it) != PackageManager.PERMISSION_GRANTED }
                        if (missing.isEmpty()) start() else launcher.launch(missing.toTypedArray())
                    }
                }
                permMsg?.let { Text(it, color = t.red, fontSize = 13.sp) }
            }
        }
        item { LastRideCard(rides, onOpenRide, onOpenRides) }
        item { WeatherCard() }
        item { MaintenanceCard() }
        item { RecordsCard(rides, onOpenRide) }
        item { Spacer(Modifier.height(12.dp)) }
    }

    if (editName) {
        var v by remember { mutableStateOf(bikeName) }
        AlertDialog(
            onDismissRequest = { editName = false },
            title = { Text("Motosiklet adı") },
            text = { OutlinedTextField(v, { v = it }, singleLine = true, placeholder = { Text("ör. Africa Twin") }) },
            confirmButton = { TextButton({ app.prefs.bikeName = v; bikeName = v.trim(); editName = false }) { Text("Kaydet") } },
            dismissButton = { TextButton({ editName = false }) { Text("Vazgeç") } },
        )
    }
}

/** Garaj kartı: başlık satırı + içerik. */
@Composable
private fun GarageCard(title: String, meta: String? = null, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val t = LocalTm.current
    Column(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(t.surf)
            .border(1.dp, t.line, RoundedCornerShape(18.dp))
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title.uppercase(TR), fontFamily = Condensed, fontSize = 18.sp, color = t.ink, letterSpacing = 1.5.sp)
            Spacer(Modifier.weight(1f))
            meta?.let { Text(it, color = t.mute, fontSize = 12.sp) }
        }
        content()
    }
}

@Composable
private fun LastRideCard(rides: List<RideSummary>, onOpenRide: (String) -> Unit, onOpenRides: () -> Unit) {
    val t = LocalTm.current
    val app = LocalContext.current.applicationContext as TelemotoApp
    val last = rides.firstOrNull()
    val wk = rides.filter { it.startEpochMs >= weekStart() }
    GarageCard("Sürüşler", "${rides.size} sürüş", onClick = onOpenRides) {
        if (last == null) {
            Text("Henüz kayıt yok. Telefonu mount'a tak, motoru dik tut ve başlat.", color = t.mute, fontSize = 13.sp)
            return@GarageCard
        }
        var track by remember(last.id) { mutableStateOf<List<Pair<Double, Double>>>(emptyList()) }
        LaunchedEffect(last.id) { track = withContext(Dispatchers.IO) { app.store.track(last.id) } }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(t.well).clickable { onOpenRide(last.id) }.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MiniTrack(track, if (last.mode == RideMode.ECO) t.green else Amber, Modifier.size(84.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallLabel("Son sürüş"); ModeBadge(last.mode)
                }
                Text(last.name, color = t.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(SimpleDateFormat("d MMM HH:mm", TR).format(Date(last.startEpochMs)) + " · ${f1(last.distanceM / 1000)} km · ${durationText(last.durationS)}", color = t.mute, fontSize = 12.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                if (last.mode == RideMode.ECO) {
                    BigValue(last.ecoScore?.toString() ?: "—", 30.sp, t.green)
                    Text(ecoLabel(last.ecoScore), color = t.mute, fontSize = 11.sp)
                } else {
                    BigValue("${maxOf(last.maxLeanL, last.maxLeanR).toInt()}°", 30.sp)
                    Text("maks yatış", color = t.mute, fontSize = 11.sp)
                }
            }
        }
        // Bu hafta
        val eco = wk.filter { it.mode == RideMode.ECO && it.ecoScore != null }
        val ecoAvg = if (eco.isEmpty()) null else (eco.sumOf { it.ecoScore!! * it.distanceM } / eco.sumOf { it.distanceM }).toInt()
        Row(Modifier.fillMaxWidth()) {
            WeekStat("Bu hafta", "${wk.size}", "sürüş", Modifier.weight(1f))
            WeekStat("Mesafe", f1(wk.sumOf { it.distanceM } / 1000), "km", Modifier.weight(1f))
            WeekStat("Akıcılık", ecoAvg?.toString() ?: "—", ecoAvg?.let { ecoLabel(it) } ?: "eko sürüş yok", Modifier.weight(1f), t.green)
            WeekStat("Maks yatış", wk.maxOfOrNull { maxOf(it.maxLeanL, it.maxLeanR) }?.let { "${it.toInt()}°" } ?: "—", "", Modifier.weight(1f))
        }
    }
}

@Composable
private fun WeekStat(label: String, value: String, sub: String, modifier: Modifier, color: Color = LocalTm.current.ink) {
    val t = LocalTm.current
    Column(modifier) {
        SmallLabel(label)
        BigValue(value, 24.sp, color)
        if (sub.isNotEmpty()) Text(sub, color = t.mute, fontSize = 10.sp, maxLines = 1)
    }
}

/** Küçük rota çizimi (lat/lon çiftleri). */
@Composable
fun MiniTrack(pts: List<Pair<Double, Double>>, color: Color, modifier: Modifier) {
    val t = LocalTm.current
    Canvas(modifier.clip(RoundedCornerShape(10.dp)).background(t.bg)) {
        if (pts.size < 2) return@Canvas
        val k = cos(Math.toRadians(pts[0].first))
        val minX = pts.minOf { it.second * k }; val maxX = pts.maxOf { it.second * k }
        val minY = pts.minOf { it.first }; val maxY = pts.maxOf { it.first }
        val pad = 8.dp.toPx()
        val s = minOf((size.width - 2 * pad) / (maxX - minX).coerceAtLeast(1e-9), (size.height - 2 * pad) / (maxY - minY).coerceAtLeast(1e-9))
        val ox = (size.width - (maxX - minX) * s) / 2; val oy = (size.height - (maxY - minY) * s) / 2
        val path = Path()
        pts.forEachIndexed { i, (la, lo) ->
            val x = (ox + (lo * k - minX) * s).toFloat(); val y = (oy + (maxY - la) * s).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun WeatherCard() {
    val t = LocalTm.current
    val ctx = LocalContext.current
    val preview = LocalInspectionMode.current
    var w by remember { mutableStateOf<WeatherNow?>(if (preview) WeatherNow(9.4, 6.8, 14.0, 31.0, 0.0, 2, 12.1, 3.2, 20) else null) }
    var msg by remember { mutableStateOf(if (preview) "" else "Konum alınıyor…") }
    if (!preview) LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!granted) { msg = "Hava durumu için konum izni gerekli (ilk kayıtta istenir)."; return@LaunchedEffect }
        val loc = Weather.lastLocation(ctx)
        if (loc == null) { msg = "Konum yok — bir kez kayıt başlatınca gelir."; return@LaunchedEffect }
        w = withContext(Dispatchers.IO) { Weather.fetch(loc.first, loc.second) }
        if (w == null) msg = "Hava durumu alınamadı (internet?)"
    }
    GarageCard("Hava durumu", w?.let { "maks ${it.maxC.toInt()}° · min ${it.minC.toInt()}°" }) {
        val now = w
        if (now == null) { Text(msg, color = t.mute, fontSize = 13.sp); return@GarageCard }
        val (ok, verdict) = now.verdict
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            BigValue("${now.tempC.toInt()}°", 44.sp)
            Column(Modifier.weight(1f)) {
                Text(now.text, color = t.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("Hissedilen ${now.feelsC.toInt()}° · rüzgâr ${now.windKmh.toInt()} (hamle ${now.gustKmh.toInt()}) km/h · yağış %${now.rainProb}", color = t.mute, fontSize = 12.sp)
            }
        }
        Text(
            verdict, color = if (ok) t.green else t.red, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(if (ok) t.ecoBg else t.redBg).padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun MaintenanceCard() {
    val t = LocalTm.current
    val app = LocalContext.current.applicationContext as TelemotoApp
    var chainLast by remember { mutableLongStateOf(app.prefs.chainLastMs) }
    var serviceLast by remember { mutableLongStateOf(app.prefs.serviceLastMs) }
    var confirm by remember { mutableStateOf<String?>(null) }
    val chainKm = if (chainLast > 0) app.store.kmSince(chainLast) else null
    val serviceKm = if (serviceLast > 0) app.store.kmSince(serviceLast) else null
    GarageCard("Bakım", "Telemoto kayıtlarından") {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MaintGauge("Zincir yağlama", chainKm, app.prefs.chainIntervalKm, chainLast, Modifier.weight(1f)) { confirm = "chain" }
            MaintGauge("Servis", serviceKm, app.prefs.serviceIntervalKm, serviceLast, Modifier.weight(1f)) { confirm = "service" }
        }
        Text("Yalnızca Telemoto ile kaydedilen km sayılır. Aralıklar: Ayarlar › Bakım.", color = t.mute, fontSize = 11.sp)
    }
    confirm?.let { which ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(if (which == "chain") "Zincir yağlandı mı?" else "Servis yapıldı mı?") },
            text = { Text("Sayaç bugünden itibaren sıfırlanır.") },
            confirmButton = {
                TextButton({
                    val now = System.currentTimeMillis()
                    if (which == "chain") { app.prefs.chainLastMs = now; chainLast = now } else { app.prefs.serviceLastMs = now; serviceLast = now }
                    confirm = null
                }) { Text("Evet, sıfırla") }
            },
            dismissButton = { TextButton({ confirm = null }) { Text("Vazgeç") } },
        )
    }
}

/** BMW servis göstergesi gibi: kalan km halkası. */
@Composable
private fun MaintGauge(title: String, usedKm: Double?, intervalKm: Int, lastMs: Long, modifier: Modifier, onReset: () -> Unit) {
    val t = LocalTm.current
    val frac = ((usedKm ?: 0.0) / intervalKm).toFloat().coerceIn(0f, 1f)
    val left = intervalKm - (usedKm ?: 0.0)
    val col = when { usedKm == null -> t.mute; frac >= 1f -> t.red; frac >= 0.8f -> Amber; else -> t.green }
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(t.well).padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = t.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val sw = 9.dp.toPx(); val r = size.minDimension / 2 - sw
                val tl = Offset(center.x - r, center.y - r); val sz = Size(2 * r, 2 * r)
                drawArc(t.line, 135f, 270f, false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
                if (usedKm != null) drawArc(col, 135f, 270f * (1f - frac).coerceAtLeast(0.001f), false, tl, sz, style = Stroke(sw, cap = StrokeCap.Round))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                BigValue(if (usedKm == null) "—" else "${left.toInt().coerceAtLeast(0)}", 22.sp, if (frac >= 1f) t.red else t.ink)
                Text(if (usedKm == null) "başlat" else if (left <= 0) "geçti" else "km kaldı", color = t.mute, fontSize = 10.sp)
            }
        }
        Text(
            if (lastMs == 0L) "Henüz işaretlenmedi" else "Son: " + SimpleDateFormat("d MMM", TR).format(Date(lastMs)) + " · ${f1(usedKm ?: 0.0)} km önce",
            color = t.mute, fontSize = 11.sp, textAlign = TextAlign.Center,
        )
        GhostButton(if (title.startsWith("Zincir")) "Yağladım" else "Yapıldı", Modifier.fillMaxWidth(), height = 40.dp, onClick = onReset)
    }
}

@Composable
private fun RecordsCard(rides: List<RideSummary>, onOpenRide: (String) -> Unit) {
    val t = LocalTm.current
    if (rides.isEmpty()) return
    val lean = rides.maxByOrNull { maxOf(it.maxLeanL, it.maxLeanR) }
    val speed = rides.maxByOrNull { it.maxSpeed }
    val brake = rides.minByOrNull { it.maxBrakeG }
    val eco = rides.filter { it.mode == RideMode.ECO && it.ecoScore != null && it.distanceM > 3000 }.maxByOrNull { it.ecoScore!! }
    val longest = rides.maxByOrNull { it.distanceM }
    GarageCard("Rekorlar") {
        @Composable fun rec(label: String, value: String, r: RideSummary?, color: Color = t.ink) {
            if (r == null) return
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onOpenRide(r.id) }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(label, color = t.mute, fontSize = 12.sp)
                    Text(r.name + " · " + SimpleDateFormat("d MMM yyyy", TR).format(Date(r.startEpochMs)), color = t.ink, fontSize = 13.sp, maxLines = 1)
                }
                BigValue(value, 26.sp, color)
            }
        }
        lean?.let { rec("En derin yatış", "${maxOf(it.maxLeanL, it.maxLeanR).toInt()}°", it, Amber) }
        speed?.let { rec("En yüksek hız", "${(it.maxSpeed * 3.6f).toInt()} km/h", it) }
        brake?.let { rec("En sert fren", "${signedG(it.maxBrakeG)} g", it, t.red) }
        eco?.let { rec("En akıcı sürüş", "${it.ecoScore}", it, t.green) }
        longest?.let { rec("En uzun sürüş", "${f1(it.distanceM / 1000)} km", it) }
    }
}

@Composable
private fun ModeCard(title: String, desc: String, mode: RideMode, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val t = LocalTm.current
    val col = if (mode == RideMode.ECO) t.green else t.accInk
    Column(
        modifier.heightIn(min = 84.dp).clip(RoundedCornerShape(16.dp))
            .background(if (selected) (if (mode == RideMode.ECO) t.ecoBg else t.perfBg) else t.surf)
            .border(2.dp, if (selected) col else t.line, RoundedCornerShape(16.dp))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, fontFamily = Condensed, fontSize = 22.sp, color = col)
        Text(desc, fontSize = 12.sp, color = t.mute, lineHeight = 16.sp)
    }
}

// =================================================================================================
// SÜRÜŞLER
// =================================================================================================

@Composable
fun RideRow(r: RideSummary, onClick: () -> Unit) {
    val t = LocalTm.current
    val app = LocalContext.current.applicationContext as TelemotoApp
    var track by remember(r.id) { mutableStateOf<List<Pair<Double, Double>>>(emptyList()) }
    if (!LocalInspectionMode.current) LaunchedEffect(r.id) { track = withContext(Dispatchers.IO) { app.store.track(r.id) } }
    else LaunchedEffect(r.id) { track = app.store.track(r.id) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).clip(RoundedCornerShape(14.dp)).background(t.surf)
            .border(1.dp, t.line, RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MiniTrack(track, if (r.mode == RideMode.ECO) t.green else Amber, Modifier.size(56.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(r.name, color = t.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, modifier = Modifier.weight(1f, false))
                ModeBadge(r.mode)
            }
            Text(
                SimpleDateFormat("d MMM EEE HH:mm", TR).format(Date(r.startEpochMs)) + " · ${f1(r.distanceM / 1000)} km · ${durationText(r.durationS)}",
                color = t.mute, fontSize = 12.sp,
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            if (r.mode == RideMode.ECO) { BigValue(r.ecoScore?.toString() ?: "—", 24.sp, t.green); Text(ecoLabel(r.ecoScore), color = t.mute, fontSize = 10.sp) }
            else { BigValue("${maxOf(r.maxLeanL, r.maxLeanR).toInt()}°", 24.sp); Text("${r.corners} viraj", color = t.mute, fontSize = 10.sp) }
        }
    }
}

private enum class RideFilter(val label: String) { ALL("Tümü"), PERF("Performans"), ECO("Ekonomi") }

@Composable
fun RidesScreen(onOpenRide: (String) -> Unit) {
    val t = LocalTm.current
    val app = LocalContext.current.applicationContext as TelemotoApp
    val rides = remember { app.store.list() }
    var view by remember { mutableStateOf(0) }
    var filter by remember { mutableStateOf(RideFilter.ALL) }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp).padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Sürüşler", color = t.ink, fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
            Segmented(listOf(0 to "Liste", 1 to "Özet ve yakıt"), view, Modifier.fillMaxWidth()) { view = it }
        }
        if (view == 1) { Box(Modifier.weight(1f)) { SummaryScreen() }; return@Column }
        val shown = rides.filter { filter == RideFilter.ALL || (filter == RideFilter.PERF) == (it.mode == RideMode.PERF) }
        val groups = shown.groupBy { SimpleDateFormat("LLLL yyyy", TR).format(Date(it.startEpochMs)).replaceFirstChar { c -> c.titlecase(TR) } }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RideFilter.entries.forEach { f ->
                        val sel = f == filter
                        Text(
                            f.label, color = if (sel) Color(0xFF15120A) else t.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(if (sel) Amber else t.well)
                                .border(1.dp, if (sel) Amber else t.line, RoundedCornerShape(50)).clickable { filter = f }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                        )
                    }
                }
            }
            if (shown.isEmpty()) item { Text("Kayıt yok.", color = t.mute, modifier = Modifier.padding(top = 12.dp)) }
            groups.forEach { (month, list) ->
                item(key = "h$month") {
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp)) {
                        SmallLabel(month)
                        Spacer(Modifier.weight(1f))
                        Text("${list.size} sürüş · ${f1(list.sumOf { it.distanceM } / 1000)} km", color = t.mute, fontSize = 12.sp)
                    }
                }
                items(list, key = { it.id }) { r -> RideRow(r) { onOpenRide(r.id) } }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

// =================================================================================================
// DİĞER
// =================================================================================================

@Composable
fun MoreScreen(onSettings: () -> Unit) {
    val t = LocalTm.current
    val ctx = LocalContext.current
    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "—" }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("Diğer", color = t.ink, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp)) }
        item { MoreRow(Ico.GEAR, "Ayarlar", "Tema, eşikler, bakım aralıkları, Sena, Galaxy Watch", onSettings) }
        item {
            MoreRow(Ico.SHARE, "Uygulamayı paylaş", "Telemoto APK bağlantısını gönder") {
                val i = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(android.content.Intent.EXTRA_TEXT, "Telemoto — motosiklet sürüş telemetrisi: https://github.com/Vagabundo-Can/Telemoto/releases/latest")
                com.vagabundo.telemoto.share.ShareCards.launchUnlocked(ctx, android.content.Intent.createChooser(i, "Paylaş"))
            }
        }
        item {
            Panel(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("TELE", fontFamily = Condensed, fontSize = 24.sp, color = t.ink, letterSpacing = 2.sp)
                    Text("MOTO", fontFamily = Condensed, fontSize = 24.sp, color = t.accInk, letterSpacing = 2.sp)
                    Spacer(Modifier.weight(1f))
                    Text("sürüm $version", color = t.mute, fontSize = 12.sp)
                }
                Text("Sürüş telemetrisi: viraj başına yatış, fren ve gaz g, akıcılık ve yakıt tahmini. Veriler yalnızca bu telefonda tutulur.", color = t.mute, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun MoreRow(icon: Ico, title: String, sub: String, onClick: () -> Unit) {
    val t = LocalTm.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(14.dp)).background(t.surf)
            .border(1.dp, t.line, RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TmIcon(icon, t.ink, 24.dp)
        Column(Modifier.weight(1f)) {
            Text(title, color = t.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, color = t.mute, fontSize = 12.sp)
        }
        Text("›", color = t.mute, fontSize = 22.sp)
    }
}
