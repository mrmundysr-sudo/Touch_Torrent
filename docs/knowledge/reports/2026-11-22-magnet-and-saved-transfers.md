# Work Report — 2026-11-22 — Magnet start-download and saved transfers (slice 13)

**Status:** Verified at summary level on one device by the owner (2026-11-22); edge cases open
**Repository / branch / commit:** mrmundysr-sudo/Touch_Torrent, `claude/phase1-foundation`, code commit `d3eea42` (docs commits follow it)
**Scope authorized by owner:** "magnet links that start a download plus saved transfers that survive an app restart" (owner reply 2026-11-22 13:06); both items are listed in docs/DEVELOPMENT_PLAN.md Phase 1.
**Related issue / PR:** none; no merge requested.

## Assignment and baseline
- Requested work: magnet links start a download; transfers survive an app restart.
- Existing behavior verified: branch head 978badd equals origin (git fetch), no other remote branches; magnets could only fetch metadata and then start from the file checklist; the transfer list lived only in memory, so a restart lost it.
- Relevant prior knowledge consulted: KNOWN_ISSUES (KI-001 posix disk I/O, KI-005 selection), PATTERNS PAT-001, DEC-005/007; component registry (Touch-Modules `components.json`) is empty, so nothing to reuse; libtorrent4j source (SessionManager.download overloads, SaveResumeDataAlert, AddTorrentParams.writeResumeDataBuf) checked at /home/claude/aldenml/libtorrent4j.

## Changes made
- `engine/.../TransferStore.kt` (new): per-transfer `<hash>.properties`, `.torrent`, `.resume`; atomic tmp+rename writes; corrupt records skipped.
- `engine/.../TorrentEngine.kt`: `useStateDir`, `addMagnet`, `restoreSaved`, `saveState`, `warning` flow; lifecycle alert listener (ADD_TORRENT, SAVE_RESUME_DATA, METADATA_RECEIVED, TORRENT_FINISHED); resume data requested every 30 s, on pause, finish, metadata and activity stop; pause/resume/seeding-policy/remove keep the saved record in step; restored paused transfers are re-paused when libtorrent reports them added.
- `app/.../EngineHolder.kt`, `TouchTorrentApp.kt`, `MainActivity.kt`: state folder, restore at launch (background thread, starts the service if anything is active), `saveState` on stop, "Start download (all files)" button, warning line.
- Decisions and tradeoffs: magnet start downloads all files because the list is unknown until metadata arrives (choose-files path kept); restore relies on resume data holding the info dictionary (SAVE_INFO_DICT) and falls back to the magnet link; paused/finished transfers stay stopped after restart so a restart never starts uploading.
- Reused patterns: PAT-001 style append/atomic file writes (own store, not a shared component).

## Tests and evidence
| Test | Environment | Result | Evidence |
|---|---|---|---|
| Compile and package debug APK | GitHub Actions | Passed on first push | run 45053602126, artifact `Touch-Torrent-debug-33` |
| Magnet start (metadata, download, pause/resume) | Owner device, build 35/37 | Passed | owner logs 18:55 and 19:02-19:12, TESTING_HISTORY.md |
| Close app while paused, reopen, continue | Owner device, build 37 | Passed (owner report, no log) | TESTING_HISTORY.md 19:17 entry |
| Remove persistence, finished transfer after restart, hard kill, reboot | Owner device | NOT RUN | |

## Owner punch list
None yet.

## Problems and fixes
- None encountered during the build (no compile errors). Risks that only a device run can show: whether resume data written with SAVE_INFO_DICT restores metadata for a magnet, whether the re-pause after restore works with the auto-managed flag, and behavior after a hard process kill.

## Knowledge updates
- Patterns added/updated: none (nothing verified on a device yet).
- Lessons added/updated: none.
- Known issues updated: KI-006 added (limits of the first version).
- Testing history updated: yes (CI result, device test plan).
- Studio-wide reuse candidate (proposal only): the TransferStore atomic-write pattern could go to the registry after it is proven on a device.

## Outstanding work and approval
- Remaining risks/issues: KI-006; share/open intents for magnet and .torrent still not built.
- Owner review: pending device test.
- Merge/release authorized: No
- Next: owner device test; then search module or share/open intents.
