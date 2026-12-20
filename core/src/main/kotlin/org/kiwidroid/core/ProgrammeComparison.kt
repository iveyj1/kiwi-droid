package org.kiwidroid.core

import kotlin.math.*

/** Phase-insensitive fallback and audio-frequency diagnostic. Never alters tuning or PCM pitch. */
internal object ProgrammeComparison {
    private const val RATE = AudioCorrelation.RATE
    private const val ENVELOPE_RATE = 200
    private val bands = listOf(100.0 to 260.0, 260.0 to 460.0, 460.0 to 760.0)
    private data class Analytic(val real: DoubleArray, val imag: DoubleArray) {
        fun power(i: Int) = real[i] * real[i] + imag[i] * imag[i]
    }
    private data class Band(val a: Analytic, val b: Analytic)

    fun compare(a: DoubleArray, b: DoubleArray, lastDelayMs: Double? = null): AudioCorrelation.Match {
        val waveform = AudioCorrelation.compare(a, b)
        if (waveform.reason == "Quiet audio" || b.sumOf { it * it } / b.size < 400)
            return waveform
        val aa = analyticBands(a); val bb = analyticBands(b)
        val pairs = aa.indices.map { Band(aa[it], bb[it]) }
        val match = if (waveform.reliable) waveform else envelopeMatch(pairs)
        val delay = if (match.reliable) match.delayMs else lastDelayMs
        val frequency = delay?.let { frequencyOffset(pairs, it, match.method == AlignmentMethod.ENVELOPE || !match.reliable) }
        return match.copy(frequencyOffsetHz = frequency)
    }

    /** Smooth band edges suppress ringing; positive FFT frequencies form analytic signals. */
    private fun analyticBands(samples: DoubleArray): List<Analytic> {
        var size = 1
        while (size < samples.size) size *= 2
        val real = samples.copyOf(size); val imag = DoubleArray(size)
        AudioCorrelation.fft(real, imag, false)
        return bands.map { (low, high) ->
            val r = DoubleArray(size); val im = DoubleArray(size)
            for (bin in 1 until size / 2) {
                val hz = bin.toDouble() * RATE / size
                val edge = 30.0
                val gain = when {
                    hz < low || hz > high -> 0.0
                    hz < low + edge -> 1 - cos(PI * (hz - low) / edge)
                    hz > high - edge -> 1 - cos(PI * (high - hz) / edge)
                    else -> 2.0
                }
                r[bin] = real[bin] * gain; im[bin] = imag[bin] * gain
            }
            AudioCorrelation.fft(r, im, true)
            Analytic(r.copyOf(samples.size), im.copyOf(samples.size))
        }
    }

    private fun envelope(signal: Analytic): DoubleArray {
        val result = DoubleArray(signal.real.size / 10)
        val alpha = 1 - exp(-1.0 / (RATE * .01)) // 10 ms smoothing before 200 Hz envelope sampling
        var power = 0.0
        for (i in signal.real.indices) {
            power += alpha * (signal.power(i) - power)
            if (i % 10 == 9) result[i / 10] = ln(1 + sqrt(power.coerceAtLeast(0.0)))
        }
        return result
    }

    private fun envelopeScores(a: DoubleArray, b: DoubleArray): DoubleArray? {
        val n = ENVELOPE_RATE
        val ref = a.copyOfRange(2 * n, 3 * n)
        val mean = ref.average()
        for (i in ref.indices) ref[i] -= mean
        val energy = ref.sumOf { it * it }
        // Constant carriers and negligible modulation cannot establish an envelope delay.
        if (mean < ln(11.0) || energy / n < .005) return null
        val sums = DoubleArray(b.size + 1); val squares = DoubleArray(b.size + 1)
        for (i in b.indices) { sums[i + 1] = sums[i] + b[i]; squares[i + 1] = squares[i] + b[i] * b[i] }
        return DoubleArray(b.size - n + 1) { lag ->
            val sum = sums[lag + n] - sums[lag]
            val e = squares[lag + n] - squares[lag] - sum * sum / n
            if (sum / n < ln(11.0) || e / n < .005) 0.0 else {
                var product = 0.0
                for (i in ref.indices) product += ref[i] * b[lag + i]
                (product / sqrt(energy * e)).coerceIn(-1.0, 1.0)
            }
        }
    }

