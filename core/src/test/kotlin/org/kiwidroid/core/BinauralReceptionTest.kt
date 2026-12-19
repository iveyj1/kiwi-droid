package org.kiwidroid.core

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.test.*

class BinauralReceptionTest {
    private val a = Receiver("A", "http://a.invalid")
    private val b = Receiver("B", "http://b.invalid")
    private val c = Receiver("C", "http://c.invalid")

    @Test fun `pair gates startup tunes together isolates failure and never opens a third slot`() = runBlocking {
        val selections = MutableStateFlow(BinauralSelection(a, b, Tuning()))
        val mixer = ReceiverMixer(0) { SoundSettings() }
        val state = MutableStateFlow<ReceiverPlayback?>(null)
        val held = ConcurrentHashMap.newKeySet<String>().apply { add("B") }
        val broken = ConcurrentHashMap.newKeySet<String>()
        val live = ConcurrentHashMap.newKeySet<String>()
        val tuned = ConcurrentHashMap<String, Tuning>()
        val opens = ConcurrentHashMap<String, AtomicInteger>()
        val maxLive = AtomicInteger()
        val output = AtomicReference(ShortArray(960))
        val engine = BinauralReception(mixer, session = { receiver, tuning, sink, report ->
            live += receiver.name
            opens.computeIfAbsent(receiver.name) { AtomicInteger() }.incrementAndGet()
            maxLive.accumulateAndGet(live.size, ::maxOf)
            try {
                sink.start(48000.0)
                while (currentCoroutineContext().isActive) {
                    if (receiver.name in broken) error("Failed ${receiver.name}")
                    tuned[receiver.name] = tuning.value
                    if (receiver.name !in held) {
                        sink.offer(ShortArray(480) { if (receiver == a) 1000 else -2000 })
                        report(SessionMetrics(-60.0, false, 0, 0, 48000.0, sink.playbackDiagnostics(),
                            tuningCommand = tuning.value.command(), settling = false))
                    }
                    delay(10)
                }
            } finally { live -= receiver.name; sink.close() }
        })
        val playback = launch { engine.run(selections) { state.value = it } }
        val audio = launch(Dispatchers.Default) { while (isActive) { output.set(mixer.render(480)); delay(10) } }
        suspend fun await(predicate: () -> Boolean) { withTimeout(5000) { while (!predicate()) delay(10) } }
        try {
            await { state.value?.binaural?.readyA == true }
            assertTrue(output.get().all { it == 0.toShort() }, "No ear starts before its partner")
            held.clear()
            await { state.value?.binaural?.readyB == true && output.get()[958] == 1000.toShort() }
            assertEquals(-2000, output.get()[959].toInt())
            val tuning = Tuning(950000, Mode.USB)
            selections.value = selections.value.copy(tuning = tuning)
            await { tuned["A"] == tuning && tuned["B"] == tuning }
            assertEquals(1, opens["A"]!!.get()); assertEquals(1, opens["B"]!!.get())
            broken += "B"
            await { state.value?.binaural?.errorB != null && output.get()[959] == 0.toShort() }
            await { output.get()[958] == 1000.toShort() }
            assertEquals(1, opens["B"]!!.get())
            assertEquals(setOf("A"), live.toSet())
            selections.value = BinauralSelection(a, c, tuning)
            await { state.value?.binaural?.receiverB == c && state.value?.binaural?.readyB == true }
            assertTrue(maxLive.get() <= 2)
        } finally {
            playback.cancelAndJoin(); audio.cancelAndJoin()
            assertTrue(live.isEmpty())
            assertTrue(mixer.render(480).all { it == 0.toShort() })
        }
    }

    @Test fun `setup timeout silences only the failed ear and cancellation closes both`() = runBlocking {
        val mixer = ReceiverMixer(0) { SoundSettings() }
        val state = MutableStateFlow<ReceiverPlayback?>(null)
        val engine = BinauralReception(mixer, setupTimeoutMs = 400, session = { receiver, _, sink, report ->
            sink.start(48000.0)
            try {
                while (currentCoroutineContext().isActive) {
                    if (receiver == a) {
                        sink.offer(ShortArray(480) { 1000 })
                        report(SessionMetrics(-60.0, false, 0, 0, 48000.0, sink.playbackDiagnostics()))
                    }
                    delay(10)
                }
            } finally { sink.close() }
        })
        val playback = launch { engine.run(flowOf(BinauralSelection(a, b, Tuning()))) { state.value = it } }
        val audio = launch { while (isActive) { mixer.render(480); delay(10) } }
        try {
            withTimeout(5000) { while (state.value?.binaural?.errorB == null) delay(10) }
            assertTrue(state.value!!.binaural!!.readyA)
            assertNull(state.value!!.error)
        } finally { playback.cancelAndJoin(); audio.cancelAndJoin() }
    }
}
