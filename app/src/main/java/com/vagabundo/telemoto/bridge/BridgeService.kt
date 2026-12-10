package com.vagabundo.telemoto.bridge

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import com.vagabundo.telemoto.TelemotoApp
import com.vagabundo.telemoto.service.RecordingService
import com.vagabundo.telemoto.service.RideSession

/**
 * MotoDeck köprüsü: bağlı istemcilere canlı durumu yollar, kayıt komutlarını alır.
 * Kendi başına bir şey kaydetmez; RecordingService ve RideSession'a dokunmadan üstlerinde durur.
 */
class BridgeService : Service() {

    private val main = Handler(Looper.getMainLooper())
    private val clients = mutableListOf<Messenger>()

    private val incoming = Messenger(object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(m: Message) {
            when (m.what) {
                BridgeProtocol.MSG_REGISTER -> m.replyTo?.let { c ->
                    if (clients.none { it.binder == c.binder }) clients += c
                    pushNow()
                    schedule()
                }
                BridgeProtocol.MSG_UNREGISTER -> m.replyTo?.let { c -> clients.removeAll { it.binder == c.binder } }
                BridgeProtocol.MSG_CMD -> m.data?.getString(BridgeProtocol.KEY_CMD)?.let { handleCmd(it, m.replyTo) }
                else -> super.handleMessage(m)
            }
        }
    })

    private val pushTick = object : Runnable {
        override fun run() {
            if (clients.isEmpty()) return
            pushNow()
            main.postDelayed(this, BridgeProtocol.PUSH_MS)
        }
    }

    private fun schedule() {
        main.removeCallbacks(pushTick)
        main.postDelayed(pushTick, BridgeProtocol.PUSH_MS)
    }

    private fun pushNow() {
        val b = toBundle(BridgeProtocol.snapshot(RideSession.flow.value))
        send(BridgeProtocol.MSG_STATE, b)
    }

    private fun send(what: Int, data: Bundle, only: Messenger? = null) {
        val targets = if (only != null) listOf(only) else clients.toList()
        for (c in targets) {
            try {
                c.send(Message.obtain(null, what).apply { this.data = data })
            } catch (e: RemoteException) {
                clients.removeAll { it.binder == c.binder }   // MotoDeck kapandı
            }
        }
    }

    private fun handleCmd(cmd: String, replyTo: Messenger?) {
        val app = application as TelemotoApp
        val phase = RideSession.flow.value.phase
        val (action, mode) = BridgeProtocol.commandToAction(cmd, phase, app.prefs.value.lastMode) ?: return
        try {
            if (action == RecordingService.ACTION_STOP || action == RecordingService.ACTION_MARK) {
                // Kayıt servisi zaten ön planda çalışıyor: düz startService arka plandan da izinli,
                // startForegroundService ise Android 12+ arka planda reddedilebiliyordu (durdur kayboluyordu).
                startService(android.content.Intent(this, RecordingService::class.java).setAction(action))
            } else RecordingService.send(this, action, mode)
        } catch (e: Exception) {
            // Android 12+: Telemoto arka plandayken ön plan servisi başlatılamaz → MotoDeck uygulamayı açsın
            send(BridgeProtocol.MSG_EVT, Bundle().apply { putString(BridgeProtocol.KEY_EVT, BridgeProtocol.EVT_NEED_APP) }, replyTo)
        }
        pushNow()
    }

    override fun onBind(intent: Intent?): IBinder = incoming.binder

    override fun onUnbind(intent: Intent?): Boolean {
        clients.clear()
        main.removeCallbacks(pushTick)
        return false
    }

    override fun onDestroy() {
        main.removeCallbacks(pushTick)
        super.onDestroy()
    }

    companion object {
        fun toBundle(map: Map<String, Any>) = Bundle().apply {
            for ((k, v) in map) when (v) {
                is Int -> putInt(k, v)
                is Long -> putLong(k, v)
                is Float -> putFloat(k, v)
                is Double -> putDouble(k, v)
                is Boolean -> putBoolean(k, v)
                is String -> putString(k, v)
            }
        }
    }
}
