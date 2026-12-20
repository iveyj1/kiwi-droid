package org.kiwidroid.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.util.Locale
import org.kiwidroid.core.*

@Composable
internal fun BinauralEditor(initial: Settings, playback: BinauralPlayback?, onDismiss: () -> Unit,
    onFrequencyMatch: (Boolean) -> Unit, onApply: (Boolean, String?, BinauralControls) -> String?) {
    var enabled by rememberSaveable { mutableStateOf(initial.binauralEnabled) }
    val others = initial.receivers.filter { it.baseUrl != initial.receiver.baseUrl }
    var receiver by rememberSaveable { mutableStateOf(initial.binauralReceiverUrl?.takeIf { url -> others.any { it.locationKey == url } }
        ?: others.firstOrNull()?.locationKey) }
    var delay by rememberSaveable { mutableStateOf(initial.binauralControls.delayMs.toString()) }
    var swap by rememberSaveable { mutableStateOf(initial.binauralControls.swap) }
    var automatic by rememberSaveable { mutableStateOf(initial.binauralControls.automatic) }
    var volumeA by rememberSaveable { mutableStateOf(initial.binauralControls.volumeA.toFloat()) }
    var volumeB by rememberSaveable { mutableStateOf(initial.binauralControls.volumeB.toFloat()) }
    var error by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    fun applySettings() {
        error = try {
            val ms = requireNotNull(delay.trim().replace('−', '-').toIntOrNull()) { "Delay must be a whole number of milliseconds" }
            onApply(enabled, receiver, BinauralControls(ms, swap, volumeA.toInt(), volumeB.toInt(), automatic))
        } catch (e: IllegalArgumentException) { e.message }
    }
    val applyLatest by rememberUpdatedState<() -> Unit>({ applySettings() })
    LaunchedEffect(enabled, receiver, swap, automatic, volumeA.toInt(), volumeB.toInt()) { applyLatest() }
    LaunchedEffect(delay) { kotlinx.coroutines.delay(300); applyLatest() }

    AlertDialog(onDismissRequest = { applyLatest(); onDismiss() }, title = { Text("Binaural reception") }, text = {
        Column(Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SoundSwitch("Two receivers", enabled, tag = "binauralEnabled") { enabled = it }
            Text("A: ${initial.receiver.name}")
            Box {
                OutlinedButton(onClick = { menu = true }, modifier = Modifier.testTag("binauralReceiver")) {
                    Text("B: ${others.find { it.locationKey == receiver }?.name ?: "Add another receiver in Servers"} ▾")
                }
                DropdownMenu(menu, { menu = false }) {
                    others.forEach { r -> DropdownMenuItem(text = { Text(r.name) }, onClick = { receiver = r.locationKey; menu = false }) }
                }
            }
            SoundSwitch("Automatic alignment", automatic, tag = "binauralAutomatic") { automatic = it }
            Text(alignmentReadout(playback?.alignment, automatic, delay.toIntOrNull() ?: 0, playback?.tuningB?.receiverTrimHundredthsHz ?: 0),
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("binauralAlignment"))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(onClick = { onFrequencyMatch(false) }, enabled = playback?.matchFrequencyReady == true,
                    modifier = Modifier.weight(1f).testTag("matchBFrequency")) { Text("Match B frequency") }
                OutlinedButton(onClick = { onFrequencyMatch(true) }, enabled = (playback?.tuningB?.receiverTrimHundredthsHz ?: 0) != 0,
                    modifier = Modifier.weight(1f).testTag("resetBTrim")) { Text("Reset trim") }
            }
            Text(playback?.frequencyMatchStatus ?: "Start both receivers in USB/LSB to match frequency",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("frequencyMatchStatus"))
            playback?.frequencyMatchMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            ReplacementTextField(delay, { delay = it }, label = { Text(if (automatic) "Intentional offset (+A / −B ms)" else "Delay: +A / −B (ms)") },
                singleLine = true, modifier = Modifier.fillMaxWidth().testTag("binauralDelay"))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.SpaceEvenly) {
                listOf(-10, -1, 0, 1, 10).forEach { step -> TextButton(onClick = {
                    delay = if (step == 0) "0" else ((delay.replace('−', '-').toIntOrNull() ?: 0) + step).coerceIn(-2000, 2000).toString()
                    applyLatest()
                }, modifier = Modifier.widthIn(min = 48.dp).testTag(if (step == 0) "zeroBinauralOffset" else "offsetStep$step"),
                    contentPadding = PaddingValues(4.dp)) { Text(if (step > 0) "+$step" else "$step") } }
            }
            Text("−2000…2000 ms · changes apply automatically", style = MaterialTheme.typography.bodySmall)
            SoundSwitch("Swap ears (normally A left, B right)", swap, tag = "binauralSwap") { swap = it }
            Text("A level: ${volumeA.toInt()}%")
            Slider(volumeA, { volumeA = it }, valueRange = 0f..100f, modifier = Modifier.testTag("binauralVolumeA"))
            Text("B level: ${volumeB.toInt()}%")
            Slider(volumeB, { volumeB = it }, valueRange = 0f..100f, modifier = Modifier.testTag("binauralVolumeB"))
            playback?.let { Text(String.format(Locale.ROOT, "Clock correction A %+.0f / B %+.0f ppm", it.correctionA, it.correctionB),
                style = MaterialTheme.typography.bodySmall) }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("binauralError")) }
            InfoButton("Binaural reception", "A goes left, B right; swap changes ears, not receiver identities. SAS/IQ are excluded. Each ear has its own RSSI tones and level; system mono-audio settings can defeat separation.\n\nAutomatic alignment compares filtered programme audio before volumes, tones and delay. It needs about five seconds of uninterrupted audio, searches ±2 seconds and updates about four times per second. Acquiring waits for stable matches; Tracking adjusts; Holding retains the last correction when audio is quiet, unrelated or ambiguous. Waveform matching remains preferred. If it fails, agreement of energy envelopes in at least two frequency bands can provide a coarser match. Envelope estimates need five confirmations; when they agree within 15 ms with an existing fine waveform delay, that fine delay is held instead of chased.\n\nThe B−A audio-shift diagnostic searches ±10 Hz and requires coherent agreement in two bands. Positive means B’s recovered audio frequencies are higher. It does not prove an RF carrier error (USB/LSB can invert the RF interpretation), and it does not automatically change tuning. Match B frequency is an explicit one-shot RF correction, USB/LSB only: it raises B's tuning for a positive USB audio shift and lowers it in LSB. Five spaced measurements spanning at least three seconds must agree within 0.04 Hz; their average sets a correction in 0.01 Hz increments, with a ±10 Hz total limit. Finer steps and displayed digits do not guarantee 0.01 Hz accuracy. After a change, comparison waits for settled audio and a fresh history before another match. Reset trim restores the shared frequency. Trim clears on Stop, receiver, frequency, mode or active-passband changes; it is not a saved calibration. AM/SAM are excluded. The common frequency display remains nominal; B RF trim and Log B record the actual offset. A dash means the current estimate is unreliable or unavailable, not zero. Match quality is similarity, not proof of the same programme. No GPS or RF-phase coherence is claimed.\n\nPositive match means B is later, so A is delayed. The intentional offset is added to that correction: +50 ms delays A another 50 ms; −50 ms favors the opposite direction. In manual mode the field is the entire delay. Applied shows the current net delay (positive A, negative B). Small adjustments slew, larger ones crossfade without clearing history. Changes wait for sufficient history rather than fading to empty data. Switching auto/manual may change the delay.\n\nReceiver/tuning changes reacquire from scratch; dropouts hold the last correction while collecting fresh audio. Clock tracking independently corrects sustained rate differences (±500 ppm).\n\nControls update immediately; typed delay updates after 300 ms of valid input. Closing commits a valid pending delay; invalid values leave the last setting unchanged. Two streams occupy two slots; retention is suspended. Enabling/disabling dual mode or replacing a receiver restarts connections. Failed ears stay silent; Stop/Play retries. Log A/B preserve receiver attribution; B has no RSSI extrema history.", tag = "binauralHelp")
        }
    }, confirmButton = { TextButton(onClick = { applyLatest(); onDismiss() }) { Text("Close") } })
}

