package com.vagabundo.telemoto.sensor

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.sqrt

/** 3B vektör yardımcıları (saf Kotlin). */
data class V3(val x: Double, val y: Double, val z: Double) {
    operator fun plus(o: V3) = V3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V3) = V3(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Double) = V3(x * k, y * k, z * k)
    infix fun dot(o: V3) = x * o.x + y * o.y + z * o.z
    infix fun cross(o: V3) = V3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun norm() = sqrt(x * x + y * y + z * z)
    fun unit(): V3 { val n = norm(); return if (n < 1e-9) this else this * (1.0 / n) }

    companion object { val ZERO = V3(0.0, 0.0, 0.0) }
}

/**
 * Telefon → motosiklet dönüşümü.
 * Motor ekseni: X ileri, Y sol, Z yukarı. Satırlar motor eksenlerinin telefon koordinatlarındaki karşılığı.
 */
data class MountRotation(val bx: V3, val by: V3, val bz: V3) {
    fun apply(p: V3) = V3(bx dot p, by dot p, bz dot p)

    fun encode(): String = listOf(bx, by, bz).joinToString(";") { "%.5f,%.5f,%.5f".format(java.util.Locale.US, it.x, it.y, it.z) }

    companion object {
        val IDENTITY = MountRotation(V3(1.0, 0.0, 0.0), V3(0.0, 1.0, 0.0), V3(0.0, 0.0, 1.0))
    }
}

/**
 * Telefonun mount'taki duruşu. Ekran sürücüye bakar; fark, şarj girişinin hangi yanda olduğudur.
 * phoneRight: sürücünün sağının telefon koordinatlarındaki karşılığı.
 */
enum class Mount(val label: String, val portrait: Boolean, val phoneRight: V3) {
    PORT_LEFT("Yatay · şarj girişi solda", false, V3(0.0, 1.0, 0.0)),
    PORT_RIGHT("Yatay · şarj girişi sağda", false, V3(0.0, -1.0, 0.0)),
    PORT_DOWN("Dikey · şarj girişi altta", true, V3(1.0, 0.0, 0.0)),
    PORT_UP("Dikey · şarj girişi üstte", true, V3(-1.0, 0.0, 0.0));

    companion object {
        /**
         * Yerçekimi (durağan ivme) vektöründen duruş. Yerçekiminin yarısından fazlası telefonun
         * x ya da y ekseninde değilse (telefon yatırılmış/düz) null.
         *  yatay: şarj solda → +x aşağı (a.x < 0); dikey: şarj altta → +y yukarı (a.y > 0)
         */
        fun detect(a: V3): Mount? {
            val n = a.norm().coerceAtLeast(1e-6)
            return if (abs(a.x) >= abs(a.y)) {
                when { a.x < -0.5 * n -> PORT_LEFT; a.x > 0.5 * n -> PORT_RIGHT; else -> null }
            } else {
                when { a.y > 0.5 * n -> PORT_DOWN; a.y < -0.5 * n -> PORT_UP; else -> null }
            }
        }
    }
}

data class CalibrationResult(
    val ok: Boolean,
    val message: String,
    val rotation: MountRotation,
    val gyroBias: V3,
    /** Telefonun yanal eğimi (derece) — motor dik değilse ya da mount yamuksa büyür. */
    val rollOffsetDeg: Double,
    /** Mount'un öne/arkaya eğimi (derece). */
    val pitchDeg: Double,
    val gyroBiasDps: Double,
    /** Telefonun duruşu; kayıt ekranının yönü bundan seçilir. */
    val mount: Mount = Mount.PORT_LEFT,
) {
    val portLeft get() = mount == Mount.PORT_LEFT
}

/**
 * Kalibrasyon: motor dik ve durağanken ~2 sn ivme + gyro ortalaması.
 * Telefon yatay ya da dikey olabilir; duruş yerçekiminden otomatik bulunur (bkz. [Mount]).
 */
object Calibrator {
    const val G = 9.80665

