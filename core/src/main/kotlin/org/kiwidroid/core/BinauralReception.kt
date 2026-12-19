package org.kiwidroid.core

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select

data class BinauralSelection(val a: Receiver, val b: Receiver, val tuning: Tuning,
    val controls: BinauralControls = BinauralControls()) {
    init {
        require(a.baseUrl != b.baseUrl) { "Choose two different receivers" }
        require(tuning.mode != Mode.SAS && tuning.mode != Mode.IQ) { "Binaural reception requires a mono mode (not SAS/IQ)" }
    }
}
data class BinauralPlayback(val receiverA: Receiver, val receiverB: Receiver, val metricsB: SessionMetrics?,
    val readyA: Boolean, val readyB: Boolean, val errorA: String?, val errorB: String?,
    val correctionA: Double, val correctionB: Double, val warming: Boolean = false, val alignment: AlignmentStatus = AlignmentStatus())

/** Owns exactly two sessions. No fallback, retention, or automatic reconnection of a failed ear. */
class BinauralReception(private val mixer: ReceiverMixer,
    private val session: suspend (Receiver, StateFlow<Tuning>, AudioSink, (SessionMetrics) -> Unit) -> Unit =
        { receiver, tuning, sink, metrics -> KiwiSession().run(receiver, tuning, sink, metrics) },
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
    private val setupTimeoutMs: Long = 12_000) {
    private data class Event(val ear: Int, val metrics: SessionMetrics? = null, val failure: String? = null)

    suspend fun run(selections: Flow<BinauralSelection>, checkOutput: () -> Unit = {},
        onPlayback: (ReceiverPlayback) -> Unit): Unit = coroutineScope {
        val current = selections.stateIn(this, SharingStarted.Eagerly, null)
        current.filterNotNull().map { it.a to it.b }.distinctUntilChanged().collectLatest { pair ->
            runPair(checkNotNull(current.value), current.filterNotNull().filter { it.a == pair.first && it.b == pair.second },
                checkOutput, onPlayback)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun runPair(initial: BinauralSelection, selections: Flow<BinauralSelection>,
        checkOutput: () -> Unit, onPlayback: (ReceiverPlayback) -> Unit): Unit = coroutineScope {
        val commands = Channel<BinauralSelection>(Channel.CONFLATED)
        val events = Channel<Event>(Channel.UNLIMITED)
        val collector = launch { selections.distinctUntilChanged().collect { commands.send(it) } }
        val inputs = arrayOf(mixer.createInput(), mixer.createInput())
        val tunings = Array(2) { MutableStateFlow(initial.tuning) }
        val metrics = arrayOfNulls<SessionMetrics>(2)
        val errors = arrayOfNulls<String>(2)
        val alive = booleanArrayOf(true, true)
        val established = booleanArrayOf(false, false)
        val receivers = listOf(initial.a, initial.b)
        var want = initial
        val jobs = receivers.mapIndexed { ear, receiver -> launch(Dispatchers.IO) {
            try {
                session(receiver, tunings[ear], inputs[ear]) { events.trySend(Event(ear, metrics = it)) }
                events.trySend(Event(ear, failure = "Receiver stream ended"))
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { events.trySend(Event(ear, failure = e.message ?: "Connection failed")) }
            finally { inputs[ear].close() }
        } }
        val alignmentWorker = launch(Dispatchers.Default) {
            while (isActive) { mixer.updateAlignment(); delay(250) }
        }
        var deadline = clock() + setupTimeoutMs
        var previous: ReceiverPlayback? = null
        suspend fun fail(ear: Int, message: String) {
            if (!alive[ear]) return
            errors[ear] = message; alive[ear] = false; metrics[ear] = null
            mixer.remove(inputs[ear]); jobs[ear].cancelAndJoin()
        }
        try {
            mixer.setBinaural(inputs[0], inputs[1], want.controls, reset = true)
            while (isActive) {
                select<Unit> {
                    commands.onReceive { next ->
                        if (next.tuning.command() != want.tuning.command()) {
                            for (ear in 0..1) if (alive[ear]) {
                                inputs[ear].realign(); metrics[ear] = null; established[ear] = false
                                tunings[ear].value = next.tuning
                            }
                            mixer.setBinaural(inputs[0].takeIf { alive[0] }, inputs[1].takeIf { alive[1] }, next.controls, reset = true)
                            deadline = clock() + setupTimeoutMs
                        }
                        want = next
                    }
                    events.onReceive { event ->
                        if (alive[event.ear]) {
                            event.failure?.let { fail(event.ear, it) }
                            event.metrics?.let { metrics[event.ear] = it }
                        }
                    }
                    onTimeout(50) { }
                }
                checkOutput()
                for (ear in 0..1) if (alive[ear]) {
                    if (inputs[ear].ready) established[ear] = true
                    if (!established[ear] && clock() > deadline) fail(ear, "Timed out buffering ${receivers[ear].name}")
                }
                mixer.setBinaural(inputs[0].takeIf { alive[0] }, inputs[1].takeIf { alive[1] }, want.controls)
                val readyA = alive[0] && inputs[0].ready
                val readyB = alive[1] && inputs[1].ready
                val dual = BinauralPlayback(want.a, want.b, metrics[1], readyA, readyB, errors[0], errors[1],
                    inputs[0].correctionPpm, inputs[1].correctionPpm, warming = !mixer.binauralReady, alignment = mixer.alignmentStatus)
                val state = ReceiverPlayback(want.a.takeIf { readyA }, want.tuning, metrics[0],
                    connecting = want.a.takeIf { alive[0] && !readyA },
                    error = if (alive.none { it }) "Both receivers disconnected; press Play to retry" else null, binaural = dual)
                if (state != previous) { previous = state; onPlayback(state) }
                if (alive.none { it }) return@coroutineScope
            }
        } finally {
            collector.cancel()
            withContext(NonCancellable) {
                alignmentWorker.cancelAndJoin()
                for (ear in 0..1) { mixer.remove(inputs[ear]); jobs[ear].cancelAndJoin() }
                mixer.clearBinaural()
            }
            events.close(); commands.close()
        }
    }
}
