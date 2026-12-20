package org.kiwidroid.core

import kotlin.test.*

class FrequencyMatchTest {
    private fun stable(guard: FrequencyMatchGuard, hz: Double, start: Long = 1000, sequence: Long = 1) {
        repeat(5) { i -> guard.observe(FrequencyEvidence(sequence + i, start + i * 750, hz), start + i * 750, true) }
    }
    @Test fun `USB and LSB correction signs preserve hundredths through wire encoding`() {
        val guard = FrequencyMatchGuard()
        stable(guard, 1.267)
        val usb = Tuning(950000, Mode.USB); val lsb = Tuning(950000, Mode.LSB)
        assertEquals(127, guard.proposal(usb, 0, 4000).trimHundredthsHz)
        assertEquals(-127, guard.proposal(lsb, 0, 4000).trimHundredthsHz)
        assertTrue(usb.copy(receiverTrimHundredthsHz = 127).command().endsWith("freq=950.00127"))
        assertTrue(lsb.copy(receiverTrimHundredthsHz = -127).command().endsWith("freq=949.99873"))
        assertEquals("+1.27 Hz", formatReceiverTrim(127)); assertEquals("-1.27 Hz", formatReceiverTrim(-127))
        guard.clear(); stable(guard, -1.267, 5000, 6)
        assertEquals(0, guard.proposal(usb, 127, 8000).trimHundredthsHz)
        assertEquals(0, guard.proposal(lsb, -127, 8000).trimHundredthsHz)
    }
    @Test fun `polling overlapping windows stale data and unsupported modes cannot match`() {
        val guard = FrequencyMatchGuard(); val tune = Tuning(mode = Mode.USB)
        repeat(10) { guard.observe(FrequencyEvidence(1, 1000, 1.3), 1000, true) }
        assertNull(guard.proposal(tune, 0, 1000).trimHundredthsHz)
        repeat(5) { guard.observe(FrequencyEvidence(2L + it, 1100L + it * 100, 1.3), 1100L + it * 100, true) }
        assertNull(guard.proposal(tune, 0, 1500).trimHundredthsHz)
        stable(guard, 1.3, 2000, 7)
        assertNotNull(guard.proposal(tune, 0, 5000).trimHundredthsHz)
        assertNull(guard.proposal(tune, 0, 7000).trimHundredthsHz)
        assertNull(guard.proposal(Tuning(mode = Mode.AM), 0, 5000).trimHundredthsHz)
        assertNull(guard.proposal(Tuning(mode = Mode.SAM), 0, 5000).trimHundredthsHz)
        guard.observe(FrequencyEvidence(12, 5100, 1.35), 5100, true)
        assertNull(guard.proposal(tune, 0, 5100).trimHundredthsHz)
    }
    @Test fun `invalid and ineligible evidence clear stability including between spaced samples`() {
        val tune = Tuning(mode = Mode.USB)
        for (bad in listOf(null, Double.NaN, Double.POSITIVE_INFINITY, 10.0, -10.0, 1.5)) {
            val guard = FrequencyMatchGuard(); stable(guard, 1.3)
            guard.observe(FrequencyEvidence(6, 4100, bad), 4100, true)
            assertNull(guard.proposal(tune, 0, 4100).trimHundredthsHz)
        }
        val guard = FrequencyMatchGuard(); stable(guard, 1.3)
        guard.observe(FrequencyEvidence(6, 4100, 1.3), 4100, false)
        assertNull(guard.proposal(tune, 0, 4100).trimHundredthsHz)
    }
    @Test fun `averaging bounded jitter yields a fine correction without claiming exact accuracy`() {
        val guard = FrequencyMatchGuard()
        listOf(1.262, 1.269, 1.278, 1.271, 1.270).forEachIndexed { i, hz ->
            guard.observe(FrequencyEvidence(i + 1L, 1000L + i * 750, hz), 1000L + i * 750, true)
        }
        assertEquals(127, guard.proposal(Tuning(mode = Mode.USB), 0, 4000).trimHundredthsHz)
    }
    @Test fun `total trim frequency bounds and near zero estimates are guarded`() {
        val guard = FrequencyMatchGuard(); stable(guard, 1.3)
        assertEquals(1000, guard.proposal(Tuning(mode = Mode.USB), 870, 4000).trimHundredthsHz)
        assertNull(guard.proposal(Tuning(mode = Mode.USB), 900, 4000).trimHundredthsHz)
        assertNull(guard.proposal(Tuning(MAX_FREQUENCY_HZ, Mode.USB), 0, 4000).trimHundredthsHz)
        assertNull(guard.proposal(Tuning(0, Mode.LSB), 0, 4000).trimHundredthsHz)
        assertFailsWith<IllegalArgumentException> { Tuning(mode = Mode.AM, receiverTrimHundredthsHz = 1) }
        assertFailsWith<IllegalArgumentException> { Tuning(mode = Mode.USB, receiverTrimHundredthsHz = 1001) }
        guard.clear(); stable(guard, .003, 5000, 6)
        assertNull(guard.proposal(Tuning(mode = Mode.USB), 0, 8000).trimHundredthsHz)
        guard.clear(); stable(guard, .012, 9000, 11)
        assertEquals(1, guard.proposal(Tuning(mode = Mode.USB), 0, 12000).trimHundredthsHz)
    }
    @Test fun `button request belongs only to its original pair and tuning`() {
        val a = Receiver("A", "http://a.invalid"); val b = Receiver("B", "http://b.invalid")
        val tune = Tuning(950000, Mode.USB)
        val request = BinauralFrequencyRequest(1, false, a, b, tune.command())
        assertTrue(request.matches(BinauralSelection(a, b, tune)))
        assertFalse(request.matches(BinauralSelection(b, a, tune)))
        assertFalse(request.matches(BinauralSelection(a, b, tune.copy(mode = Mode.LSB))))
        assertFalse(request.matches(BinauralSelection(a, b, tune.copy(frequencyHz = 960000))))
    }
}