    /**
     * Durağanlık sınırları. Motor çalışırken rölanti titreşimi (~20–40 Hz) ham sinyalde ±3 m/s² ve
     * ±0,5 rad/s tepeler üretir ama ortalaması sıfırdır. Bu yüzden ham tepelere değil, 0,1 sn'lik
     * blok ortalamalarına ve iki yarı arasındaki yavaş dönmeye bakılır.
     */
    const val MAX_GYRO_RAD_S = 0.08          // ortalama dönüş (bias + gerçek dönme)
    const val MAX_GYRO_DRIFT_RAD_S = 0.03    // 1. ve 2. saniye ortalamaları arası fark
    const val MAX_ACCEL_BLOCK_STD = 0.35     // 0,1 sn blok ortalamalarının std'si (m/s²)
    private const val BLOCK = 10
    const val WARN_ROLL_DEG = 3.0
    const val MAX_ROLL_DEG = 12.0

    fun compute(accel: List<V3>, gyro: List<V3>): CalibrationResult {
        val fail = { msg: String -> CalibrationResult(false, msg, MountRotation.IDENTITY, V3.ZERO, 0.0, 0.0, 0.0) }
        if (accel.size < 50 || gyro.size < 50) return fail("Yeterli sensör verisi yok")

        fun mean(xs: List<V3>) = xs.fold(V3.ZERO) { s, v -> s + v } * (1.0 / xs.size)
        val aMean = mean(accel)
        val gMean = mean(gyro)
        val aBlocks = accel.chunked(BLOCK).filter { it.size == BLOCK }.map { mean(it) }
        val aBlockStd = sqrt(aBlocks.sumOf { (it - aMean).let { d -> d dot d } } / aBlocks.size)
        val gHalf = gyro.size / 2
        val gDrift = (mean(gyro.subList(0, gHalf)) - mean(gyro.subList(gHalf, gyro.size))).norm()

        if (abs(aMean.norm() - G) > 1.5) return fail("İvme ölçer tutarsız (${"%.1f".format(aMean.norm())} m/s²)")
        if (aBlockStd > MAX_ACCEL_BLOCK_STD || gDrift > MAX_GYRO_DRIFT_RAD_S || gMean.norm() > MAX_GYRO_RAD_S)
            return fail("Motor hareket ediyor — 2 sn sabit tut (rölanti titreşimi sorun değil)")

        val up = aMean.unit()                       // ivme ölçer durağanken yukarıyı gösterir
        // Duruş: yatay (şarj solda/sağda) ya da dikey (şarj altta/üstte). Sağ/sol işareti buna göre düzelir.
        val mount = Mount.detect(up)
            ?: return fail("Telefon düz ya da çapraz duruyor — yatay ya da dikey, ekran sana bakacak şekilde tak")
        val phoneRight = mount.phoneRight
        val sideComp = phoneRight dot up
        val rollDeg = Math.toDegrees(asin(sideComp.coerceIn(-1.0, 1.0)))
        if (abs(rollDeg) > MAX_ROLL_DEG) {
            return fail("Telefon çok yan yatık (${"%.0f".format(rollDeg)}°) — motoru dikleştir ya da mount'u düzelt")
        }
        val right = (phoneRight - up * sideComp).unit()
        val left = right * -1.0
        val fwd = left cross up                      // X = Y × Z
        val rot = MountRotation(fwd, left, up)

        // Mount eğimi: ekran normalinin (+z) yataydan yukarı açısı. Dik ekran = 0°, arkaya yatık = +.
        val pitch = Math.toDegrees(asin((V3(0.0, 0.0, 1.0) dot up).coerceIn(-1.0, 1.0)))

        val msg = if (abs(rollDeg) > WARN_ROLL_DEG) "Kalibre edildi — yanal eğim ${"%.1f".format(rollDeg)}°: motor dik miydi?" else "Kalibre edildi"
        return CalibrationResult(true, msg, rot, gMean, rollDeg, pitch, Math.toDegrees(gMean.norm()), mount)
    }
}
