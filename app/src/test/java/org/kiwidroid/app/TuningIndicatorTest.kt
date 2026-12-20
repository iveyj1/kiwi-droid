package org.kiwidroid.app

import kotlin.test.*
import org.kiwidroid.core.*

class TuningIndicatorTest {
    @Test fun `B trim settles against its effective command without changing shared tuning`() {
        val base = Settings()
        val b = Receiver("B", "http://b.invalid")
        val settings = base.copy(receivers = base.receivers + b, tuning = base.tuning.copy(mode = Mode.USB),
            binauralEnabled = true, binauralReceiverUrl = b.locationKey)
        val trimmed = settings.tuning.copy(receiverTrimHundredthsHz = 127)
        val aMetrics = SessionMetrics(-60.0, false, 0, 0, 12000.0, tuningCommand = settings.tuning.command())
        val bMetrics = aMetrics.copy(tuningCommand = trimmed.command())
        val dual = BinauralPlayback(settings.receiver, b, bMetrics, true, true, null, null, 0.0, 0.0, tuningB = trimmed)
        val state = RadioUiState(settings, running = true, audibleReceiver = settings.receiver,
            audibleTuning = settings.tuning, metrics = aMetrics, binaural = dual)
        assertFalse(state.transitioning)
        assertTrue(state.copy(binaural = dual.copy(metricsB = aMetrics)).transitioning)
        assertTrue(state.copy(binaural = dual.copy(metricsB = bMetrics.copy(settling = true))).transitioning)
        assertTrue(state.copy(binaural = dual.copy(metricsB = null)).transitioning)
        assertFailsWith<IllegalArgumentException> { settings.copy(tuning = trimmed) }
        assertEquals(settings, SettingsCodec.decode(SettingsCodec.encode(settings)))
    }

    @Test fun `indicator waits for matching source command fresh PCM and estimated settling`() {
        val settings = Settings()
        val metrics = SessionMetrics(-60.0, false, 0, 0, 12000.0,
            PlaybackDiagnostics(), tuningCommand = settings.tuning.command())
        val stable = RadioUiState(settings = settings, running = true, audibleReceiver = settings.receiver,
            audibleTuning = settings.tuning, metrics = metrics)
        assertFalse(stable.transitioning)
        assertTrue(stable.copy(audibleReceiver = null).transitioning)
        assertTrue(stable.copy(audibleTuning = settings.tuning.step(1)).transitioning)
        assertTrue(stable.copy(metrics = metrics.copy(tuningCommand = null)).transitioning)
        assertTrue(stable.copy(metrics = metrics.copy(settling = true)).transitioning)
        assertTrue(stable.copy(metrics = metrics.copy(stale = true)).transitioning)
        assertTrue(stable.copy(metrics = metrics.copy(playback = PlaybackDiagnostics(buffering = true))).transitioning)
        assertFalse(stable.copy(running = false, metrics = null).transitioning)
    }
}
