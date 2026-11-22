# Verified Reusable Patterns


For each pattern record: ID, name, applicable situation, solution, code location/version, limitations, security/accessibility implications, verified test evidence, date and originating work report.

Mark proposed or untested patterns separately; do not present them as established solutions.

## PAT-001 — In-app engine event log with copy button (verified on one device)
- Situation: native-library problems that cannot be reproduced off-device and leave no Java stack trace.
- Solution: persistent ring-buffer log file separate from heartbeat/lifecycle logging (`EventLog`, 300 lines), engine alerts and change-only per-transfer status lines written into it, always visible on the test screen with Copy log and Clear log; previous-exit reason shown from `ApplicationExitInfo` (`CrashReporter`).
- Location: `app/.../EventLog.kt`, `CrashReporter.kt`, `engine/.../TorrentEngine.kt` (`logStatusChange`), commits 0e41ec7 and later.
- Limits: debug aid, not a user feature; a log write rewrites the file, fine at alert rates seen so far.
- Evidence: owner pasted logs that located the failure window (TESTING_HISTORY 2026-11-21 and 2026-11-22). Originating report: reports/2026-11-22-phase1-download-crash.md.

