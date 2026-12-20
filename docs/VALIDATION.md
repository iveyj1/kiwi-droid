# Validation record

## 0.11.3 — conserve receiver slots during pending retunes

- Frequency/mode/passband changes now update a pending single-receiver connection instead of cancelling/reopening it. The previous audible receiver remains unchanged during handover; actual receiver replacement still cancels and joins the old candidate. Busy/failure fallback messages identify the failed receiver and the receiver continuing playback. Real receiver capacity contention remains possible; no automatic retries were introduced.
- All 173 JVM tests passed (148 core, 25 app), plus lint and APK/test-APK builds. Regression coverage includes rapid startup/handover tuning, stable connection counts while idle, and explicit fallback error attribution.
- Installed 0.11.3 over wireless ADB on Pixel 8 Pro / Android 17. All 13 phone tests passed in the final complete run. Loopback tests hold audio during initial setup and during handover, send 20 up/down retunes in each phase, and verify exactly one `/VER` request and one WebSocket per receiver. The previous source receives no handover retunes. No live receiver slots were used; settings and logs were preserved.
- The first run passed the new slot-reuse test but failed the existing binaural initial-delay bound (`abs(matchMs) < 250`). The unchanged test passed in the final full rerun; its timing variability remains a test caveat, not proof of a product regression or a diagnosed cause.
- Background test again passed 60 seconds behind Home plus 60 seconds screen-off: zero radio/device underruns and dropped PCM, 520 ms adaptive target and 420 ms native buffer on that route. Logs: `/tmp/kiwi-slot-reuse-finalcheck.log`, `/tmp/kiwi-slot-reuse-finalphone.log`.
- Public APK copy remains blocked by unavailable `/mnt/main/public`.

## 0.11.2 — recoverable audio receive-queue overflow

- User reported sticky audio loss with `Receive queue overflow; reconnect`, apparently worse approaching screen lock or while locked. The confirmed code path closed the session whenever its 64-event transport inbox filled; the cause of the reported screen-lock correlation has not been established.
- Replaced that inbox with a bounded, ordered queue which evicts only the oldest audio packet under pressure. Control/authentication events are preserved in order; control-only overflow remains fatal. Socket closure, malformed data and timeouts retain their existing error behavior. No automatic reconnection or receiver-slot increase was added.
- Timer/health/keepalive work takes priority over an already-ready receive backlog. Added separate per-receiver receive-queue drop counters under Audio & diagnostics. Existing device-sized jitter/native buffers and power locks are unchanged.
- All 171 JVM tests passed (146 core, 25 app), with lint and APK/test-APK builds. New coverage includes bounded 10,000-packet bursts, control preservation, cancellation/error delivery, and a real loopback WebSocket with deliberately stalled decoding: packets drop, then audio/RSSI and tuning recover on the same socket.
- Installed over wireless ADB on Pixel 8 Pro / Android 17. After the initial secure-keyguard obstruction, all 13 phone tests passed in one complete run. The dual-receiver test deliberately sends a 4,096-packet burst: B reports receive-queue drops, remains connected and ready, and does not reconnect. Synthetic programme output is muted; no live receiver slots are used.
- The background test passed 60 seconds behind Home plus 60 seconds screen-off with zero radio/device underruns and dropped PCM. Adaptive target was 460 ms, native buffer 360 ms on this route; runtime was non-debuggable. These checks verify overflow recovery and short screen-off operation, not the cause of the user's longer-running cutouts or a universal Bluetooth guarantee.
- Final phone log: `/tmp/kiwi-receive-recovery-finalphone.log`. Settings/logs were preserved. Public APK copy remains blocked by unavailable `/mnt/main/public`.

## 0.11.1 — fine B frequency matching and compact controls

