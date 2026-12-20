package org.kiwidroid.core

import kotlin.math.abs
import kotlin.math.roundToInt

/** Identity and context prevent replay after a retune or receiver replacement. */
data class BinauralFrequencyRequest(val id: Long, val reset: Boolean, val a: Receiver, val b: Receiver,
    val tuningCommand: String) {
    fun matches(selection: BinauralSelection) = a == selection.a && b == selection.b && tuningCommand == selection.tuning.command()
}

internal data class FrequencyEvidence(val sequence: Long = 0, val observedAtMs: Long = 0, val hz: Double? = null)
internal data class FrequencyMatchProposal(val trimHundredthsHz: Int?, val reason: String)

/** Average five spaced estimates spanning at least three seconds. Stability is not absolute accuracy. */
internal class FrequencyMatchGuard {
    private val observations = ArrayDeque<FrequencyEvidence>()
    private var seen = 0L
    private var latestAt: Long? = null
    fun clear() { observations.clear(); latestAt = null }
    fun observe(evidence: FrequencyEvidence, nowMs: Long, eligible: Boolean) {
        if (!eligible || evidence.hz == null || !evidence.hz.isFinite() || abs(evidence.hz) >= 10 ||
            nowMs - evidence.observedAtMs !in 0..1500) {
            clear(); seen = evidence.sequence; return
        }
        if (evidence.sequence == seen) return
        seen = evidence.sequence
        if (latestAt?.let { evidence.observedAtMs - it !in 0..1500 } == true ||
            observations.any { abs(it.hz!! - evidence.hz) > .04 }) clear()
        latestAt = evidence.observedAtMs
        // Check every estimate for disagreement, but don't count closely overlapping windows as new samples.
        if (observations.lastOrNull()?.let { evidence.observedAtMs - it.observedAtMs < 750 } == true) return
        observations.addLast(evidence)
        while (observations.size > 5) observations.removeFirst()
    }
    fun proposal(tuning: Tuning, currentTrim: Int, nowMs: Long): FrequencyMatchProposal {
        fun unavailable(reason: String) = FrequencyMatchProposal(null, reason)
        if (tuning.mode !in listOf(Mode.USB, Mode.LSB)) return unavailable("USB/LSB only")
        if (observations.size < 5 || latestAt == null || nowMs - latestAt!! !in 0..1500 ||
            observations.last().observedAtMs - observations.first().observedAtMs < 3000)
            return unavailable("Waiting for ≥3 s of stable audio shift (spread ≤0.04 Hz)")
        val delta = (observations.map { it.hz!! }.average() * 100).roundToInt() * if (tuning.mode == Mode.USB) 1 else -1
        if (delta == 0) return unavailable("Already matched within 0.01 Hz")
        val trim = currentTrim + delta
        if (trim !in -1000..1000) return unavailable("Would exceed the ±10 Hz trim limit")
        if (runCatching { tuning.copy(receiverTrimHundredthsHz = trim) }.isFailure) return unavailable("Trim would exceed the receiver frequency range")
        return FrequencyMatchProposal(trim, "Ready: B RF trim ${formatReceiverTrim(trim)}")
    }
}
