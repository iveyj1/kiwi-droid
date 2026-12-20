package org.kiwidroid.core

import kotlin.math.*
import kotlin.random.Random
import kotlin.test.*

class ProgrammeComparisonTest {
    private fun programme(delayMs: Double = 0.0, shiftHz: Double = 0.0, gain: Double = 1.0, seed: Int = 119, ceiling: Double = 1000.0): DoubleArray {
        val random = Random(seed)
        val frequencies = DoubleArray(90) { random.nextDouble(120.0, 730.0) }
        val phases = DoubleArray(90) { random.nextDouble(-PI, PI) }
        return DoubleArray(AudioCorrelation.HISTORY) { i ->
            val t = i.toDouble() / AudioCorrelation.RATE - delayMs / 1000
            frequencies.indices.sumOf { if (frequencies[it] > ceiling) 0.0 else
                gain * 160 * cos(2 * PI * (frequencies[it] + shiftHz) * t + phases[it]) }
        }
    }

    @Test fun `envelope fallback acquires delayed frequency shifted programmes and estimates either audio shift sign`() {
        val a = programme()
        for ((delay, shift) in listOf(120.5 to 1.3, -77.25 to -2.1)) {
            val b = programme(delay, shift, .4)
            val unchanged = b.copyOf()
            val result = ProgrammeComparison.compare(a, b)
            assertTrue(result.reliable, "$delay / $shift: $result")
            assertEquals(AlignmentMethod.ENVELOPE, result.method)
            assertEquals(delay, result.delayMs, 5.0)
            assertEquals(shift, assertNotNull(result.frequencyOffsetHz), .25)
            assertContentEquals(unchanged, b) // diagnostic does not frequency-shift the input
        }
    }

    @Test fun `two surviving bands suffice but out of range frequency shifts stay unknown`() {
        val a = programme()
        val limited = ProgrammeComparison.compare(a, programme(100.0, 1.3, ceiling = 460.0))
        assertTrue(limited.reliable, limited.toString())
        assertEquals(100.0, limited.delayMs, 5.0)
        assertEquals(1.3, assertNotNull(limited.frequencyOffsetHz), .25)
        val outside = ProgrammeComparison.compare(a, programme(100.0, 14.0), 100.0)
        assertNull(outside.frequencyOffsetHz)
    }

    @Test fun `unchanged programme keeps precise waveform match and near zero frequency diagnostic`() {
        val result = ProgrammeComparison.compare(programme(), programme(50.0))
        assertTrue(result.reliable)
        assertEquals(AlignmentMethod.WAVEFORM, result.method)
        assertEquals(50.0, result.delayMs, .1)
        assertEquals(0.0, assertNotNull(result.frequencyOffsetHz), .1)
    }

    @Test fun `unrelated quiet or single carrier audio cannot assert a frequency mismatch`() {
        val a = programme()
        for (b in listOf(programme(seed = 777), DoubleArray(AudioCorrelation.HISTORY))) {
            val result = ProgrammeComparison.compare(a, b, 0.0)
            assertFalse(result.reliable)
            assertNull(result.frequencyOffsetHz)
        }
        val toneA = DoubleArray(AudioCorrelation.HISTORY) { 8000 * cos(2 * PI * 300 * it / AudioCorrelation.RATE) }
        val toneB = DoubleArray(AudioCorrelation.HISTORY) { 8000 * cos(2 * PI * 301 * it / AudioCorrelation.RATE) }
        val result = ProgrammeComparison.compare(toneA, toneB, 0.0)
        assertFalse(result.reliable)
        assertNull(result.frequencyOffsetHz)
    }

    @Test fun `coarse fallback confirms five observations and preserves an agreeing fine delay`() {
        val aligner = AudioAligner()
        aligner.configure(true, true)
        fun feed(seconds: Double) {
            val pcm = ShortArray((48000 * seconds).toInt() * 2) { 1000 }
            aligner.offer(pcm, pcm, true)
        }
        fun accept(delay: Double, envelope: Boolean) {
            feed(.25)
            aligner.accept(assertNotNull(aligner.snapshot()), AudioCorrelation.Match(delay, .95, true, "",
                if (envelope) AlignmentMethod.ENVELOPE else AlignmentMethod.WAVEFORM, 1.2))
        }
        feed(5.0)
        repeat(4) { accept(120.0, true) }
        assertNull(aligner.status.matchMs)
        accept(120.0, true)
        assertEquals(AlignmentMode.TRACKING, aligner.status.mode)
        repeat(3) { accept(120.0, false) }
        assertEquals(AlignmentMethod.WAVEFORM, aligner.status.method)
        repeat(8) { accept(128.0, true) }
        assertEquals(120.0, aligner.correctionMs)
        assertEquals(AlignmentMode.HOLDING, aligner.status.mode)
        assertEquals("Envelope agrees; fine delay held", aligner.status.reason)
        assertEquals(1.2, aligner.status.frequencyOffsetHz)
        repeat(5) { accept(170.0, true) }
        assertEquals(AlignmentMode.TRACKING, aligner.status.mode)
        assertEquals(170.0, aligner.correctionMs)
        aligner.offer(null, null, false)
        assertNull(aligner.status.frequencyOffsetHz)
    }
}