- Build/lint and all 165 JVM tests passed (140 core, 25 app). Coverage includes signed USB/LSB correction, exact 0.01 Hz wire formatting, five spaced estimates over ≥3 seconds, ≤0.04 Hz spread, stale/invalid/rapidly repeated evidence, range limits, request context, effective-command settling, and exact log/CSV trim with legacy migration.
- Installed on Pixel 8 Pro / Android 17 over wireless ADB. All 13 phone tests passed across runs: 12 feature/UI/audio tests passed together; the background test passed on an isolated rerun. An earlier run lost the Compose hierarchy during a UI action; a later background run unexpectedly reported Stopped. Neither reproduced in the targeted reruns; these were not a single clean full-suite result.
- Muted loopback receivers model a delayed programme and a +1.27 Hz B audio shift, responding to actual RF commands. Tests verify fractional USB/LSB correction, residual below 0.05 Hz on this fixture, no unsolicited/A tuning commands, fresh remeasurement, exact B log attribution, reset, clearing on mode/frequency changes, offset-zero preserving automatic alignment and RF trim, background playback and failed-ear isolation.
- Three favorite shortcuts plus More are tested for single-row geometry at 320 dp with normal/double font size, direct activation and overflow selection. MW directory access remains available outside the MW band; only the channel preview is band-dependent. Binaural reception now sits beside MW stations directly below Play/Stop.
- Background rerun: 60 seconds behind Home plus 60 seconds screen-off, zero radio/device underruns or dropped PCM; 380 ms adaptive target and 280 ms native buffer on that route. This is not a universal Bluetooth or synchronization claim.
- Automated tests used loopback receivers only and preserved settings/logs. Finer correction increments and displayed digits do not establish hundredth-Hz accuracy on real programmes; real-receiver listening remains required.
- Public APK copy failed because `/mnt/main/public` was unavailable. Local APK and phone installation are current.

## 0.10.0 — sideband-friendly comparison and frequency diagnostic

- Build/lint and all 156 JVM tests passed (133 core, 23 app). New coverage includes positive/negative audio shifts, envelope acquisition, limited-band reception, zero-shift waveform preference, rejection of quiet/unrelated/carrier-only/out-of-range evidence, and preservation of an agreeing fine waveform delay.
- All 12 phone tests passed over wireless ADB on Pixel 8 Pro / Android 17. The binaural test uses a known delayed synthetic multi-tone programme with B shifted +1.3 Hz, muted at the output. It verifies envelope acquisition, the signed diagnostic within 0.3 Hz, no unsolicited tuning commands, quiet-audio hold/recovery, retuning, separate logging and failed-ear isolation.
- The comparison remained active during 30 seconds Home with no radio/device underrun growth. Final ordinary Home/screen-off playback recorded zero radio/device underruns and zero dropped audio (520 ms target, 420 ms native buffer on this route).
- An initial phone run lost its Compose hierarchy; the targeted test and final complete suite passed after returning the phone to Home. No live receiver slots used; settings/logs preserved.
- User reports good AM alignment and weaker USB/LSB acquisition on 0.9.0. Improvement with real receivers, accuracy of inferred frequency mismatch and subjective spatial effects still need listening checks. The displayed Hz value is audio-only evidence, not proof of RF carrier error; no frequency correction is applied.


## 0.9.0 — automatic programme alignment and live controls

- Build/lint and all 150 JVM tests passed (128 core, 22 app). Correlation coverage includes both lag signs, ±2 second boundaries, fractional estimates, gain/polarity/DC/noise, quiet/unrelated/repetitive rejection, confirmation/hold, retune generations, and gap-free offset changes.
- All 12 phone tests passed over wireless ADB on Pixel 8 Pro / Android 17. Loopback-only synthetic programme audio was muted at the output. The binaural test verifies live delay/ear swap without Apply, automatic acquisition, Holding during B silence, recovery, reacquisition after shared retuning, separate log attribution and B failure isolation.
- Automatic comparison remained active during 30 seconds Home with no radio/device underrun growth. The final ordinary Home/screen-off check recorded zero radio/device underruns and zero discarded audio (460 ms target, 360 ms native buffer on this route).
- Initial layout-test attempts lost their Compose hierarchy; rerunning after waking the phone and returning Home passed. Live-control UI tests explicitly advance Compose's test clock for debounced effects. No user settings or logs were discarded.
- Real-receiver matching quality, multipath behavior, and long-duration Bluetooth listening remain manual validation; no GPS or RF-phase-coherence claim.


## 0.8.0 — binaural reception

