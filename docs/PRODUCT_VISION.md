# Touch Torrent — Product Vision

## Product identity
- Working name: Touch Torrent
- Studio: Mundy Morning Studios
- Promise: Search, select, download and organize torrents directly on Android through a visual media experience.
- Initial use: Owner's private Android testing; potential later distribution is undecided.
- Foundation selected by owner: TorrentSearch search code + libtorrent4j + our own interface.

## Selected product direction
- Phase 1: reliable search and essential on-device downloads.
- Phase 2: advanced transfers and movie/TV/music identification with poster and album artwork.
- Phase 3: apply approved visuals supplied through the owner's visual app builder.
- No required backend or paid service.
- Technical details and original filenames remain accessible; artwork matches can be corrected.
- Follow docs/DEVELOPMENT_PLAN.md for full scope and acceptance criteria.

## User journeys
1. Search → inspect result → choose torrent files → choose folder → download.
2. Monitor/pause/resume transfers → open/share completed files.
3. Browse media artwork → inspect original details → correct an incorrect match.
4. Recover interrupted transfers and continue without artwork services when unavailable.

## Platform and UX
Android first. Simple functional temporary screens precede final artwork. Keep presentation modular, readable, accessible and independent of engine behavior. Media thumbnails are content artwork; final app chrome/design arrives in Phase 3.

## Reuse
Inspect source, licensing and compatibility of upstream projects and the central studio component registry before integrating code.

## Open decisions
Package ID, supported Android versions, metadata/artwork sources, final visual assets, monetization and public distribution are undecided.

## Authorization
Current repository task: install the studio template and record the three-phase build brief. No implementation or release is part of this initialization task.
