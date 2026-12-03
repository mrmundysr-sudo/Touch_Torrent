# Branch Status and Development Handoff

Verify this handoff against live GitHub state before choosing a base. Never assume main contains the latest app.

## Website import assignment — 2026-11-23 UTC
- Default branch: main (planning documents only).
- Existing app branch: claude/phase1-foundation, b10acbee31c4b833f5880214eb8a956a99b25539 at assignment start.
- New isolated branch: claude/phone-provider-imports.
- Application source commit: 15de8f5303101c4b2099878648ace4956be0ec06.
- Base includes slice 25's resume reannounce fix. dev/phase1-foundation had no unique commits and was 72 commits behind the base.
- Draft review: https://github.com/mrmundysr-sudo/Touch_Torrent/pull/1 (base: claude/phase1-foundation).
- Build/test workflow: AutoBuild (dev branches), run 45111265792 (#74), success, verified for 15de8f5.
- Latest verified APK: Touch-Torrent-debug-74, source 15de8f5, artifact ID 14789108512; package/signature/dex/launch validation passed; not device-tested.
- Baseline successful APK: slice 25 b10acbe, run 45108891920 (#72).
- No merge or release performed.

## Implementation and next check
Website definition import from Android document/HTTPS link; destination review, test search, preview then save.
RSS retained; optional Torznab under Advanced connections. Built-in providers and IDs preserved.
Read docs/WEBSITE_SOURCES.md and docs/knowledge/reports/2026-11-23-website-source-imports.md.

Verify on a phone: import file/link; reject invalid file; preview search; save; enable/disable/remove;
restart and verify persistence; confirm existing feeds still search and downloads still work.
Definitions describe static HTML result pages with direct download links. No working website preset is bundled.

## Follow-up — restored built-in sources
- Owner requested LinuxTracker, TorrentsCSV, Nyaa, 1337x and The Pirate Bay directly in this fork; all five registered and initially enabled.
- Latest application source / APK: 7282fa987c22e26f6f122f96e857bc9d933a0cfb, run 45112773847 (#76), success. Artifact Touch-Torrent-debug-76, ID 14790317966.
- Tests, assembly and retrieved APK validation passed; no physical-device test yet.
- LinuxTracker/1337x resolve detail-page magnets on Download/Choose files. Four source endpoints/layouts responded in environment checks; 1337x returned HTTP 403. No browser challenge solver added.
- Existing imports, feeds and other built-ins preserved. Source remains claude/phone-provider-imports; PR #1; no merge/release.
- Read reports/2026-11-23-restored-search-providers.md for evidence and next device checks.

## Follow-up — version 2 imported sources
- Latest application source: 1d3b5f69b5339767c02e78508b84fd8851bef19e on claude/phone-provider-imports.
- CI run 45115823393 (#78) succeeded; search tests, APK assembly and validation passed. Artifact Touch-Torrent-debug-78, ID 14792080083; retrieved and revalidated.
- Imported definitions now support JSON API mappings/info hashes and deferred same-host details-page magnets. Both download actions support the new path. Import test checks one deferred magnet before Save.
- Version 1 compatible; built-ins/feeds retained. Four version 2 example files in docs/provider-examples.
- Device tests pending; 1337x may remain blocked. No homepage autodetection, login, JavaScript or challenge solver.
- No merge/release. Work report: docs/knowledge/reports/2026-11-23-imported-json-and-details.md.
