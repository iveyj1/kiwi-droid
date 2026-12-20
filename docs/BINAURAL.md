# Two-receiver binaural reception

## Controls

Open **Audio & diagnostics → Binaural reception**. A is the main receiver; choose a different B and enable **Two receivers**. Controls now update live, without Apply. Valid typed delay takes effect after 300 ms; Close commits a pending valid edit. Invalid entries leave the previous settings unchanged. Close the dialog and press Play if stopped; editing controls never starts stopped playback.

- Both receivers use the same frequency, demodulation mode and passband. Commands are sent independently, not sample-synchronously.
- A plays in the left ear, B in the right. **Swap ears** changes the routing, not receiver identities or log attribution.
- **A/B level** independently attenuate each ear, in addition to existing radio/tone gains and system volume.
- **Delay: +A / −B** holds A back for positive values and B for negative values, up to 2000 ms. Adjust in 1/10 ms steps or type a whole millisecond value.
- **Automatic alignment** is optional and defaults off for existing settings. It estimates programme delay and adds your **intentional offset** to that correction. A +50 ms offset deliberately delays A another 50 ms after alignment; a negative offset favors the opposite direction.
- Live **Acquiring / Tracking / Holding** status, the estimated match and current applied net delay appear in both the main status card and the dialog. Positive match means B is later, so A is delayed. Applied refers to rendered PCM; hardware/Bluetooth latency follows.
- **B−A audio shift** estimates the difference between recovered audio frequencies, in Hz. Positive means B is higher. It is diagnostic only; a dash means unavailable/unreliable, not zero. No receiver tuning or additional audio-frequency correction is applied.
- Same frequency does not necessarily mean the same station/programme at two locations. Holding retains the last correction; it does not freeze audio.
- SAS and IQ are excluded. Disable binaural mode before selecting a stereo reception mode.

Both streams remain connected. Previous-receiver retention is suspended (its saved preference is retained). Enabling/disabling binaural mode or changing the receiver pair closes the old connections before opening replacements; this is not a gapless handover. At most two sessions are open. Bandwidth is approximately twice mono playback (~172 MB/hour before overhead).

## Timing

There is one stereo AudioTrack and one output clock. Each receiver still has its own source clock, network delay, decoder, resampler and adaptive jitter buffer. Initial playback waits until both streams are buffered; initial delay-line warm-up also silences both ears, followed by a 20 ms fade. Thereafter history fills continuously. Small adjustments slew at up to 1 ms/second; changes over 5 ms crossfade read positions over 20 ms, without flushing the buffers. A larger delay waits for enough history rather than fading to empty samples. Automatic correction (±2 seconds) plus intentional offset (±2 seconds) can require up to four seconds of history per receiver. Level/swap/delay/automatic changes do not reconnect.

Clock tracking learns each stream's normal queue over five output seconds. A slow queue servo filters packet jitter and adjusts the streaming resampler without resetting its interpolation phase. Correction is bounded to ±500 ppm, with changes limited to 10 ppm/second. The dialog displays the corrections. Existing device-sized buffering and starvation adaptation are unchanged.

### Automatic programme comparison

The comparison tap is after each receiver's resampling/jitter buffer but **before volume, RSSI tones, alignment delay and ear swap**. It therefore does not chase its own correction or match the generated tones. Filtered audio is decimated to 2 kHz and held in five-second histories. A background worker performs FFT-based normalized cross-correlation of a one-second reference against candidate lags spanning ±2 seconds, approximately four times per second. Parabolic peak refinement gives sub-millisecond estimates; displayed precision is not a guarantee of absolute accuracy.

Normalization removes DC and reduces sensitivity to level differences; either polarity is accepted. Quiet audio is rejected. Tracking requires correlation at least 0.65, separation of at least 0.08 from competing peaks outside ±20 ms, and three consistent estimates for initial acquisition or recovery. Accepted small changes are smoothed; large jumps require confirmation. The FFT never runs on the AudioTrack thread or while holding the mixer lock.

#### Sideband-friendly envelope fallback

Waveform matching remains preferred and its thresholds are unchanged. When it fails, three smooth-edged analytic bands (100–260, 260–460 and 460–760 Hz within the existing filtered tap) provide phase-insensitive energy envelopes. Power is smoothed over 10 ms, log-compressed and sampled at 200 Hz. At least two bands must agree on delay; the best pair's normalized envelope score must reach 0.8, with a distinct peak. Quiet, nearly constant and ambiguous envelopes are rejected.

