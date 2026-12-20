package org.kiwidroid.app

import android.app.KeyguardManager
import android.os.SystemClock
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.ByteString.Companion.toByteString
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.kiwidroid.core.*

/** Two silent local receivers, real shared AudioTrack, no live receiver slots. */
class HandoverPlaybackTest {
    @get:Rule val singleReceiver = SingleReceiverModeRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private class ReceiverStub(private val signalShift: Int? = null, private val frequencyShiftHz: Double = 0.0) : AutoCloseable {
        val silence = AtomicBoolean(false)
        private fun signal(shiftHz: Double): ShortArray = if (signalShift == null) ShortArray(0) else kotlin.random.Random(127).let { random ->
            // A hundred-second loop preserves phase continuity for 0.01 Hz RF trims.
            val samples = DoubleArray(1200000)
            repeat(90) {
                val frequency = random.nextInt(1200, 7300) / 10.0 + shiftHz
                val phase = random.nextDouble(-Math.PI, Math.PI)
                val angle = 2 * Math.PI * frequency / 12000
                val cr = kotlin.math.cos(angle); val ci = kotlin.math.sin(angle)
                var r = kotlin.math.cos(phase); var im = kotlin.math.sin(phase)
                for (i in samples.indices) {
                    samples[i] += 160 * r
                    val next = r * cr - im * ci; im = r * ci + im * cr; r = next
                }
            }
            ShortArray(samples.size) { samples[it].toInt().toShort() }
        }
        private val noise = AtomicReference(signal(frequencyShiftHz))
        private var currentShift = frequencyShiftHz
        val server = MockWebServer()
        val audio = AtomicBoolean(true)
        val closed = AtomicBoolean(false)
        val socket = AtomicReference<WebSocket?>()
        val seq = AtomicInteger()
        val commands = java.util.concurrent.ConcurrentLinkedQueue<String>()
        private val executor = Executors.newSingleThreadScheduledExecutor()
        init {
            server.enqueue(MockResponse().setBody("""{"ts":123}"""))
            server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                override fun onMessage(ws: WebSocket, text: String) {
                    commands.add(text)
                    if (signalShift != null && text.startsWith("SET mod=")) {
                        val khz = text.substringAfter("freq=").substringBefore(' ').toDouble()
                        val trimHz = Math.round((khz - Math.round(khz)) * 100000) / 100.0
                        val shift = frequencyShiftHz + if (text.startsWith("SET mod=lsb ")) trimHz else -trimHz
                        if (kotlin.math.abs(shift - currentShift) > .001) { noise.set(signal(shift)); currentShift = shift }
                    }
                    if (text.startsWith("SET auth")) ws.send("MSG badp=0 audio_rate=12000 sample_rate=12000")
                    if (text == "SET compression=0") socket.set(ws)
                }
                override fun onClosing(ws: WebSocket, code: Int, reason: String) { closed.set(true); ws.close(code, reason) }
                override fun onFailure(ws: WebSocket, t: Throwable, response: okhttp3.Response?) { closed.set(true) }
            }))
            executor.scheduleAtFixedRate(::sendFrame, 0, 40, TimeUnit.MILLISECONDS)
        }
        private fun sendFrame() {
            if (audio.get()) socket.get()?.send(ByteBuffer.allocate(10 + 480 * 2).apply {
                put("SND".toByteArray()); put(0.toByte())
                order(ByteOrder.LITTLE_ENDIAN); putInt(seq.incrementAndGet())
                order(ByteOrder.BIG_ENDIAN); putShort(850.toShort())
                if (signalShift != null && !silence.get()) {
                    val samples = noise.get()
                    for (frame in 0 until 480) putShort(samples[((seq.get() - 1) * 480 + frame + signalShift).mod(samples.size)])
                }
            }.array().toByteString())
        }
        fun burst() { executor.execute { repeat(4096) { sendFrame() } } }
        override fun close() { executor.shutdownNow(); runCatching { socket.get()?.close(1000, "Done") }; server.close() }
    }

    @Test fun binauralSharesTuningSurvivesBackgroundAndKeepsFailedEarSilent() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val radio = (instrumentation.targetContext.applicationContext as KiwiApplication).radio
        await { radio.state.value.loaded }
        val original = radio.state.value.settings
        val device = UiDevice.getInstance(instrumentation)
        var added = 0
        ReceiverStub(0).use { a -> ReceiverStub(-1200, frequencyShiftHz = 1.27).use { b ->
            val urlA = a.server.url("/").toString()
            val urlB = b.server.url("/").toString()
            try {
                instrumentation.runOnMainSync {
                    radio.stop()
                    assertTrue(radio.saveReceiver(null, "Binaural A", urlA)); added++
                    assertTrue(radio.saveReceiver(null, "Binaural B", urlB)); added++
                    radio.selectReceiver(original.receivers.size)
                    radio.setMode(Mode.AM); radio.tune("950")
                    radio.setSound(SoundSettings(radioVolumePercent = 0, tones = RssiToneSettings(enabled = true, volumePercent = 0)))
                    radio.setKeepReceiverSeconds(600)
                    assertTrue(radio.configureBinaural(true, radio.state.value.settings.receivers.last().locationKey, BinauralControls()))
                    radio.play()
                }
                await { radio.state.value.binaural?.readyA == true && radio.state.value.binaural?.readyB == true && !radio.state.value.transitioning }
                assertNull(radio.state.value.retainedReceiver)
                assertEquals(a.server.url("/").toString(), radio.draftLog().receiverUrl)
                assertEquals(b.server.url("/").toString(), radio.draftLog(true).receiverUrl)
                assertNotNull(radio.draftLog(true).rssiDbm)
                rule.onNodeWithTag("audioPanel").performScrollTo().performClick()
                rule.onNodeWithTag("binauralSettings").performScrollTo().performClick()
                rule.onNodeWithTag("binauralDelay").performTextReplacement("25")
                rule.onNodeWithTag("binauralSwap").performScrollTo().performClick()
                rule.mainClock.advanceTimeBy(400)
                rule.waitForIdle()
                try { await { radio.state.value.settings.binauralControls == BinauralControls(25, true) } }
                catch (e: AssertionError) { throw AssertionError("Live controls: ${radio.state.value.settings.binauralControls}; ${radio.state.value.message}", e) }
                rule.onNodeWithTag("binauralAutomatic").performScrollTo().performClick()
                rule.waitForIdle()
                await { radio.state.value.binaural?.alignment?.mode == AlignmentMode.TRACKING }
                assertTrue(kotlin.math.abs(radio.state.value.binaural!!.alignment.matchMs!!) < 250)
                assertEquals(AlignmentMethod.ENVELOPE, radio.state.value.binaural!!.alignment.method)
                await { radio.state.value.binaural?.alignment?.frequencyOffsetHz != null }
                assertEquals(1.3, radio.state.value.binaural!!.alignment.frequencyOffsetHz!!, .3)
                rule.onNodeWithTag("binauralAlignment").assertTextContains("Tracking", substring = true)
                rule.onNodeWithTag("binauralAlignment").assertTextContains("envelope (coarse)", substring = true)
                rule.onNodeWithTag("matchBFrequency").assertIsNotEnabled() // AM must never be RF matched
                // Comparison/diagnostics must not retune either receiver.
                assertTrue(a.commands.filter { it.startsWith("SET mod=") }.all { it == radio.state.value.settings.tuning.command() })
                assertTrue(b.commands.filter { it.startsWith("SET mod=") }.all { it == radio.state.value.settings.tuning.command() })
                rule.onNodeWithText("Close").performClick()
                b.silence.set(true)
                await { radio.state.value.binaural?.alignment?.mode == AlignmentMode.HOLDING }
                assertNotNull(radio.state.value.binaural!!.alignment.matchMs)
                b.silence.set(false)
                await { radio.state.value.binaural?.alignment?.mode == AlignmentMode.TRACKING }
                instrumentation.runOnMainSync {
                    assertFalse(radio.setMode(Mode.IQ))
                    assertTrue(radio.setMode(Mode.USB)); radio.tune("960")
                }
                val command = radio.state.value.settings.tuning.command()
                await { a.commands.contains(command) && b.commands.contains(command) && !radio.state.value.transitioning }
                assertEquals(2, a.server.requestCount); assertEquals(2, b.server.requestCount)
                await { radio.state.value.binaural?.alignment?.mode == AlignmentMode.TRACKING }
                await { radio.state.value.binaural?.matchFrequencyReady == true }
                rule.onNodeWithTag("binauralSettings").performScrollTo().performClick()
                val aTuneCount = a.commands.count { it.startsWith("SET mod=") }
                rule.onNodeWithTag("matchBFrequency").performScrollTo().assertIsEnabled().performClick()
                await { (radio.state.value.binaural?.tuningB?.receiverTrimHundredthsHz ?: 0) > 0 }
                val usbTrim = radio.state.value.binaural!!.tuningB!!.receiverTrimHundredthsHz
                assertTrue("USB trim: $usbTrim", usbTrim in 124..129)
                assertFalse(radio.state.value.binaural!!.matchFrequencyReady)
                instrumentation.runOnMainSync { assertFalse(radio.matchBinauralFrequency()) }
                await { !radio.state.value.transitioning && radio.state.value.binaural?.alignment?.frequencyOffsetHz?.let { kotlin.math.abs(it) < .05 } == true }
                assertEquals(aTuneCount, a.commands.count { it.startsWith("SET mod=") })
                assertTrue(b.commands.contains(radio.state.value.settings.tuning.copy(receiverTrimHundredthsHz = usbTrim).command()))
                assertEquals(960000L, radio.state.value.settings.tuning.frequencyHz)
                assertEquals(usbTrim, radio.draftLog(true).receiverTrimHundredthsHz)
                assertEquals(0, radio.draftLog().receiverTrimHundredthsHz)
                assertNotNull(radio.draftLog(true).rssiDbm)
                val fineDelay = radio.state.value.binaural!!.alignment.matchMs
                rule.onNodeWithTag("zeroBinauralOffset").performScrollTo().performClick()
                await { radio.state.value.settings.binauralControls.delayMs == 0 }
                assertTrue(radio.state.value.settings.binauralControls.automatic)
                assertEquals(usbTrim, radio.state.value.binaural!!.tuningB!!.receiverTrimHundredthsHz)
                assertNotNull(fineDelay)
                assertNotNull(radio.state.value.binaural!!.alignment.matchMs)
                rule.onNodeWithTag("resetBTrim").performScrollTo().assertIsEnabled().performClick()
                await { radio.state.value.binaural?.tuningB?.receiverTrimHundredthsHz == 0 && !radio.state.value.transitioning }
                await { radio.state.value.binaural?.matchFrequencyReady == true }
                rule.onNodeWithTag("matchBFrequency").performScrollTo().performClick()
                await { (radio.state.value.binaural?.tuningB?.receiverTrimHundredthsHz ?: 0) > 0 }
                instrumentation.runOnMainSync { assertTrue(radio.setMode(Mode.LSB)) }
                await { radio.state.value.binaural?.tuningB?.receiverTrimHundredthsHz == 0 && radio.state.value.binaural?.matchFrequencyReady == true }
                rule.onNodeWithTag("matchBFrequency").performScrollTo().performClick()
                await { (radio.state.value.binaural?.tuningB?.receiverTrimHundredthsHz ?: 0) < 0 }
                val lsbTrim = radio.state.value.binaural!!.tuningB!!.receiverTrimHundredthsHz
                assertTrue("LSB trim: $lsbTrim", lsbTrim in -129..-124)
                await { !radio.state.value.transitioning && radio.state.value.binaural?.alignment?.frequencyOffsetHz?.let { kotlin.math.abs(it) < .05 } == true }
                assertTrue(b.commands.contains(radio.state.value.settings.tuning.copy(receiverTrimHundredthsHz = lsbTrim).command()))
                instrumentation.runOnMainSync { assertTrue(radio.tune("970")) }
                await { radio.state.value.binaural?.tuningB?.receiverTrimHundredthsHz == 0 && !radio.state.value.transitioning }
                rule.onNodeWithText("Close").performClick()
                rule.onNodeWithTag("tuned").performScrollTo().assertTextEquals("Tuned: 970.000 kHz")
                val baselineA = radio.state.value.metrics!!.playback!!
                val baselineB = radio.state.value.binaural!!.metricsB!!.playback!!
                // Keep this test unlocked for the following UI tests; the final background test owns screen-off.
                device.pressHome(); SystemClock.sleep(30_000)
                assertTrue(radio.state.value.running)
                assertEquals(baselineA.radioUnderruns, radio.state.value.metrics!!.playback!!.radioUnderruns)
                assertEquals(baselineB.radioUnderruns, radio.state.value.binaural!!.metricsB!!.playback!!.radioUnderruns)
                assertEquals(baselineA.deviceUnderruns, radio.state.value.metrics!!.playback!!.deviceUnderruns)
                // A batched transport burst may shed old audio but must not make an ear permanently fail.
                val beforeDrops = radio.state.value.binaural!!.metricsB!!.receiveQueueDrops
                b.burst()
                await { (radio.state.value.binaural?.metricsB?.receiveQueueDrops ?: 0) > beforeDrops }
                await { radio.state.value.binaural?.readyB == true }
                assertTrue(radio.state.value.running)
                assertNull(radio.state.value.binaural!!.errorB)
                assertEquals(2, b.server.requestCount)
                b.socket.get()!!.close(1000, "Test failure")
                await { radio.state.value.binaural?.errorB != null }
                assertTrue(radio.state.value.binaural!!.readyA)
                assertNull(radio.draftLog(true).rssiDbm)
                assertEquals(2, b.server.requestCount)
                instrumentation.runOnMainSync { radio.stop() }
                await { a.closed.get() }
            } finally {
                device.wakeUp(); device.executeShellCommand("wm dismiss-keyguard")
                instrumentation.runOnMainSync { radio.stop() }
                // Keep the synthetic programme muted until both producers have closed, even after assertion failure.
                await { (a.socket.get() == null || a.closed.get()) && (b.socket.get() == null || b.closed.get()) }
                instrumentation.runOnMainSync {
                    radio.configureBinaural(false, original.binauralReceiverUrl, original.binauralControls)
                    repeat(added) { radio.removeReceiver(radio.state.value.settings.receivers.lastIndex) }
                    radio.selectReceiver(original.selected)
                    radio.setMode(Mode.AM); radio.tune(formatKhz(original.tuning.frequencyHz)); radio.setMode(original.tuning.mode)
                    radio.setKeepReceiverSeconds(original.keepReceiverSeconds); radio.setSound(original.sound)
                }
            }
        } }
    }

    @Test fun transferRetainsAudioAndSwitchbackReusesConnectionUntilRetuning() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        assertFalse("Unlock phone first", context.getSystemService(KeyguardManager::class.java).isKeyguardLocked)
        val radio = (context.applicationContext as KiwiApplication).radio
        await { radio.state.value.loaded }
        val original = radio.state.value.settings
        var added = 0
        ReceiverStub().use { a -> ReceiverStub().use { b ->
            val urlA = a.server.url("/").toString()
            val urlB = b.server.url("/").toString()
            fun rapidRetunes(receiver: ReceiverStub) {
                repeat(20) { step ->
                    val before = receiver.commands.count { it.startsWith("SET mod=") }
                    val hz = 950000L + if (step < 10) step + 1 else 19 - step
                    instrumentation.runOnMainSync { assertTrue(radio.tune(formatKhz(hz))) }
                    val command = radio.state.value.settings.tuning.command()
                    await { receiver.commands.count { it.startsWith("SET mod=") } > before &&
                        receiver.commands.lastOrNull { it.startsWith("SET mod=") } == command }
                    assertEquals(2, receiver.server.requestCount)
                }
            }
            try {
                a.audio.set(false)
                instrumentation.runOnMainSync {
                    radio.stop()
                    assertTrue(radio.saveReceiver(null, "Handover A", urlA)); added++
                    assertTrue(radio.saveReceiver(null, "Handover B", urlB)); added++
                    radio.selectReceiver(original.receivers.size)
                    radio.setMode(Mode.AM); radio.tune("950")
                    radio.setKeepReceiverSeconds(60)
                    radio.setSound(SoundSettings(radioEnabled = true, tones = RssiToneSettings(enabled = true, volumePercent = 0)))
                    radio.play()
                }
                await { a.socket.get() != null }
                rapidRetunes(a) // Initial setup must reuse its socket before any PCM has arrived.
                a.audio.set(true)
                await { radio.state.value.status == "Playing" && !radio.state.value.transitioning }
                SystemClock.sleep(1000)
                val baseline = radio.state.value.metrics!!.playback!!.deviceUnderruns
                b.audio.set(false)
                instrumentation.runOnMainSync { radio.selectReceiver(original.receivers.size + 1) }
                await { b.socket.get() != null }
                SystemClock.sleep(400)
                assertEquals("Handover A", radio.state.value.audibleReceiver!!.name)
                assertEquals(urlA, radio.draftLog().receiverUrl)
                assertFalse(a.closed.get())
                assertTrue(radio.state.value.transitioning)
                rule.onNodeWithTag("status").assertTextEquals("Connecting…")
                rule.onNodeWithTag("tuned").assertTextEquals("Tuned: 950.000 kHz")
                rule.onNodeWithText("Listening:", substring = true).assertDoesNotExist()
                for (tag in listOf("status", "tuned")) {
                    val layouts = mutableListOf<TextLayoutResult>()
                    rule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                    assertEquals(1, layouts.single().lineCount)
                }
                val aCommands = a.commands.count { it.startsWith("SET mod=") }
                rapidRetunes(b) // During handover only the pending receiver follows the new tuning.
                assertEquals(aCommands, a.commands.count { it.startsWith("SET mod=") })
                assertFalse(a.closed.get())
                b.audio.set(true)
                await { radio.state.value.audibleReceiver?.name == "Handover B" }
                assertEquals("Handover A", radio.state.value.retainedReceiver!!.name)
                UiDevice.getInstance(instrumentation).pressHome()
                SystemClock.sleep(15_000)
                assertEquals(baseline, radio.state.value.metrics!!.playback!!.deviceUnderruns)
                instrumentation.runOnMainSync { radio.selectReceiver(original.receivers.size) }
                await { radio.state.value.audibleReceiver?.name == "Handover A" }
                assertEquals(2, a.server.requestCount)
                assertEquals(2, b.server.requestCount)
                assertFalse(b.closed.get())
                val beforeTune = radio.state.value.metrics!!.playback!!
                instrumentation.runOnMainSync { radio.tune("960") }
                assertTrue(radio.state.value.transitioning)
                await { b.closed.get() && radio.state.value.retainedReceiver == null && !radio.state.value.transitioning }
                assertEquals(beforeTune.radioUnderruns, radio.state.value.metrics!!.playback!!.radioUnderruns)
                assertEquals(beforeTune.deviceUnderruns, radio.state.value.metrics!!.playback!!.deviceUnderruns)
                assertTrue(radio.state.value.running)
                instrumentation.runOnMainSync { radio.stop() }
                await { a.closed.get() }
            } finally {
                instrumentation.runOnMainSync {
                    radio.stop()
                    repeat(added) { radio.removeReceiver(radio.state.value.settings.receivers.lastIndex) }
                    radio.selectReceiver(original.selected)
                    radio.setMode(Mode.AM); radio.tune(formatKhz(original.tuning.frequencyHz)); radio.setMode(original.tuning.mode)
                    radio.setKeepReceiverSeconds(original.keepReceiverSeconds)
                    radio.setSound(original.sound)
                }
            }
        } }
    }
    private fun await(condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 20000
        while (!condition() && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(25)
        assertTrue("Timed out", condition())
    }
}
