package org.kiwidroid.app

import androidx.compose.foundation.layout.*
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
    onApply: (Boolean, String?, BinauralControls) -> String?) {
    var enabled by rememberSaveable { mutableStateOf(initial.binauralEnabled) }
    val others = initial.receivers.filter { it.baseUrl != initial.receiver.baseUrl }
    var receiver by rememberSaveable { mutableStateOf(initial.binauralReceiverUrl?.takeIf { url -> others.any { it.locationKey == url } }
        ?: others.firstOrNull()?.locationKey) }
    var delay by rememberSaveable { mutableStateOf(initial.binauralControls.delayMs.toString()) }
    var swap by rememberSaveable { mutableStateOf(initial.binauralControls.swap) }
    var volumeA by rememberSaveable { mutableStateOf(initial.binauralControls.volumeA.toFloat()) }
    var volumeB by rememberSaveable { mutableStateOf(initial.binauralControls.volumeB.toFloat()) }
    var error by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Binaural reception") }, text = {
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
            Text("Manual alignment · clock drift tracking", style = MaterialTheme.typography.labelMedium)
            ReplacementTextField(delay, { delay = it }, label = { Text("Delay: +A / −B (ms)") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("binauralDelay"))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                listOf(-10, -1, 1, 10).forEach { step -> TextButton(onClick = {
                    delay = ((delay.toIntOrNull() ?: 0) + step).coerceIn(-2000, 2000).toString()
                }) { Text(if (step > 0) "+$step" else "$step") } }
            }
            Text("−2000…2000 ms. Apply after adjusting; recheck after tuning or dropouts.", style = MaterialTheme.typography.bodySmall)
            SoundSwitch("Swap ears (normally A left, B right)", swap, tag = "binauralSwap") { swap = it }
            Text("A level: ${volumeA.toInt()}%")
            Slider(volumeA, { volumeA = it }, valueRange = 0f..100f, modifier = Modifier.testTag("binauralVolumeA"))
            Text("B level: ${volumeB.toInt()}%")
            Slider(volumeB, { volumeB = it }, valueRange = 0f..100f, modifier = Modifier.testTag("binauralVolumeB"))
            playback?.let { Text(String.format(Locale.ROOT, "Clock correction A %+.0f / B %+.0f ppm", it.correctionA, it.correctionB),
                style = MaterialTheme.typography.bodySmall) }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("binauralError")) }
            InfoButton("Binaural reception", "Two mono receivers use the same frequency, mode and passband. A goes left, B right; swap changes ears, not receiver identities. SAS/IQ are excluded. Each ear has its own RSSI tones and level; system mono-audio accessibility settings can defeat ear separation.\n\nPositive delay holds A back; negative delay holds B back. Start both together after buffering. Adjust using recognizable common programme audio. Changing delay briefly mutes both ears while the delay line refills. Clock tracking gently corrects sustained sample-rate differences (bounded to ±500 ppm); it does not find or guarantee programme synchronization. Check alignment again after tuning, buffering recovery or receiver changes. Automatic correlation/GPS alignment is not implemented.\n\nTwo streams occupy two slots and consume twice the mono data. Previous-receiver retention is suspended. Enabling/disabling this mode or replacing a receiver restarts the connections. A failed ear stays silent; it is not replaced by the other receiver. Stop/Play retries. Bluetooth output latency affects both ears; synchronization between the earbuds is handled by the audio device.\n\nLog A and Log B preserve receiver attribution. B logs capture the current RSSI without an extrema history.", tag = "binauralHelp")
        }
    }, confirmButton = {
        TextButton(onClick = {
            error = try {
                val ms = requireNotNull(delay.trim().replace('−', '-').toIntOrNull()) { "Delay must be a whole number of milliseconds" }
                onApply(enabled, receiver, BinauralControls(ms, swap, volumeA.toInt(), volumeB.toInt()))
            } catch (e: IllegalArgumentException) { e.message }
        }, modifier = Modifier.testTag("binauralApply")) { Text("Apply") }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } })
}

internal fun earStatus(name: String, metrics: SessionMetrics?, ready: Boolean, failure: String?): String =
    "$name: " + (failure ?: if (!ready) "buffering" else metrics?.rssiDbm?.let {
        String.format(Locale.ROOT, "%.1f dBm%s", it, if (metrics.stale) " (stale)" else "")
    } ?: "—")
