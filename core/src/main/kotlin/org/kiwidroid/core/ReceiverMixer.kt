package org.kiwidroid.core

/** Two live inputs, one output clock. Even silent inputs are drained to keep switch-back current. */
class ReceiverMixer(private val deviceFrames: Int, private val settings: () -> SoundSettings) {
    private val inputs = mutableListOf<Input>()
    private var selected: Input? = null
    private var dual = false
    private var pairA: Input? = null
    private var pairB: Input? = null
    private var pairStarted = false
    private val binaural = BinauralPcm()
    private val aligner = AudioAligner()
    private var binauralControls = BinauralControls()
    private var alignmentPaused = false
    private var fading: Input? = null
    private var fadeFrame = 0
    private val fadeLength = Protocol.OUTPUT_RATE / 50 // 20 ms

    inner class Input internal constructor() : AudioSink {
        private val buffer = RadioJitterBuffer(Protocol.OUTPUT_RATE, deviceFrames, 2)
        private var converter: StereoPcmResampler? = null
        private var tones = RssiToneSynth()
        private var reading: RssiReading? = null
        private val clockTracker = ClockTracker()
        @Volatile var correctionPpm = 0.0
            private set
        @Volatile internal var trackClock = false
        @Volatile private var lastReceived = 0L
        @Volatile private var started = false
        @Volatile private var closed = false
        val ready: Boolean get() = started && !closed && now() - lastReceived < 2000 && !buffer.diagnostics().buffering
        @Synchronized override fun start(sourceRate: Double) { converter = StereoPcmResampler(sourceRate); started = true }
        @Synchronized override fun offer(samples: ShortArray, channels: Int) {
            if (closed) return
            require(!trackClock || channels == 1) { "Binaural reception requires mono audio" }
            val converter = checkNotNull(converter)
            if (converter.inputChannels != channels) buffer.clear()
            buffer.offer(converter.convert(samples, channels, correctionPpm))
            lastReceived = now()
        }
        @Synchronized override fun observeRssi(rssiDbm: Double) {
            reading = RssiReading(rssiDbm, now())
            tones.observe(checkNotNull(reading), settings().tones)
        }
        @Synchronized internal fun radio(count: Int): ShortArray {
            val diagnostic = buffer.diagnostics()
            if (!trackClock || !ready) { clockTracker.reset(); correctionPpm = 0.0 }
            else correctionPpm = clockTracker.observe(diagnostic.queuedAudioMs, count)
            return buffer.render(count)
        }
        @Synchronized fun realign() { buffer.clear(); clockTracker.reset(); correctionPpm = 0.0; retuned() }
        @Synchronized internal fun tone(count: Int): ShortArray = tones.render(count, settings().tones, now())
        @Synchronized internal fun resetTone() {
            tones = RssiToneSynth()
            reading?.let { tones.observe(it, settings().tones) }
        }
        @Synchronized fun retuned() { reading = null; resetTone() }
        override fun playbackDiagnostics() = buffer.diagnostics().copy(deviceBufferMs = deviceFrames * 1000 / Protocol.OUTPUT_RATE)
        @Synchronized override fun close() { closed = true; buffer.close() }
    }

    @Synchronized fun createInput(): Input {
        check(inputs.size < 2) { "At most two receiver streams" }
        return Input().also { inputs += it }
    }

    val transitioning: Boolean @Synchronized get() = fading != null
    val binauralReady: Boolean @Synchronized get() = dual && pairStarted && binaural.warmed

    val alignmentStatus: AlignmentStatus @Synchronized get() = aligner.status.copy(appliedMs = binaural.appliedMs)

    internal val frequencyEvidence: FrequencyEvidence @Synchronized get() = aligner.frequencyEvidence.let {
        if (!alignmentPaused && aligner.status.matchMs != null) it else it.copy(hz = null)
    }

    @Synchronized fun pauseAlignment(paused: Boolean) {
        if (paused != alignmentPaused) {
            alignmentPaused = paused
            aligner.invalidate(if (paused) "Waiting for frequency trim to settle" else "Collecting fresh audio after trim")
        }
    }

    /** Worker thread only: copy under lock, perform FFT without holding up AudioTrack. */
    fun updateAlignment() {
        val snapshot = synchronized(this) { if (dual && !alignmentPaused) aligner.snapshot() else null } ?: return
        val match = ProgrammeComparison.compare(snapshot.a, snapshot.b, snapshot.lastDelayMs)
        synchronized(this) {
            if (dual) {
                aligner.accept(snapshot, match)
                binaural.configure(binauralControls, correctionMs = aligner.correctionMs)
            }
        }
    }

    @Synchronized fun select(input: Input) {
        clearBinaural()
        require(input in inputs)
        if (selected === input) return
        val reversing = fading === input
        fadeFrame = if (reversing) (fadeLength - fadeFrame).coerceIn(0, fadeLength) else 0
        if (!reversing) input.resetTone()
        fading = selected
        selected = input
    }

    @Synchronized fun setBinaural(a: Input?, b: Input?, controls: BinauralControls, reset: Boolean = false) {
        require(a == null || a in inputs)
        require(b == null || b in inputs)
        require(a == null || a !== b)
        if (!dual || reset) { pairStarted = false; alignmentPaused = false }
        binauralControls = controls
        aligner.configure(controls.automatic, reset || !dual)
        binaural.configure(controls, reset || !dual, aligner.correctionMs)
        dual = true; pairA = a; pairB = b; selected = null; fading = null
        a?.trackClock = true; b?.trackClock = true
    }

    @Synchronized fun clearBinaural() {
        dual = false; pairA = null; pairB = null; pairStarted = false
        aligner.configure(false, true)
        alignmentPaused = false
        inputs.forEach { it.trackClock = false }
    }

    @Synchronized fun remove(input: Input) {
        if (pairA === input) pairA = null
        if (pairB === input) pairB = null
        inputs.remove(input)
        if (selected === input) selected = null
        if (fading === input) fading = null
        input.close()
    }

    @Synchronized fun render(count: Int): ShortArray {
        val blocks = inputs.associateWith { it.radio(count) }
        if (dual) {
            val a = pairA; val b = pairB
            val goodA = a?.ready == true; val goodB = b?.ready == true
            if (!pairStarted && (a == null || goodA) && (b == null || goodB)) pairStarted = true
            if (!alignmentPaused) aligner.offer(blocks[a], blocks[b], goodA && goodB)
            if (!pairStarted) return ShortArray(count * 2)
            val sound = settings()
            fun audio(input: Input?, good: Boolean) = if (input != null && good)
                mixStereoSound(checkNotNull(blocks[input]), input.tone(count), sound) else ShortArray(count * 2)
            return binaural.render(audio(a, goodA), audio(b, goodB), goodA, goodB)
        }
        val current = selected ?: return ShortArray(count * 2)
        val sound = settings()
        val pcm = mixStereoSound(checkNotNull(blocks[current]), current.tone(count), sound)
        fading?.let { old ->
            val previous = blocks[old]?.let { mixStereoSound(it, old.tone(count), sound) }
            if (previous != null) for (frame in 0 until count) {
                val gain = (fadeFrame++ / fadeLength.toDouble()).coerceAtMost(1.0)
                for (channel in 0..1) {
                    val i = frame * 2 + channel
                    pcm[i] = (previous[i] * (1 - gain) + pcm[i] * gain).toInt().toShort()
                }
            }
            if (fadeFrame >= fadeLength) fading = null
        }
        return pcm
    }

    private fun now() = System.nanoTime() / 1_000_000
}
