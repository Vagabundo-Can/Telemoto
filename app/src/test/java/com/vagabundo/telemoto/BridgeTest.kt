package com.vagabundo.telemoto

import com.vagabundo.telemoto.bridge.BridgeProtocol
import com.vagabundo.telemoto.data.RideMode
import com.vagabundo.telemoto.service.LiveState
import com.vagabundo.telemoto.service.Phase
import com.vagabundo.telemoto.service.RecordingService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BridgeTest {

    @Test fun startUsesLastModeOnlyWhenIdle() {
        assertEquals(RecordingService.ACTION_CALIBRATE_AND_START to RideMode.ECO,
            BridgeProtocol.commandToAction(BridgeProtocol.CMD_START, Phase.IDLE, RideMode.ECO))
        assertEquals(RecordingService.ACTION_CALIBRATE_AND_START to null,
            BridgeProtocol.commandToAction(BridgeProtocol.CMD_START, Phase.READY, RideMode.ECO))
    }

    @Test fun markAndStopOnlyWhileRecording() {
        assertNull(BridgeProtocol.commandToAction(BridgeProtocol.CMD_STOP, Phase.READY, RideMode.PERF))
        assertNull(BridgeProtocol.commandToAction(BridgeProtocol.CMD_MARK, Phase.IDLE, RideMode.PERF))
        assertEquals(RecordingService.ACTION_STOP to null,
            BridgeProtocol.commandToAction(BridgeProtocol.CMD_STOP, Phase.RECORDING, RideMode.PERF))
        assertEquals(RecordingService.ACTION_MARK to null,
            BridgeProtocol.commandToAction(BridgeProtocol.CMD_MARK, Phase.RECORDING, RideMode.PERF))
    }

    @Test fun unknownCommandIgnored() {
        assertNull(BridgeProtocol.commandToAction("rm -rf", Phase.RECORDING, RideMode.PERF))
    }

    @Test fun snapshotCarriesBannerFields() {
        val s = LiveState(phase = Phase.RECORDING, leanDeg = -32f, maxLeanL = 41f, maxLeanR = 38f,
            corners = 27, maxBrakeG = 0.42f, elapsedMs = 1_394_000, speedKmh = 74f)
        val m = BridgeProtocol.snapshot(s)
        assertEquals(true, m["recording"])
        assertEquals(27, m["corners"])
        assertEquals(41f, m["maxLeanL"])
        assertEquals(-1, m["ecoScore"])
        assertEquals(BridgeProtocol.VERSION, m["v"])
    }
}
