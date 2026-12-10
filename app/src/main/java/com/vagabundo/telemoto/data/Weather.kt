package com.vagabundo.telemoto.data

import android.annotation.SuppressLint
import android.content.Context
import android.location.LocationManager
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/** Garaj ekranındaki hava kartı. Open-Meteo (anahtarsız, ücretsiz). */
data class WeatherNow(
    val tempC: Double, val feelsC: Double, val windKmh: Double, val gustKmh: Double, val precipMm: Double,
    val code: Int, val maxC: Double, val minC: Double, val rainProb: Int,
) {
    val text get() = weatherText(code)

    /** Sürüşe uygunluk: yağış, rüzgâr, soğuk ve buzlanma. */
    val verdict: Pair<Boolean, String>
        get() = when {
            code in listOf(71, 73, 75, 77, 85, 86) -> false to "Kar — sürüşe uygun değil"
            tempC <= 3 -> false to "Buzlanma riski"
            precipMm > 0.2 || code in 51..67 || code in 80..82 || code >= 95 -> false to "Yağış var — ıslak zemin"
            gustKmh >= 55 -> false to "Sert rüzgâr (hamle ${gustKmh.toInt()} km/h)"
            rainProb >= 60 -> true to "Yağmur ihtimali %$rainProb — yağmurluk al"
            tempC < 10 -> true to "Soğuk — termal katman"
            else -> true to "Sürüşe uygun"
        }
}

object Weather {
    private var cache: Pair<Long, WeatherNow>? = null

    @SuppressLint("MissingPermission")
    fun lastLocation(ctx: Context): Pair<Double, Double>? = runCatching {
        val lm = ctx.getSystemService(LocationManager::class.java)
        listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }?.let { it.latitude to it.longitude }
    }.getOrNull()

    /** Ağ çağrısı: IO dispatcher'da çağır. 20 dk önbellek. */
    fun fetch(lat: Double, lon: Double): WeatherNow? {
        cache?.let { (t, w) -> if (System.currentTimeMillis() - t < 20 * 60_000) return w }
        return runCatching {
            val url = URL(String.format(Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f" +
                    "&current=temperature_2m,apparent_temperature,precipitation,weather_code,wind_speed_10m,wind_gusts_10m" +
                    "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max&forecast_days=1&timezone=auto", lat, lon))
            val c = (url.openConnection() as HttpURLConnection).apply { connectTimeout = 8000; readTimeout = 8000 }
            val body = c.inputStream.bufferedReader().use { it.readText() }
            val j = JSONObject(body)
            val cur = j.getJSONObject("current"); val d = j.getJSONObject("daily")
            WeatherNow(
                tempC = cur.getDouble("temperature_2m"), feelsC = cur.getDouble("apparent_temperature"),
                windKmh = cur.getDouble("wind_speed_10m"), gustKmh = cur.getDouble("wind_gusts_10m"),
                precipMm = cur.getDouble("precipitation"), code = cur.getInt("weather_code"),
                maxC = d.getJSONArray("temperature_2m_max").getDouble(0), minC = d.getJSONArray("temperature_2m_min").getDouble(0),
                rainProb = d.getJSONArray("precipitation_probability_max").optInt(0, 0),
            ).also { cache = System.currentTimeMillis() to it }
        }.getOrNull()
    }
}

fun weatherText(code: Int) = when (code) {
    0 -> "Açık"; 1 -> "Az bulutlu"; 2 -> "Parçalı bulutlu"; 3 -> "Kapalı"
    45, 48 -> "Sis"
    in 51..57 -> "Çisenti"; in 61..67 -> "Yağmur"; in 71..77 -> "Kar"
    in 80..82 -> "Sağanak"; 85, 86 -> "Kar sağanağı"; in 95..99 -> "Gök gürültülü"
    else -> "—"
}