- Build/lint and 143 JVM tests passed (123 core, 20 app). Core coverage includes routing, delay-line warm-up, silence on failure, shared tuning, bounded two-session ownership, clock tracking and resampler phase continuity.
- The targeted binaural phone test passed on a development build over wireless ADB: two silent loopback receivers, Apply delay/ear swap, matching tuning commands, log A/B attribution, 15 seconds Home plus 15 seconds screen-off without underrun growth, B failure leaving A alive, and Stop cleanup.
- Final full phone suite: all 12 tests passed over wireless ADB on Pixel 8 Pro / Android 17. The binaural test uses 30 seconds Home so the existing final background test remains responsible for locking the screen. The final background check recorded zero radio/device underruns and zero dropped audio (520 ms target, 420 ms native buffer on this route).
- Existing phone tests temporarily disable binaural mode and restore/persist its original preferences, allowing their SAS/IQ checks without losing user settings.
- Automatic correlation/GPS alignment and subjective real-receiver/long-duration Bluetooth synchronization are not claimed. See [BINAURAL.md](BINAURAL.md).


## 0.7.4 — single-line tuning/status during switching

- Tuned and status text are constrained to one line; handover says Connecting… and no longer inserts an extra Listening row. Audio handover and RSSI/log attribution are unchanged.
- Build/lint, 134 JVM tests and all 11 phone tests passed. Installed/tested over wireless ADB on Pixel 8 Pro; existing settings/logs preserved.
- Silent two-receiver handover test now verifies Connecting… and Tuned each have exactly one rendered text line while the old receiver remains audible.


## 0.7.3 — compact entry actions

- Station actions moved into a top-right menu; log Tune moved to the top right and tapping the data still edits. Removed both entry action footers, retaining 48 dp action targets and aligned data columns.
- Build/lint, 134 JVM tests and all 11 phone tests passed. Alignment now also covers 224/272 dp data widths (allowing for the action rail) at 100/160/200% font sizes.
- Device tests exercise station-menu log/create/edit, favorite/unfavorite and hide/restore. Silent background test again recorded zero radio/device underruns or dropped audio.


## 0.7.2 — compact GUI and aligned station/log data

- `./tools/check.sh :app:assembleDebugAndroidTest`: passed; 115 core and 19 app JVM tests, lint and APK build.
- `./tools/test-phone.sh`: all 11 tests passed on Pixel 8 Pro, Android 17. Loopback/silent receivers only; settings and existing logs preserved.
- Column geometry verified at 320/360 dp and 100/160/200% font sizes: all three rows share identical column left/right edges. Long content wraps rather than shifting later columns.
- Snapshot codec/CSV tests cover new power-period/path fields and old logs with missing fields. Presentation tests cover confidence, UTC, frequency, RSSI, and blank historical values.
- Device inspection confirmed main-screen and logbook alignment; older records retain their original data without inventing historical power/path values.
- Silent foreground and Home/screen-off playback checks: zero radio/device underruns and zero dropped audio. No subjective live-receiver audio claim.


## Initial build — 2026-09-27

- `./tools/check.sh`: passed; 17 core tests and 3 Android settings unit tests.
- `:app:assembleDebugAndroidTest`: passed.
- `:app:connectedDebugAndroidTest`: one test passed on Pixel 3 XL, Android 12 / API 31.
- Debug APK reinstalled and launched after the instrumentation runner removed its installation; confirmed process running and inspected the screen.
- Android lint: zero errors, 11 warnings (dependency upgrades, missing application icon, and explicit Android 12 data-extraction rules still to add).
- No live receiver contacted as part of these checks. Audible playback is not yet claimed as validated.

## Covered automatically

- Mixed-endian PCM extremes, unsigned sequence/S-meter values, RSSI conversion, malformed/unsupported audio rejection.
- All six authentication/sample-rate/audio-rate arrival orderings; setup waits for successful authentication.
- Integer `/VER` timestamp precision above JavaScript's exact-integer range; chunked HTTP bootstrap.
- Mock HTTP/WebSocket session, binary/text MSG, initial commands, audio delivery, retuning, cancellation and sink closure.
- Receiver-busy errors, HTTP redirect refusal, cancellation during bootstrap.
- Sequence gaps, backwards/duplicate packets, 32-bit wraparound.
- Locale-independent integer-Hz tuning and CW offset, receiver URL restrictions.
- Streaming resampler packet continuity and bounded PCM queue behavior.
- Settings round trip and validation.
- Phone UI: frequency entry, steps, mode selection, activity recreation, invalid input, stopped RSSI.

## Background playback — 0.2.0

