package org.kiwidroid.core

import kotlin.math.*

enum class AlignmentMode { MANUAL, ACQUIRING, TRACKING, HOLDING }
enum class AlignmentMethod { WAVEFORM, ENVELOPE }
data class AlignmentStatus(val mode: AlignmentMode = AlignmentMode.MANUAL, val matchMs: Double? = null,
    val appliedMs: Double = 0.0, val confidence: Double = 0.0, val reason: String = "",
    val method: AlignmentMethod = AlignmentMethod.WAVEFORM, val frequencyOffsetHz: Double? = null)

/** FFT normalized cross-correlation of one second against a five-second search history.
 * Positive lag means B is later: delay A to match. Arrays are at 2 kHz, band limited by the tap.
 */
internal object AudioCorrelation {
    const val RATE = 2000
    const val HISTORY = RATE * 5
    data class Match(val delayMs: Double, val score: Double, val reliable: Boolean, val reason: String,
        val method: AlignmentMethod = AlignmentMethod.WAVEFORM, val frequencyOffsetHz: Double? = null)
    fun compare(a: DoubleArray, b: DoubleArray): Match {
        require(a.size == HISTORY && b.size == HISTORY)
        val n = RATE
        val reference = a.copyOfRange(2 * RATE, 3 * RATE)
        val mean = reference.average()
        for (i in reference.indices) reference[i] -= mean
        val energy = reference.sumOf { it * it }
        if (energy / n < 400.0) return Match(0.0, 0.0, false, "Quiet audio")
        val sums = DoubleArray(b.size + 1)
        val squares = DoubleArray(b.size + 1)
        for (i in b.indices) { sums[i + 1] = sums[i] + b[i]; squares[i + 1] = squares[i] + b[i] * b[i] }
        var size = 1
        while (size < n + b.size - 1) size *= 2
        val ar = DoubleArray(size); val ai = DoubleArray(size)
        val br = b.copyOf(size); val bi = DoubleArray(size)
        for (i in 0 until n) ar[i] = reference[n - 1 - i]
        fft(ar, ai, false); fft(br, bi, false)
        for (i in ar.indices) {
            val real = ar[i] * br[i] - ai[i] * bi[i]
            ai[i] = ar[i] * bi[i] + ai[i] * br[i]; ar[i] = real
        }
        fft(ar, ai, true)
        val scores = DoubleArray(b.size - n + 1)
        for (k in scores.indices) {
            val sum = sums[k + n] - sums[k]
            val e = (squares[k + n] - squares[k] - sum * sum / n).coerceAtLeast(0.0)
            if (e / n >= 400.0) scores[k] = (abs(ar[k + n - 1]) / sqrt(energy * e)).coerceAtMost(1.0)
        }
        val peak = scores.indices.maxBy { scores[it] }
        val best = scores[peak]
        val rival = scores.indices.filter { abs(it - peak) > RATE / 50 }.maxOfOrNull { scores[it] } ?: 0.0
        val fraction = if (peak in 1 until scores.lastIndex) {
            val denominator = scores[peak - 1] - 2 * best + scores[peak + 1]
            if (abs(denominator) > 1e-12) (0.5 * (scores[peak - 1] - scores[peak + 1]) / denominator).coerceIn(-0.5, 0.5) else 0.0
        } else 0.0
        val good = best >= 0.65 && best - rival >= 0.08
        return Match((peak + fraction - 2 * RATE) * 1000 / RATE, best, good,
            if (best < 0.65) "Weak match" else if (!good) "Ambiguous audio" else "")
    }

    internal fun fft(real: DoubleArray, imaginary: DoubleArray, inverse: Boolean) {
        val n = real.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) {
                val r = real[i]; real[i] = real[j]; real[j] = r
                val im = imaginary[i]; imaginary[i] = imaginary[j]; imaginary[j] = im
            }
        }
        var length = 2
        while (length <= n) {
            val angle = (if (inverse) 2 else -2) * PI / length
            val wr = cos(angle); val wi = sin(angle)
            for (start in 0 until n step length) {
                var r = 1.0; var im = 0.0
                for (k in 0 until length / 2) {
                    val x = start + k; val y = x + length / 2
                    val vr = real[y] * r - imaginary[y] * im
                    val vi = real[y] * im + imaginary[y] * r
                    real[y] = real[x] - vr; imaginary[y] = imaginary[x] - vi
                    real[x] += vr; imaginary[x] += vi
                    val next = r * wr - im * wi
                    im = r * wi + im * wr; r = next
                }
            }
            length *= 2
        }
        if (inverse) for (i in 0 until n) { real[i] /= n; imaginary[i] /= n }
    }
}

/** Called under the mixer lock; FFT work is performed outside that lock by a background worker. */
internal class AudioAligner {
    data class Snapshot(val generation: Long, val a: DoubleArray, val b: DoubleArray, val lastDelayMs: Double? = null)
    private val a = DoubleArray(AudioCorrelation.HISTORY)
    private val b = DoubleArray(AudioCorrelation.HISTORY)
    private var cursor = 0
    private var count = 0
    private var generation = 0L
    private var sinceAnalysis = 0
    private var downsample = 0
    private var enabled = false
    private val filters = Array(2) { Filter() }
    private var candidate: Double? = null
    private var consecutive = 0
    private var candidateMethod = AlignmentMethod.WAVEFORM
    private var fineDelay = false
    var status = AlignmentStatus()
        private set
    var frequencyEvidence = FrequencyEvidence()
        private set
    val correctionMs: Double get() = if (enabled) status.matchMs ?: 0.0 else 0.0

