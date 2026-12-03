# Touch Torrent — Decision Log

## DEC-001 — Custom Android foundation
- Status: Approved product direction
- Date: 2026-11-21
- Decision: TorrentSearch search code + libtorrent4j + our own interface.
- Approved by: Matthew Mundy in project conversation.
- Rationale: Custom long-term foundation with on-device downloading.
- Alternative considered: Fork LibreTorrent.

## DEC-002 — Three-phase build
- Status: Approved planning direction
- Date: 2026-11-21
- Decision: Phase 1 essential transfers; Phase 2 advanced functions and media artwork data; Phase 3 visuals supplied through the owner's visual app builder.
- Approved by: Matthew Mundy in project conversation.

## DEC-003 — Visual media experience
- Status: Approved planning direction
- Date: 2026-11-21
- Decision: Movie/TV posters, music album covers, correction of matches, fallback art and original filename access.
- Approved by: Matthew Mundy; requested inclusion in Claude brief.

## DEC-004 — Repository initialization
- Status: Approved
- Date: 2026-11-21
- Decision: Add Mundy-App-Template and the project brief to mrmundysr-sudo/Touch_Torrent.
- Approved by: Matthew Mundy in this assignment.
- Scope: Documentation/template setup only; no app implementation or release.

## DEC-005 — Phase 1 technical defaults
- Status: Approved by owner ("Approved", 2026-11-21) against the proposal in docs/FEASIBILITY_AUDIT.md
- Decision: package ID `com.mundymorning.touchtorrent`; minSdk 26; targetSdk 35 (raise after libtorrent4j 16 KB page-size support is verified); default storage in app-specific external dir with a documented copy-based flow for user-picked SAF folders; no all-files access; foreground service (`dataSync`) with a documented Android 15 time-limit plan; vendor TorrentSearch's search layer (MIT) into a separate module rather than depend on it.
- Not approved/open: metadata and artwork sources (Phase 2), final visuals (Phase 3), distribution.

## DEC-006 — CI and verification model
- Status: Assumed, owner to confirm
- Decision: builds run on GitHub Actions via the shared Touch AutoBuild workflow (pinned to reviewed hub release v1.2.0, 9388963; an earlier pin to hub HEAD ee38c46 failed with 'workflow was not found' on run 44970062542, cause not established). Development branches use the `claude/` prefix so the caller triggers. The sandbox cannot compile Android or read Actions runs; results must be confirmed from live run data before any "builds" claim.
- Note: onboarding this repo in the hub's `autobuild/projects.yml` is a change to another repository and has NOT been made; needs owner approval.

## DEC-007 — Network, seeding and upload defaults
- Status: Approved by owner (chat, 2026-11-22)
- Decision: downloads run on wifi only by default, with a clear "allow mobile data" setting that shows a data-usage warning before it is turned on; a completed transfer stops uploading by default and seeds only when the user resumes it; an optional upload speed limit, off by default. A no-peers notice appears when the DHT finds no nodes for 30 s (network may block UDP, e.g. hotel wifi; KI-004).
- Not decided: seeding ratio/time limits, per-transfer speed limits, download speed limit, mobile-data usage counter.

## DEC-008 — Built-in file manager instead of depending on Touch File Manager
- Status: Approved by owner (chat, 2026-11-22)
- Decision: Touch Torrent gets its own file manager for downloads, covering torrent files as well as ordinary files, added to Phase 1 scope. It does not depend on or reuse the Touch File Manager repo.
- Evidence: mrmundysr-sudo/Touch_File_Manager (read-only inspection, 1 commit 1a87c15) is a 196-line prototype, package `com.example.filemanager`, built on MANAGE_EXTERNAL_STORAGE (rejected in DEC-005), no file actions, and its README states Android blocks /Android/data even with that permission, which is where Touch Torrent downloads live. The central registry (Touch-Modules `registry/components.json`, commit 3f4e5ed) lists no components yet, so there was nothing to reuse.
- Not decided: copy vs move defaults, document provider timing (see open questions).

## DEC-009 — No app login in Phase 1
- Status: Approved by owner (chat, 2026-11-22: "Agreed please continue")
- Decision: Touch Torrent has no user accounts or login. Search, magnet and .torrent downloads and the file manager work without one, and the app has no required backend. Items that need an Internet Archive login (access-restricted) are hidden from search.
- **Proposed** (not approved, not built): optional per-provider login (e.g. a private tracker or the user's own archive.org account), off by default, credentials in Android encrypted storage.

## DEC-010 — Search is not held back by wifi-only
- Status: Approved by owner (chat, 2026-11-22: "No always works")
- Decision: search and fetching a .torrent file for the file picker always work, on wifi or mobile data. Wifi-only applies to torrent transfers (download and upload). The setting's label should say so (change not yet built).
- Search providers: keep the Internet Archive as the only provider for now. Adding others is under discussion with the owner (see KI-008); nothing is approved.

## DEC-011 — Distribution plan and positioning
- Status: Approved by owner (chat, 2026-11-22: "Agreed") for the plan below; items marked Proposed are not approved.
- Decision: aim first at the Google Play Store, with a direct APK from the owner's own website as the fallback. F-Droid is not a target. If the two channels differ they are separate, clearly labelled builds from the same code, never a hidden switch. The app is positioned for legal use (students, researchers, open data, Linux images, public-domain and open-licence media); store text, in-app wording and website text stay consistent with that. A short legal review is recommended before a store submission (Claude is not a lawyer).
- This repository contains only providers for legal sources.
- **Proposed** (not approved, not built): an editable source list with checked legal presets (Internet Archive; Academic Torrents and Linux distribution feeds after their APIs are checked); user-added sources in Torznab or RSS/Atom form with add/edit/disable/remove and a legal-use notice; a provider registry; Hugging Face over HTTPS as a separate scope item.

## DEC-012 — Working agreement: sensitive discussions stay in chat
- Status: Approved by owner (chat, 2026-11-22)
- Decision: discussions about store policy, legal risk or distribution strategy are held in the chat only. They are not written into this repository, its docs, commit messages, work reports or the app. The repository records only neutral outcomes (what was decided and what was built), in plain technical wording.

## Open questions
Package ID; minimum Android version; provider reliability; dependency versions; metadata services and terms; final visuals; distribution and monetization.

## History
2026-11-21: Initial project-specific decisions recorded. Future changes should append decisions and retain superseded history.

## DEC-013 — On-device website definition imports
- Approved by owner in chat, 2026-11-22: implement on a new branch.
- Import data-only JSON provider definitions from an Android document or HTTPS link; review and test before saving.
- Keep existing built-in sources, RSS/Atom and optional Torznab; put Jackett/Prowlarr under Advanced connections.
- Version 1 supports static HTML search results with direct magnet or HTTPS torrent links. No remote executable plugins.

## DEC-014 — Restore five built-in search providers
- Approved by owner in chat, 2026-11-22: add the previously discussed LinuxTracker, TorrentsCSV, Nyaa, 1337x and The Pirate Bay sources to this development fork.
- Selectable built-in providers enabled initially, retaining existing source controls, feeds and definition imports.
- Adapt upstream endpoints/selectors to the app's result model; resolve detail-page magnets only on selection.

## DEC-015 — Extend imported source definitions
- Approved by owner in chat, 2026-11-23: add JSON API parsing and deferred details-page magnet retrieval to user-imported sources and deliver an APK.
- Version 2 adds HTML/JSON formats, simple dotted JSON field mappings, info-hash magnet construction and same-host details selectors. Version 1 stays readable.
- Import testing checks one deferred details page before Save; no JavaScript, login or browser-challenge solver added.