internal fun alignmentReadout(status: AlignmentStatus?, automatic: Boolean, intentionalMs: Int, trimHundredthsHz: Int = 0): String {
    val state = if (!automatic) "Manual" else when (status?.mode) {
        AlignmentMode.TRACKING -> "Tracking"
        AlignmentMode.HOLDING -> "Holding"
        else -> "Acquiring"
    }
    val match = if (!automatic) "" else status?.matchMs?.let {
        String.format(Locale.ROOT, " · %s behind by %.1f ms", if (it >= 0) "B" else "A", kotlin.math.abs(it))
    } ?: " · awaiting match"
    val reason = status?.reason?.takeIf { automatic && it.isNotBlank() }?.let { " · $it" }.orEmpty()
    val method = if (automatic && status?.matchMs != null && status.method == AlignmentMethod.ENVELOPE) " · envelope (coarse)" else ""
    val diagnostic = if (automatic) "\nB−A audio shift: " + (status?.frequencyOffsetHz?.let {
        String.format(Locale.ROOT, "%+.2f Hz (estimate)", if (kotlin.math.abs(it) < .005) 0.0 else it)
    } ?: "—") else ""
    val applied = status?.let { String.format(Locale.ROOT, "%+.1f ms", it.appliedMs) } ?: "—"
    return "$state$match$method$reason\n" + String.format(Locale.ROOT, "Applied %s · offset %+d ms", applied, intentionalMs) + diagnostic + "\nB RF trim: ${formatReceiverTrim(trimHundredthsHz)}"
}

internal fun earStatus(name: String, metrics: SessionMetrics?, ready: Boolean, failure: String?): String =
    "$name: " + (failure ?: if (!ready) "buffering" else metrics?.rssiDbm?.let {
        String.format(Locale.ROOT, "%.1f dBm%s", it, if (metrics.stale) " (stale)" else "")
    } ?: "—")
