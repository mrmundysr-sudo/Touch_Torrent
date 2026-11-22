# Work Report — 2026-11-22 — Phase 1: downloads stuck at 0 peers / process killed

**Status:** Awaiting review (fix verified on one device by one full download)
**Repository / branch / commit:** mrmundysr-sudo/Touch_Torrent, `claude/phase1-foundation`, 68a624d (last code change 56a3660). Not merged to main.
**Scope authorized by owner:** Continue Phase 1 from the handoff: read the event log, find the real cause of the download failure, fix it.
**Related issue / PR:** KI-001, KI-002, KI-003. No PR.

## Assignment and baseline
- Requested work: diagnose why downloads of the Ubuntu ISO (and a small archive.org item) did not progress, then fix.
- Existing behavior verified: branch head 9c1d97e matched the handoff, CI green, `dev/phase1-foundation` is docs-only and behind; BRANCH_STATUS.md was stale and was updated.
- Relevant prior knowledge consulted: CLAUDE.md, knowledge README, BRANCH_STATUS, KNOWN_ISSUES (empty), TESTING_HISTORY, libtorrent4j source at tag v2.1.0-39 (read-only clone).

## Changes made
- Slice 4 (0e41ec7): separate 300-line engine event log, always-visible Engine log panel with Copy/Clear, change-only per-transfer connectivity status lines, no 150-alert cap.
- Slice 5 (4960f67): persisted test switches: posix disk I/O, TCP only (no uTP), max 8 connections.
- Slice 6 (56a3660): posix disk I/O is now the default (`TorrentEngine(usePosixDiskIo = true)`); switches kept.
- Decisions and tradeoffs: posix is single-threaded per libtorrent4j docs; chosen because it is the only configuration that survived on the owner's phone. mmap root cause not found.
- Reused patterns: none existing; PAT-001 added.

## Tests and evidence
| Test | Environment | Result | Evidence |
|---|---|---|---|
| CI build and APK validation, runs 44979173585, 44980083787, 45035722837, 45035876176 | GitHub Actions | Success; artifacts debug-16..19 | Run pages in TESTING_HISTORY |
| Engine log on device | Galaxy S26 Ultra, Android 17 | Network and DHT work; process killed 2-4 s after first peers (mmap) | Owner logs 22:10-22:15 |
| TCP only + max 8 connections, mmap | same | Still killed | Owner logs 22:33, 22:35 |
| Posix default, full Ubuntu ISO | same | Reached SEEDING, 198 connections, 12-26 MB/s, background notification worked | Owner screenshots/log 10:09-10:14 on 2026-11-22 |

## Owner punch list
| ID | Reproduction | Expected | Actual | Priority | Fix | Retest |
|---|---|---|---|---|---|---|
| P1 | Start Ubuntu torrent | Downloads | Stuck at 0 peers / process killed | High | Posix disk I/O default | Passed once on device |
| P2 | Notification during pause/resume | Active count matches | "0 active" with 12.5 MB/s once | Low | None yet (KI-002) | Not retested |

## Problems and fixes
- Observed failure: 0% / 0 peers, then process death within seconds of the first peers.
- Evidence-based cause: early "0 peers" runs were slow DHT bootstrap on 5G; the kill correlates with first peer/payload activity under memory-mapped disk I/O. Exit record SIGNALED status 2; sender of the signal not identified.
- Correction: posix disk back-end by default.
- Regression check: one complete download on the phone; no automated tests exist yet.

## Knowledge updates
- Patterns added/updated: PAT-001.
- Lessons added/updated: libtorrent mmap on Android 17 / One UI 9 (2026-11-22).
- Known issues updated: KI-001 (mitigated), KI-002, KI-003.
- Testing history updated: yes.
- Studio-wide reuse candidate (proposal only): default to posix disk I/O in libtorrent4j apps; show engine alerts in-app.

## Outstanding work and approval
- Remaining risks/issues: mmap cause unknown; other devices untested; no persistence or restart recovery; seeding uncontrolled; SHA-256 of the finished ISO not compared; hub onboarding for Touch AutoBuild not done; APK could not be attached from the sandbox (artifact download blocked), so APKs were delivered via the Actions run pages.
- Owner review: pending.
- Merge/release authorized: No.
