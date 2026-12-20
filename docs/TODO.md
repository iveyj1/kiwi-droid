# Build checklist — 0.11.1

- [x] Add a **0** button alongside the binaural intentional-offset controls. Reset to **0 ms** immediately, without resetting automatic alignment or B frequency trim.
- [x] Make **Binaural reception** smaller and move it directly below **Stop**, beside **MW stations**.
- [x] Show up to **three favorite activation buttons** and a **More** selection button together on one line.
- [x] Display audio-frequency estimates to **0.01 Hz**; support **0.01 Hz** B correction steps with longer averaging and stronger stability checks. Preserve exact trim in logs/CSV.
- [ ] Publish the APK when `/mnt/main/public` is available; local build and phone installation are complete.

## 0.11.2 receive-queue recovery

- [x] Keep bounded audio-queue congestion recoverable without dropping control messages or reconnecting.
- [x] Add drop diagnostics and stalled-consumer/burst JVM regression tests.
- [x] Complete phone burst/background tests after unlock: all 13 tests passed in one run, including forced queue-overflow recovery and screen-off playback.
