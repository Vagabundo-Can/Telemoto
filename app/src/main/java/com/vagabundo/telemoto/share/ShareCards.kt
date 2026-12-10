package com.vagabundo.telemoto.share

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.vagabundo.telemoto.R
import com.vagabundo.telemoto.analysis.Corner
import com.vagabundo.telemoto.analysis.RideAnalyzer
import com.vagabundo.telemoto.analysis.RideStats
import com.vagabundo.telemoto.data.RideMode
import com.vagabundo.telemoto.data.Sample
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Paylaşım stili. Viraj yalnızca performans sürüşünde anlamlı. */
enum class ShareStyle(val label: String, val hint: String) {
    APEKS("Apeks", "Koyu, yatış göstergesi"),
    TOPO("Topo", "Açık, kâğıt harita"),
    FOTO("Fotoğraf", "Kendi fotoğrafının üstüne"),
    VIRAJ("Viraj", "En derin viraj"),
    STICKER("Çıkartma", "Şeffaf PNG · hikâyede fotoğraf/videonun üstüne"),
}

enum class ShareFormat(val label: String, val w: Int, val h: Int) {
    STORY("Hikâye 9:16", 1080, 1920),
    FEED("Gönderi 4:5", 1080, 1350),
}

/** Kartın girdisi. samples: sürüşün tüm örnekleri (seyreltme kart içinde yapılır). */
class ShareInput(
    val title: String,
    val mode: RideMode,
    val startMs: Long,
    val samples: List<Sample>,
    val stats: RideStats,
    val handle: String = "",
    val photo: Bitmap? = null,
    val softG: Float = 0.22f,
)

private class Pal(
    val bgTop: Int, val bgBottom: Int, val ink: Int, val mute: Int, val faint: Int, val accent: Int,
    val left: Int, val right: Int, val neutral: Int, val red: Int, val green: Int, val dark: Boolean,
)

object ShareCards {
    private val DARK = Pal(
        bgTop = 0xFF0A0D10.toInt(), bgBottom = 0xFF151B21.toInt(), ink = 0xFFF4F6F8.toInt(), mute = 0xFF8D99A5.toInt(),
        faint = 0xFF26303A.toInt(), accent = 0xFFFFB020.toInt(), left = 0xFF5FA8FF.toInt(), right = 0xFFFF8A3D.toInt(),
        neutral = 0xFF56636F.toInt(), red = 0xFFFF5A5F.toInt(), green = 0xFF46D38A.toInt(), dark = true,
    )
    private val PAPER = Pal(
        bgTop = 0xFFF1EFE8.toInt(), bgBottom = 0xFFE4E6DD.toInt(), ink = 0xFF12171C.toInt(), mute = 0xFF5D665F.toInt(),
        faint = 0xFFC9CEC2.toInt(), accent = 0xFFC2410C.toInt(), left = 0xFF1F5FD1.toInt(), right = 0xFFE0571A.toInt(),
        neutral = 0xFF8C958C.toInt(), red = 0xFFB42318.toInt(), green = 0xFF15803D.toInt(), dark = false,
    )

    private val TR = Locale("tr", "TR")

    fun styles(mode: RideMode) = if (mode == RideMode.PERF) ShareStyle.entries else ShareStyle.entries.filter { it != ShareStyle.VIRAJ }

    fun render(ctx: Context, style: ShareStyle, format: ShareFormat, input: ShareInput): Bitmap {
        val f = if (style == ShareStyle.STICKER) ShareFormat.STORY else format
        val bmp = Bitmap.createBitmap(f.w, f.h, Bitmap.Config.ARGB_8888)
        val d = Draw(ctx, Canvas(bmp), f.w.toFloat(), f.h.toFloat(), if (style == ShareStyle.TOPO) PAPER else DARK)
        when (style) {
            ShareStyle.APEKS, ShareStyle.TOPO -> d.apeks(input, f)
            ShareStyle.FOTO -> d.photo(input, f)
            ShareStyle.VIRAJ -> if (input.mode == RideMode.PERF && input.stats.corners.isNotEmpty()) d.corner(input, f) else d.apeks(input, f)
            ShareStyle.STICKER -> d.sticker(input)
        }
        return bmp
    }

    // ---------------------------------------------------------------------------------------------

    private class Draw(ctx: Context, val c: Canvas, val w: Float, val H: Float, val pal: Pal) {
        val heavy: Typeface = font(ctx, R.font.barlow_condensed_800, Typeface.create("sans-serif-condensed", Typeface.BOLD))
        val bold: Typeface = font(ctx, R.font.barlow_condensed_700, Typeface.create("sans-serif-condensed", Typeface.BOLD))
        val body: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        val M = 72f   // kenar boşluğu

        // ---------- Apeks / Topo ----------

        fun apeks(i: ShareInput, f: ShareFormat) {
            background()
            val st = i.stats
            val story = f == ShareFormat.STORY
            topBar(i, 96f)
            var y = titleBlock(i, if (story) 190f else 168f, if (story) 132f else 104f, if (story) 2 else 1)
            if (i.mode == RideMode.PERF) {
                val r = if (story) 400f else 300f
                val cy = y + (if (story) 90f else 60f) + r
                leanGauge(w / 2, cy, r, st.maxLeanLeft, st.maxLeanRight)
                y = cy + (if (story) 100f else 90f)
            } else {
                val r = if (story) 250f else 190f
                val cy = y + (if (story) 70f else 40f) + r
                scoreRing(w / 2, cy, r, st.ecoScore)
                y = cy + r + (if (story) 40f else 26f)
            }
            if (story) {
                val statsY = H - 300f
                val fpTop = statsY - 90f - 130f
                route(RectF(M, y + 10f, w - M, fpTop - 70f), i, glow = pal.dark)
                fingerprint(RectF(M, fpTop, w - M, fpTop + 130f), i)
                statsRow(statsY, perfOrEcoStats(i))
            } else {
                route(RectF(M, y, w * 0.56f, H - 150f), i, glow = pal.dark)
                statGrid(RectF(w * 0.60f, y + 10f, w - M, H - 160f), perfOrEcoStats(i))
            }
            footer(i.handle, H - 72f)
            grain(if (pal.dark) 10 else 14)
        }

