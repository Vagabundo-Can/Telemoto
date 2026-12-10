package com.vagabundo.telemoto.bridge

import com.vagabundo.telemoto.data.RideMode
import com.vagabundo.telemoto.service.LiveState
import com.vagabundo.telemoto.service.Phase
import com.vagabundo.telemoto.service.RecordingService

/**
 * Telemoto ↔ MotoDeck köprüsü (saf Kotlin, birim testli).
 *
 * MotoDeck, [BridgeService]'e Messenger ile bağlanır:
 *  - MSG_REGISTER (replyTo = istemci Messenger) → servis ~4 Hz MSG_STATE yollar (data = Bundle).
 *  - MSG_CMD (data["cmd"] = start | mark | stop) → kayıt servisine iletilir.
 *  - MSG_EVT (data["evt"] = need_app) → ön plan servisi arka plandan başlatılamadı,
 *    MotoDeck Telemoto'yu açmalı (kalibrasyon için zaten motor dik ve telefon başında olunmalı).
 * İzin: com.vagabundo.permission.BRIDGE (signature) → iki APK da telemoto-dev.keystore ile imzalı olmalı.
 * Bu dosya MotoDeck tarafına birebir kopyalanır; sürüm uyumu VERSION ile kontrol edilir.
 */
object BridgeProtocol {
    const val VERSION = 1
    const val PERMISSION = "com.vagabundo.permission.BRIDGE"
    const val BIND_ACTION = "com.vagabundo.telemoto.BRIDGE"
    const val PACKAGE = "com.vagabundo.telemoto"

    const val MSG_REGISTER = 1
    const val MSG_UNREGISTER = 2
    const val MSG_CMD = 3
    const val MSG_STATE = 10
    const val MSG_EVT = 11

    const val KEY_CMD = "cmd"
    const val KEY_EVT = "evt"

    const val CMD_START = "start"
    const val CMD_START_PERF = "start_perf"
    const val CMD_START_ECO = "start_eco"
    const val CMD_MARK = "mark"
    const val CMD_STOP = "stop"
    const val EVT_NEED_APP = "need_app"

    const val PUSH_MS = 250L

    /** Komut → (RecordingService aksiyonu, mod). null = yok say. */
    fun commandToAction(cmd: String, phase: Phase, lastMode: RideMode): Pair<String, RideMode?>? = when (cmd) {
        CMD_START -> RecordingService.ACTION_CALIBRATE_AND_START to (if (phase == Phase.IDLE) lastMode else null)
        CMD_START_PERF -> RecordingService.ACTION_CALIBRATE_AND_START to RideMode.PERF
        CMD_START_ECO -> RecordingService.ACTION_CALIBRATE_AND_START to RideMode.ECO
        CMD_MARK -> if (phase == Phase.RECORDING) RecordingService.ACTION_MARK to null else null
        CMD_STOP -> if (phase == Phase.RECORDING) RecordingService.ACTION_STOP to null else null
        else -> null
    }

    /** MotoDeck'in balon, panel ve banner için okuduğu alanlar (Bundle'a düz yazılır). */
    fun snapshot(s: LiveState): Map<String, Any> = linkedMapOf(
        "v" to VERSION,
        "phase" to s.phase.name,
        "mode" to s.mode.code,
        "recording" to (s.phase == Phase.RECORDING),
        "gpsFix" to s.gpsFix,
        "elapsedMs" to s.elapsedMs,
        "distanceM" to s.distanceM,
        "speedKmh" to s.speedKmh,
        "leanDeg" to s.leanDeg,
        "maxLeanL" to s.maxLeanL,
        "maxLeanR" to s.maxLeanR,
        "corners" to s.corners,
        "maxBrakeG" to s.maxBrakeG,
        "marks" to s.marks,
        "ecoScore" to (s.ecoScore ?: -1),
        "stopArmed" to s.stopArmed,
    )
}
