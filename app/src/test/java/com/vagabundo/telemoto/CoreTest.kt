package com.vagabundo.telemoto

import com.vagabundo.telemoto.analysis.EventType
import com.vagabundo.telemoto.analysis.RideAnalyzer
import com.vagabundo.telemoto.data.RideHeader
import com.vagabundo.telemoto.data.RideLogFormat
import com.vagabundo.telemoto.data.RideMode
import com.vagabundo.telemoto.data.Sample
import com.vagabundo.telemoto.data.Thresholds
import com.vagabundo.telemoto.sensor.Calibrator
import com.vagabundo.telemoto.sensor.LeanFusion
import com.vagabundo.telemoto.sensor.MountRotation
import com.vagabundo.telemoto.sensor.V3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.StringReader
import java.io.StringWriter
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

class CoreTest {

    private val g = 9.80665

    @Test
    fun calibration_landscapePortLeft_tiltedBack15() {
        val t = Math.toRadians(15.0)
        val up = V3(-cos(t), 0.0, sin(t))           // motorun "yukarı"sı telefon koordinatlarında
        val accel = List(200) { up * g + V3(0.02 * sin(it * 1.3), 0.03 * cos(it * 0.7), 0.0) }
        val gyro = List(200) { V3(0.001, -0.002, 0.0015) }
        val r = Calibrator.compute(accel, gyro)
        assertTrue(r.message, r.ok)
        // ileri ekseni telefon koordinatlarında (−sin15, 0, −cos15)
        assertEquals(-sin(t), r.rotation.bx.x, 0.02)
        assertEquals(-cos(t), r.rotation.bx.z, 0.02)
        assertEquals(15.0, r.pitchDeg, 1.0)
        assertEquals(0.0, r.rollOffsetDeg, 1.0)
    }

    @Test
    fun calibration_portRight_flipsSides() {
        val t = Math.toRadians(10.0)
        val up = V3(cos(t), 0.0, sin(t))             // şarj girişi sağda: +x yukarı
        val r = Calibrator.compute(List(200) { up * g }, List(200) { V3.ZERO })
        assertTrue(r.message, r.ok)
        // motorun sol ekseni telefonun +y'si olmalı
        assertEquals(1.0, r.rotation.by.y, 0.02)
    }

    @Test
    fun wearProtocol_roundTrip() {
        val s = com.vagabundo.telemoto.data.WearProtocol.State("RECORDING", "ECO", 123456, 18_600.0, 46, -12, 84, 41, 47, 128, true, "a|b")
        val d = com.vagabundo.telemoto.data.WearProtocol.decode(com.vagabundo.telemoto.data.WearProtocol.encode(s))!!
        assertEquals(s.copy(message = "a/b", distanceM = 18_600.0), d)
    }

    /** Motor rölantide: 42 Hz ±2,5 m/s² ivme, 21 Hz ±0,45 rad/s gyro titreşimi → kalibrasyon geçmeli. */
    @Test
    fun calibration_acceptsEngineVibration() {
        val t = Math.toRadians(30.0)
        val up = V3(-cos(t), 0.0, sin(t))
        val rnd = java.util.Random(7)
        val accel = List(200) { i ->
            val s = i / 100.0
            up * g + V3(2.5 * sin(2 * Math.PI * 42 * s), 1.2 * sin(2 * Math.PI * 42 * s + 1), 2.0 * cos(2 * Math.PI * 21 * s)) +
                V3(rnd.nextGaussian() * 0.4, rnd.nextGaussian() * 0.4, rnd.nextGaussian() * 0.4)
        }
        val gyro = List(200) { i ->
            val s = i / 100.0
            V3(0.004 + 0.45 * sin(2 * Math.PI * 21 * s), -0.003 + 0.3 * cos(2 * Math.PI * 42 * s), 0.25 * sin(2 * Math.PI * 21 * s + 2))
        }
        val r = Calibrator.compute(accel, gyro)
        assertTrue(r.message, r.ok)
        assertEquals(30.0, r.pitchDeg, 1.5)
        assertTrue(r.portLeft)
    }

    /** Motor yavaşça yana yatırılıyor (0,15 rad/s) → reddedilmeli. */
    @Test
    fun calibration_rejectsSlowRoll() {
        val up = V3(-1.0, 0.0, 0.0)
        val gyro = List(200) { i -> V3(0.0, if (i >= 100) 0.15 else 0.0, 0.0) }
        val r = Calibrator.compute(List(200) { up * g }, gyro)
        assertTrue(!r.ok)
    }