        // ---------- Fotoğraf ----------

        fun photo(i: ShareInput, f: ShareFormat) {
            val ph = i.photo
            if (ph != null) {
                val s = max(w / ph.width, H / ph.height)
                val dw = ph.width * s; val dh = ph.height * s
                c.drawBitmap(ph, null, RectF((w - dw) / 2, (H - dh) / 2, (w + dw) / 2, (H + dh) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
            } else {
                // Fotoğraf seçilmediyse gece gökyüzü
                fill(LinearGradient(0f, 0f, 0f, H, intArrayOf(0xFF1B2A3A.toInt(), 0xFF3A2A35.toInt(), 0xFF0B0E11.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP))
            }
            // Okunabilirlik: üstte ve altta koyulaşma
            fill(LinearGradient(0f, 0f, 0f, H * 0.28f, 0x99000000.toInt(), 0x00000000, Shader.TileMode.CLAMP), RectF(0f, 0f, w, H * 0.28f))
            fill(LinearGradient(0f, H * 0.42f, 0f, H, intArrayOf(0x00000000, 0xB0000000.toInt(), 0xE6000000.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP), RectF(0f, H * 0.42f, w, H))

            val shadow = true
            topBar(i, 96f, shadow)
            val st = i.stats
            val story = f == ShareFormat.STORY
            // Rota: sağ üstte, beyaz parlayan çizgi
            val rr = if (story) RectF(w * 0.48f, 170f, w - M, 560f) else RectF(w * 0.56f, 150f, w - M, 440f)
            route(rr, i, glow = true, white = true)

            val statsTop = H - (if (story) 330f else 300f)
            val items = if (i.mode == RideMode.PERF) listOf(
                Stat("MAKS YATIŞ", "${max(st.maxLeanLeft, st.maxLeanRight).toInt()}°", pal.accent),
                Stat("MAKS HIZ", "${kmh(st.maxSpeed)}", Color.WHITE, "km/h"),
                Stat("MESAFE", fmt1(st.distanceM / 1000), Color.WHITE, "km"),
            ) else listOf(
                Stat("AKICILIK", st.ecoScore?.toString() ?: "—", pal.green),
                Stat("MESAFE", fmt1(st.distanceM / 1000), Color.WHITE, "km"),
                Stat("ORT. HIZ", "${avgKmh(st)}", Color.WHITE, "km/h"),
            )
            // Başlık istatistiklerin üstünde
            val tSize = fit(i.title.uppercase(TR), w - 2 * M, if (story) 120f else 100f, 64f, heavy)
            text(i.title.uppercase(TR), M, statsTop - 70f, tSize, Color.WHITE, heavy, shadow = shadow)
            text(meta(i), M, statsTop - 70f - tSize - 6f, 30f, pal.accent, bold, spacing = 0.12f, shadow = shadow)
            statsRow(statsTop + 20f, items, ink = Color.WHITE, mute = 0xFFC7CDD3.toInt(), big = 118f, shadow = shadow)
            footer(i.handle, H - 72f, ink = Color.WHITE, mute = 0xFFC7CDD3.toInt(), shadow = shadow)
        }

        // ---------- Çıkartma (şeffaf) ----------

        fun sticker(i: ShareInput) {
            val st = i.stats
            val y0 = 470f
            route(RectF(150f, y0, w - 150f, y0 + 560f), i, glow = true, white = true, shadowed = true)
            var y = y0 + 560f + 230f
            val (big, label, color) = if (i.mode == RideMode.PERF)
                Triple("${max(st.maxLeanLeft, st.maxLeanRight).toInt()}°", "MAKS YATIŞ", pal.accent)
            else Triple(st.ecoScore?.toString() ?: "—", "AKICILIK", pal.green)
            textC(big, w / 2, y, 240f, Color.WHITE, heavy, shadow = true)
            y += 64f
            textC(label, w / 2, y, 40f, color, bold, spacing = 0.2f, shadow = true)
            y += 84f
            val line = if (i.mode == RideMode.PERF)
                "${kmh(st.maxSpeed)} KM/H  ·  ${fmt1(st.distanceM / 1000)} KM  ·  ${st.cornerCount} VİRAJ"
            else "${fmt1(st.distanceM / 1000)} KM  ·  ${st.stops} DURUŞ  ·  ${avgKmh(st)} KM/H ORT."
            textC(line, w / 2, y, 46f, Color.WHITE, bold, spacing = 0.06f, shadow = true)
            y += 120f
            wordmark(w / 2, y, 50f, center = true, ink = Color.WHITE, shadow = true)
            if (i.handle.isNotBlank()) textC(handleText(i.handle), w / 2, y + 66f, 34f, 0xFFE2E6EA.toInt(), bold, shadow = true)
        }

        // ---------- Viraj ----------

        fun corner(i: ShareInput, f: ShareFormat) {
            background()
            val st = i.stats
            val story = f == ShareFormat.STORY
            val cr = st.corners.maxBy { it.maxLean }
            topBar(i, 96f)
            var y = if (story) 200f else 175f
            text(meta(i), M, y, 28f, pal.accent, bold, spacing = 0.12f)
            y += 46f
            text("EN DERİN VİRAJ · #${cr.no} · KM ${fmt1(cr.startDistM / 1000)}", M, y, 34f, pal.mute, bold, spacing = 0.1f)
            // Kahraman sayı + yön
            val heroSize = if (story) 300f else 220f
            y += heroSize * 0.86f
            val hero = "${cr.maxLean.toInt()}°"
            text(hero, M - 8f, y, heroSize, pal.ink, heavy)
            val hx = M + measure(hero, heroSize, heavy) + 24f
            val sideCol = if (cr.right) pal.right else pal.left
            val sz = heroSize * 0.24f
            val side = if (cr.right) "SAĞ " else "SOL "
            text(side, hx, y - heroSize * 0.40f, sz, sideCol, heavy)
            text("VİRAJ", hx + measure(side, sz, heavy), y - heroSize * 0.40f, sz, pal.mute, heavy)
            val tSize = fit(i.title.uppercase(TR), w - hx - M, 44f, 26f, bold)
            text(i.title.uppercase(TR), hx, y - 8f, tSize, pal.mute, bold, spacing = 0.06f)

            // Virajın kendisi: 150 m önce → 150 m sonra
            val seg = cornerSegment(i, cr)
            val mapTop = y + 50f
            val mapBottom = if (story) H - 560f else H - 330f
            val mapRect = RectF(M, mapTop, w - M, mapBottom)
            panel(mapRect)
            cornerMap(RectF(mapRect.left + 50f, mapRect.top + 70f, mapRect.right - 50f, mapRect.bottom - 50f), seg, cr, i.samples)
            // Küçük harita: tüm rota, viraj vurgulu
            val inset = RectF(mapRect.right - 230f, mapRect.top + 24f, mapRect.right - 24f, mapRect.top + 200f)
            miniRoute(inset, i, cr)

            var yy = mapBottom + 40f
            if (story) {
                leanProfile(RectF(M, yy, w - M, yy + 150f), seg, cr, i.samples)
                yy += 210f
            }
            statsRow(yy + 10f, listOf(
                Stat("GİRİŞ", "${kmh(cr.vIn)}", pal.ink, "km/h"),
                Stat("APEKS", "${kmh(cr.vApex)}", pal.accent, "km/h"),
                Stat("ÇIKIŞ", "${kmh(cr.vOut)}", pal.ink, "km/h"),
                Stat("FREN", if (cr.braked) "VAR" else "YOK", if (cr.braked) pal.red else pal.green),
            ))
            footer(i.handle, H - 72f)
            grain(10)
        }

        // ---------- Parçalar ----------

        fun background() {
            fill(LinearGradient(0f, 0f, 0f, H, pal.bgTop, pal.bgBottom, Shader.TileMode.CLAMP))
            if (pal.dark) {
                // Gauge arkasında sıcak parlama
                fill(RadialGradient(w / 2, H * 0.42f, w * 0.75f, 0x26FFB020, 0x00FFB020, Shader.TileMode.CLAMP))
            } else contours()
        }

        fun topBar(i: ShareInput, y: Float, shadow: Boolean = false) {
            logoMark(M, y - 44f, 52f, shadow)
            text("TELEMOTO", M + 66f, y, 34f, if (shadow) Color.WHITE else pal.ink, heavy, spacing = 0.16f, shadow = shadow)
            val modeTxt = if (i.mode == RideMode.PERF) "PERFORMANS" else "EKONOMİ"
            textR(modeTxt, w - M, y, 28f, if (i.mode == RideMode.PERF) pal.accent else pal.green, bold, spacing = 0.16f, shadow = shadow)
        }

        fun meta(i: ShareInput): String {
            val date = SimpleDateFormat("d MMMM yyyy", TR).format(Date(i.startMs)).uppercase(TR)
            return "$date · ${fmt1(i.stats.distanceM / 1000)} KM · ${dur(i.stats.durationS)}"
        }

        /** Tarih satırı + büyük başlık. Alt kenarın y'sini döndürür. */
        fun titleBlock(i: ShareInput, y0: Float, maxSize: Float, maxLines: Int): Float {
            text(meta(i), M, y0, 30f, pal.accent, bold, spacing = 0.12f)
            val t = i.title.uppercase(TR)
            val maxW = w - 2 * M
            var size = maxSize
            var lines = wrap(t, size, maxW, heavy)
            while ((lines.size > maxLines || lines.any { measure(it, size, heavy) > maxW }) && size > 64f) {
                size -= 6f; lines = wrap(t, size, maxW, heavy)
            }
            var y = y0 + 8f
            lines.take(maxLines).forEach { y += size * 0.95f; text(it, M - 4f, y, size, pal.ink, heavy) }
            return y
        }

        /**
         * Yatış göstergesi: üst yarım daire, dik = 0°. Sola yatış sola, sağa yatış sağa.
         * Ölçek ±60°, 5° çentik; maks değerlere kadar renkli yay ve parlayan iğne.
         */
        fun leanGauge(cx: Float, cy: Float, r: Float, maxL: Float, maxR: Float) {
            val range = 60f
            val sweepFor = { deg: Float -> deg / range * 80f }      // ±60° yatış → ±80° yay
            val oval = RectF(cx - r, cy - r, cx + r, cy + r)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
            // iz
            p.color = pal.faint; p.strokeWidth = 26f
            c.drawArc(oval, -90f - 80f, 160f, false, p)
            // renkli yaylar (parlamalı)
            fun band(color: Int, start: Float, sweep: Float) {
                if (abs(sweep) < 0.5f) return
                if (pal.dark) {
                    p.color = color; p.alpha = 150; p.strokeWidth = 40f; p.maskFilter = BlurMaskFilter(26f, BlurMaskFilter.Blur.NORMAL)
                    c.drawArc(oval, start, sweep, false, p)
                    p.maskFilter = null; p.alpha = 255
                }
                p.color = color; p.strokeWidth = 26f
                c.drawArc(oval, start, sweep, false, p)
            }
            band(pal.left, -90f, -sweepFor(maxL.coerceAtMost(range)))
            band(pal.right, -90f, sweepFor(maxR.coerceAtMost(range)))
            // çentikler
            val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
            var d = -60
            while (d <= 60) {
                val a = Math.toRadians((-90f + sweepFor(d.toFloat())).toDouble())
                val major = d % 15 == 0
                val r1 = r - 44f; val r2 = r - (if (major) 80f else 60f)
                tick.color = if (major) pal.mute else pal.faint; tick.strokeWidth = if (major) 5f else 3f
                c.drawLine(cx + r1 * cos(a).toFloat(), cy + r1 * sin(a).toFloat(), cx + r2 * cos(a).toFloat(), cy + r2 * sin(a).toFloat(), tick)
                if (major && abs(d) >= 45) {
                    val rl = r - 112f
                    textC("${abs(d)}", cx + rl * cos(a).toFloat(), cy + rl * sin(a).toFloat() + 12f, 34f, pal.mute, bold)
                }
                d += 5
            }
            // iğneler
            fun needle(deg: Float, color: Int, label: String) {
                val a = Math.toRadians((-90f + sweepFor(deg.coerceIn(-range, range))).toDouble())
                val ex = cx + (r + 6f) * cos(a).toFloat(); val ey = cy + (r + 6f) * sin(a).toFloat()
                val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
                if (pal.dark) { dot.maskFilter = BlurMaskFilter(30f, BlurMaskFilter.Blur.NORMAL); dot.alpha = 200; c.drawCircle(ex, ey, 34f, dot); dot.maskFilter = null; dot.alpha = 255 }
                c.drawCircle(ex, ey, 22f, dot)
                dot.color = if (pal.dark) pal.bgTop else Color.WHITE; c.drawCircle(ex, ey, 9f, dot)
                val lx = cx + (r + 70f) * cos(a).toFloat(); val ly = cy + (r + 70f) * sin(a).toFloat()
                textC(label, lx, ly + 18f, 52f, color, heavy)
            }
            if (maxL > 0.5f) needle(-maxL, pal.left, "${maxL.toInt()}°")
            if (maxR > 0.5f) needle(maxR, pal.right, "${maxR.toInt()}°")
            // merkez: büyük sayı
            val mx = max(maxL, maxR)
            textC("MAKS YATIŞ", cx, cy - r * 0.56f, r * 0.095f, pal.mute, bold, spacing = 0.2f)
            textC("${mx.toInt()}°", cx + r * 0.05f, cy - r * 0.02f, r * 0.58f, pal.ink, heavy)
            // taban: sol/sağ
            val by = cy + r * 0.0f + 10f
            val sl = "SOL ${maxL.toInt()}°"; val sr = "SAĞ ${maxR.toInt()}°"
            textR(sl, cx - 30f, by + 46f, 40f, pal.left, heavy, spacing = 0.06f)
            text(sr, cx + 30f, by + 46f, 40f, pal.right, heavy, spacing = 0.06f)
            val sep = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.faint }
            c.drawCircle(cx, by + 32f, 6f, sep)
        }

        /** Ekonomi skoru: 270° halka, renk skora göre. */
        fun scoreRing(cx: Float, cy: Float, r: Float, score: Int?) {
            val oval = RectF(cx - r, cy - r, cx + r, cy + r)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeWidth = 34f }
            p.color = pal.faint
            c.drawArc(oval, 135f, 270f, false, p)
            val sc = score ?: 0
            val col = when { sc >= 85 -> pal.green; sc >= 70 -> 0xFF9BD34A.toInt(); sc >= 50 -> pal.accent; else -> pal.red }
            if (score != null) {
                if (pal.dark) {
                    p.color = col; p.alpha = 150; p.strokeWidth = 50f; p.maskFilter = BlurMaskFilter(30f, BlurMaskFilter.Blur.NORMAL)
                    c.drawArc(oval, 135f, 270f * sc / 100f, false, p)
                    p.maskFilter = null; p.alpha = 255; p.strokeWidth = 34f
                }
                p.color = col
                c.drawArc(oval, 135f, 270f * sc / 100f, false, p)
            }
            textC("AKICILIK", cx, cy - r * 0.38f, r * 0.13f, pal.mute, bold, spacing = 0.2f)
            textC(score?.toString() ?: "—", cx, cy + r * 0.28f, r * 0.78f, pal.ink, heavy)
            textC(ecoWord(score), cx, cy + r * 0.62f, r * 0.15f, col, heavy, spacing = 0.1f)
        }

        fun ecoWord(s: Int?) = when {
            s == null -> ""; s >= 85 -> "ÇOK AKICI"; s >= 70 -> "AKICI"; s >= 50 -> "DALGALI"; else -> "SERT"
        }

        /** Rota çizimi. Performans: yatışa göre renk/kalınlık. Ekonomi: boyuna ivmeye göre renk. */
        fun route(r: RectF, i: ShareInput, glow: Boolean, white: Boolean = false, shadowed: Boolean = false) {
            val g = decimate(i.samples.filter { it.lat != 0.0 }, 1600)
            if (g.size < 2) return
            val pr = Proj(g, r)
            val base = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
            val full = Path().apply { moveTo(pr.x(g[0]), pr.y(g[0])); for (k in 1 until g.size) lineTo(pr.x(g[k]), pr.y(g[k])) }
            if (shadowed) {
                base.color = 0x88000000.toInt(); base.strokeWidth = 26f; base.maskFilter = BlurMaskFilter(14f, BlurMaskFilter.Blur.NORMAL)
                c.drawPath(full, base); base.maskFilter = null
            }
            if (glow) {
                base.color = if (white) 0x66FFFFFF else (pal.accent and 0x00FFFFFF) or 0x55000000
                base.strokeWidth = 30f; base.maskFilter = BlurMaskFilter(22f, BlurMaskFilter.Blur.NORMAL)
                c.drawPath(full, base); base.maskFilter = null
            }
            // taban çizgi
            base.color = if (white) Color.WHITE else pal.neutral
            base.alpha = if (white) 255 else 140
            base.strokeWidth = if (white) 9f else 10f
            c.drawPath(full, base)
            base.alpha = 255
            // renkli bölümler: aynı renk kümesindeki ardışık noktalar tek path
            fun colorOf(s: Sample): Int? = if (i.mode == RideMode.PERF) {
                when { abs(s.lean) < 8f -> null; s.lean > 0 -> pal.right; else -> pal.left }
            } else {
                when { s.gLon >= i.softG -> pal.accent; s.gLon <= -i.softG -> pal.red; else -> if (white) null else pal.green }
            }
            fun widthOf(s: Sample) = if (i.mode == RideMode.PERF) 8f + 10f * (abs(s.lean) / 45f).coerceIn(0f, 1f) else 10f
            var k = 1
            while (k < g.size) {
                val col = colorOf(g[k])
                if (col == null) { k++; continue }
                val path = Path().apply { moveTo(pr.x(g[k - 1]), pr.y(g[k - 1])) }
                var wSum = 0f; var n = 0
                while (k < g.size && colorOf(g[k]) == col) { path.lineTo(pr.x(g[k]), pr.y(g[k])); wSum += widthOf(g[k]); n++; k++ }
                base.color = col; base.strokeWidth = wSum / n
                c.drawPath(path, base)
            }
            // başlangıç / bitiş
            val dot = Paint(Paint.ANTI_ALIAS_FLAG)
            dot.color = if (white) Color.WHITE else pal.ink; c.drawCircle(pr.x(g.first()), pr.y(g.first()), 15f, dot)
            dot.color = pal.accent; c.drawCircle(pr.x(g.last()), pr.y(g.last()), 15f, dot)
            dot.color = if (white) Color.BLACK else pal.bgTop; c.drawCircle(pr.x(g.last()), pr.y(g.last()), 6f, dot)
            // maks yatış noktası
            if (i.mode == RideMode.PERF) {
                val apex = maxLeanSample(i.samples) ?: return
                val ax = pr.x(apex); val ay = pr.y(apex)
                val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 5f; color = pal.accent }
                c.drawCircle(ax, ay, 26f, ring)
                val lbl = "${abs(apex.lean).toInt()}°"
                val lw = measure(lbl, 44f, heavy)
                val right = ax + 40f + lw < r.right + M / 2
                val tx = if (right) ax + 38f else ax - 38f - lw
                text(lbl, tx, ay + 15f, 44f, if (white) Color.WHITE else pal.accent, heavy, shadow = white)
            }
        }

        /** Sürüşün yatış izi: zaman boyunca sağ yatış yukarı, sol yatış aşağı çubuklar. Ekonomide boyuna ivme. */
        fun fingerprint(r: RectF, i: ShareInput) {
            val s = i.samples
            if (s.size < 10) return
            val n = 150
            val bw = r.width() / n
            val mid = r.centerY()
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeWidth = bw * 0.62f }
            val axis = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.faint; strokeWidth = 2f }
            c.drawLine(r.left, mid, r.right, mid, axis)
            val perf = i.mode == RideMode.PERF
            for (b in 0 until n) {
                val a = b * s.size / n; val e = ((b + 1) * s.size / n).coerceAtMost(s.size)
                var up = 0f; var dn = 0f
                for (k in a until e) {
                    val v = if (perf) s[k].lean.takeIf { abs(it) <= RideAnalyzer.MAX_PLAUSIBLE_LEAN && s[k].speed > 2f } ?: 0f else s[k].gLon
                    if (v > up) up = v; if (v < dn) dn = v
                }
                val scale = if (perf) 50f else 0.45f
                val x = r.left + (b + 0.5f) * bw
                val uh = (up / scale).coerceIn(0f, 1f) * (r.height() / 2 - 4f)
                val dh = (-dn / scale).coerceIn(0f, 1f) * (r.height() / 2 - 4f)
                if (uh > 2f) { p.color = if (perf) pal.right else (if (up >= i.softG) pal.accent else pal.green); c.drawLine(x, mid - 2f, x, mid - uh, p) }
                if (dh > 2f) { p.color = if (perf) pal.left else (if (-dn >= i.softG) pal.red else pal.green); c.drawLine(x, mid + 2f, x, mid + dh, p) }
            }
            val lbl = if (perf) "YATIŞ İZİ" else "GAZ / FREN İZİ"
            text(lbl, r.left, r.top - 14f, 24f, pal.mute, bold, spacing = 0.18f)
            textR(if (perf) "SAĞ ▴  SOL ▾" else "GAZ ▴  FREN ▾", r.right, r.top - 14f, 24f, pal.mute, Typeface.DEFAULT_BOLD, spacing = 0.1f)
        }

