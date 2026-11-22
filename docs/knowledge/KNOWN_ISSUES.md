# Known Issues


Track issue ID, affected version/component, symptoms, reproduction, severity, current status, workaround, owner and evidence links. Preserve unresolved issues and update them after retesting.

## KI-001 — Process is killed within seconds of the first peers connecting (mitigated in slice 6; awaiting device confirmation)
- Component: unknown (engine/libtorrent, storage, or the OS). Severity: blocks Phase 1 downloads.
- Evidence (owner screenshots, build slice 4 = `Touch-Torrent-debug-16`, Galaxy S26 Ultra, Android 17, on cellular "5G UC"; Ubuntu 26.04.1 ISO):
  - Run at 22:14: heartbeat `peers=0` for about 90 s, `peers=1` at 22:14:09, process gone by 22:14:15 (new `process start`).
  - Run at 22:15: `dhtNodes` 0 -> 32 within about 6 s, many `DHT_REPLY` alerts, about 60 outgoing uTP peer connections at 22:15:08-10, `peers=7` at the 22:15:09 heartbeat, last engine alert 22:15:11, no heartbeat at 22:15:12, new `process start` 22:15:13.
  - Android exit records for the dead processes: reason SIGNALED, status 2, importance 100 (foreground), rss 218-249 MB, empty description, no Java exception. App-side counters at the last heartbeat: native 16 MB, Java 24 MB.
- Not explained: who sends the signal (status 2 is not the usual 9 of a low-memory kill). Not proven: that connection volume, uTP, or the memory-mapped disk back-end is involved; the correlation is only "death follows the first peers by about 2-4 s".
- The earlier "stuck at 0 peers" screenshots (21:59, 22:01) were runs where DHT had not yet found peers; the 22:11 log showed `dhtNodes=0` and no replies for the first 6 s. DHT bootstrap speed varied between runs for reasons not yet understood. Network itself works (see 22:15 run).
- Next: slice 5 adds test switches (posix disk I/O, TCP only, max 8 connections) to isolate the trigger.
- Isolation results (slice 5 build `Touch-Torrent-debug-17`): with memory-mapped disk I/O (`diskIo=mmap`), TCP-only plus 8 connections still died within about 2-8 s of first peer/payload activity (22:33 and 22:35 runs). So uTP and connection count are not the cause. A later run (2026-11-22 09:56) reported by the owner as working reached 2.5 GB at about 190 peers with both uTP and TCP active; its pasted excerpt has no session-start line, but an owner screenshot at 09:59 (same slice 5 build) shows "Disk I/O active this run: posix" with Posix ticked and TCP-only/Max-8 unticked, which matches the 198 connections in the log. Posix is therefore the configuration that worked (one successful run so far).
- Mitigation: slice 6 makes the posix disk back-end the default. Trade-off: libtorrent4j documents posix as single-threaded and for Android devices with problem storage drivers; speed on this phone was about 19 MB/s over cellular in the working run. Root cause of the mmap-related kill (signal 2) is still unexplained; revisit before enabling mmap anywhere. Not tested: other devices, internal-storage download location, Wi-Fi.