The fallback is labeled **envelope (coarse)** and requires five consistent estimates. It is less precise than waveform alignment. An envelope estimate within 15 ms of an existing fine waveform delay leaves that fine delay unchanged and reports **Holding · Envelope agrees; fine delay held**. Coarse-only tracking has a 5 ms deadband to avoid chasing envelope jitter. Larger confirmed changes can reacquire; a good waveform match can restore fine tracking.

#### Audio-frequency-offset diagnostic

At a credible measured or previously held delay, analytic cross-products B×conjugate(A) are tested for a coherent phase rotation in the ±10 Hz range. At least two bands must agree within 0.3 Hz and each must pass coherence/ambiguity checks. Coarse delay is locally refined for this diagnostic only; that refinement is not applied to playback. Weak, narrowband or out-of-range evidence yields a dash, and unavailable receivers clear the value rather than leaving an apparently live old number.

This estimates **recovered audio shift**, not RF carrier error: USB/LSB can change the RF sign interpretation, and filtering, sample-clock differences, fading or unrelated audio can confound it. Zero does not exclude a static phase difference. No BFO retuning or frequency-shift compensation is performed; existing sample-clock drift tracking is unchanged. Periodic spatial motion can therefore remain even when the delay is aligned.

Acquisition needs about five seconds of uninterrupted audio plus confirmation. Quiet, unrelated or repetitive audio causes Acquiring (before the first match) or Holding (after a match), with a reason. Dropouts retain the previous correction but discard comparison history. Receiver/tuning changes discard the old correction and reacquire. The intentional offset is preserved in either case. Manual mode remains available when correlation is unreliable.

This is **programme alignment**, not GPS timing, RF-phase coherence, or proof that both receivers hear the same station. Different receiver filtering, multipath and audio processing can limit the best achievable match. A 50 ms deliberate offset may be useful perceptually, but is not a universal neutral point.

Retunes reset both input queues and alignment warm-up; after a dropout a recovering input re-learns its clock reference. Recheck manual delay after either event when automatic alignment is off. AudioTrack/Bluetooth latency applies to both channels; synchronization between wireless earbuds belongs to the audio device. Android accessibility mono-audio settings or a mono route can defeat ear separation.

## Failures, RSSI and logging

A disconnected, stale or buffering ear is silent; the healthy receiver is never copied into it. A failed connection is not automatically reopened. Use Stop/Play to retry. If both fail, playback stops and releases its resources. Startup timeout can leave the healthy ear playing alone with an explicit error for the failed ear.

The main RSSI is labeled A; B has a separate reading/status. Each receiver has its own RSSI tone synthesizer, routed and delayed with that receiver's audio. Receiver-audio mute still leaves both RSSI streams and tones available. Audio focus and Stop apply to the shared output and both sessions.

**Log A / Log B** record the appropriate receiver, location, shared tuning and fresh RSSI. A retains its existing ten-second RSSI range; B captures only the current reading (range fields blank). Neither copies the other receiver's RSSI on failure. MW ranking on the main screen and MW-list log actions continue to use A; Log B's station candidates use B's saved location.

## Validation

Core tests exercise ear isolation, positive/negative delay, warm-up/reset, gap-free delay changes, gain/swap, failed-ear silence, unexpected stereo rejection, bounded clock correction under simulated ±150 ppm drift and packet jitter, resampler phase continuity, shared tuning, bounded session ownership and startup timeout. Correlation tests cover positive/negative/boundary/fractional lags, gain/polarity/DC/noise differences, ambiguity rejection, confirmation/hold and obsolete-worker-result rejection. Android tests use loopback receivers, never live receiver slots. A known delayed synthetic programme with a +1.3 Hz audio shift is muted at output while verifying envelope acquisition, the signed frequency diagnostic, quiet-audio hold, recovery, live controls, unchanged tuning commands, retuning and background operation. Core tests also cover negative frequency shifts, loss of a third comparison band, out-of-range/quiet/unrelated/carrier-only rejection, and preservation of a good fine delay. These tests do not establish subjective binaural listening quality or long-duration Bluetooth synchronization.