    private fun envelopeMatch(pairs: List<Band>): AudioCorrelation.Match {
        fun rejected() = AudioCorrelation.Match(0.0, 0.0, false, "Weak envelope match", AlignmentMethod.ENVELOPE)
        val scores = pairs.mapNotNull { envelopeScores(envelope(it.a), envelope(it.b)) }
        if (scores.size < 2) return rejected()
        val combined = DoubleArray(scores.first().size) { i -> scores.map { it[i] }.sortedDescending().take(2).average() }
        val peak = combined.indices.maxBy { combined[it] }
        val goodBands = scores.count { score ->
            score[peak] >= .75 && abs(score.indices.maxBy { score[it] } - peak) <= 4
        }
        val rival = combined.indices.filter { abs(it - peak) > ENVELOPE_RATE / 10 }.maxOfOrNull { combined[it] } ?: 0.0
        val good = goodBands >= 2 && combined[peak] >= .8 && combined[peak] - rival >= .1
        val fraction = if (peak in 1 until combined.lastIndex) {
            val denominator = combined[peak - 1] - 2 * combined[peak] + combined[peak + 1]
            if (abs(denominator) > 1e-12) (.5 * (combined[peak - 1] - combined[peak + 1]) / denominator).coerceIn(-.5, .5) else 0.0
        } else 0.0
        return AudioCorrelation.Match((peak + fraction - 2 * ENVELOPE_RATE) * 1000 / ENVELOPE_RATE,
            combined[peak], good, if (good) "" else "Weak or ambiguous envelope", AlignmentMethod.ENVELOPE)
    }

    /** Local phase-insensitive delay refinement is used ONLY for the diagnostic, not applied alignment. */
    private fun frequencyOffset(pairs: List<Band>, delayMs: Double, refine: Boolean): Double? {
        val center = (delayMs * RATE / 1000).roundToInt()
        val offsets = if (refine) (center - 40)..(center + 40) else center..center
        val lag = offsets.filter { it in -2 * RATE..2 * RATE }.maxByOrNull { candidate ->
            pairs.sumOf { shortCoherence(it, candidate) }
        } ?: return null
        val results = pairs.mapNotNull { frequencyInBand(it, lag) }
        if (results.size < 2) return null
        // Two independent bands must agree; one strong interferer is not enough.
        val agreeing = results.filter { hz -> results.count { abs(it - hz) <= .3 } >= 2 }
        return agreeing.takeIf { it.size >= 2 }?.average()
    }

    private fun shortCoherence(pair: Band, lag: Int): Double {
        var magnitude = 0.0; var energyA = 0.0; var energyB = 0.0
        for (start in 2 * RATE until 3 * RATE step 40) {
            var real = 0.0; var imag = 0.0
            for (i in start until start + 40) {
                val j = i + lag
                real += pair.b.real[j] * pair.a.real[i] + pair.b.imag[j] * pair.a.imag[i]
                imag += pair.b.imag[j] * pair.a.real[i] - pair.b.real[j] * pair.a.imag[i]
                energyA += pair.a.power(i); energyB += pair.b.power(j)
            }
            magnitude += hypot(real, imag)
        }
        return if (energyA / RATE < 100 || energyB / RATE < 100) 0.0 else magnitude / sqrt(energyA * energyB)
    }

    /** Demodulate B*conj(A) against ±10 Hz hypotheses. Positive means B's AUDIO frequencies are higher. */
    private fun frequencyInBand(pair: Band, lag: Int): Double? {
        val real = DoubleArray(100); val imag = DoubleArray(100)
        var energyA = 0.0; var energyB = 0.0
        for (i in 2 * RATE until 3 * RATE) {
            val j = i + lag; val bin = (i - 2 * RATE) / 20
            real[bin] += pair.b.real[j] * pair.a.real[i] + pair.b.imag[j] * pair.a.imag[i]
            imag[bin] += pair.b.imag[j] * pair.a.real[i] - pair.b.real[j] * pair.a.imag[i]
            energyA += pair.a.power(i); energyB += pair.b.power(j)
        }
        if (energyA / RATE < 100 || energyB / RATE < 100) return null
        val norm = sqrt(energyA * energyB)
        val scores = DoubleArray(201) { index ->
            val angle = -2 * PI * ((index - 100) / 10.0) / 100
            val wr = cos(angle); val wi = sin(angle)
            var r = 1.0; var im = 0.0; var sumR = 0.0; var sumI = 0.0
            for (i in real.indices) {
                sumR += real[i] * r - imag[i] * im; sumI += real[i] * im + imag[i] * r
                val next = r * wr - im * wi; im = r * wi + im * wr; r = next
            }
            hypot(sumR, sumI) / norm
        }
        val peak = scores.indices.maxBy { scores[it] }
        val rival = scores.indices.filter { abs(it - peak) > 15 }.maxOfOrNull { scores[it] } ?: 0.0
        if (peak == 0 || peak == scores.lastIndex || scores[peak] < .7 || scores[peak] - rival < .1) return null
        val denominator = scores[peak - 1] - 2 * scores[peak] + scores[peak + 1]
        val fraction = if (abs(denominator) > 1e-12)
            (.5 * (scores[peak - 1] - scores[peak + 1]) / denominator).coerceIn(-.5, .5) else 0.0
        return (peak + fraction - 100) / 10
    }
}
