package org.kiwidroid.core

import kotlin.math.exp

/** Positive delay holds A back, negative delay holds B back. Controls never alter RF tuning. */
data class BinauralControls(val delayMs: Int = 0, val swap: Boolean = false,
    val volumeA: Int = 100, val volumeB: Int = 100, val automatic: Boolean = false) {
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

/** Continuously filled history: small changes slew; large changes crossfade read positions, never flush. */
internal class BinauralPcm(private val rate: Int = Protocol.OUTPUT_RATE) {
    private var control = BinauralControls()
    private val a = ShortArray(rate * 4 + 4)
    private val b = ShortArray(rate * 4 + 4)
    private var position = 0L
    private var validA = 0
    private var validB = 0
    private var warmup = 0.0
    private var current = 0.0
    private var target = 0.0
    private var fadeTarget = 0.0
    private var fadePosition = 0
    private val fadeLength = maxOf(1, rate / 50)
    private var crossfading = false
    val warmed: Boolean get() = position >= warmup + fadeLength
    val appliedMs: Double get() = if (crossfading)
        current + (fadeTarget - current) * fadePosition / fadeLength else current

    fun configure(value: BinauralControls, reset: Boolean = false, correctionMs: Double = 0.0) {
        control = value
        target = ((if (value.automatic) correctionMs else 0.0) + value.delayMs).coerceIn(-4000.0, 4000.0)
        if (reset) {
            position = 0; validA = 0; validB = 0; current = target
            crossfading = false; warmup = kotlin.math.abs(target) * rate / 1000
        }
    }
    fun render(left: ShortArray, right: ShortArray, healthyA: Boolean, healthyB: Boolean): ShortArray {
        require(left.size == right.size && left.size % 2 == 0)
        if (!healthyA) validA = 0
        if (!healthyB) validB = 0
        fun delayed(line: ShortArray, delayMs: Double, valid: Int): Double {
            val frames = delayMs * rate / 1000
            val whole = frames.toInt()
            if (valid <= whole) return 0.0
            val index = ((position - whole).mod(line.size.toLong())).toInt()
            val fraction = frames - whole
            val previous = if (valid > whole + 1) line[(index - 1 + line.size) % line.size].toDouble() else 0.0
            return line[index] * (1 - fraction) + previous * fraction
        }
        return ShortArray(left.size).also { output ->
            for (i in left.indices step 2) {
                val index = (position % a.size).toInt()
                a[index] = if (healthyA) left[i] else 0; b[index] = if (healthyB) right[i] else 0
                if (healthyA) validA = minOf(validA + 1, a.size)
                if (healthyB) validB = minOf(validB + 1, b.size)
                if (!crossfading) {
                    if (kotlin.math.abs(target - current) > 5) {
                        // Wait for enough history for a larger delay, rather than crossfading to missing samples.
                        val available = (!healthyA || validA > maxOf(0.0, target) * rate / 1000) &&
                            (!healthyB || validB > maxOf(0.0, -target) * rate / 1000)
                        if (available) { fadeTarget = target; fadePosition = 0; crossfading = true }
                    } else current += (target - current).coerceIn(-1.0 / rate, 1.0 / rate) // 1 ms/second
                }
                var l = delayed(a, maxOf(0.0, current), validA)
                var r = delayed(b, maxOf(0.0, -current), validB)
                if (crossfading) {
                    val gain = fadePosition.toDouble() / fadeLength
                    l = l * (1 - gain) + delayed(a, maxOf(0.0, fadeTarget), validA) * gain
                    r = r * (1 - gain) + delayed(b, maxOf(0.0, -fadeTarget), validB) * gain
                    if (++fadePosition >= fadeLength) { current = fadeTarget; crossfading = false }
                }
                val fade = ((position - warmup) / fadeLength).coerceIn(0.0, 1.0)
                output[i + if (control.swap) 1 else 0] = (if (healthyA) l * control.volumeA / 100 * fade else 0.0).toInt().toShort()
                output[i + if (control.swap) 0 else 1] = (if (healthyB) r * control.volumeB / 100 * fade else 0.0).toInt().toShort()
                position++
            }
        }
    }
}
