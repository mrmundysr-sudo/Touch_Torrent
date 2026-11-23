# Lessons Learned


For each entry: date, report link, observed problem, evidence-supported root cause, solution, prevention rule, tests and any remaining uncertainty.

Prefer concise reusable lessons over repeating full work reports.

## 2026-11-22 — libtorrent memory-mapped disk I/O killed the process on Android 17 / One UI 9 (Galaxy S26 Ultra)
- Report: reports/2026-11-22-phase1-download-crash.md
- Problem: with libtorrent4j 2.1.0-39 defaults the whole process died 2-8 s after the first peers connected, reason SIGNALED status 2, foreground, no Java exception, normal memory.
- Evidence-supported cause: not fully explained. Isolated by elimination: TCP-only and a cap of 8 connections still died (mmap), while the posix disk back-end (`SessionParams.setPosixDiskIO()`) with default network settings completed a full 6.4 GB download. One device only.
- Solution: use the posix disk back-end by default in Android apps built on libtorrent4j until mmap is shown safe on the target devices.
- Prevention rules: (1) show engine alerts in the app from the first slice, not only after a crash (the log was hidden and a 60-line buffer was flooded by a 3 s heartbeat, which cost several rounds); (2) when a native library kills the process, add runtime switches and bisect on a device instead of theorizing; (3) a sandbox without the Android SDK or network cannot reproduce such bugs, so plan device test rounds.
- Remaining uncertainty: why signal 2; whether other phones are affected; speed cost of single-threaded posix.
- Studio-wide reuse candidate (proposal only): any Touch app using libtorrent4j.


## 2026-11-22 — A diagnostic log needs the user actions and must filter swarm chatter, or the test cannot be read
- Report: reports/2026-11-22-magnet-and-saved-transfers.md
- Problem: once a torrent had peers, connect/disconnect alerts filled the 600-line log in about 10 s, and pause/remove taps were not logged at all, so an empty saved list after an update could not be explained (uninstall, Remove or a bug).
- Solution so far: peer connect/disconnect/snub alerts are filtered (slice 15). Still to do: log pause and remove actions.
- Prevention: when adding a state-changing feature, log each user action that changes it, and check the log stays readable at swarm-level alert rates before asking the owner to test. A debug-signed CI build may not install over the previous one; ask whether the app was uninstalled before reading a missing-state result as a bug.