- User reported the initial build working with a live receiver.
- Added a non-exported `mediaPlayback` foreground service, active MediaSession, and notification/lock-screen Stop control. Playback no longer belongs to the Activity/ViewModel lifecycle.
- Holds CPU and Wi-Fi locks while active; releases them on stop/error/service destruction. Audio focus and route-unplug still stop listening. No sticky restart/autoplay.
- `./tools/test-phone.sh`: UI smoke test and screen-off service test both passed on Pixel 3 XL / Android 12. Installs with `adb install -r` rather than letting Gradle uninstall user settings.
- Screen-off test used a silent loopback Kiwi server and real AudioTrack. Streaming remained live for 33 seconds after Home + screen off; both initial and periodic keepalives arrived, RSSI was not stale, and there was only one SND connection.
- Notification Stop cleared metrics, removed the notification, and closed the socket. Post-test `dumpsys` confirmed no running app service and release of `KiwiDroid:Playback` wake lock.
- Both tests restore original controls. A PIN lock blocks subsequent UI automation; the script runs the UI test first and the screen-off test last. The phone must be unlocked before starting it.
- Still needs extended live Wi-Fi/cellular background testing and checks on Android 13+ (including MediaSession notification exemption and Android 15+ audio-focus/foreground-service policy).

## Audible RSSI — 0.3.0

- Added independent receiver-audio and RSSI-beep switches, musical pitch mapping, a configurable sound editor, and backward-compatible sound settings persistence.
- Default is chromatic notes, +10 dB/octave, C3 at −110 dBm through C7 at −70 dBm. Configurable mapping points/scales/root, sine/triangle waves, gains, beep length/period/fade, RSSI smoothing and note hysteresis.
- Receiver audio mute is local; RSSI still arrives on the same SND connection. One clocked AudioTrack mixes radio PCM and tones. Stale readings silence tones within two seconds plus the output buffer.
- `./tools/check.sh`: 29 core tests and 5 settings tests passed, APK built, lint no errors.
- `./tools/test-phone.sh`: both tests passed on Pixel 3 XL / Android 12. UI checks exercised mute/beep switches, invalid/valid mapping edits, Save, and activity recreation. Screen-off test enabled tones at zero gain with receiver audio muted, exercised sound toggles without reconnecting, confirmed fresh RSSI and keepalives after 33 seconds, then stopped via the notification.
- Post-test service absent and playback wake lock released. Tests restored original controls/sound settings.
- No real receiver contacted and no audible test tones played. Real cable-fault audibility/response, blended radio+tones, and long-run audio quality remain manual listening checks.

## Received RSSI dip/peak latch — 0.4.0

- Added raw-sample latch modes Off/Dips/Peaks/Both, configurable dB threshold and hold. Default Both, 1 dB, 1000 ms from the first sounded beep.
- Replaced latest-value RSSI handoff with synchronized per-receipt observation. Bursts cannot overwrite a transient before the audio thread sees it. Raw extrema bypass smoothing/hysteresis but retain the configured scale/range.
- Bounded minimum/maximum slots alternate at beep boundaries; unsounded extremes do not expire before their first beep. Staleness/config changes/disable/session teardown clear them.
- `./tools/check.sh`: 41 core tests, 6 settings tests, APK and lint passed. Added single-sample dip/peak-then-recovery tests before any intervening render, min/max selection, fairness, hold expiry, mode/threshold controls, stale gaps, settings resets/migration, receipt/render timestamp race coverage, and exact 0.1 dB threshold boundary rounding.
- `./tools/test-phone.sh`: both tests passed on Pixel 3 XL / Android 12. UI test selected Peaks only and saved/restored custom hold/threshold. Silent background receiver test injected one-frame RSSI dips/peaks, retained one SND connection with radio muted, and stopped cleanly from the notification.
- Auditory checks of real cable/contact transients remain user listening tests. A detected RSSI excursion can still map to the same note if it is below scale resolution or beyond the mapping endpoints.

## Bluetooth playback buffering — 0.4.1

