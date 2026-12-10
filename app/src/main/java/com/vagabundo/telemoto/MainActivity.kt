package com.vagabundo.telemoto

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import com.vagabundo.telemoto.service.RecordingService
import kotlinx.coroutines.launch
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.vagabundo.telemoto.data.ThemeMode
import com.vagabundo.telemoto.service.Phase
import com.vagabundo.telemoto.service.RideSession
import com.vagabundo.telemoto.ui.Amber
import com.vagabundo.telemoto.ui.LocalTm
import com.vagabundo.telemoto.ui.TelemotoTheme
import com.vagabundo.telemoto.ui.components.Ico
import com.vagabundo.telemoto.ui.components.TmIcon
import com.vagabundo.telemoto.ui.screens.GarageScreen
import com.vagabundo.telemoto.ui.screens.MapScreen
import com.vagabundo.telemoto.ui.screens.MoreScreen
import com.vagabundo.telemoto.ui.screens.RidesScreen
import com.vagabundo.telemoto.ui.components.IconBtn
import com.vagabundo.telemoto.ui.screens.LiveScreen
import com.vagabundo.telemoto.ui.screens.RideDetailScreen
import com.vagabundo.telemoto.ui.screens.SettingsScreen

class MainActivity : ComponentActivity(), SensorEventListener {