    /** Dikey, şarj girişi altta, 20° arkaya yatık: ileri ekseni ekranın içine, sağ = telefonun +x'i. */
    @Test
    fun calibration_portraitPortDown() {
        val t = Math.toRadians(20.0)
        val up = V3(0.0, cos(t), sin(t))
        val r = Calibrator.compute(List(200) { up * g }, List(200) { V3.ZERO })
        assertTrue(r.message, r.ok)
        assertEquals(com.vagabundo.telemoto.sensor.Mount.PORT_DOWN, r.mount)
        assertEquals(-1.0, r.rotation.by.x, 0.02)          // motorun solu = telefonun −x'i
        assertEquals(-cos(t), r.rotation.bx.z, 0.02)
        assertEquals(sin(t), r.rotation.bx.y, 0.02)
        assertEquals(20.0, r.pitchDeg, 1.0)
    }

    @Test
    fun calibration_portraitPortUp_flipsSides() {
        val up = V3(0.0, -cos(0.2), sin(0.2))
        val r = Calibrator.compute(List(200) { up * g }, List(200) { V3.ZERO })
        assertTrue(r.message, r.ok)
        assertEquals(com.vagabundo.telemoto.sensor.Mount.PORT_UP, r.mount)
        assertEquals(1.0, r.rotation.by.x, 0.02)
    }

    @Test
    fun calibration_rejectsFlatPhone() {
        val accel = List(200) { V3(0.0, 0.0, g) }      // telefon düz yatıyor
        assertTrue(!Calibrator.compute(accel, List(200) { V3.ZERO }).ok)
    }

    /** Koordineli virajda ivme ölçer ~0 gösterirken füzyon gerçek yatışa yakınsamalı. */
    private fun steadyTurn(leanDeg: Double): Double {
        val phi = Math.toRadians(leanDeg)
        val v = 20.0
        val r = -g * tan(phi) / v                     // + sola dönüş konvansiyonu
        val f = LeanFusion(MountRotation.IDENTITY, V3.ZERO)
        var tNs = 0L
        val dtNs = 10_000_000L                        // 100 Hz
        f.onGpsSpeed(0, v)
        for (i in 0 until 800) {
            tNs += dtNs
            f.onGyro(tNs, 0.0, r * sin(phi), r * cos(phi))
            f.onAccel(tNs, 0.0, 0.0, g / cos(phi))
            if (i % 100 == 0) f.onGpsSpeed(tNs / 1_000_000, v)
        }
        return f.leanDeg
    }

    @Test
    fun fusion_rightTurn30() {
        val lean = steadyTurn(30.0)
        assertEquals(30.0, lean, 1.5)
    }

    @Test
    fun fusion_leftTurn42() {
        val lean = steadyTurn(-42.0)
        assertEquals(-42.0, lean, 2.0)
    }

    private fun synthRide(): List<Sample> {
        val out = ArrayList<Sample>()
        var t = 0L
        var lat = 39.97
        val lon = 32.63
        var v = 15.0
        fun add(lean: Double, gLon: Double) {
            out.add(Sample(t, lat, lon, 900f, v.toFloat(), lean.toFloat(), gLon.toFloat(), 0f, 0f, t % 1000 == 0L))
            lat += v * 0.04 / 111_320.0
            v = (v + gLon * g * 0.04).coerceAtLeast(0.0)
            t += 40
        }
        repeat(250) { add(0.0, 0.0) }                                   // 10 s düz
        repeat(100) { i -> add(35.0 * sin(Math.PI * i / 100.0), 0.0) }  // 4 s sağ viraj
        repeat(125) { add(0.0, 0.0) }                                   // 5 s düz
        repeat(50) { add(0.0, -0.5) }                                   // 2 s fren
        while (v > 0.05) add(0.0, -0.3)                                  // durana kadar
        v = 0.0
        repeat(125) { add(0.0, 0.0) }                                   // 5 s bekle
        repeat(100) { add(0.0, 0.26) }                                  // 4 s sert kalkış
        repeat(250) { add(0.0, 0.0) }
        return out
    }