        data class Stat(val label: String, val value: String, val color: Int, val unit: String = "")

        fun perfOrEcoStats(i: ShareInput): List<Stat> {
            val st = i.stats
            return if (i.mode == RideMode.PERF) listOf(
                Stat("MAKS HIZ", "${kmh(st.maxSpeed)}", pal.ink, "km/h"),
                Stat("VİRAJ", "${st.cornerCount}", pal.ink),
                Stat("MAKS FREN", gStr(st.maxBrakeG), pal.red, "g"),
                Stat("MAKS GAZ", gStr(st.maxAccelG), pal.green, "g"),
            ) else listOf(
                Stat("DUR-KALK", "${st.stops}", pal.ink),
                Stat("ANİ HIZL.", "${st.ecoAccelCount}", pal.accent),
                Stat("ANİ FREN", "${st.ecoBrakeCount}", pal.red),
                Stat("ORT. HIZ", "${avgKmh(st)}", pal.ink, "km/h"),
            )
        }

        fun statsRow(y: Float, items: List<Stat>, ink: Int = pal.ink, mute: Int = pal.mute, big: Float = 96f, shadow: Boolean = false) {
            val col = (w - 2 * M) / items.size
            val size = items.minOf { fit(it.value, col - 24f - (if (it.unit.isEmpty()) 0f else measure(it.unit, 30f, bold) + 8f), big, 48f, heavy) }
            items.forEachIndexed { k, it ->
                val x = M + k * col
                text(it.label, x, y, 26f, mute, bold, spacing = 0.14f, shadow = shadow)
                val vy = y + 18f + size * 0.82f
                text(it.value, x - 2f, vy, size, if (it.color == pal.ink) ink else it.color, heavy, shadow = shadow)
                if (it.unit.isNotEmpty()) text(it.unit, x + measure(it.value, size, heavy) + 8f, vy, 30f, mute, bold, shadow = shadow)
            }
        }

