package org.kiwidroid.core

import kotlin.test.*

class BinauralTest {
    @Test fun `routing delay balance swap and failure never mix ears`() {
        val pcm = BinauralPcm(1000)
        pcm.configure(BinauralControls(delayMs = 10), reset = true)
        val a = ShortArray(200) { if (it % 2 == 0) (it / 2 * 100).toShort() else 30000 }
        val b = ShortArray(200) { if (it % 2 == 0) (-it / 2 * 100).toShort() else 30000 }
        val out = pcm.render(a, b, true, true)
        assertEquals(ShortArray(20).toList(), out.take(20))
        assertEquals(8000, out[180].toInt()) // A delayed ten frames
        assertEquals(-9000, out[181].toInt())
        pcm.configure(BinauralControls(delayMs = 10, swap = true, volumeA = 50))
        val swapped = pcm.render(a, b, true, true)
        assertEquals(-9000, swapped[180].toInt())
        assertEquals(4000, swapped[181].toInt())
        val failed = pcm.render(a, b, false, true)
        assertTrue(failed.indices.filter { it % 2 == 1 }.all { failed[it] == 0.toShort() })
        assertTrue(failed.indices.filter { it % 2 == 0 }.any { failed[it] < 0 })
    }

    @Test fun `negative delay holds B and changes crossfade without a silence gap`() {
        val pcm = BinauralPcm(1000)
        pcm.configure(BinauralControls(-20), reset = true)
        val a = ShortArray(200) { 1000 }
        val b = ShortArray(200) { -2000 }
        assertTrue(pcm.render(a, b, true, true).take(40).all { it == 0.toShort() })
        pcm.configure(BinauralControls(20))
        val changed = pcm.render(a, b, true, true)
        assertTrue(changed.indices.all { changed[it] == (if (it % 2 == 0) 1000 else -2000).toShort() })
        pcm.configure(BinauralControls(20), reset = true)
        assertTrue(pcm.render(a, b, true, true).take(40).all { it == 0.toShort() })
        assertFailsWith<IllegalArgumentException> { BinauralControls(2001) }
    }

    @Test fun `clock tracking corrects sustained oscillator errors without chasing packet jitter`() {
        for (drift in listOf(-150.0, 150.0)) {
            val servo = ClockTracker()
            var queue = 150.0
            repeat(60000) { tick ->
                val ppm = servo.observe((queue + if (tick % 10 < 5) 20 else -20).toInt(), 480)
                queue += (drift - ppm) * .01 / 1000
                assertTrue(ppm in -500.0..500.0)
            }
            assertTrue(kotlin.math.abs(servo.ppm - drift) < 30, "${servo.ppm} vs $drift")
            assertTrue(queue in 140.0..160.0, "Queue $queue")
            servo.reset()
            assertEquals(0.0, servo.ppm)
        }
    }

    @Test fun `rate correction preserves packet boundary phase`() {
        val all = ShortArray(12000) { (it % 3000).toShort() }
        val continuous = PcmResampler(12000.0).convert(all, 200.0)
        val split = PcmResampler(12000.0)
        val packets = all.toList().chunked(480).flatMap { split.convert(it.toShortArray(), 200.0).toList() }
        assertEquals(continuous.size, packets.size)
        assertTrue(continuous.indices.all { kotlin.math.abs(continuous[it].toInt() - packets[it].toInt()) <= 1 })
        assertTrue(continuous.size < PcmResampler(12000.0).convert(all).size)
        assertFailsWith<IllegalArgumentException> { split.convert(all, 501.0) }
    }

    @Test fun `unexpected stereo frames are rejected instead of losing a channel silently`() {
        val mixer = ReceiverMixer(0) { SoundSettings() }
        val a = mixer.createInput(); val b = mixer.createInput()
        a.start(12000.0); b.start(12000.0)
        mixer.setBinaural(a, b, BinauralControls())
        assertFailsWith<IllegalArgumentException> { a.offer(shortArrayOf(10, 20), 2) }
        mixer.remove(a); mixer.remove(b); mixer.clearBinaural()
    }

    @Test fun `two different mono receivers are required`() {
        val a = Receiver("A", "http://a.invalid")
        val b = Receiver("B", "http://b.invalid")
        assertFailsWith<IllegalArgumentException> { BinauralSelection(a, a, Tuning()) }
        for (mode in listOf(Mode.SAS, Mode.IQ))
            assertFailsWith<IllegalArgumentException> { BinauralSelection(a, b, Tuning(mode = mode)) }
        BinauralSelection(a, b, Tuning(mode = Mode.SAM))
    }
}
