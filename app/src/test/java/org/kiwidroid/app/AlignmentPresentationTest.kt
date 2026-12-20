package org.kiwidroid.app

import org.junit.Assert.*
import org.junit.Test
import org.kiwidroid.core.*

class AlignmentPresentationTest {
    @Test fun liveReadoutSeparatesMatchAppliedDelayAndIntentionalOffset() {
        val s = AlignmentStatus(AlignmentMode.TRACKING, 120.4, 170.4, .9)
        val text = alignmentReadout(s, true, 50)
        assertTrue(text.contains("Tracking · B behind by 120.4 ms"))
        assertTrue(text.contains("Applied +170.4 ms · offset +50 ms"))
        val held = alignmentReadout(s.copy(mode = AlignmentMode.HOLDING, matchMs = -12.5, reason = "Weak match"), true, 50)
        assertTrue(held.contains("Holding · A behind by 12.5 ms · Weak match"))
    }
    @Test fun coarseMatchingAndAudioShiftAreLabeledWithoutClaimingRfCorrection() {
        val text = alignmentReadout(AlignmentStatus(AlignmentMode.TRACKING, 100.0, 150.0, .9,
            method = AlignmentMethod.ENVELOPE, frequencyOffsetHz = 1.327), true, 50)
        assertTrue(text.contains("envelope (coarse)"))
        assertTrue(text.contains("B−A audio shift: +1.33 Hz (estimate)"))
        assertTrue(alignmentReadout(AlignmentStatus(AlignmentMode.HOLDING, 100.0), true, 0).contains("B−A audio shift: —"))
    }
    @Test fun smallAudioShiftsRetainHundredthsWithoutNegativeZero() {
        fun readout(hz: Double) = alignmentReadout(AlignmentStatus(frequencyOffsetHz = hz), true, 0)
        assertTrue(readout(-.024).contains("-0.02 Hz"))
        assertTrue(readout(.024).contains("+0.02 Hz"))
        assertTrue(readout(-.004).contains("+0.00 Hz"))
    }
    @Test fun noPlaybackDoesNotInventAnAppliedCorrection() {
        assertTrue(alignmentReadout(null, true, 0).contains("Acquiring · awaiting match"))
        assertTrue(alignmentReadout(null, false, 50).contains("Manual\nApplied — · offset +50 ms"))
    }
}
