# Two-receiver binaural reception

## Controls

Open **Audio & diagnostics → Binaural reception**. A is the main receiver; choose a different B, enable **Two receivers**, and **Apply**. Close the dialog and press Play if stopped. Apply changes settings without closing the dialog or starting stopped playback.

- Both receivers use the same frequency, demodulation mode and passband. Commands are sent independently, not sample-synchronously.
- A plays in the left ear, B in the right. **Swap ears** changes the routing, not receiver identities or log attribution.
- **A/B level** independently attenuate each ear, in addition to existing radio/tone gains and system volume.
- **Delay: +A / −B** holds A back for positive values and B for negative values, up to 2000 ms. Adjust in 1/10 ms steps or type a whole millisecond value, then Apply.
- Use recognizable common programme audio to adjust alignment. Same frequency does not necessarily mean the same station/programme at two locations.
- SAS and IQ are excluded. Disable binaural mode before selecting a stereo reception mode.

Both streams remain connected. Previous-receiver retention is suspended (its saved preference is retained). Enabling/disabling binaural mode or changing the receiver pair closes the old connections before opening replacements; this is not a gapless handover. At most two sessions are open. Bandwidth is approximately twice mono playback (~172 MB/hour before overhead).

## Timing

There is one stereo AudioTrack and one output clock. Each receiver still has its own source clock, network delay, decoder, resampler and adaptive jitter buffer. Initial playback waits until both streams are buffered; delay-line warm-up also silences both ears, followed by a 20 ms fade. Changing manual delay flushes/warm-ups the delay lines rather than replaying stale buffered content. Ordinary level/swap changes do not reconnect.

Clock tracking learns each stream's normal queue over five output seconds. A slow queue servo filters packet jitter and adjusts the streaming resampler without resetting its interpolation phase. Correction is bounded to ±500 ppm, with changes limited to 10 ppm/second. The dialog displays the corrections. Existing device-sized buffering and starvation adaptation are unchanged.

This is **manual programme alignment with best-effort clock-drift compensation**, not automatic synchronization, RF-phase coherence, or a guarantee against every long-term network delay change. It has no audio correlation, GPS alignment, or automatic Lock/Hold states. Those remain possible follow-up work.

Retunes reset both input queues and alignment warm-up; after a dropout a recovering input re-learns its clock reference. Recheck manual delay after either event. AudioTrack/Bluetooth latency applies to both channels; synchronization between wireless earbuds belongs to the audio device. Android accessibility mono-audio settings or a mono route can defeat ear separation.

## Failures, RSSI and logging

A disconnected, stale or buffering ear is silent; the healthy receiver is never copied into it. A failed connection is not automatically reopened. Use Stop/Play to retry. If both fail, playback stops and releases its resources. Startup timeout can leave the healthy ear playing alone with an explicit error for the failed ear.

The main RSSI is labeled A; B has a separate reading/status. Each receiver has its own RSSI tone synthesizer, routed and delayed with that receiver's audio. Receiver-audio mute still leaves both RSSI streams and tones available. Audio focus and Stop apply to the shared output and both sessions.

**Log A / Log B** record the appropriate receiver, location, shared tuning and fresh RSSI. A retains its existing ten-second RSSI range; B captures only the current reading (range fields blank). Neither copies the other receiver's RSSI on failure. MW ranking on the main screen and MW-list log actions continue to use A; Log B's station candidates use B's saved location.

## Validation

Core tests exercise ear isolation, positive/negative delay, warm-up/reset, gain/swap, failed-ear silence, unexpected stereo rejection, bounded clock correction under simulated ±150 ppm drift and packet jitter, resampler phase continuity, shared tuning, bounded session ownership and startup timeout. Android tests use silent loopback receivers, never live receiver slots. These tests do not establish subjective binaural listening quality or long-duration Bluetooth synchronization.