- User reported repeated audio gaps on a Pixel 8 Pro / Android 17 (API 37), using Bluetooth earbuds, with no missing SND frames. AudioFlinger history showed the app's A2DP tracks used 15392 native frames (~321 ms) with zero hardware underruns. The old 50 ms priming/200 ms radio queue could not reliably cover that output scheduling.
- Added device-sized radio priming (native buffer +100 ms, minimum 150 ms), bounded +50 ms adaptive recovery after real starvation, and no fade/rebuffer merely because a successful read exactly emptied the queue. Native output is prefilled with silence; tones stay independent of radio priming.
- Added visible local radio starvation, AudioTrack underrun, dropped-PCM, and queue/device-size diagnostics. Missing SND frames remains a separate metric.
- `./tools/check.sh`: 47 core tests and 6 settings tests passed, APK built, lint no errors. New tests cover bursty jittered delivery, exact drains, actual underflow/adaptation, bounded backlog, mute/close behavior, and diagnostics propagation. Fixed missing close acknowledgement in a flaky mock-busy-server test.
- The first UI run exposed an Android 17 incompatibility in Compose's transitive Espresso 3.5.0 (`InputManager.getInstance` reflection). Explicit test-only Espresso 3.7.0 resolved it; no runtime app dependency change was needed.
- `./tools/test-phone.sh`: all three tests passed on Pixel 8 Pro / Android 17 with Bluetooth connected: controls, 20-second actual AudioTrack/receiver-PCM pacing, and 33-second screen-off loopback streaming with notification Stop.
- The silent AudioTrack test reported: local underruns **0**, device underruns **0**, discarded PCM **0 ms**, radio queue **519 ms**, target **420 ms**, native ring **320 ms** (integer-ms display). This verifies local buffering, not subjective Bluetooth sound quality.
- The user subsequently reported the Bluetooth fix working well. Longer runs remain; see `AUDIO_DIAGNOSTICS.md` for interpretation/trade-offs.

## Per-mode passbands and added modes — 0.5.0

- Added signed lower/upper passband editing (−6000…+6000 Hz, lower < upper), remembered independently for every mode and restored on switching/relaunch. Existing preferences migrate to mode defaults without losing tuning or sound settings.
- Added SAM, SAU, SAL, SAS, IQ, and CWN. CW/CWN wire tuning tracks the edited passband midpoint, including half-Hz midpoints. Existing CW defaults retain their 800 Hz offset; CWN defaults to 470–530 Hz (500 Hz offset).
- Added stereo/IQ SND decoding with the 10-byte GPS header, per-frame layout handling across mode transitions, and independent channel resampling. One stereo AudioTrack duplicates mono, preserves SAS L/R and IQ I/Q, and centers RSSI tones. Radio jitter capacity/gains/diagnostics remain frame-based, retaining the Bluetooth fix.
- `./tools/check.sh`: 60 core tests, 8 settings tests, APK build and lint passed. Coverage includes all mode commands, custom/invalid cuts, per-mode persistence/migration, GPS/PCM endianness, mono/stereo transitions on one socket, and channel isolation/alignment/mixing.
- `./tools/test-phone.sh`: all four tests passed on Pixel 8 Pro / Android 17 with Bluetooth: controls, per-mode passband edit/validation/recall/preferences, 20-second mono-to-stereo output, and 33-second background IQ-format stream after exercising the new modes.
- Audio test reported zero local underruns, zero device underruns, zero dropped audio, 342 ms queued radio, 420 ms target, and 320 ms native buffer (rounded down). Filter UI test restored the original per-mode cuts after testing; all test traffic was loopback/silent.
- Real receiver demodulation/sideband separation/IQ listening checks remain; IQ output is resampled playback, not raw capture. See `MODES_AND_FILTERS.md`.

## Editing and transient audio focus — 0.5.1

- All edit boxes select existing text on focus entry, including frequency, step, receiver details, passbands, and sound settings. Later taps/keystrokes retain normal cursor editing. Shared field handles externally updated values and IME selection/composition state.
- CWN immediately follows CW in the mode list; name-based persisted settings are unaffected.
- Transient focus loss, including notification duck requests, silences the entire AudioTrack and restores its volume on focus gain. The receiver connection and live PCM consumption continue, preventing a stale backlog. Both radio and RSSI tones are silenced; saved sound settings remain unchanged. UI indicates temporary silencing.
- Explicit Stop, permanent focus loss, headphone removal, process death, and reboot never trigger automatic playback restart.
- `./tools/check.sh`: 61 core tests, 8 settings tests, APK build and lint passed.
- All six phone tests passed on Pixel 8 Pro / Android 17. New tests verify actual tap/select/type behavior, cursor editing, refocus and external text updates, and transient-versus-permanent focus classification. The loopback service test requests competing Android transient/duck focus, verifies silencing and automatic restoration on the same connection, then verifies background playback and notification Stop.
- Silent Bluetooth output test: zero local/device underruns, zero dropped audio; 502 ms queued, 420 ms target, 320 ms native buffer. Tests preserve user settings and do not contact live receivers.