    private class Filter {
        private val low = DoubleArray(4)
        private var dc = 0.0
        fun sample(value: Short): Double {
            // Four low-pass sections attenuate out-of-band energy before 24:1 decimation.
            var x = value.toDouble()
            for (i in low.indices) { low[i] += 0.075 * (x - low[i]); x = low[i] }
            dc += 0.015 * (x - dc)
            return x - dc
        }
    }
    fun configure(auto: Boolean, reset: Boolean) {
        if (auto != enabled || reset) {
            enabled = auto
            fineDelay = false
            clearHistory()
            status = AlignmentStatus(if (auto) AlignmentMode.ACQUIRING else AlignmentMode.MANUAL,
                reason = if (auto) "Collecting audio" else "")
        }
    }
    fun invalidate(reason: String) {
        clearHistory()
        status = status.copy(mode = if (!enabled) AlignmentMode.MANUAL else if (status.matchMs == null)
            AlignmentMode.ACQUIRING else AlignmentMode.HOLDING, frequencyOffsetHz = null, reason = reason)
    }
    private fun clearHistory() {
        frequencyEvidence = FrequencyEvidence(frequencyEvidence.sequence + 1)
        generation++; cursor = 0; count = 0; sinceAnalysis = 0; downsample = 0
        candidate = null; consecutive = 0
        for (i in filters.indices) filters[i] = Filter()
    }
    fun offer(left: ShortArray?, right: ShortArray?, healthy: Boolean) {
        if (!enabled) return
        if (!healthy || left == null || right == null) {
            if (count > 0 || status.reason != "Receiver unavailable") clearHistory()
            status = status.copy(mode = if (status.matchMs == null) AlignmentMode.ACQUIRING else AlignmentMode.HOLDING,
                reason = "Receiver unavailable", confidence = 0.0, frequencyOffsetHz = null)
            return
        }
        if (status.reason == "Receiver unavailable") status = status.copy(reason = "Collecting audio")
        for (i in left.indices step 2) {
            val l = filters[0].sample(left[i]); val r = filters[1].sample(right[i])
            if (++downsample == Protocol.OUTPUT_RATE / AudioCorrelation.RATE) {
                downsample = 0; a[cursor] = l; b[cursor] = r
                cursor = (cursor + 1) % a.size; count = minOf(count + 1, a.size); sinceAnalysis++
            }
        }
    }
    fun snapshot(): Snapshot? {
        if (!enabled || count < a.size || sinceAnalysis < AudioCorrelation.RATE / 4) return null
        sinceAnalysis = 0
        return Snapshot(generation, DoubleArray(a.size) { a[(cursor + it) % a.size] },
            DoubleArray(b.size) { b[(cursor + it) % b.size] }, status.matchMs)
    }
    fun accept(snapshot: Snapshot, match: AudioCorrelation.Match) {
        if (!enabled || snapshot.generation != generation) return
        frequencyEvidence = FrequencyEvidence(frequencyEvidence.sequence + 1, System.nanoTime() / 1_000_000, match.frequencyOffsetHz)
        if (!match.reliable) {
            candidate = null; consecutive = 0
            status = status.copy(mode = if (status.matchMs == null) AlignmentMode.ACQUIRING else AlignmentMode.HOLDING,
                confidence = match.score, reason = match.reason, frequencyOffsetHz = match.frequencyOffsetHz)
            return
        }
        val envelope = match.method == AlignmentMethod.ENVELOPE
        val changedMethod = candidateMethod != match.method
        consecutive = if (!changedMethod && candidate?.let { abs(it - match.delayMs) <= if (envelope) 10 else 2 } == true) consecutive + 1 else 1
        candidate = match.delayMs
        candidateMethod = match.method
        val prior = status.matchMs
        if (consecutive < (if (envelope) 5 else 3) &&
            (status.mode != AlignmentMode.TRACKING || status.method != match.method || prior == null || abs(prior - match.delayMs) > 10)) {
            status = status.copy(mode = if (prior == null) AlignmentMode.ACQUIRING else AlignmentMode.HOLDING,
                confidence = match.score, reason = "Confirming match", frequencyOffsetHz = match.frequencyOffsetHz)
            return
        }
        // A coarse fallback must not make an already accurate waveform alignment wander.
        if (envelope && fineDelay && prior != null && abs(prior - match.delayMs) <= 15) {
            status = status.copy(mode = AlignmentMode.HOLDING, method = match.method, confidence = match.score,
                reason = "Envelope agrees; fine delay held", frequencyOffsetHz = match.frequencyOffsetHz)
            return
        }
        val correction = when {
            prior == null || abs(prior - match.delayMs) > (if (envelope) 15 else 10) -> match.delayMs
            envelope && abs(prior - match.delayMs) <= 5 -> prior
            else -> prior + (if (envelope) 0.1 else 0.25) * (match.delayMs - prior)
        }
        fineDelay = !envelope
        status = AlignmentStatus(AlignmentMode.TRACKING, correction, confidence = match.score,
            method = match.method, frequencyOffsetHz = match.frequencyOffsetHz)
    }
}
