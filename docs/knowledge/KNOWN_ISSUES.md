# Known Issues


Track issue ID, affected version/component, symptoms, reproduction, severity, current status, workaround, owner and evidence links. Preserve unresolved issues and update them after retesting.

## KI-001 — Process is killed within seconds of the first peers connecting (mitigated by posix disk I/O; verified on one device)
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
- Device confirmation (2026-11-22 10:09-10:14, build slice 6, APK `Touch-Torrent-debug-19` assumed; the header on screen read "slice 6: posix default"): a full Ubuntu ISO download ran to `state=SEEDING` with posix as the default and no switches touched, at 12-26 MB/s, about 198 connections, with the app in the background and the notification updating. Root cause of the mmap-related kill is still unexplained, so mmap must stay off on this phone; not tested on other devices.

## KI-002 — Notification said "0 active" while showing 12.5 MB/s (open, minor, unexplained)
- Observed once (owner screenshot 10:10, slice 6 build): "1 transfer(s), 0 active - down 12.5 MB/s". "Active" counts DOWNLOADING, CHECKING and FETCHING_METADATA only. The owner later said pause and resume worked during that run (10:15), so this was most likely captured mid pause/resume with a stale rate; not confirmed. Re-check when the notification is reworked.

## KI-003 — Completed transfers keep seeding indefinitely, including on cellular (open, expected until seeding controls exist)
- Observed: after completion the log shows `state=SEEDING` with about 87 connections; the foreground service stays alive while any transfer exists. Seeding limits, Wi-Fi-only and stop-on-complete are on the unbuilt Phase 1 list.

