# Testing History

No test runs recorded yet.

For each meaningful validation: date, commit/branch, device or runner, test command/checklist, outcome, logs/artifact reference, and limitations. Never infer a pass from a build starting.

## 2026-11-21 — Milestone 1 skeleton
- Commit/branch: 56a837310095dd2408a8565c5046374a2679b8d7, claude/phase1-foundation
- CI: Actions run 44972445829 (autobuild.yml run #5), conclusion Success; artifact `Touch-Torrent-debug-5` sha256 abb8c2655ca42e8acb6e0ac3e519a3e8a532804bdce19376a0aea4b7576c9e62. Earlier runs 44970062542 (workflow not found), 44972037760 (catalog alias), 44972205199 (compileSdk 36 too low) failed and were repaired.
- Device test (manual, owner's phone, screenshot supplied 2026-11-21 20:46 local, device: Samsung Galaxy S26 Ultra, model SM-S948U; Android 17, One UI 9.0, build CP2A.260605.016.S948USQS6BZK4, kernel 6.12.69): app installed and launched; screen showed "Touch Torrent (milestone 1 skeleton)" and "libtorrent: 2.1.0.0".
- Establishes: the libtorrent4j native library loads and reports a version on that device.
- Does not establish: any search, download, service, storage or recovery behavior; other devices/ABIs; the APK was installed from the Actions artifact (assumed, not stated).

## 2026-11-21 — Engine slice 1 (metadata)
- Commit 639ad07fa0f8f6351bc65cb08007cbade2e332c9; CI run 44973645481 success (compile/package only).
- Device (Galaxy S26 Ultra, Android 17): opening a lawful ubuntu-26.04.1-desktop-amd64.iso .torrent file listed 1 file, 6482409472 bytes, info hash 5b1e0d98…974b39f (screenshot supplied).
- Owner reported "They work" for the other checks (magnet fetch, airplane mode) with no screenshot; recorded as owner-reported, not independently evidenced.

## 2026-11-21 — Download start (build labelled milestone 2, slice 3)
- Commit/branch: believed to be 9c1d97e on claude/phase1-foundation (CI run 44977765063, artifact `Touch-Torrent-debug-15`); the owner did not state which APK was installed.
- Device (Galaxy S26 Ultra, Android 17), screenshots 21:59 and 22:01 local: Ubuntu ISO and the `smb_nes_4` archive.org item both reach "Started" and show `DOWNLOADING 0%`, 0 B/s, 0 peers, 0 seeds. Owner reports neither starts downloading and Resume does not help.
- Establishes: the add flow runs and the transfer is listed; the process stayed alive long enough to take the screenshots.
- Does not establish: any data transferred, the cause of 0 peers, or whether the earlier crash is fixed. Event log was not visible, so no cause can be stated yet.

## 2026-11-21 — Slice 4 diagnostics (`Touch-Torrent-debug-16`, commit 0e41ec7, CI run 44979173585)
- Device: Galaxy S26 Ultra, Android 17, cellular 5G UC (owner screenshots 22:10-22:16 local; owner did not state Wi-Fi vs cellular, status bar shows 5G).
- 22:10 run (engine log pasted): listening OK on 6881 (TCP and uTP, IPv4 and IPv6) after one `LISTEN_FAILED ... enum_route Operation not supported`; DHT `get_peers` sent to bootstrap nodes, `dhtNodes=0`, no replies in the first 6 s.
- 22:15 run (screenshots): `EXTERNAL_IP` received, `dhtNodes=32`, many `DHT_REPLY`, about 60 outgoing peer connections, a few `Connection reset by peer`, then the process was killed about 2-4 s after peers appeared (exit record SIGNALED status 2, foreground). Same pattern at 22:14.
- Establishes: the network path and DHT work; the engine log panel and crash banner work on device; the death correlates with first peer connections.
- Does not establish: the cause of the kill, or any data transferred.

## 2026-11-21 to 22 — Slice 5 crash isolation (`Touch-Torrent-debug-17`, commit 4960f67, CI run 44980083787)
- Device: Galaxy S26 Ultra, Android 17, cellular for the evening runs; Ubuntu 26.04.1 ISO.
- 22:32 run (excerpt; settings not visible, uTP in use): peers connected 22:32:35-38, log ends 22:32:39.
- 22:33:55 run (`diskIo=mmap tcpOnly=true maxConnections=8`): at 22:34:01 `conn=7 peers=5 seeds=2 down=606B`; log ends 22:34:03; a new session started 22:35:00, so the process ended in between.
- 22:35:00 run (same settings): first peer connections 22:35:06, log ends 22:35:08.
- 2026-11-22 09:56-09:57 run (owner: "It worked that time", pause and resume worked): `state=DOWNLOADING paused=false conn=198 peers=190 seeds=184`, `down` 2,210,157,241 B at 09:56:51 to 2,498,773,508 B at 09:57:06 (about 19 MB/s), `err=none`, no process restart in the excerpt. Both uTP and TCP connections present, so TCP-only and max-8 were off.
- Establishes: the app survives about 200 simultaneous connections and multi-GB downloading with pause/resume on this phone in that configuration; TCP-only/8-connections with mmap does not prevent the kill.
- Owner screenshot 09:59 (slice 5 build, `Touch-Torrent-debug-17`): header "Disk I/O active this run: posix", Posix ticked, TCP only and Max 8 connections unticked. Together with the log this identifies posix disk I/O with default network settings as the working configuration.
- Does not establish: that mmap is the only trigger (one successful posix run so far), download completion, file integrity, other devices or networks.

## 2026-11-22 — Slice 6 posix default, full download (header "slice 6: posix default"; APK believed to be `Touch-Torrent-debug-19`, commit 68a624d, CI run 45035876176)
- Device: Galaxy S26 Ultra, Android 17, T-Mobile 5G UC; Ubuntu 26.04.1 ISO (6,482,409,472 B). Owner screenshots 10:09-10:13 and pasted engine log to 10:14:18.
- Screen at 10:09: "Disk I/O active this run: posix", Posix ticked, TCP only and Max 8 unticked (defaults, nothing changed by the owner).
- Notifications (owner screenshots from the notification shade, i.e. app not in the foreground): 10:09 progress bar showing; 10:10 "1 active - down 21.0 MB/s"; 10:10 "0 active - down 12.5 MB/s" (see KI-002); 10:11 "down 15.5 MB/s, up 3 kB/s"; 10:13 "down 22.7 MB/s". Pause all / Resume all / Stop buttons rendered.
- App at 10:13: `DOWNLOADING 92% down 26567119 B/s peers 198 seeds 191`.
- Log: 10:14:16 `state=SEEDING conn=87 ... down=4327103890B err=none` (the `down` value is libtorrent's session counter), then normal peer churn ("upload to upload connection" disconnects are two seeds meeting).
- Establishes: a complete multi-GB download on this phone with the default build, no crash, foreground service and progress notification working while the app was backgrounded, Pause all/Resume all buttons present. libtorrent reports SEEDING, which means every piece was verified against the torrent's hashes.
- Owner message 10:15: "It survived pause and start too" (pause then resume during the slice 6 download, app did not die). Owner-reported; the only related screenshot is the 10:10 notification, which is consistent with a pause/resume moment (see KI-002) but does not prove it.
- Does not establish: the file's SHA-256 against Ubuntu's published value (not checked); behavior on Wi-Fi, other devices or after a process restart (no persistence yet); that tapping the notification buttons works (buttons seen, taps not confirmed); battery/thermal behavior.

## 2026-11-22 10:27-10:42 — Wifi shows 0 peers; network self-test (slice 7, `Touch-Torrent-debug-22`, commit e15dcd4, CI run 45039272489)
- Owner logs 10:27 and 10:30 (wifi): DHT bootstrap complete at +15 s with `dhtNodes=0`, no replies, 0 peers through at least 10:34.
- Self-test at 10:41 (wifi up): DNS ok, TCP ok, UDP DHT pings 5 sent, 0 replies. At 10:42 (cellular only): 9 pings, replies from 4 routers over IPv4 and IPv6. See KI-004.
- Establishes: on this wifi, outbound UDP to the DHT routers is not answered, independent of libtorrent. Does not establish why (router/ISP rule), or that no UDP works.


## 2026-11-22 11:01-11:04 — Slice 9 (`Touch-Torrent-debug-25`, commit 73e9937) owner log excerpt (mobile data)
- Excerpt only (a 300-line log was filled by DHT chatter in about 2 minutes, so earlier events had scrolled out). Torrent `aa2a115e` (not the Ubuntu ISO), `state=SEEDING paused=false` throughout, `dhtNodes` 223-238, `down` this session under 5 KB. Peers: own mobile IPv6 address seen ("connected to ourselves"), so the phone was on mobile data and DHT worked there.
- Log shows `limits applied ... uploadLimit=0`, then `8000 B/s`, then `80000 B/s` at 11:02:22-28: the upload-limit field applies immediately.
- Most peers disconnected as "upload to upload connection" (both sides seeding), so no upload traffic occurred and the limit's effect on speed is NOT verified.
- Not established: whether stop-on-complete paused the torrent when it finished (that part of the log is gone), whether wifi-only held transfers at the hotel, the "waiting for wifi" text. The torrent being unpaused is consistent with the owner having tapped Resume (which means "seed this one"), but that is an assumption.
- Follow-up slice 10: DHT chatter removed from the log, log is append-only and keeps 600 lines, status line gains `up` and `upRate`, a `resume ... keepSeeding=` line is logged.

## 2026-11-22 — Slice 11 built-in file manager (CI only; no device test yet) — `dd55508`, CI run 45045487026
- Built: Transfers/Files tabs; Files screen with breadcrumbs, search (with subfolders), sort (name/date/size/type, asc/desc), hidden toggle, image thumbnails, multi-select, open, share, rename, delete, new folder, copy/cut/paste, compress/extract zip, import files, copy/move to public Downloads (MediaStore), copy/move to a picked folder (system picker), progress + cancel, details, storage summary, torrent-aware warnings (remove torrent and continue), FileProvider, document provider so other apps can pick the downloads.
- CI compiled and produced the APK. Nothing here has run on a device: every feature is untested until the owner tries it.
- Known gaps: no grid view, no in-app image/video viewer (uses other apps), no undo, empty folders are not copied to Downloads, the document provider does not notify the torrent engine of deletes or renames.

## 2026-11-22 11:56 — Slice 11 file manager: owner device report (`Touch-Torrent-debug-28`)
- Owner message: "Everything works". Owner-reported on the Galaxy S26 Ultra; no per-feature breakdown, screenshots or logs were provided, so which features were exercised is not recorded.
- Treat the file manager as device-checked by the owner at a summary level only. Specific risks (save to Downloads, copy to a picked folder, document provider in the system picker, torrent guards) are not individually confirmed.

## 2026-11-22 11:48-11:58 — Wifi-only policy confirmed; smb_nes_4 downloaded nothing (slice 11, `Touch-Torrent-debug-28`)
- Log: 11:48:46 `network: mobile data, mobile data allowed=false, transfers allowed=false`; 11:51:27 `network policy: session paused (network not allowed)`; 11:52:06 owner allowed mobile data -> `network policy: session resumed`. So wifi-only default, the pause and the toggle all worked on the phone.
- Same log: `wanted=0` for smb_nes_4 (see KI-005). Owner also reported the file manager Import works (a file transferred into the folder appears in Files with a thumbnail) and that the torrent's files were not in the folder.

## 2026-11-22 12:07-12:12 — Slice 12 (`Touch-Torrent-debug-31`, commit 87c79ed): smb_nes_4 downloads
- Owner log + screenshot (12:12). Wifi-only: `network policy: session paused` at 12:07:56, `session resumed` at 12:08:16 after mobile data was allowed. Download: 851,320 B in 53 files, about 8 peers / 2 seeds, `down=904131B` (includes protocol overhead), `TORRENT_FINISHED` 12:08:19 then `state=seeding`.
- Stop-on-complete: `seeding policy: stopped aa2a115e after completion` at 12:08:19; afterwards `paused=true`, `up=0B`, so no uploading after completion.
- Files tab: folder `smb_nes_4` (53 items) and the owner's imported `IMG_8110.jpeg` (3.8 MB); storage line "Downloads use 4.7 MB".
- Establishes: KI-005 fixed; wifi-only gate, stop-on-complete and the file manager listing of a real torrent folder work on the phone. Does not establish: file contents checked against the source beyond libtorrent's piece hashes; opening files from the folder.
- Harmless log lines seen: `PEER_BLOCKED [port_filter]` for our own address with port 0; `PORTMAP_ERROR no router found` on mobile data.


## 2026-11-22 — Slice 13 magnet start + saved transfers (CI only; no device test yet) — `d3eea42`, CI run 45053602126
- CI: workflow AutoBuild (dev branches), run https://github.com/mrmundysr-sudo/Touch_Torrent/actions/runs/45053602126 concluded success on the first push; artifact `Touch-Torrent-debug-33` (31,198,429 bytes, not expired). Nothing has run on a device; the sandbox cannot execute libtorrent or an Android app, and there are no unit tests for the new store.
- Built: "Start download (all files)" adds a magnet link directly (metadata fetched in the background, a magnet whose files do not fit free space is paused with a warning); every transfer is saved (record, torrent bytes, libtorrent resume data with the info dictionary) and restored on app start; resume data is refreshed every 30 s and on pause, finish, metadata received and when the activity stops.
- Device test plan for the owner (all unverified): (1) paste a magnet, tap Start download, watch FETCHING_METADATA then DOWNLOADING; (2) swipe the app away mid-download, reopen: it should reappear and continue, log shows `restore ...`; (3) pause a transfer, swipe away, reopen: stays paused; (4) finished transfer (stopped by the seeding policy) stays stopped after restart and shows FINISHED; (5) Remove a transfer, reopen: it does not come back; (6) reboot-free check that files are not re-downloaded after restart (progress should resume, a short CHECKING phase is normal).

## 2026-11-22 18:51-18:55 — Slice 13 (`Touch-Torrent-debug-33`): owner's first magnet attempt, held by wifi-only
- Owner pasted an archive.org search URL first; the app refused it (`Invalid magnet uri: unsupported URL protocol`), which is correct (not a magnet).
- Owner then added the Ubuntu 26.04.1 magnet on mobile data with mobile data not allowed. Log: `network policy: session paused (network not allowed)` at 18:51:49 and no later resume; `addMagnet 5b1e0d98 ... free=173247348736` at 18:55:10, `DOWNLOADING_METADATA paused=true`; Resume at 18:55:22 and 18:55:33 un-paused the torrent but `conn=0 peers=0 dhtAnn=false trackerAnn=false` stayed (the session was paused). `restore: 0 of 0 saved transfers re-added` ran at each launch (nothing saved yet); `SAVE_RESUME_DATA ... resume data generated` at 18:55:33.
- Establishes: magnet add path accepted the link; wifi-only gating applies to magnets; restore runs at launch; resume-data request fired. Does NOT establish: metadata fetch, download, or restart recovery (blocked by the network rule), nor that the saved files are correct.
- UX finding: the only "waiting for wifi" text was in the Settings block, so a held transfer looked stuck. Fixed in slice 14.

## 2026-11-22 — Slice 14 (CI only) — `5da673b`, CI run 45086008001
- CI success, artifact `Touch-Torrent-debug-35` (31,198,949 bytes). Change: each transfer shows "WAITING FOR WIFI (mobile data is off in settings)" while the network rule holds the session; pasting a web address or other non-magnet text gives a plain error naming .torrent files. Not run on a device.

## 2026-11-22 19:02 — Slice 14 (`Touch-Torrent-debug-35`): magnet downloads on the phone (owner log excerpt)
- Owner log (19:02:39-19:02:51, excerpt only; the metadata-received and earlier lines had scrolled out of the 600-line log). The magnet for Ubuntu 26.04.1 (`5b1e0d98`) reached `state=DOWNLOADING` with `conn=151 peers=49 seeds=41 dhtNodes=227 down=56438213B` at 19:02:40, `down=114159414B` at 19:02:45, then the torrent was paused at 19:02:50 (all peers disconnected "torrent paused", `SAVE_RESUME_DATA ... resume data generated`, `TORRENT_PAUSED`) and `down=191777154B paused=true` at 19:02:51. The pause itself is not logged by the engine; it was most likely the owner's Pause tap (assumption).
- Establishes: the magnet path works end to end up to downloading (peers found via DHT, about 190 MB downloaded at roughly 11-19 MB/s on this connection), pause stops all peers, and resume data is requested and generated on pause. Does NOT establish: restart recovery (not yet tried), the resume data content, or completion.
- New finding: `TRACKER_ERROR ... https://torrent.ubuntu.com/announce ... init fail (BIO routines)` for both IPv4 and IPv6: libtorrent cannot start TLS for https trackers in this build, so https-only trackers are unusable (peers still came from DHT). Recorded as KI-007; not investigated.
- Finding: peer connect/disconnect/snub alerts filled the 600-line log in about 10 s, hiding everything else. Fixed in slice 15.

## 2026-11-22 — Slice 15 (CI only) — `607931c`, CI run 45086550951
- CI success, artifact `Touch-Torrent-debug-37` (31,198,878 bytes). Change: PEER_CONNECT, PEER_DISCONNECTED, PEER_SNUBBED, PEER_UNSNUBBED and INCOMING_CONNECTION alerts are no longer written to the event log. Not run on a device.

## 2026-11-22 19:09-19:12 — Slice 15 (`Touch-Torrent-debug-37`): magnet start verified; restart recovery INCONCLUSIVE
- Owner log + 2 screenshots. Launch at 19:09:46 logged `restore: 0 of 0 saved transfers re-added, 0 active`: the saved list was empty at that launch, so the paused 192 MB Ubuntu transfer from the previous build was NOT restored. Cause not established. Candidates: the owner uninstalled the previous build before installing (a debug-signed CI build may not install over the previous one; uninstalling erases app data including the saved list and the partial download), or the owner tapped Remove/Delete files (the engine does not log pause/remove). The log paste also starts at 19:09:46 with none of the earlier 18:5x-19:0x lines, which fits an app-data wipe but also a Clear log tap. Free space was 146 MB lower than before the first download (173247348736 -> 173100916736 B), which does not settle it.
- The magnet was then added again (19:10:26) and ran: `metadata received 5b1e0d98 name='ubuntu-26.04.1-desktop-amd64.iso' files=1 total=6482409472` at 19:10:48 (the magnet start path and metadata handling work), `checking (r)` then `downloading`, 163.6 MB downloaded by 19:11:06 (about 8 MB/s on mobile data), paused (`TORRENT_PAUSED`), resumed 19:11:40 and continued; progress went 2% -> 3% (about 224 MB of 6482 MB total), so in-process pause/resume keeps progress (the `down=` counter restarted at 5.4 MB on resume, so it is a per-run counter, not progress).
- The progress of 2% at the first pause equals only this session's download, which indicates the earlier 192 MB was not on disk or not counted when the magnet was re-added. Not proven which.
- Resume data was written at metadata, pause and every ~30 s (`SAVE_RESUME_DATA ... generated` at 19:10:47, 19:10:48, 19:11:06, 19:11:13, 19:11:47). Network policy: `network policy: session resumed` at 19:10:46 when mobile data was allowed.
- Not established: that a saved transfer is restored after a restart. Retest by swiping the app out of recents (no uninstall, no Remove) and reopening.
- Benign lines: `PERFORMANCE ... download limit too low` / `max outstanding piece requests reached`, `PEER_BLOCKED [port_filter]` for port 0, `TRACKER_ERROR ... init fail (BIO routines)` (KI-007).

## 2026-11-22 19:17 — Slice 15 (`Touch-Torrent-debug-37`): owner confirms restart recovery
- Owner message (no log or screenshot): paused the Ubuntu magnet transfer, closed the app, restarted it, and it continued; "everything worked". Owner chose not to download more on mobile data.
- Treat as device-verified at a summary level on one phone (Galaxy S26 Ultra): saved transfer restored after closing the app and continued from where it stopped. Not individually confirmed: no `restore ...` log line was captured; behavior after a hard process kill, after a reboot, of a finished transfer, of a transfer removed before restart, and of a magnet whose metadata had not yet arrived.
- This also explains the earlier empty list at 19:09:46 only as a likely uninstall or Remove; still not established which.

## 2026-11-22 — Slice 16 search, open/share, action logging (CI only; no device test yet) — `660d47b`, CI run 45088478807
- CI: success on the first push; artifact `Touch-Torrent-debug-41` (31,254,054 bytes, not expired). New `:search` module compiled. No unit tests exist for it, and nothing has run on a device.
- Built: Search tab (query, category, provider tick boxes saved in settings, sort by best match/seeders/size/name/newest, per-provider error lines, per-result "Download (all files)" and "Choose files"); `:search` module with a reduced provider/result design adapted from TorrentSearch, a dependency-free HTTP helper, a parallel `SearchManager` (25 s per provider) and one provider, `InternetArchive` (archive.org advanced-search API, only items that publish a torrent, result carries the .torrent link, no seeder counts). Android open/share: `magnet:` links, .torrent files (content/file/http/https, MIME application/x-bittorrent or name ending .torrent) and shared text/files are handed to the Transfers screen and never auto-started (`singleTop`). Engine log lines `user: pause <hash>` and `user: remove <hash> deleteFiles=<bool>`.
- Provider API check from the sandbox (WebFetch of `archive.org/advancedsearch.php`, `title:ubuntu AND format:"Archive BitTorrent"`): returned JSON with `response.numFound` 2926 and `docs` items; the fetch tool collapsed the repeated `fl[]` parameters so only `identifier` came back. Whether the real app request returns title, item_size, downloads, mediatype and publicdate is NOT verified. The code falls back to the identifier as the name and omits missing sizes.
- Test plan (owner, all unverified): (1) Search tab: search "ubuntu", expect results with titles and sizes; (2) "Choose files" on a result opens the file list on Transfers; (3) "Download (all files)" starts a transfer; (4) tap a `magnet:` link in a browser and pick Touch Torrent: the magnet appears in the Transfers magnet box, nothing starts by itself; (5) open a .torrent from Files/Downloads with Touch Torrent; (6) share a magnet text to Touch Torrent; (7) pause and remove a transfer and check the log shows `user: ...` lines.
- Not built: TorrentSearch's other providers (scrapers); not verified from here (see KI-008).

## 2026-11-22 — Slice 17 search fixes (CI only; not device-tested) — `b8bd1f0`, CI run 45089579321 (run #43)
- Trigger: owner reported "nothing happens" on Choose files. Screenshots showed `Error: HTTP 401 from archive.org` and `HTTP 403 from archive.org` in the status line above the results, off-screen when a lower result was tapped. First result (ubuntu-20.04-arm64-utm) is a restricted item (files `"private":"true"`), so 401/403 is expected for it.
- Changes: query adds `AND NOT access-restricted-item:true` (sandbox WebFetch: drops that item, 2,844 matches remain); each result shows "Working..." then its own outcome directly below its buttons; HTTP errors name the host actually reached and add a hint for 401/403/404/429.
- CI: success; artifact `Touch-Torrent-debug-43` (31,254,378 bytes). No APK was attached to the chat (the sandbox cannot download CI artifacts).
- NOT verified: whether a public item (e.g. Ubuntu_8.10_portable_german, whose torrent URL answers 302 to a `dn...archive.org` host) downloads in the app. The 403 seen on non-restricted results is unexplained (redirect handling or User-Agent are untested guesses; the sandbox fetch tool returned only "[binary data]" for the redirect target). Owner to retest on -43 and send the per-result message if it still fails.

## 2026-11-22 19:49 — Slice 17 (`Touch-Torrent-debug-43`): Choose files works on a search result (owner screenshots)
- Device: Galaxy S26 Ultra, on mobile data, wifi-only on. Header shows "slice 17: search fixes", so build -43 was running.
- Result: after Choose files on an Internet Archive result, the Transfers tab showed "Loaded the torrent. Tick the files you want...", name `ubuntu-18.04.5-desktop-amd64`, info hash `2ec1c019f283c6d6f215ac4e4a5c5e2cb347913d`, 24 files, 2,216,689,664 bytes, with a tick box per file. So the .torrent fetch (including the archive.org redirect) worked for at least this public item.
- Not tested: Download (all files), the per-result message text under the result (not in the screenshots), other items. No download was started (owner avoiding mobile data).
- Observed: padding files (`.____padding_file/7`, 1,893,886 B) are listed as ordinary files with tick boxes. Cosmetic; candidate to hide.

## 2026-11-22 — Slice 18 editable source list (CI only; not device-tested) — `a39cec2`, CI run 45096764631 (#53)
- CI: success on the first push; artifact `Touch-Torrent-debug-53` (31,281,819 bytes). The workflow only runs `assembleDebug`, so the new unit tests were compiled by nobody and run by nobody.
- Built: provider registry (`ProviderRegistry`) joining the built-in Internet Archive provider with user-added sources; user source list saved in settings (add, enable/disable, remove, at most 20); Torznab provider (`t=search`, category ids, optional key) and RSS/Atom feed provider (`{q}` placeholder, otherwise entries are filtered by the search words); `FeedParser` (RSS 2.0, Atom, Torznab attributes; entries without a magnet or .torrent address skipped; DOCTYPE refused); `http://` allowed only for addresses on the user's own network (private IPv4/IPv6 ranges, localhost, single-word and .local names), `https://` required elsewhere; a legal-use notice on the Add-source form; `network_security_config.xml` permits plain http at platform level (the app-level rule above does the restricting).
- Unit tests written, NOT run: `FeedParserTest` (Torznab item, Torznab error, RSS enclosure, Atom enclosure, DOCTYPE refusal, query filter) and `SourcesTest` (private-host table, source validation).
- Not verified: any real Torznab or RSS source, the Sources UI on a device, the local-network http rule on a device. Presets other than the Internet Archive are not added: their search interfaces have not been checked yet.

## 2026-11-22 — Slice 19 http sources with an explicit warning (CI only; not device-tested) — `f2f64eb`, CI run 45097732591 (#55)
- CI: success on the first push; artifact `Touch-Torrent-debug-55` (31,285,555 bytes). Unit tests still not run (CI only assembles).
- Built: a plain `http://` source outside the local network can now be added after the user ticks "I understand and accept this risk for this source" under a warning that searches, results and any API key can be read by others on the network. The acceptance is stored per source; the source list shows ", not encrypted" next to such sources; results from that source carry the flag so fetching their .torrent file also uses http. Without the tick, adding is refused. Other sources and links keep the rule: http only for the local network, https elsewhere.
- Not verified: the warning screen, the tick box, adding and searching an http source on a device or against a real feed.
- Behaviour to know: opening an `http://` .torrent link from another app (browser or share) is still refused unless the address is on the local network.

## 2026-11-22 — Slice 20 http torrent links and Academic Torrents (CI only; not device-tested) — `b40d091`, CI run 45099418049 (#57)
- CI: success on the first push; artifact `Touch-Torrent-debug-57` (31,287,163 bytes). Unit tests still not run (CI only assembles).
- Built: an `http://` .torrent link opened from another app (browser, share) outside the local network no longer fails; the Transfers screen shows a warning (not encrypted, others on the network could see or change what is fetched) with "Fetch the file anyway" and "Cancel". Nothing is fetched until the user accepts.
- Built: `AcademicTorrents` source, off by default. Evidence (WebFetch of the official pages, 2026-11-22): the API documents no search endpoint; the site says to download `database.xml` and search it offline; `https://academictorrents.com/rss.xml` is an RSS feed of 30 entries whose items have `title`, `category`, `infohash`, `guid`, `link`, `description`, `size` as child elements. The source reads that feed and keeps entries containing the search words, so it only finds the newest 30. Feed parser now also reads an `<infohash>` element to build a magnet.
- Not verified: any of this on a device; whether a bare info-hash magnet from Academic Torrents finds peers (no tracker is added); the size and format of `database.xml` (not fetched), which a full local search would need.
- Linux distribution feeds: none found yet (their sites list downloads on web pages, not in search feeds); not added.

## 2026-11-22 — Slice 21 Academic Torrents full catalog (CI only; not device-tested) — `7c35458`, CI run 45100703117 (#59)
- CI: success on the first push; artifact `Touch-Torrent-debug-59` (31,301,254 bytes). Unit tests (`CatalogFormatTest`, plus the earlier ones) written, NOT run: CI only assembles.
- Evidence for the design (WebFetch, 2026-11-22): `https://academictorrents.com/database.xml` was reported as 3,194,052 characters; the first 100,000 characters held about 235 items, so roughly 7,500 entries (rough extrapolation); item layout matches `rss.xml` (title, category, infohash, guid, link, description, size as child elements). Only the first 100,000 characters were seen; later items are assumed to match. Server headers (last-modified, nightly update) were not seen.
- Built (owner decisions in chat: mobile data allowed, refresh on search when older than a day plus an "Update now" button, paging, licence note): the source downloads the catalog (up to 16 MB allowed), saves a compact copy in the app cache, searches it locally (every word must appear in title or category; at most 1000 matches), refreshes when the copy is over 24 h old, keeps the last good copy if an update fails, and falls back to the newest-entries feed only when no copy exists. Search results now show 50 at a time with a "Show more" button. Each catalog result carries a "check the licence of the data before using it" line. The source is off by default and its list entry names the 3 MB size.
- Not verified: the first download and search on a device, the memory use of reading the file, the "Update now" button, whether an info-hash-only magnet finds peers quickly (no tracker added), and the paging control.

## 2026-11-22 21:51 — Slice 21 (`Touch-Torrent-debug-59`): Academic Torrents catalog search works (owner screenshot)
- Device screenshot after searching "image" with only Academic Torrents ticked: "107 result(s) from Academic Torrents."; first result `National Centers for Environmental Information (poes-essa-noaa-image-files)`, 368.9 GB, with the category and the licence reminder line. More than 30 results, so the full catalog (not the newest-30 feed) was searched; the first download and search worked on the owner's phone.
- Not seen in the screenshot: the "Show more" button and the 50-at-a-time paging (cut off by the keyboard), the "Update now" button, any note about a failed update, and any download or Choose files on a catalog result (no tracker is added to these magnets).
- Observation: single results can be very large (368.9 GB); a size warning before starting a download is a candidate improvement.

## 2026-11-22 21:55-21:58 — Slice 21 (`Touch-Torrent-debug-59`): paging, Choose files and a tracker-less magnet download (owner screenshots and log)
- Paging: the 107-result "image" search showed "Show more (57 more)" under the last of 50 results, as designed.
- Choose files on a catalog (magnet-only) result: the Transfers tab opened with the magnet in the Magnet link box and the message "Magnet link received. Tap Start download (all files) or Fetch metadata (then choose files)." The owner then ticked "Allow downloads on mobile data" (log 21:56:09, session resumed) and tapped Start download.
- Download of `POLEN23E: image dataset for the Brazilian Savannah pollen types` (info hash ee51ec77..., one file `POLEN23E.zip`, 34,561,190 bytes), magnet with no tracker: `addMagnet` 21:57:57 with 172,771,254,272 B free; metadata received 21:57:59 (about 2 s, through the DHT, 187-240 DHT nodes); 10 connections, 2 peers, 2 seeds; downloaded 0.56 MB at +5 s, 3.9 MB at +10 s, 7.2 MB at +15 s, 9.5 MB at +20 s (about 0.5-0.7 MB/s); user paused at 21:58:22 (10.4 MB done), resumed 21:58:28, download continued (per-run counter restarted, known). The log ends at 21:58:37 before completion; completion was not observed.
- Answers an earlier open question: for this data set a magnet containing only the info hash found peers and metadata quickly. One data set only; others may be slower.
- Observed, cause not established: many `PEER_BLOCKED` lines (`[port_filter]` for peers at port 1, including the phone's own addresses; `[ip_filter]` for some incoming connections from two hosting-provider addresses). The app code sets no IP or port filter (searched `engine` and `app`), so this comes from library defaults. The download worked. The lines fill the on-screen log; candidate fix: add the alert to the noisy-alert filter.

## 2026-11-22 — Slice 22 size confirmation and quieter log (CI only; not device-tested) — `f750977`, CI run 45103659020 (#63)
- CI: success on the first push; artifact `Touch-Torrent-debug-63` (31,303,572 bytes).
- Built: "Download (all files)" on a result of 5 GB or more shows the size and the phone's free space under that result and asks "Download everything?" with "Download anyway" and "Cancel"; if the size exceeds the free space it says it will not fit and offers only Cancel (Choose files is unaffected). `PEER_BLOCKED` alerts are no longer written to the on-screen log.
- Not verified on a device: the confirmation, the free-space figure, the quieter log.

## 2026-11-22 — Kiwix investigation (no code written)
- Evidence (WebSearch and WebFetch, 2026-11-22): Kiwix's server software documents an OPDS catalog under `/catalog/v2` (`/entries` with `q`, `lang`, `category`, `count`, `start`, `maxsize`; `/entry/ZIMID`). Kiwix's own announcement says the library offers a direct link, a torrent (recommended for large files) and a hash for each file. The documentation page does not describe the per-entry download or torrent links.
- Not verified: that the public library site serves the same endpoints for apps, the exact torrent link in an entry, and Kiwix's terms for app access. The fetch tool was refused by that site's robots.txt for the catalog path, so no real response was seen.
- Size: ZIM files range from small to very large (the site produces several flavours of Wikipedia); the 5 GB confirmation applies.

## 2026-11-22 — Slice 23 Kiwix source (CI only; not device-tested) — `560ce93`, CI run 45104348941 (#65)
- CI: success on the first push; artifact `Touch-Torrent-debug-65` (31,309,158 bytes). Unit tests (`OpdsParserTest` and the earlier ones) written, NOT run: CI only assembles.
- Evidence (WebFetch of Kiwix's official download rules page, 2026-11-22): the OPDS catalog should be asked for compressed answers and only for what is needed; contact Kiwix if usage is unusual or excessive; BitTorrent is the recommended way to get ZIM files; every file has `.torrent`, `.magnet`, `.btih` and `.meta4` endpoints; torrents announce on `udp://tracker.openzim.org:6969/announce` (inside the .torrent) and use DHT. The catalog address `https://opds.library.kiwix.org/catalog/v2/entries` was taken from text supplied by the owner (the documented paths and query parameters `q`, `lang`, `count` were confirmed in Kiwix's server documentation).
- Built: `Kiwix` source, off by default, named "Kiwix — offline knowledge": one request per search (`q`, `count=100`, `lang` = English plus the phone's language), answers kept for 10 minutes, results show the .torrent address derived from the catalog entry's download link (`.meta4` or `.zim` becomes `.torrent`), size from the link's length, and a note that a Kiwix reader is needed to open the .zim file, plus language, summary and licence text when the entry has them.
- Not verified: any real answer from the catalog (the fetch tool was refused by the site's robots.txt, so the entry layout is assumed from the OPDS format and the unit test sample is synthetic); that the derived .torrent address exists for every entry; compression (relies on the platform HTTP client's automatic gzip); anything on a device.

## 2026-11-22 22:27-22:31 — Slice 23 (`Touch-Torrent-debug-65`): Kiwix source finds a file; the download got almost no data (owner screenshot and log)
- Search through the Kiwix source worked far enough for the owner to open a file list: `hermeneutics.stackexchange.com_en_all_2026-10.zim`, 1 file, 199,855,163 bytes, info hash 2a8a2fe5.... So the catalog entry was read and the derived .torrent address fetched and parsed on the device (one entry only).
- Download (22:30:49, mobile data allowed, 172.6 GB free): in the next 37 s the log shows `conn` 12 then 10 then 0, `peers=0 seeds=0`, `listPeers` 14-15, `candidates` up to 12, and only 470 B downloaded. DHT had 115-188 nodes. The status line showed `tracker=''` (also empty on the healthy Academic Torrents download, so not informative). No tracker alert of any kind appeared. The screenshot shows DOWNLOADING 0%, peers 0, seeds 0.
- Conclusion so far: NOT established. Not enough time observed (37 s), and a blocked-peer cause could not be seen because slice 22 had hidden those alerts. Candidate causes: a thin swarm for this file, peers that cannot be reached, the torrent's trackers not answering, peers blocked by the library's filters.
- Slice 24 (`1c8fa6d`, CI run 45106759961 #68, artifact `Touch-Torrent-debug-68`, 31,310,913 bytes; CI only): the log now shows, when a torrent is added, how many trackers it has (first three addresses) and how many web seeds; blocked-peer alerts are logged again but only the first 5 and then every 25th, with a running count. First attempt (`a968915`, run 45106617115 #67) failed to compile: `TorrentInfo` has no `trackers()` or `webSeeds()` in libtorrent4j 2.1.0-39; they are `trackers()` and `urlSeeds()` on `TorrentHandle` (checked in the library source, confirmed by the passing build).

## 2026-11-22 22:48 — Slice 24 (`Touch-Torrent-debug-68`): a different Kiwix file downloads normally (owner screenshot and log)
- File: `gutenberg_en_lcc-pd_2026-11a.zim`, 1 file, 20,763,448 bytes, info hash 60ca4f9c.... Session was waiting for network permission when the transfer was added; the owner allowed mobile data at 22:48:38 and the download started at once.
- Log line from slice 24: `added 60ca4f9c: 0 tracker(s) [], 0 web seed(s)`. So the .torrent file Kiwix serves for this entry carries no tracker and no web seed; peers are found through the DHT only.
- Speed: 9 connections, 5 peers, 2 seeds within 3 s; 1.08 MB at +3 s, 7.0 MB at +8 s, 19.8 MB at +13 s; the screen showed 1,226,695 B/s and 40% shortly before. User paused at 22:48:51 with 19.78 MB (about 95%) done and resumed at 22:48:56; after the resume the per-run counter restarted and by 22:49:06 there were 2 connections but no working peers yet (reconnecting, about 10 s as in earlier pause/resume tests). Completion was not observed in the log.
- `PERFORMANCE: max outstanding piece requests reached` appeared three times during the fast part (library warning, harmless here).
- Blocked peer: `172.59.71.70:0 [port_filter]` is the phone's own external address with port 0, so the blocked-peer lines seen earlier are most likely invalid peer entries (ports 0 and 1) and not a real peer problem. Not proven for the earlier `ip_filter` lines.
- Effect on KI-010: another Kiwix file downloaded normally, so the Kiwix path works in general; why the 200 MB `hermeneutics` file found no working peers is still unexplained (possibly a thin swarm).
- Idea, not built: Kiwix's rules page lists `udp://tracker.openzim.org:6969/announce` as the tracker for catalog torrents; since the served .torrent has none, adding it for Kiwix results might find peers faster.

### Correction and follow-up (22:51 screenshot)
- The "about 95%" above was taken from the per-run byte counter, which restarts on resume. The real progress shown on screen was 80%.
- At 22:51, about two minutes after the resume, the transfer was still at 80% with 0 peers, 0 seeds and 0 B/s. So after a pause/resume the DHT-only Kiwix torrent did not find peers again within that time. This supports trying the documented Kiwix tracker (not built, awaiting owner approval).

## 2026-11-22 22:58 — Slice 25 (resume asks for peers): pushed, awaiting CI and device test
- Cause found by reading the code: `resume()` only cleared the pause flag; it never asked trackers or the DHT for peers, so a DHT-only torrent could sit at 0 peers after a resume (owner saw this on the Gutenberg Kiwix file at 80%).
- Change: after resume, `forceReannounce()` and `forceDHTAnnounce()`, with a log line `resume <hash8>: asked trackers and DHT for peers`.
- Not yet proven to fix the stall. Device test: pause and resume a Kiwix download and look for that log line and peers returning; also resume an Internet Archive download.
- Kiwix tracker idea still not built (owner chose resume fix first).


## 2026-11-23 UTC — On-device website source imports (CI only)
- Branch claude/phone-provider-imports; base b10acbe; source 15de8f5; draft PR #1.
- Run https://github.com/mrmundysr-sudo/Touch_Torrent/actions/runs/45111265792 (#74) succeeded. Search unit-test task executed (including new definition/parser/persistence cases and existing feed/catalog tests), then APK assembly and validation passed.
- Artifact Touch-Torrent-debug-74, ID 14789108512; APK was retrieved and revalidated with the shared delivery script. Original CI ZIP digest matched published SHA-256.
- No device test yet. Check file/link imports, invalid files, test preview/save, restart persistence, disable/remove, existing RSS/Torznab and search-to-download.
- Scope/limits and work evidence: reports/2026-11-23-website-source-imports.md and ../WEBSITE_SOURCES.md.

## 2026-11-23 UTC — Five restored built-in search sites
- Application source 7282fa9 on claude/phone-provider-imports. Run 45112773847 (#76) passed search-module tests, APK assembly and validation.
- Fixtures cover the five adapters, invalid hashes, JSON numeric/string fields, empty results, detail-page deferral and challenge-page errors.
- Network probes here returned 200 for LinuxTracker, TorrentsCSV, Nyaa and apibay.org, 403 for 1337x. Actual LinuxTracker/Nyaa HTML matched the restored selectors; one LinuxTracker details page contained a magnet.
- Retrieved CI artifact Touch-Torrent-debug-76 (14790317966), verified published ZIP digest and APK package/signature/launch/dex/size with shared delivery tooling. Not device-tested.
- Next: source toggles, search, permitted download and Choose files on phone; 1337x may remain blocked. See reports/2026-11-23-restored-search-providers.md.

## 2026-11-23 UTC — Version 2 imported source definitions
- Source 1d3b5f6, CI run 45115823393 (#78): search unit tests executed successfully, APK assembly and validation passed.
- New fixtures cover JSON arrays/paths and numeric fields, explicit empty sentinel, invalid responses/hashes, same-host deferred detail links, magnet extraction and v1/v2 round trips.
- Retrieved CI artifact Touch-Torrent-debug-78, ID 14792080083; published ZIP digest matched and APK revalidated via shared delivery tooling. Not device-tested.
- Owner device next: import a JSON definition; test/save; download a permitted result; import LinuxTracker details definition and check Choose files/Download. 1337x may return 403.