    /** Otomatik tema: ortam ışığı 2.000 lux üstü → açık, 800 altı → koyu (histerezis). */
    private val autoLight = mutableStateOf(false)
    private var sm: SensorManager? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as TelemotoApp
        setContent {
            val settings by app.prefs.flow.collectAsState()
            val light = when (settings.theme) {
                ThemeMode.LIGHT -> true
                ThemeMode.DARK -> false
                ThemeMode.AUTO -> autoLight.value
            }
            TelemotoTheme(light) { AppRoot() }
        }
        handleRemote(intent)
        // MotoDeck'ten başlatıldıysa: kayıt başlayınca MotoDeck sürüş ekranına geri dön
        lifecycleScope.launch {
            RideSession.flow.collect { st ->
                val back = RemoteStart.returnTo
                if (back != null && st.phase == Phase.RECORDING) {
                    RemoteStart.returnTo = null
                    runCatching { sendBack(back) }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleRemote(intent)
    }

    private fun sendBack(p: PendingIntent) {
        val opts = if (Build.VERSION.SDK_INT >= 34) android.app.ActivityOptions.makeBasic()
            .setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle() else null
        p.send(this, 0, null, null, null, null, opts)
    }

    /** MotoDeck "Kaydı başlat": Telemoto ön plandayken servisi başlat (konum izni ancak böyle verilir), kalibre et, kayda geç. */
    private fun handleRemote(i: Intent?) {
        if (i?.getBooleanExtra(RemoteStart.EXTRA_AUTO_START, false) != true) return
        i.removeExtra(RemoteStart.EXTRA_AUTO_START)
        @Suppress("DEPRECATION")
        RemoteStart.returnTo = if (Build.VERSION.SDK_INT >= 33)
            i.getParcelableExtra(RemoteStart.EXTRA_RETURN, PendingIntent::class.java)
        else i.getParcelableExtra(RemoteStart.EXTRA_RETURN)
        if (RideSession.flow.value.phase != Phase.RECORDING)
            RecordingService.send(this, RecordingService.ACTION_CALIBRATE_AND_START)
        else RemoteStart.returnTo?.let { runCatching { sendBack(it) }; RemoteStart.returnTo = null }
        RemoteStart.goLive.value = true
    }

    override fun onResume() {
        super.onResume()
        sm = getSystemService(SENSOR_SERVICE) as SensorManager
        sm?.getDefaultSensor(Sensor.TYPE_LIGHT)?.let { sm?.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
    }

    override fun onPause() {
        sm?.unregisterListener(this)
        super.onPause()
    }

    override fun onSensorChanged(e: SensorEvent) {
        val lux = e.values[0]
        if (!autoLight.value && lux > 2000f) autoLight.value = true
        else if (autoLight.value && lux < 800f) autoLight.value = false
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}

/** MotoDeck'ten gelen "kaydı başlat" isteği. */
object RemoteStart {
    const val EXTRA_AUTO_START = "com.vagabundo.telemoto.extra.AUTO_START"
    const val EXTRA_RETURN = "com.vagabundo.telemoto.extra.RETURN"
    @Volatile var returnTo: PendingIntent? = null
    val goLive = mutableStateOf(false)
}

object Routes {
    const val HOME = "home"
    const val MAP = "map"
    const val RIDES = "rides"
    const val MORE = "more"
    const val SETTINGS = "settings"
    const val LIVE = "live"
    const val RIDE = "ride/{id}"
    fun ride(id: String) = "ride/$id"
}

@Composable
fun AppRoot() {
    val t = LocalTm.current
    val nav = rememberNavController()
    val live by RideSession.flow.collectAsState()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route

    // Kayıt sürüyorsa uygulama açıldığında canlı ekrana git
    LaunchedEffect(Unit) {
        if (live.phase != Phase.IDLE) nav.navigate(Routes.LIVE)
    }
    // MotoDeck isteği: servis hazırlanmaya başlayınca canlı (kalibrasyon) ekranına geç
    val goLive by RemoteStart.goLive
    LaunchedEffect(goLive, live.phase) {
        if (goLive && live.phase != Phase.IDLE) {
            RemoteStart.goLive.value = false
            if (route != Routes.LIVE) nav.navigate(Routes.LIVE) { launchSingleTop = true }
        }
    }

    val tabs = listOf(
        Triple(Routes.HOME, "Garaj", Ico.BIKE),
        Triple(Routes.MAP, "Harita", Ico.MAP),
        Triple(Routes.RIDES, "Sürüşler", Ico.PEAKS),
        Triple(Routes.MORE, "Diğer", Ico.DOTS),
    )
    val showBar = route in tabs.map { it.first } || route == Routes.SETTINGS

    Box(Modifier.fillMaxSize().background(t.bg).safeDrawingPadding()) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { NavGraph(nav) }
            if (showBar) {
                // BMW Connected tarzı koyu alt çubuk: her iki temada da siyah, seçili sekme beyaz + amber çizgi
                Row(Modifier.fillMaxWidth().height(64.dp).background(Color(0xFF050608))) {
                    tabs.forEach { (r, label, ico) ->
                        val sel = route == r || (r == Routes.MORE && route == Routes.SETTINGS)
                        Column(
                            Modifier.weight(1f).fillMaxHeight()
                                .clickable(role = Role.Tab) { if (!sel || route == Routes.SETTINGS) nav.navigate(r) { popUpTo(Routes.HOME); launchSingleTop = true } }
                                .semantics { contentDescription = label },
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                        ) {
                            Box(Modifier.width(28.dp).height(3.dp).background(if (sel) Amber else Color.Transparent))
                            Spacer(Modifier.height(8.dp))
                            TmIcon(ico, if (sel) Color.White else Color(0xFF7C8793), 26.dp)
                            Text(label, color = if (sel) Color.White else Color(0xFF7C8793), fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NavGraph(nav: NavHostController) {
    NavHost(nav, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            GarageScreen(
                onStartLive = { nav.navigate(Routes.LIVE) },
                onOpenRide = { nav.navigate(Routes.ride(it)) },
                onOpenRides = { nav.navigate(Routes.RIDES) { popUpTo(Routes.HOME); launchSingleTop = true } },
            )
        }
        composable(Routes.MAP) { MapScreen(onOpenRide = { nav.navigate(Routes.ride(it)) }) }
        composable(Routes.RIDES) { RidesScreen(onOpenRide = { nav.navigate(Routes.ride(it)) }) }
        composable(Routes.MORE) { MoreScreen(onSettings = { nav.navigate(Routes.SETTINGS) }) }
        composable(Routes.SETTINGS) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.padding(start = 12.dp, top = 8.dp)) { IconBtn(Ico.BACK, "Geri") { nav.popBackStack() } }
                Box(Modifier.weight(1f)) { SettingsScreen() }
            }
        }
        composable(Routes.LIVE) {
            LiveScreen(
                onExit = { nav.popBackStack() },
                onSaved = { id -> nav.navigate(Routes.ride(id)) { popUpTo(Routes.HOME) } },
            )
        }
        composable(Routes.RIDE, arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
            RideDetailScreen(id = e.arguments?.getString("id") ?: "", onBack = { nav.popBackStack() })
        }
    }
}