## KI-004 — No peers on the owner's wifi: UDP to the DHT routers gets no replies (cause is the network path; app workaround not yet built)
- Evidence (owner log, slice 7 build `Touch-Torrent-debug-22`, 2026-11-22): on wifi (`wlan0` 172.18.128.14, IPv4 only; cellular `rmnet_data8` also up) a plain Java UDP socket, independent of libtorrent, sent DHT pings to 5 router addresses and got NO replies in 5 s, while DNS and a TCP connection to github.com:443 worked. With wifi off (cellular only) the same probe got replies from 3 of 4 routers within 74-219 ms over both IPv4 and IPv6.
- Same-day libtorrent logs on wifi (10:27, 10:30): DHT bootstrap "complete" with `dhtNodes=0`, no replies, 0 peers for minutes. The Ubuntu torrent has no tracker (`tracker=''`), so DHT is its only peer source.
- Not established: whether the router blocks UDP generally or only these ports/P2P (not tested), and whether every earlier 0-peer run (21:59, 22:01, 22:10 on cellular per the owner's notes) had the same cause; those runs predate the probe.
- Options (none implemented, need owner decision): (a) in-app notice when DHT has 0 nodes after about 30 s ("this network seems to block UDP; try another network"); (b) a Wi-Fi/cellular choice; (c) fallback trackers for tracker-less torrents (third-party hosts, privacy and approval question); (d) saving DHT nodes between runs would not help while UDP is blocked.


## KI-005 — A download can start with nothing selected (wanted=0), finishing instantly and downloading nothing (fixed in slice 12; verified on device 2026-11-22 12:08)
- Evidence (owner log 11:51-11:57, slice 11 build): `download() call, wanted=0`, then `ADD_TORRENT smb_nes_4`, `state=FINISHED`, `TORRENT_FINISHED`, `down=0B`; the Files tab showed no downloaded files. Pressing Resume only logged `resume ... complete=false` followed by `seeding policy: stopped` because a transfer with nothing wanted is already "finished". The same torrent (`aa2a115e`) was already `SEEDING` with `down=0B` in the 11:01 excerpt, so it probably never downloaded in that run either; my earlier reading that it had finished a real download was wrong.
- Cause found in code: the file checklist (`selected`) was filled only when empty, so it carried over from the previously loaded torrent, and the download used only entries explicitly ticked while the screen showed unseen files as ticked. The exact sequence that produced wanted=0 on the owner's phone was not reconstructed.
- Fix: checklist resets for each new torrent; a file counts as selected unless unticked; the engine refuses to start when the selected size is 0 and logs files/selected/wanted at add time.
- This may also explain the very first report that smb_nes_4 "doesn't start, resume doesn't help"; not proven.
- Device confirmation (owner log 12:07-12:12, `Touch-Torrent-debug-31`): `addTransfer aa2a115e name='smb_nes_4' files=53 selected=53 wanted=851320 total=851320`; downloaded in about 3 s once mobile data was allowed (12:08:16 resumed, 12:08:19 finished); Files tab shows folder `smb_nes_4` with 53 items.


## KI-006 — Saved transfers: limits of the first version (open, by design for slice 13)
- Resume data is saved every 30 s and on pause/finish/stop, so a hard process kill can lose up to 30 s of progress bookkeeping; libtorrent then rechecks files on restore (a CHECKING phase), it does not re-download verified data.
- "Start download" always downloads all files (the file list is unknown until metadata arrives). Choosing files first still needs "Fetch metadata". A magnet whose real size exceeds free space is paused with a warning only after metadata arrives.
- The service Stop action and the Android 15 dataSync timeout pause every transfer and mark them paused, so they stay paused after a restart until the owner resumes them.
- Restoring is triggered when MainActivity is created; nothing restores transfers if the process restarts without the activity (the foreground service is not sticky).
- Verified at summary level only on one phone (owner: pause, close, reopen, continue worked); hard kill, reboot, finished and removed transfers not checked. Duplicate handling: adding a magnet already in the list is refused; "Fetch metadata" on a magnet already downloading is untested.

## KI-007 — https trackers fail to start: "init fail (BIO routines)" (open, not investigated)
- Evidence (owner log 19:02:47, slice 14 build): `TRACKER_ERROR: 5b1e0d (https://torrent.ubuntu.com/announce)[0.0.0.0:6881-v1] init fail (BIO routines)`, same for the IPv6 endpoint. Peers were still found through the DHT (49 peers, 41 seeds), so downloads work; torrents whose only peer source is an https tracker may find none.
- Not established: whether the libtorrent4j Android build lacks TLS support or CA certificates, or whether it is a one-off. Check before relying on trackers; plain http/udp trackers were not tested.

## KI-008 — Search has one provider; TorrentSearch's site providers are not included (open, owner decision needed)
- Search ships with the Internet Archive only (public catalog, documented API). Other TorrentSearch providers were read but not vendored: they cannot be verified from the build sandbox, they break when sites change, and several are Cloudflare-protected (needs a WebView solver this app does not have). The provider interface matches TorrentSearch's design so providers can be added one by one.
- Slice 18 added user-added sources (Torznab, RSS/Atom); untested against real feeds, unit tests not run (CI only assembles). Presets beyond the Internet Archive wait until their search interfaces are checked.
- Needs: owner decision on which providers to add, plus a device check of each before it is enabled by default. The Internet Archive provider's real-device result fields are unverified (see TESTING_HISTORY slice 16).
- Slice 17: restricted archive.org items are filtered out; whether public items' torrent URLs (302 to a dn...archive.org host) download in the app is unverified (open until owner retests on -43).
- Search requests are not blocked by the wifi-only rule (only transfers are): owner decided this stays (DEC-010). Still to do: make the wifi-only label say that search works on mobile data.

## KI-009 — Source API keys are stored unencrypted in app-private settings (open)
- A Torznab key entered by the user is saved in the app's private settings file (backup is off, `allowBackup=false`). It is not encrypted with the Android Keystore. Risk: readable on a rooted or compromised device. Possible fix: Keystore-backed storage. Not scheduled.

## KI-010 — Kiwix download showed no peers in the first 37 s (open, cause not established)
- A 200 MB Kiwix file connected to up to 12 peers but none became a working peer, with 470 B downloaded after 37 s. The Academic Torrents download on the same phone and network reached 2 seeds within seconds. See TESTING_HISTORY (slice 23 device log, slice 24). Update 22:48: a different, smaller Kiwix file downloaded normally (2 seeds, about 1.2 MB/s); the served .torrent has no trackers or web seeds. Needs a longer observation with the slice 24 log lines (trackers, web seeds, blocked-peer count).

## KI-011 — Website definition imports: first-version limits
- Implemented on claude/phone-provider-imports. Needs owner device test of document picker, link import, preview, save, disable/remove and restart persistence.
- Static HTML GET searches with direct magnet/HTTPS torrent links only. Browser challenges, login, JSON APIs, detail pages and pagination are unsupported; no size, seeder or category extraction.
- Definitions are app-specific version 1 JSON; no automatic import of upstream site classes or Jackett definitions. No working site preset is bundled; the documentation template uses example.org.
- A successful test with at least one result is required to save; choose known matching test words.
- Source updates are remove/reimport. Existing source settings are preserved.

## KI-012 — Restored provider reachability and device checks
- Source 7282fa9 restores LinuxTracker, TorrentsCSV, Nyaa, 1337x and The Pirate Bay.
- Network/layout probes here succeeded for four; 1337x returned HTTP 403 and may require a browser challenge the app cannot solve.
- Parser fixtures cover five adapters. Actual Android search/download tests are pending, including deferred magnet lookup for LinuxTracker/1337x.
- Existing KI-008's statement that the app ships only Internet Archive is historical; additional providers and user imports now exist on this branch.

### KI-011 update — version 2 (source 1d3b5f6)
- JSON API parsing and same-host deferred details-page magnets are now implemented and CI tested, superseding those original v1 limitations. Example definitions for four sites exist in docs/provider-examples.
- User-imported paths still need Android device checks. Login, browser challenges, pagination and homepage autodetection remain unsupported.
