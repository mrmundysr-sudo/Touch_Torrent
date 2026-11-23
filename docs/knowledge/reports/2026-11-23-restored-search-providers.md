# Work Report — 2026-11-23 UTC — Restored built-in sources

**Status:** CI verified; awaiting owner device test.
**Branch:** claude/phone-provider-imports
**Base:** 14a5c468a3d805cfc69e320ba6f3c6debc4797da (website import branch).
**Application source:** 7282fa987c22e26f6f122f96e857bc9d933a0cfb.
**Authorization:** Owner requested restoration of the previously discussed TorrentSearch sites directly in the fork.

## Changes
- Built-in LinuxTracker, TorrentsCSV, Nyaa, 1337x and The Pirate Bay, initially enabled and individually selectable.
- Adapted upstream TorrentSearch fb9e66c endpoint layouts, CSS selectors and category mappings; retained MIT attribution.
- JSON search adapters for TorrentsCSV and The Pirate Bay; HTML adapters for LinuxTracker, Nyaa and 1337x.
- LinuxTracker/1337x details-page magnets resolve only on Download/Choose files. Both search action paths are wired to the resolver.
- Existing Internet Archive, Academic Torrents, Kiwix, RSS, Torznab and website-definition imports preserved.
- Six parser/registration tests added, covering JSON numbers/sentinels, invalid hashes, direct links, deferred results and challenge-page errors.
- No new dependency needed; existing jsoup and org.json reused. Central registry was previously inspected and contains no reusable provider module.

## Verification
- git diff --check passed.
- Synthetic parser tests and assembly: CI run https://github.com/mrmundysr-sudo/Touch_Torrent/actions/runs/45112773847 (#76, success for 7282fa9; search-module tests and assembly passed).
- Basic HTTPS probes from this environment using the query `ubuntu`: LinuxTracker 200, TorrentsCSV 200, Nyaa 200, apibay.org 200, 1337x 403.
- Actual returned JSON shapes: TorrentsCSV object with 25 torrents and expected fields; The Pirate Bay array with 100 entries and expected fields.
- jsoup 1.24.1 applied to fetched HTML: LinuxTracker selectors matched 25 rows/titles; Nyaa matched one row/title. A LinuxTracker result details page answered 200 and contained a magnet link.
- These probes establish endpoint/layout availability here, not successful app searches or downloads on the owner's phone.

## Limits / next device test
- 1337x is selectable but blocked this environment (HTTP 403); no challenge solver, login or mirror substitution added.
- Sites can change layouts or become unreachable. Per-provider search errors remain visible without hiding other providers' results.
- Test all five source toggles, a search and a permitted download/file selection on the phone, particularly LinuxTracker's deferred magnet path.
- API response availability and parsers are not proof a torrent has reachable peers.
- No merge or release performed. Draft PR #1 remains the review surface.

## APK delivery evidence
- Artifact Touch-Torrent-debug-76, ID 14790317966. Downloaded via the GitHub connector and validated with the unmodified shared delivery script using the same loopback transport described in the preceding import report.
- Original ZIP matched published SHA-256 b12e0704850a8481ea276854d7a2e88899535281e6c95a25a4d856734bde2dbd.
- APK SHA-256 starts cef5b8b78a19194c; package com.mundymorning.touchtorrent.debug, launch activity, signature, dex and size checks passed.
- CI artifact, not a local build. Physical-device testing remains pending. Later documentation updates are not included in source 7282fa9.
