# Known Issues


Track issue ID, affected version/component, symptoms, reproduction, severity, current status, workaround, owner and evidence links. Preserve unresolved issues and update them after retesting.

## KI-001 — Process is killed within seconds of the first peers connecting (open, priority)
- Component: unknown (engine/libtorrent, storage, or the OS). Severity: blocks Phase 1 downloads.
- Evidence (owner screenshots, build slice 4 = `Touch-Torrent-debug-16`, Galaxy S26 Ultra, Android 17, on cellular "5G UC"; Ubuntu 26.04.1 ISO):
  - Run at 22:14: heartbeat `peers=0` for about 90 s, `peers=1` at 22:14:09, process gone by 22:14:15 (new `process start`).
  - Run at 22:15: `dhtNodes` 0 -> 32 within about 6 s, many `DHT_REPLY` alerts, about 60 outgoing uTP peer connections at 22:15:08-10, `peers=7` at the 22:15:09 heartbeat, last engine alert 22:15:11, no heartbeat at 22:15:12, new `process start` 22:15:13.
  - Android exit records for the dead processes: reason SIGNALED, status 2, importance 100 (foreground), rss 218-249 MB, empty description, no Java exception. App-side counters at the last heartbeat: native 16 MB, Java 24 MB.
- Not explained: who sends the signal (status 2 is not the usual 9 of a low-memory kill). Not proven: that connection volume, uTP, or the memory-mapped disk back-end is involved; the correlation is only "death follows the first peers by about 2-4 s".
- The earlier "stuck at 0 peers" screenshots (21:59, 22:01) were runs where DHT had not yet found peers; the 22:11 log showed `dhtNodes=0` and no replies for the first 6 s. DHT bootstrap speed varied between runs for reasons not yet understood. Network itself works (see 22:15 run).
- Next: slice 5 adds test switches (posix disk I/O, TCP only, max 8 connections) to isolate the trigger.
