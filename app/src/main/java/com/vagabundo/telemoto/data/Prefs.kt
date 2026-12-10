package com.vagabundo.telemoto.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class ThemeMode { DARK, LIGHT, AUTO }

data class AppSettings(
    val theme: ThemeMode = ThemeMode.AUTO,
    val th: Thresholds = Thresholds(),
    val voiceFeedback: Boolean = true,
    val ecoCoachVibrate: Boolean = false,
    val lastMode: RideMode = RideMode.PERF,
)

data class FuelFill(val epochMs: Long, val liters: Double, val km: Double)

/** SharedPreferences sarmalayıcı. Ayarlar StateFlow olarak yayınlanır. */
class Prefs(ctx: Context) {
    private val sp: SharedPreferences = ctx.getSharedPreferences("telemoto", Context.MODE_PRIVATE)
    private val _flow = MutableStateFlow(load())
    val flow: StateFlow<AppSettings> = _flow
    val value get() = _flow.value

    private fun load(): AppSettings {
        val d = Thresholds()
        // v2: ekonomi eşikleri yumuşatıldı (0,15/−0,25 → 0,22/−0,30). Eski kayıtlı değerler sıfırlanır.
        if (sp.getInt("thVer", 1) < 2) {
            sp.edit().remove("ecoAccelG").remove("ecoBrakeG").putInt("thVer", 2).apply()
        }
        return AppSettings(
            theme = runCatching { ThemeMode.valueOf(sp.getString("theme", "AUTO")!!) }.getOrDefault(ThemeMode.AUTO),
            th = Thresholds(
                perfBrakeG = sp.getFloat("perfBrakeG", d.perfBrakeG),
                perfHardBrakeG = sp.getFloat("perfHardBrakeG", d.perfHardBrakeG),
                perfAccelG = sp.getFloat("perfAccelG", d.perfAccelG),
                minEventSec = sp.getFloat("minEventSec", d.minEventSec),
                ecoAccelG = sp.getFloat("ecoAccelG", d.ecoAccelG),
                ecoBrakeG = sp.getFloat("ecoBrakeG", d.ecoBrakeG),
                cornerStartDeg = sp.getFloat("cornerStartDeg", d.cornerStartDeg),
            ),
            voiceFeedback = sp.getBoolean("voiceFeedback", true),
            ecoCoachVibrate = sp.getBoolean("ecoCoachVibrate", false),
            lastMode = RideMode.of(sp.getString("lastMode", "PERF")),
        )
    }

    fun update(f: (AppSettings) -> AppSettings) {
        val n = f(_flow.value)
        sp.edit()
            .putString("theme", n.theme.name)
            .putFloat("perfBrakeG", n.th.perfBrakeG)
            .putFloat("perfHardBrakeG", n.th.perfHardBrakeG)
            .putFloat("perfAccelG", n.th.perfAccelG)
            .putFloat("minEventSec", n.th.minEventSec)
            .putFloat("ecoAccelG", n.th.ecoAccelG)
            .putFloat("ecoBrakeG", n.th.ecoBrakeG)
            .putFloat("cornerStartDeg", n.th.cornerStartDeg)
            .putBoolean("voiceFeedback", n.voiceFeedback)
            .putBoolean("ecoCoachVibrate", n.ecoCoachVibrate)
            .putString("lastMode", n.lastMode.code)
            .apply()
        _flow.value = n
    }

    // ---- Garaj: motor adı ve bakım ----
    var bikeName: String
        get() = sp.getString("bikeName", "") ?: ""
        set(v) { sp.edit().putString("bikeName", v.trim()).apply() }

    /** Zincir yağlama aralığı (km). */
    var chainIntervalKm: Int
        get() = sp.getInt("chainKm", 600)
        set(v) { sp.edit().putInt("chainKm", v).apply() }

    /** Servis aralığı (km). */
    var serviceIntervalKm: Int
        get() = sp.getInt("serviceKm", 12_000)
        set(v) { sp.edit().putInt("serviceKm", v).apply() }

    /** Son zincir yağlama / servis zamanı (epoch ms); 0 = hiç işaretlenmedi. */
    var chainLastMs: Long
        get() = sp.getLong("chainLast", 0L)
        set(v) { sp.edit().putLong("chainLast", v).apply() }
    var serviceLastMs: Long
        get() = sp.getLong("serviceLast", 0L)
        set(v) { sp.edit().putLong("serviceLast", v).apply() }

    /** Paylaşım kartında görünen kullanıcı adı (ör. Instagram). */
    var shareHandle: String
        get() = sp.getString("handle", "") ?: ""
        set(v) { sp.edit().putString("handle", v.trim()).apply() }

    // Yakıt dolumları: "epoch;litre;km|…"
    fun fuelFills(): List<FuelFill> =
        (sp.getString("fuel", "") ?: "").split('|').mapNotNull { e ->
            val p = e.split(';')
            if (p.size == 3) runCatching { FuelFill(p[0].toLong(), p[1].toDouble(), p[2].toDouble()) }.getOrNull() else null
        }

    fun addFuel(f: FuelFill) {
        val all = (fuelFills() + f).takeLast(20)
        sp.edit().putString("fuel", all.joinToString("|") { "${it.epochMs};${it.liters};${it.km}" }).apply()
    }

    /** Son dolumların ortalaması (L/100 km), yoksa null. */
    fun baseConsumption(): Double? {
        val f = fuelFills().takeLast(3)
        val km = f.sumOf { it.km }
        return if (km < 50) null else f.sumOf { it.liters } / km * 100.0
    }
}
