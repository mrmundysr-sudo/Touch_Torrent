# Touch Torrent — Three-Phase Development Plan

## Scope and status
Owner-selected direction: custom Android app using TorrentSearch search code, libtorrent4j, and our own screens. This assignment initializes planning documents and the studio template only; no application implementation or release is performed here. The following is the agreed build brief for Claude. Follow CLAUDE.md when beginning an implementation assignment.

## Foundation
- Repository: https://github.com/mrmundysr-sudo/Touch_Torrent
- Search: https://github.com/prajwalch/TorrentSearch
- Engine: https://github.com/aldenml/libtorrent4j
- GitHub is the single source of truth. Verify live branches, current dependencies, compatibility and licenses before implementation.
- Preserve required copyright/license notices; audit reused code and transitive dependencies.
- Downloads run directly on the phone, with no required backend or paid service.
- Identify external metadata service terms, keys, limits and attribution before adopting a dependency.
- Separate search, downloads, media metadata and presentation. Prefer verified compatible studio components after source inspection.
- Build on an isolated development branch. No automatic merges or releases.

## Phase 1 — Working search and reliable downloads
Use a simple readable temporary interface.

- [ ] Search across verified working providers; enable/disable controls and clear provider errors. (Slice 16: framework, Search tab and Internet Archive provider built and CI-verified, awaiting device test; further providers need an owner decision, see KI-008.)
- [ ] Results: title, size, seeders, provider, sorting and filtering. (Slice 16: title, size, provider, category, sorting and category filter; no seeder counts from the Internet Archive; awaiting device test.)
- [ ] Magnet links and .torrent imports, including Android share/open actions. (Magnet "Start download" built in slice 13 and verified on the owner's phone 2026-11-22 (metadata, download, pause/resume); .torrent import works; open/share intents built in slice 16, awaiting device test.)
- [ ] Retrieve metadata and allow individual file selection before downloading.
- [ ] Transfer list with progress, speed, status and actionable failure messages.
- [ ] Pause, resume, cancel; distinguish removing a transfer from deleting its files.
- [ ] Background downloads with progress notifications and notification controls.
- [x] Persistent transfer state and recovery after process/app restarts. (Slice 13; owner-confirmed on one phone 2026-11-22 for pause, close, reopen, continue; edge cases open, see KI-006.)
- [ ] Remembered download-folder selection; dedicated app folder by default where Android permits.
- [ ] Available-space checks and graceful storage errors.
- [ ] Basic upload/download speed limits, Wi-Fi-only mode and seeding controls.
- [ ] Open/share completed files.
- [ ] Built-in file manager (DEC-008): browse the app's download folder; open, share, rename, delete; torrent-aware actions (delete file and torrent together, seeding state); copy or move a finished file out to Downloads or a user-picked folder; import a file in. No all-files storage permission. Optional later: document provider so other apps can pick our files.
- [ ] Correct Android storage permissions and background-service behavior for supported versions.

### Acceptance
Demonstrate search-to-download, file selection, background operation, pause/resume, restart recovery and access to completed files using lawful test torrents. Verify network interruption, permission failures and low storage. Deliver an installable APK from successful GitHub Actions, identifying repository, branch, source commit and run. Follow the shared APK delivery standard and distinguish CI validation from actual device tests.

## Phase 2 — Advanced downloads and visual media data

### Download management
- [ ] Queue ordering, simultaneous-transfer limits and individual file priorities.
- [ ] Global/per-transfer speed controls where supported.
- [ ] Seeding ratio/time limits with clear stop conditions.
- [ ] Scheduled downloading.
- [ ] RSS/Atom feeds, optional automatic-download rules and duplicate prevention.
- [ ] Sequential downloading and basic preview/playback of supported media with buffering status.
- [ ] Safe movement of completed downloads and storage-location changes.
- [ ] Tracker management, peer details, connection limits and supported proxy/IP-filter settings.
- [x] Optional Torznab connections to the user's Jackett or Prowlarr instance (slice 18, CI only; not tested against a real feed).
- [ ] Result deduplication, provider timeouts, cancellation and partial results.
- [ ] Exportable diagnostics with credentials/sensitive information redacted.
- [ ] Improved battery, connectivity and interrupted-transfer handling.

Do not label a proxy as a VPN or imply guaranteed anonymity.

### Media identification and artwork
Build a visual media data foundation across search, active downloads and completed library:
- [ ] Movies: posters, matched title, year and available descriptive information.
- [ ] TV: series artwork, show title and season/episode details where identifiable.
- [ ] Music: album covers, artist, album title and track information when available.
- [ ] Other files: category icons or available thumbnails.
- [ ] Evaluate metadata/artwork sources, licenses, terms, attribution, keys and limits for private testing and potential distribution. Public accessibility does not establish reuse rights.
- [ ] Normalize messy torrent names. Treat matching as an estimate; distinguish uncertain matches.
- [ ] Keep original filenames and technical details accessible.
- [ ] Allow correction/removal of incorrect matches and persist corrections.
- [ ] Distinguish years, editions, seasons, episodes and album releases where possible.
- [ ] Actual selectable files come from torrent metadata; do not assume an external album track list describes the torrent contents.
- [ ] Asynchronous loading, bounded artwork/metadata caches and controlled API request rates.
- [ ] Metadata outages must not block searching/downloading; provide clean fallback artwork.
- [ ] Read embedded tags/covers from completed music files when available.
- [ ] Preserve media associations from results through active transfers to completed library.
- [ ] Basic working artwork presentation now; final styling in Phase 3.

### Acceptance
Verify queues, schedules, RSS duplicate prevention, storage moves and interruption recovery. Demonstrate movie/TV/music matching, caching, manual correction, missing-artwork fallbacks and metadata outage handling. Report unsupported engine features and Android restrictions explicitly. Deliver updated APK from successful CI.

## Phase 3 — Apply our visual app builder design
The owner will create and supply approved visual direction/assets using the visual app builder. Keep temporary UI usable and colors, typography, spacing, icons, backgrounds and card layouts replaceable until then.

### Target experience
- [ ] Visual media browser: movie posters, TV artwork and album covers.
- [ ] Poster grids/album cards for applicable search results.
- [ ] Artwork-based active-download cards with readable progress overlays.
- [ ] Completed library organized into useful media categories.
- [ ] Easy access to original filenames, file sizes, seed counts and transfer details.
- [ ] Compact list-view alternative.
- [ ] Clean fallbacks for unidentified media and other file types.

### Integration
- [ ] Map approved visuals to all screens/navigation.
- [ ] Modular replaceable assets; preserve verified engine/search behavior.
- [ ] Real Android controls/live text; no essential labels/data embedded in backgrounds.
- [ ] Screen-size adaptation, system insets, keyboard handling and scrolling.
- [ ] Accessible touch targets, contrast and text scaling.
- [ ] Approved transitions/download animations respecting reduced-motion preferences.
- [ ] Loading, empty, error, permission, metadata-fetching, downloading, paused, seeding and completed states.
- [ ] Required artwork-source attribution.

### Acceptance
Compare screens with approved designs, including fallbacks and supported sizes. Recheck search, file selection, background transfers, pause/resume, restart recovery and open/share. Deliver final APK with repository, branch, commit and successful Actions run.

## Workflow and evidence
Complete phases as reviewable milestones. Record build instructions, progress, tests, known issues, licenses and external service setup. Compilation alone does not prove runtime behavior. Separate automated checks from device testing.

Read relevant docs/knowledge and component registry before substantial implementation. Write dated work reports afterward, update testing/issue registers, and promote only verified reusable findings. Do not modify other repositories without authorization.

## Open implementation questions
App package ID, minimum Android version, exact dependencies/provider availability, metadata sources and distribution/monetization remain to be established. Do not silently adopt paid services.

## Owner-authorized extension — website source imports (2026-11-22)
- Add and test source definitions directly on Android, without a separate server.
- Preserve RSS/Atom and Torznab settings; make website imports the first option and Torznab advanced.
- Implemented on `claude/phone-provider-imports`; CI and device verification tracked in branch handoff.
- Definition schema and supported limitations: docs/WEBSITE_SOURCES.md.

## Owner-authorized extension — restored built-in sources
- Restore LinuxTracker, TorrentsCSV, Nyaa, 1337x and The Pirate Bay on claude/phone-provider-imports.
- Keep existing providers and imports. Verify parsers, build and download-resolution wiring; distinguish synthetic tests from live site/device verification.