        fun statGrid(r: RectF, items: List<Stat>) {
            val rowH = r.height() / items.size
            items.forEachIndexed { k, it ->
                val y = r.top + k * rowH
                text(it.label, r.left, y + 30f, 24f, pal.mute, bold, spacing = 0.14f)
                val size = fit(it.value, r.width() - 80f, min(96f, rowH - 50f), 44f, heavy)
                val vy = y + 30f + size * 0.9f
                text(it.value, r.left - 2f, vy, size, it.color, heavy)
                if (it.unit.isNotEmpty()) text(it.unit, r.left + measure(it.value, size, heavy) + 8f, vy, 28f, pal.mute, bold)
            }
        }

        fun footer(handle: String, y: Float, ink: Int = pal.ink, mute: Int = pal.mute, shadow: Boolean = false) {
            if (handle.isNotBlank()) text(handleText(handle), M, y, 38f, ink, bold, spacing = 0.02f, shadow = shadow)
            else text("sürüş telemetrisi", M, y, 30f, mute, body, shadow = shadow)
            wordmark(w - M, y, 44f, center = false, ink = ink, shadow = shadow)
        }

        /** "TELE" + "MOTO" sağa yaslı (center=false) ya da ortalı. */
        fun wordmark(x: Float, y: Float, size: Float, center: Boolean, ink: Int = pal.ink, shadow: Boolean = false) {
            val a = measure("TELE", size, heavy, 0.14f); val b = measure("MOTO", size, heavy, 0.14f)
            val markW = size * 1.15f
            val total = markW + a + b
            val x0 = if (center) x - total / 2 else x - total
            logoMark(x0, y - size * 0.86f, size * 0.95f, shadow)
            text("TELE", x0 + markW, y, size, ink, heavy, spacing = 0.14f, shadow = shadow)
            text("MOTO", x0 + markW + a, y, size, pal.accent, heavy, spacing = 0.14f, shadow = shadow)
        }

