package org.kiwidroid.core

import kotlin.math.exp

/** Positive delay holds A back, negative delay holds B back. Controls never alter RF tuning. */
data class BinauralControls(val delayMs: Int = 0, val swap: Boolean = false,
    val volumeA: Int = 100, val volumeB: Int = 100) {
    init {
        require(delayMs in -2000..2000) { "Alignment delay must be −2000…2000 ms" }
        require(volumeA in 0..100 && volumeB in 0..100)
    }
}

/** Very slow bounded queue servo, not programme correlation or a phase-lock claim.
 * Learns the normal queue over five output seconds, then tracks sustained clock error.
 * Packet jitter is low-pass filtered; rebuffering resets the reference.
 */
internal class ClockTracker(private val rate: Int = Protocol.OUTPUT_RATE) {
    private var elapsed = 0.0
    private var average = 0.0
    private var reference = 0.0
    private var integral = 0.0
    var ppm = 0.0
        private set
    fun reset() { elapsed = 0.0; average = 0.0; reference = 0.0; integral = 0.0; ppm = 0.0 }
    fun observe(queueMs: Int, frames: Int): Double {
        val dt = frames.toDouble() / rate
        if (elapsed < 5) {
            elapsed += dt
            average += (queueMs - average) * dt / elapsed
            reference = average
            return 0.0
        }
        average += (queueMs - average) * (1 - exp(-dt / 10))
        elapsed += dt
        val error = average - reference
        integral = (integral + error * dt * 0.3).coerceIn(-400.0, 400.0)
        val desired = (error * 8 + integral).coerceIn(-500.0, 500.0)
        ppm += (desired - ppm).coerceIn(-dt * 10, dt * 10)
        return ppm
    }
}

/** Delay lines are clocked by the single AudioTrack, not network arrival time. */
internal class BinauralPcm(private val rate: Int = Protocol.OUTPUT_RATE) {
    private var control = BinauralControls()
    private var a = ShortArray(0)
    private var b = ShortArray(0)
    private var position = 0L
    private var warmup = 0
    val warmed: Boolean get() = position >= warmup + rate / 50
    fun configure(value: BinauralControls, reset: Boolean = false) {
        if (reset || control.delayMs != value.delayMs) {
            a = ShortArray(maxOf(0, value.delayMs) * rate / 1000)
            b = ShortArray(maxOf(0, -value.delayMs) * rate / 1000)
            position = 0; warmup = maxOf(a.size, b.size)
        }
        control = value
    }
    fun render(left: ShortArray, right: ShortArray, healthyA: Boolean, healthyB: Boolean): ShortArray {
        require(left.size == right.size && left.size % 2 == 0)
        if (!healthyA) a.fill(0)
        if (!healthyB) b.fill(0)
        fun delayed(line: ShortArray, sample: Short): Short {
            if (line.isEmpty()) return sample
            val index = (position % line.size).toInt()
            return line[index].also { line[index] = sample }
        }
        return ShortArray(left.size).also { output ->
            for (i in left.indices step 2) {
                val l = delayed(a, if (healthyA) left[i] else 0)
                val r = delayed(b, if (healthyB) right[i] else 0)
                val fade = ((position - warmup).toDouble() / (rate / 50)).coerceIn(0.0, 1.0)
                output[i + if (control.swap) 1 else 0] = (if (healthyA) l * control.volumeA / 100.0 * fade else 0.0).toInt().toShort()
                output[i + if (control.swap) 0 else 1] = (if (healthyB) r * control.volumeB / 100.0 * fade else 0.0).toInt().toShort()
                position++
            }
        }
    }
}
