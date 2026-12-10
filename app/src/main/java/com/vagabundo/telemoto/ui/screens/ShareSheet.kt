package com.vagabundo.telemoto.ui.screens

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.vagabundo.telemoto.TelemotoApp
import com.vagabundo.telemoto.analysis.RideStats
import com.vagabundo.telemoto.data.RideMode
import com.vagabundo.telemoto.data.Sample
import com.vagabundo.telemoto.share.ShareCards
import com.vagabundo.telemoto.share.ShareFormat
import com.vagabundo.telemoto.share.ShareInput
import com.vagabundo.telemoto.share.ShareStyle
import com.vagabundo.telemoto.ui.Amber
import com.vagabundo.telemoto.ui.LocalTm
import com.vagabundo.telemoto.ui.components.GhostButton
import com.vagabundo.telemoto.ui.components.PrimaryButton
import com.vagabundo.telemoto.ui.components.Segmented
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Paylaşım ekranı: canlı önizleme, stil ve format seçimi, başlık, kullanıcı adı, fotoğraf.
 * Kart arka planda tam çözünürlükte (1080 px) çizilir; önizleme aynı bitmap'tir.
 */
@Composable
fun ShareSheet(
    rideId: String,
    initialTitle: String,
    mode: RideMode,
    startMs: Long,
    samples: List<Sample>,
    stats: RideStats,
    onDismiss: () -> Unit,
) {
    val t = LocalTm.current
    val ctx = LocalContext.current
    val app = ctx.applicationContext as TelemotoApp
    val scope = rememberCoroutineScope()

    var style by remember { mutableStateOf(ShareStyle.APEKS) }
    var format by remember { mutableStateOf(ShareFormat.STORY) }
    var title by remember { mutableStateOf(initialTitle) }
    var handle by remember { mutableStateOf(app.prefs.shareHandle) }
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(true) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) scope.launch {
            photo = withContext(Dispatchers.IO) { runCatching { decodePhoto(ctx, uri) }.getOrNull() }
            if (photo == null) Toast.makeText(ctx, "Fotoğraf açılamadı", Toast.LENGTH_SHORT).show()
            else style = ShareStyle.FOTO
        }
    }

    fun input() = ShareInput(title.ifBlank { initialTitle }, mode, startMs, samples, stats, handle, photo, app.prefs.value.th.ecoAccelG)

    // Yazarken her harfte yeniden çizmemek için kısa bekleme
    LaunchedEffect(style, format, title, handle, photo) {
        busy = true
        delay(180)
        val inp = input()
        preview = withContext(Dispatchers.Default) { runCatching { ShareCards.render(ctx, style, format, inp) }.getOrNull() }
        busy = false
    }

    Dialog(onDismissRequest = { app.prefs.shareHandle = handle; onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(t.bg).statusBarsPadding().navigationBarsPadding()) {
            // Başlık satırı
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Paylaşım görseli", color = t.ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("Kapat", color = t.accInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { app.prefs.shareHandle = handle; onDismiss() }.padding(8.dp))
            }

            // Önizleme
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                val bmp = preview
                if (bmp != null) {
                    val ratio = bmp.width.toFloat() / bmp.height
                    Box(
                        Modifier.fillMaxHeight().aspectRatio(ratio, matchHeightConstraintsFirst = true).shadow(16.dp, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp)),
                    ) {
                        if (style == ShareStyle.STICKER) Checker(Modifier.fillMaxSize())
                        Image(bmp.asImageBitmap(), "Önizleme", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    }
                }
                if (busy) CircularProgressIndicator(color = Amber, modifier = Modifier.align(Alignment.Center))
            }

            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Stil seçimi
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ShareCards.styles(mode).forEach { s ->
                        val sel = s == style
                        Column(
                            Modifier.clip(RoundedCornerShape(12.dp))
                                .background(if (sel) Amber else t.well)
                                .border(1.dp, if (sel) Amber else t.line, RoundedCornerShape(12.dp))
                                .clickable { if (s == ShareStyle.FOTO && photo == null) pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) else style = s }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(s.label, color = if (sel) Color(0xFF15120A) else t.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Text(style.hint, color = t.mute, fontSize = 12.sp)
                if (style != ShareStyle.STICKER) {
                    Segmented(ShareFormat.entries.map { it to it.label }, format, Modifier.fillMaxWidth()) { format = it }
                }
                if (style == ShareStyle.FOTO) {
                    GhostButton(if (photo == null) "Fotoğraf seç" else "Fotoğrafı değiştir", Modifier.fillMaxWidth(), height = 48.dp) {
                        pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text("Başlık") }, singleLine = true, modifier = Modifier.weight(1.4f))
                    OutlinedTextField(handle, { handle = it.replace(" ", "") }, label = { Text("@kullanıcı") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("Galeriye kaydet", Modifier.weight(1f)) {
                        app.prefs.shareHandle = handle
                        val bmp = preview ?: return@GhostButton
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { ShareCards.saveToGallery(ctx, bmp, fileName(rideId, style, format)) }
                            Toast.makeText(ctx, if (ok) "Galeriye kaydedildi (Pictures/Telemoto)" else "Kaydedilemedi", Toast.LENGTH_SHORT).show()
                        }
                    }
                    PrimaryButton("Paylaş", Modifier.weight(1f), enabled = preview != null && !busy) {
                        app.prefs.shareHandle = handle
                        val bmp = preview ?: return@PrimaryButton
                        scope.launch {
                            ShareCards.saveAndShare(ctx, bmp, fileName(rideId, style, format))
                        }
                    }
                }
            }
        }
    }
}

private fun fileName(id: String, s: ShareStyle, f: ShareFormat) =
    "telemoto-$id-${s.name.lowercase()}" + if (s == ShareStyle.STICKER) "" else "-${if (f == ShareFormat.STORY) "916" else "45"}"

/** Şeffaf çıkartmanın arkasında dama deseni. */
@Composable
private fun Checker(modifier: Modifier) {
    Canvas(modifier) {
        val s = 16.dp.toPx()
        drawRect(Color(0xFF3A3F45))
        var y = 0f; var row = 0
        while (y < size.height) {
            var x = if (row % 2 == 0) 0f else s
            while (x < size.width) { drawRect(Color(0xFF4A5057), Offset(x, y), Size(s, s)); x += 2 * s }
            y += s; row++
        }
    }
}

/** Galeri fotoğrafı: uzun kenar en çok 2160 px, yazılımla çizilebilir bitmap. */
private fun decodePhoto(ctx: android.content.Context, uri: Uri): Bitmap {
    val src = ImageDecoder.createSource(ctx.contentResolver, uri)
    return ImageDecoder.decodeBitmap(src) { dec, info, _ ->
        dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val big = maxOf(info.size.width, info.size.height)
        if (big > 2160) {
            val k = 2160f / big
            dec.setTargetSize((info.size.width * k).toInt(), (info.size.height * k).toInt())
        }
    }
}