        /** Logo: B · Apeks — yol eğrisi ve apeks noktası (160 birimlik çizimden ölçeklenir). */
        fun logoMark(x: Float, y: Float, size: Float, shadow: Boolean = false) {
            val k = size / 160f
            val path = Path().apply { moveTo(x + 36 * k, y + 136 * k); cubicTo(x + 36 * k, y + 84 * k, x + 124 * k, y + 92 * k, x + 124 * k, y + 40 * k) }
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeWidth = 18 * k }
            if (shadow) p.setShadowLayer(8f, 0f, 2f, 0x80000000.toInt())
            p.color = if (pal.dark || shadow) 0xFFE8EDF2.toInt() else pal.ink
            c.drawPath(path, p)
            val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.accent }
            c.drawCircle(x + 80 * k, y + 88 * k, 15 * k, dot)
        }

        fun panel(r: RectF) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (pal.dark) 0x14FFFFFF else 0x14000000 }
            c.drawRoundRect(r, 44f, 44f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.color = if (pal.dark) 0x1FFFFFFF else 0x22000000
            c.drawRoundRect(r, 44f, 44f, p)
        }

        // ---------- Viraj parçaları ----------

        fun cornerSegment(i: ShareInput, cr: Corner): IntRange {
            val s = i.samples
            fun dist(a: Int, b: Int): Double {
                var d = 0.0; var k = a
                while (k < b) { val n = (k + 25).coerceAtMost(b); d += RideAnalyzer.haversine(s[k].lat, s[k].lon, s[n].lat, s[n].lon); k = n }
                return d
            }
            var a = cr.startIdx
            while (a > 0 && dist(a, cr.startIdx) < 150.0) a = (a - 25).coerceAtLeast(0)
            var b = cr.endIdx
            while (b < s.size - 1 && dist(cr.endIdx, b) < 150.0) b = (b + 25).coerceAtMost(s.size - 1)
            return a..b
        }

        fun cornerMap(r: RectF, seg: IntRange, cr: Corner, s: List<Sample>) {
            val g = seg.filter { s[it].lat != 0.0 }.map { s[it] }
            if (g.size < 2) return
            val pr = Proj(g, r)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
            val full = Path().apply { moveTo(pr.x(g[0]), pr.y(g[0])); g.drop(1).forEach { lineTo(pr.x(it), pr.y(it)) } }
            // yol: geniş koyu şerit + orta çizgi
            p.color = if (pal.dark) 0xFF232B33.toInt() else 0xFFD3D7CC.toInt(); p.strokeWidth = 120f
            c.drawPath(full, p)
            p.color = if (pal.dark) 0x33FFFFFF else 0x55FFFFFF; p.strokeWidth = 4f
            p.pathEffect = android.graphics.DashPathEffect(floatArrayOf(28f, 26f), 0f)
            c.drawPath(full, p); p.pathEffect = null
            // sürüş çizgisi: yatışa göre renk ve parlama
            val col = if (cr.right) pal.right else pal.left
            if (pal.dark) { p.color = col; p.alpha = 120; p.strokeWidth = 40f; p.maskFilter = BlurMaskFilter(24f, BlurMaskFilter.Blur.NORMAL); c.drawPath(full, p); p.maskFilter = null; p.alpha = 255 }
            for (k in 1 until g.size) {
                val l = abs(g[k].lean)
                p.color = if (l < 5f) pal.neutral else col
                p.alpha = if (l < 5f) 255 else (120 + 135 * (l / 45f).coerceIn(0f, 1f)).toInt()
                p.strokeWidth = 8f + 16f * (l / 45f).coerceIn(0f, 1f)
                c.drawLine(pr.x(g[k - 1]), pr.y(g[k - 1]), pr.x(g[k]), pr.y(g[k]), p)
            }
            p.alpha = 255
            // giriş / apeks / çıkış işaretleri; etiketler çakışırsa noktanın altına ya da daha yukarı alınır
            val placed = ArrayList<RectF>()
            // Noktaların kendisi de engel: etiket başka bir noktanın üstüne binmesin
            listOf(cr.apexIdx, cr.startIdx, cr.endIdx).map { s[it] }.filter { it.lat != 0.0 }.forEach { q ->
                placed += RectF(pr.x(q) - 24f, pr.y(q) - 24f, pr.x(q) + 24f, pr.y(q) + 24f)
            }
            fun pin(idx: Int, label: String, color: Int) {
                val q = s[idx]; if (q.lat == 0.0) return
                val x = pr.x(q); val y = pr.y(q)
                val cands = listOf(y - 34f to false, y + 34f to true, y - 104f to false, y + 104f to true, y - 174f to false, y + 174f to true)
                val (yy, below) = cands.firstOrNull { (e, b) -> placed.none { RectF.intersects(it, tagRect(x, e, label, b)) } } ?: cands[0]
                placed += tagRect(x, yy, label, below)
                if (abs(yy - y) > 50f) c.drawLine(x, y, x, yy, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; strokeWidth = 3f })
                val d = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
                c.drawCircle(x, y, 18f, d); d.color = pal.bgTop; c.drawCircle(x, y, 7f, d)
                tag(x, yy, label, color, below)
            }
            pin(cr.apexIdx, "APEKS ${cr.maxLean.toInt()}° · ${kmh(cr.vApex)}", pal.accent)
            pin(cr.startIdx, "GİRİŞ ${kmh(cr.vIn)}", pal.ink)
            pin(cr.endIdx, "ÇIKIŞ ${kmh(cr.vOut)}", pal.ink)
        }

        fun tagRect(x: Float, yEdge: Float, s: String, below: Boolean): RectF {
            val bw = measure(s, 32f, heavy, 0.04f) + 32f; val bh = 54f
            val left = (x - bw / 2).coerceIn(M / 2, w - M / 2 - bw)
            return if (below) RectF(left, yEdge, left + bw, yEdge + bh) else RectF(left, yEdge - bh, left + bw, yEdge)
        }

        /** Okunaklı etiket kutusu, ucu noktayı gösterir. */
        fun tag(x: Float, yEdge: Float, s: String, color: Int, below: Boolean = false) {
            val size = 32f
            val r = tagRect(x, yEdge, s, below)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = if (pal.dark) 0xF0101418.toInt() else 0xF0FFFFFF.toInt() }
            p.setShadowLayer(10f, 0f, 3f, 0x66000000)
            c.drawRoundRect(r, r.height() / 2, r.height() / 2, p)
            p.clearShadowLayer()
            // uç yalnızca noktaya bitişik etikette (ilk yerleşim) çizilir
            if (abs(yEdge - (if (below) r.top else r.bottom)) < 1f) {
                val tri = if (below) Path().apply { moveTo(x - 10f, r.top + 1f); lineTo(x + 10f, r.top + 1f); lineTo(x, r.top - 12f); close() }
                else Path().apply { moveTo(x - 10f, r.bottom - 1f); lineTo(x + 10f, r.bottom - 1f); lineTo(x, r.bottom + 12f); close() }
                if (x > r.left + 14f && x < r.right - 14f) c.drawPath(tri, p)
            }
            text(s, r.left + 16f, r.centerY() + size * 0.36f, size, color, heavy, spacing = 0.04f)
        }

        fun miniRoute(r: RectF, i: ShareInput, cr: Corner) {
            panel(r)
            val g = decimate(i.samples.filter { it.lat != 0.0 }, 500)
            if (g.size < 2) return
            val inner = RectF(r.left + 18f, r.top + 18f, r.right - 18f, r.bottom - 18f)
            val pr = Proj(g, inner)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 4f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = pal.mute }
            c.drawPath(Path().apply { moveTo(pr.x(g[0]), pr.y(g[0])); g.drop(1).forEach { lineTo(pr.x(it), pr.y(it)) } }, p)
            val a = i.samples[cr.apexIdx]
            if (a.lat != 0.0) {
                val d = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pal.accent }
                c.drawCircle(pr.x(a), pr.y(a), 10f, d)
            }
        }

        fun leanProfile(r: RectF, seg: IntRange, cr: Corner, s: List<Sample>) {
            text("YATIŞ · HIZ", r.left, r.top - 14f, 24f, pal.mute, bold, spacing = 0.18f)
            val n = seg.last - seg.first
            if (n < 2) return
            val vMax = seg.maxOf { s[it].speed }.coerceAtLeast(1f)
            val col = if (cr.right) pal.right else pal.left
            val fillP = Path(); val speedP = Path()
            fillP.moveTo(r.left, r.bottom)
            seg.forEachIndexed { k, idx ->
                val x = r.left + k * r.width() / n
                val ly = r.bottom - (abs(s[idx].lean) / 50f).coerceIn(0f, 1f) * r.height()
                fillP.lineTo(x, ly)
                val sy = r.bottom - s[idx].speed / vMax * r.height() * 0.95f
                if (k == 0) speedP.moveTo(x, sy) else speedP.lineTo(x, sy)
            }
            fillP.lineTo(r.right, r.bottom); fillP.close()
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.shader = LinearGradient(0f, r.top, 0f, r.bottom, (col and 0x00FFFFFF) or 0xCC000000.toInt(), (col and 0x00FFFFFF) or 0x22000000, Shader.TileMode.CLAMP)
            c.drawPath(fillP, p); p.shader = null
            p.style = Paint.Style.STROKE; p.strokeWidth = 4f; p.color = pal.ink; p.alpha = 200
            c.drawPath(speedP, p)
            val ax = r.left + (cr.apexIdx - seg.first) * r.width() / n
            p.color = pal.accent; p.alpha = 255; p.strokeWidth = 3f
            p.pathEffect = android.graphics.DashPathEffect(floatArrayOf(10f, 8f), 0f)
            c.drawLine(ax, r.top, ax, r.bottom, p); p.pathEffect = null
            val axis = Paint().apply { color = pal.faint; strokeWidth = 2f }
            c.drawLine(r.left, r.bottom, r.right, r.bottom, axis)
        }

        // ---------- Doku ----------

        fun contours() {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.2f; color = 0x2A3D4A36 }
            var y = -80f; var k = 0
            while (y < H + 80f) {
                val path = Path(); var x = -20f
                path.moveTo(x, y)
                while (x <= w + 20f) {
                    path.lineTo(x, y + 34f * sin((x / 210f + k * 0.55f).toDouble()).toFloat() + 22f * cos((x / 97f + k * 0.9f).toDouble()).toFloat())
                    x += 10f
                }
                c.drawPath(path, p)
                y += 46f; k++
            }
        }

        /** İnce film greni: düz renkli yüzeyler dijital-düz görünmesin. */
        fun grain(alpha: Int) {
            val rnd = java.util.Random(11)
            val n = (w * H / 60f).toInt()
            val pts = FloatArray(n * 2) { if (it % 2 == 0) rnd.nextFloat() * w else rnd.nextFloat() * H }
            val p = Paint().apply { strokeWidth = 1.6f }
            p.color = Color.argb(alpha, 255, 255, 255); c.drawPoints(pts, 0, n, p)
            val pts2 = FloatArray(n * 2) { if (it % 2 == 0) rnd.nextFloat() * w else rnd.nextFloat() * H }
            p.color = Color.argb(alpha, 0, 0, 0); c.drawPoints(pts2, 0, n, p)
        }

        // ---------- Yazı ----------

        fun paint(size: Float, color: Int, tf: Typeface, spacing: Float, shadow: Boolean) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color; textSize = size; typeface = tf; letterSpacing = spacing
            if (shadow) setShadowLayer(size * 0.12f + 4f, 0f, 2f, 0xB0000000.toInt())
        }
        fun text(s: String, x: Float, y: Float, size: Float, color: Int, tf: Typeface, spacing: Float = 0f, shadow: Boolean = false) =
            c.drawText(s, x, y, paint(size, color, tf, spacing, shadow))
        fun textR(s: String, x: Float, y: Float, size: Float, color: Int, tf: Typeface, spacing: Float = 0f, shadow: Boolean = false) =
            c.drawText(s, x - measure(s, size, tf, spacing), y, paint(size, color, tf, spacing, shadow))
        fun textC(s: String, x: Float, y: Float, size: Float, color: Int, tf: Typeface, spacing: Float = 0f, shadow: Boolean = false) =
            c.drawText(s, x - measure(s, size, tf, spacing) / 2, y, paint(size, color, tf, spacing, shadow))
        fun measure(s: String, size: Float, tf: Typeface, spacing: Float = 0f) = paint(size, 0, tf, spacing, false).measureText(s)
        fun fit(s: String, maxW: Float, maxSize: Float, minSize: Float, tf: Typeface): Float {
            var z = maxSize
            while (z > minSize && measure(s, z, tf) > maxW) z -= 2f
            return z
        }
        fun wrap(s: String, size: Float, maxW: Float, tf: Typeface): List<String> {
            val out = ArrayList<String>(); var line = ""
            s.split(' ').filter { it.isNotEmpty() }.forEach { word ->
                val cand = if (line.isEmpty()) word else "$line $word"
                if (measure(cand, size, tf) <= maxW || line.isEmpty()) line = cand else { out += line; line = word }
            }
            if (line.isNotEmpty()) out += line
            return out
        }
        fun fill(shader: Shader, r: RectF = RectF(0f, 0f, w, H)) = c.drawRect(r, Paint().apply { this.shader = shader })
    }

    /** lat/lon → piksel, en-boy oranı korunur ve kutuya ortalanır. */
    private class Proj(g: List<Sample>, r: RectF) {
        private val k = cos(Math.toRadians(g.map { it.lat }.average()))
        private val minX = g.minOf { it.lon * k }; private val maxX = g.maxOf { it.lon * k }
        private val minY = g.minOf { it.lat }; private val maxY = g.maxOf { it.lat }
        private val s = min(r.width() / max(1e-9, maxX - minX), r.height() / max(1e-9, maxY - minY))
        private val ox = r.left + (r.width() - (maxX - minX) * s).toFloat() / 2
        private val oy = r.top + (r.height() - (maxY - minY) * s).toFloat() / 2
        fun x(p: Sample) = (ox + (p.lon * k - minX) * s).toFloat()
        fun y(p: Sample) = (oy + (maxY - p.lat) * s).toFloat()
    }

    private fun decimate(s: List<Sample>, max: Int): List<Sample> {
        if (s.size <= max) return s
        val step = s.size / max + 1
        return s.filterIndexed { i, _ -> i % step == 0 } + s.last()
    }

    private fun maxLeanSample(s: List<Sample>): Sample? {
        if (s.size < 2) return null
        val w = RideAnalyzer.activeWindow(s)
        return s.filter { it.t in w && it.lat != 0.0 && it.speed > 2f && abs(it.lean) <= RideAnalyzer.MAX_PLAUSIBLE_LEAN }.maxByOrNull { abs(it.lean) }
    }

    private fun font(ctx: Context, id: Int, fallback: Typeface): Typeface = runCatching { ResourcesCompat.getFont(ctx, id) }.getOrNull() ?: fallback

    private fun handleText(h: String) = h.trim().let { if (it.startsWith("@")) it else "@$it" }
    private fun kmh(mps: Float) = (mps * 3.6f).toInt()
    private fun avgKmh(st: RideStats): Int {
        val moving = (st.durationS - st.stoppedS).coerceAtLeast(1.0)
        return (st.distanceM / moving * 3.6).toInt()
    }
    private fun fmt1(v: Double) = String.format(TR, "%.1f", v)
    private fun gStr(v: Float) = (if (v >= 0) "+" else "−") + String.format(TR, "%.2f", abs(v))
    private fun dur(sec: Double): String { val m = (sec / 60).toInt(); return if (m >= 60) "${m / 60} SA ${m % 60} DK" else "$m DK" }

    // ---------------------------------------------------------------------------------------------

    private fun writeCache(ctx: Context, bmp: Bitmap, name: String): File {
        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
        val f = File(dir, "$name.png")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return f
    }

    fun saveAndShare(ctx: Context, bmp: Bitmap, name: String) {
        val f = writeCache(ctx, bmp, name)
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        val i = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        launchUnlocked(ctx, Intent.createChooser(i, "Paylaş"))
    }

    /** Galeri › Pictures/Telemoto. API 29+ izin gerektirmez. */
    fun saveToGallery(ctx: Context, bmp: Bitmap, name: String): Boolean = runCatching {
        val cv = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$name.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Telemoto")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val res = ctx.contentResolver
        val uri = res.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv) ?: error("kayıt açılamadı")
        res.openOutputStream(uri)!!.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        cv.clear(); cv.put(MediaStore.Images.Media.IS_PENDING, 0)
        res.update(uri, cv, null, null)
        true
    }.getOrDefault(false)

    /**
     * Telemoto kilit ekranının üstünde açılabiliyor (sürüş için), ama Android paylaşım menüsü kilitliyken
     * görünmüyor. Kilitliyse önce kilidi açtırır, sonra menüyü açar.
     */
    fun launchUnlocked(ctx: Context, chooser: Intent) {
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val km = ctx.getSystemService(android.app.KeyguardManager::class.java)
        val act = ctx as? android.app.Activity
        if (act != null && km != null && km.isKeyguardLocked) {
            km.requestDismissKeyguard(act, object : android.app.KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() { runCatching { ctx.startActivity(chooser) } }
            })
        } else {
            runCatching { ctx.startActivity(chooser) }.onFailure {
                android.widget.Toast.makeText(ctx, "Paylaşılamadı: ${it.message}", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    fun shareFile(ctx: Context, f: File, mime: String) {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        val i = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        launchUnlocked(ctx, Intent.createChooser(i, "Dışa aktar"))
    }
}