    @Test
    fun analyzer_cornersEventsStops() {
        val stats = RideAnalyzer.analyze(synthRide(), emptyList(), Thresholds())
        assertEquals(1, stats.cornerCount)
        val c = stats.corners.first()
        assertTrue(c.right)
        assertEquals(35f, c.maxLean, 1f)
        assertTrue(stats.events.any { it.type == EventType.BRAKE })
        assertEquals(1, stats.stops)
        assertTrue("eko hızlanma ${stats.ecoAccelCount}", stats.ecoAccelCount >= 1)
        assertTrue(stats.distanceM > 300)
        assertEquals(35f, stats.maxLeanRight, 1f)
    }

    /** Gerçek sürüşte görülen durum: hız sabitken IMU'da 0,5 sn'lik +0,8 g darbe → olay sayılmamalı. */
    @Test
    fun analyzer_ignoresImuSpikeWithoutSpeedChange() {
        val out = ArrayList<Sample>()
        var lat = 39.97
        for (i in 0 until 750) {
            val t = i * 40L
            val spike = i in 300..312
            out.add(Sample(t, lat, 32.6, 900f, 20f, 0f, if (spike) 0.8f else 0.02f, 0f, 0f, t % 1000 == 0L))
            lat += 20 * 0.04 / 111_320.0
        }
        val st = RideAnalyzer.analyze(out, emptyList(), Thresholds())
        assertEquals(0, st.perfAccelCount)
        assertTrue("maks gaz ${st.maxAccelG}", st.maxAccelG < 0.25f)
    }

    /** Kayıt sonunda telefon elde: hız ~0, yatış −64° → maks yatışa ve virajlara girmemeli. */
    @Test
    fun analyzer_trimsHandlingAtEnd() {
        val base = synthRide()
        val lastT = base.last().t
        val tail = (1..1500).map { k -> base.last().copy(t = lastT + k * 40L, speed = if (k % 200 == 0) 2.5f else 0.1f, lean = -64f, gLon = 0.3f, gpsFresh = k % 25 == 0) }
        val st = RideAnalyzer.analyze(base + tail, emptyList(), Thresholds())
        assertTrue("maks sol ${st.maxLeanLeft}", st.maxLeanLeft < 5f)
        assertEquals(1, st.cornerCount)
    }

    @Test
    fun ecoLoss_formula() {
        // Gerçekten akıcı şehir içi gidiş: puan kaybı yok
        val ok = RideAnalyzer.computeLoss(18_600.0, 1, 0, 14, 0.28, 2.5)
        assertEquals(0.0, ok.total, 1e-9)
        // Sert sürüş: 10 km'de 8 ani hızlanma, 4 ani fren, 25 duruş, PKE 0,55, sürenin %12'si sert
        val l = RideAnalyzer.computeLoss(10_000.0, 8, 4, 25, 0.55, 12.0)
        assertEquals(14.0, l.accel, 0.01)
        assertEquals(10.5, l.brake, 0.01)
        assertEquals(4.5, l.stops, 0.01)
        assertEquals(7.5, l.variation, 0.01)
        assertEquals(25.0, l.harsh, 0.01)
    }

    @Test
    fun ridelog_roundTrip() {
        val sw = StringWriter()
        val w = BufferedWriter(sw)
        val h = RideHeader("20261124-081100", "Ev → İş", RideMode.ECO, 1_700_000_000_000L, "x", "0.1")
        RideLogFormat.writeHeader(w, h)
        synthRide().take(50).forEach { RideLogFormat.writeSample(w, it) }
        RideLogFormat.writeEvent(w, com.vagabundo.telemoto.data.MarkEvent(400, "MARK"))
        RideLogFormat.writeHr(w, com.vagabundo.telemoto.data.HrSample(500, 128))
        RideLogFormat.writeHr(w, com.vagabundo.telemoto.data.HrSample(1500, 131))
        w.flush()
        val p = RideLogFormat.read(BufferedReader(StringReader(sw.toString())))
        assertEquals("Ev → İş", p.header.name)
        assertEquals(RideMode.ECO, p.header.mode)
        assertEquals(50, p.samples.size)
        assertEquals(1, p.events.size)
        assertEquals(2, p.hr.size)
        assertEquals(131, p.hrAt(1400))
        assertEquals(null, p.hrAt(60_000))
        assertNotNull(p.samples.firstOrNull())
        assertTrue(abs(p.samples[10].lat - synthRide()[10].lat) < 1e-6)
    }
}