## Background playback regression — 0.5.2

- Reproduced the user's background stutter on Pixel 8 Pro / Android 17. Android reported output starvation; the active receiver session ended with receive-queue overflow shortly after Home.
- Strengthened the silent loopback test: receiver PCM remains enabled during background checks; 60 seconds behind Home plus 60 seconds screen-off; compare local/device underruns and dropped PCM, not only connection survival. Source packet pacing now matches 11999 Hz exactly rather than rounding to 43 ms.
- The strengthened test failed on the debuggable build with receive-queue overflow. Stack samples showed resampling/mixing/math in both processing threads. With only runtime debugging disabled, the same test passed with zero device underruns, zero radio underruns, and zero dropped PCM (360 ms native ring, 460 ms radio target).
- Normal builds now disable runtime debugging; signing key/package/APK path stay unchanged, preserving in-place updates and settings. `-Pdebuggable=true` is an explicit development-only opt-in. Audio buffers and algorithms are unchanged.
- Final 0.5.2 build: 61 core tests, 8 settings tests, lint, app/test APK builds passed; APK manifest verified `debuggable=false`, installed in place. The full six-test UI suite was not rerun because the phone remained locked after the paired background test (last complete suite: 0.5.1).
- This is a device-confirmed regression fix, not a guarantee against all scheduling/network/Bluetooth issues. Live listening confirmation and longer endurance checks remain.

## Log actions and two-stream receiver handover — 0.7.0

- MW row actions create station-selected drafts or edit the latest matching reception, including facility aliases. Editing preserves the original entry and measurements; browsing another frequency omits unrelated RSSI and never retunes. Chosen stations remain selectable outside the top 20 or visibility filters.
- Added a serialized two-session coordinator and a single-output mixer. Buffer-ready transfer crossfades radio and tones for 50 ms; rapid reversal preserves the fade. Slow/failed candidates leave the old source playing. UI/notification/RSSI/log snapshots identify the output source independently of the requested destination.
- Retention defaults Off; configurable presets through 600 seconds. Reuse retained streams, expire them, close them on active tuning changes, and close a retained session before opening a third receiver. Stop/focus loss releases both. Existing runtime-debugging and device-sized buffering fixes remain intact.
- JVM coverage: 113 core tests and 16 app tests; APK/test APK builds and lint passed. State-machine tests cover readiness, failure/timeout, cancellation, retained expiry/reuse, retuning, third-receiver replacement, foreground fallback without automatic reconnect, and background failure. Mixer tests cover bounded inputs and continuous crossfade reversal.
- Ten phone tests passed on Pixel 8 Pro / Android 17 using the current audio route. New two-receiver test verifies old-source log attribution during setup, retained switch-back without reconnect, 15 seconds behind Home with both streams and no growth in device underruns, then retuning/Stop cleanup. UI test creates and edits via the MW log action, retains entry ID/time, does not retune, and removes its test entries.
- Full mixer-path background test: 60 seconds behind Home plus 60 seconds screen-off; zero radio/device underruns and zero dropped PCM. Final queued audio 324 ms, target 300 ms, native ring 200 ms. No real receivers were contacted by these tests.
- Subjective real-receiver handover, Bluetooth-specific two-stream endurance, and extended network-failure testing remain. See `RECEIVER_SWITCHING.md`.

## Continuous retuning and quick controls — 0.7.1

- Ordinary retunes keep queued PCM; only format changes/real starvation rebuffer. Tuning StateFlow changes wake the session immediately instead of waiting for the 200 ms housekeeping tick. Startup/recovery/format fades and receiver crossfades shortened to 20 ms; beep envelopes unchanged.
- Added process-lifetime previous-frequency/receiver toggles and USB↔LSB complement control. Added accessible orange/blue/grey transition dot, based on source/command matching, fresh PCM, buffering and estimated output-drain timing. It is not a receiver acknowledgement. RSSI log samples are withheld during settling.
- 114 core and 17 app JVM tests, lint, app/test APK builds passed. New virtual-clock mock-WebSocket regression verifies retuning sends its command without advancing the periodic timer; mixer regression verifies retuning retains queued PCM and inserts no silence. Indicator unit tests cover source/tuning mismatch, stale audio, rebuffering and stopped state.
- All ten phone tests passed on Pixel 8 Pro / Android 17. UI tests exercise lf/lr toggling and cm enabled/disabled behavior; live loopback transfer/retune test verifies transition→settled and no underrun growth on retune. Background test again passed 60 seconds behind Home plus 60 seconds screen-off, with zero radio/device underruns or dropped audio (335 ms queued, 300 ms target, 200 ms native buffer).
- One older MW UI test needed an explicit scroll back to the Servers button after the added control row changed its position; the final full suite passed. No real receivers were contacted. Audible old-frequency tail remains bounded by existing network/device buffers; subjective retune listening is still a manual check.

