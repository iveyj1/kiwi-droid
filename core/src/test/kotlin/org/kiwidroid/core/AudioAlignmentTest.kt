package org.kiwidroid.core

import kotlin.math.*
import kotlin.random.Random
import kotlin.test.*

class AudioAlignmentTest {
    @Test fun `correlation finds either sign and search boundaries despite gain polarity dc and noise`() {
        val random = Random(34)
        val source = DoubleArray(18000) { random.nextDouble(-10000.0, 10000.0) }
        val a = source.copyOfRange(4000, 14000)
        for (lag in listOf(-4000, -341, 0, 239, 4000)) {
            val b = DoubleArray(10000) { -0.6 * source[4000 + it - lag] + 1200 + random.nextDouble(-500.0, 500.0) }
            val match = AudioCorrelation.compare(a, b)
            assertTrue(match.reliable, "$lag: $match")
            assertEquals(lag * 0.5, match.delayMs, 0.1)
        }
    }

    @Test fun `fractional peak refinement estimates sub millisecond offsets`() {
        val random = Random(45)
        var value = 0.0
        val source = DoubleArray(18000) { value += 0.3 * (random.nextDouble(-10000.0, 10000.0) - value); value }
        val a = source.copyOfRange(4000, 14000)
        val b = DoubleArray(10000) { source[4000 + it - 103] * 0.6 + source[4000 + it - 104] * 0.4 }
        val match = AudioCorrelation.compare(a, b)
        assertTrue(match.reliable)
        assertEquals(51.7, match.delayMs, 0.2)
    }

    @Test fun `quiet unrelated and repetitive audio do not produce a false lock`() {
        val random = Random(66)
        val a = DoubleArray(10000) { random.nextDouble(-10000.0, 10000.0) }
        val unrelated = DoubleArray(10000) { random.nextDouble(-10000.0, 10000.0) }
        assertFalse(AudioCorrelation.compare(a, unrelated).reliable)
        assertFalse(AudioCorrelation.compare(a, DoubleArray(10000)).reliable)
        assertFalse(AudioCorrelation.compare(DoubleArray(10000) { 1000.0 }, a).reliable)
        val tone = DoubleArray(10000) { sin(it * 2 * PI * 300 / 2000) * 10000 }
        val result = AudioCorrelation.compare(tone, tone)
        assertFalse(result.reliable)
        assertEquals("Ambiguous audio", result.reason)
    }

    @Test fun `state machine requires confirmation holds correction and discards obsolete worker results`() {
        val aligner = AudioAligner()
        aligner.configure(true, true)
        fun feed(seconds: Double) {
            val pcm = ShortArray((48000 * seconds).toInt() * 2) { 1000 }
            aligner.offer(pcm, pcm, true)
        }
        feed(5.0)
        repeat(3) {
            val snapshot = assertNotNull(aligner.snapshot())
            aligner.accept(snapshot, AudioCorrelation.Match(100.0, .95, true, ""))
            feed(.25)
        }
        assertEquals(AlignmentMode.TRACKING, aligner.status.mode)
        assertEquals(100.0, aligner.correctionMs)
        val old = assertNotNull(aligner.snapshot())
        aligner.accept(old, AudioCorrelation.Match(0.0, .2, false, "Weak match"))
        assertEquals(AlignmentMode.HOLDING, aligner.status.mode)
        assertEquals(100.0, aligner.correctionMs)
        aligner.offer(null, null, false)
        aligner.accept(old, AudioCorrelation.Match(-1000.0, .99, true, ""))
        assertEquals(100.0, aligner.correctionMs)
        assertNull(aligner.snapshot())
        aligner.configure(true, true) // retune discards the old correction
        assertEquals(AlignmentMode.ACQUIRING, aligner.status.mode)
        assertEquals(0.0, aligner.correctionMs)
        aligner.configure(false, false)
        assertEquals(AlignmentMode.MANUAL, aligner.status.mode)
    }

    @Test fun `intentional offset adds to automatic correction and small changes slew without dropping audio`() {
        val pcm = BinauralPcm(1000)
        pcm.configure(BinauralControls(50, automatic = true), reset = true, correctionMs = 120.0)
        val a = ShortArray(2000) { 1000 }; val b = ShortArray(2000) { -2000 }
        pcm.render(a, b, true, true)
        assertEquals(170.0, pcm.appliedMs, 0.001)
        pcm.configure(BinauralControls(50, automatic = true), correctionMs = 121.0)
        val changed = pcm.render(a.copyOf(1000), b.copyOf(1000), true, true)
        assertEquals(170.5, pcm.appliedMs, 0.001)
        assertTrue(changed.indices.all { changed[it] == (if (it % 2 == 0) 1000 else -2000).toShort() })
        pcm.configure(BinauralControls(-50, automatic = true), correctionMs = -120.0)
        pcm.render(a, b, true, true)
        assertEquals(-170.0, pcm.appliedMs, 0.001)
    }
}