## Next manual checks

Use an authorized receiver on the phone's network. Start with low media volume.

1. Select Local Kiwi 41 (or edit to a reachable receiver), 5000.000 kHz AM, then Play. Confirm audio and changing RSSI; Stop must silence output and release the slot.
2. Check known AM/USB/LSB/CW signals, frequency stepping and mode changes without reconnecting.
3. Switch between two receivers while playing. Check that old audio/RSSI never leaks into the new session.
4. Rotate while playing, then Home and screen lock: playback should continue and reopening the app should show the same session. Stop from the notification/lock-screen control must release it. Transient notifications should silence output and restore it automatically; permanent audio-focus loss or unplugged headphones should stop it.
5. Disconnect Wi-Fi: RSSI should go stale in two seconds, with a stream error after about ten seconds. Retry is manual.
6. Listen for 30 minutes, checking latency, dropouts, responsiveness, device heat, and receiver slot cleanup.
7. Repeat on an API-26-era and a current Android device. Verify a valid HTTPS/WSS receiver and rejection of an invalid certificate.
8. Enable RSSI beeps at low volume, mute receiver audio, center the map with RSSI → C5, and compare known signal/cable changes. Confirm louder RSSI produces higher notes, custom scale/cadence controls work, stale tones cease, radio can be restored without reconnecting, and both sounds stop from the notification.

## MW stations and logbook — 0.6.0

- `./tools/check.sh`: passed; 102 core JVM tests, 15 app JVM tests, Android lint, debug APK.
- `./tools/test-phone.sh`: all nine phone tests passed on Pixel 8 Pro / Android 17, including two offline MW station tests (panel only in band, tune by station, permit filter, receiver location entry, ranking text, favorites from another band, hiding and restoring an entry) and the offline logbook test (log, logged mark, tune back, edit, delete). The tests restore the user's receiver location, favorites, hidden entries, and log.
- The user confirmed the logbook working on the phone.
- Station table: FCC AM Query, FCC LMS (2026-10-02), ISED extract (2026-09-22), CRT March 2026 list; formats from Wikipedia (2026-10-03). Import decisions are reviewable in `build/mw-import-report.txt`.
- Not covered automatically: fetching a location from a live receiver's `/status` (mock-server test only), CSV export through the system save dialog, RSSI range capture during live playback, and ranking accuracy against real reception.

## Remaining implementation/validation risks

- Actual receivers must confirm the 48 kHz rate acknowledgement and server sample-rate behavior. PCM is resampled from the reported floating-point rate to 48 kHz; there is no drift-control PLL.
- As of 0.4.1, queue/priming sizes depend on the actual AudioTrack buffer and adapt on starvation. Backlog remains bounded and drops are counted. This adds radio latency; long-run clock drift, real network jitter, and Bluetooth link behavior still need listening tests.
- Startup/rebuffer audio fades in; Stop currently prioritizes immediate pause/flush over a cooperative fade-out.
- Receiver metadata does not yet adjust the fixed 0–30 MHz tuning bounds; transverter/extended-frequency receivers are unsupported.
- Passwords, ADPCM, public directory discovery, and waterfall are intentionally excluded. Background playback was added in 0.2.0 at the user's request.
- Source-rate changes after setup require reconnecting. Pre-setup SND packets are discarded; unsupported post-setup flags cause a visible error rather than noise.
- A basic radio icon is included, but no store-ready branding, release signing, publishing configuration, or release-size optimization yet.
- MW likelihood ranking is a coarse heuristic (no directional patterns, ground conductivity, or conditions). Mexican rows the CRT list omits, and 11 US stations whose LMS frequency differs from the AM Query, need periodic review; Cuban entries cannot be verified.
