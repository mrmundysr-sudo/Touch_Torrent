# Touch Torrent — Feasibility Audit and Phase 1 Proposal

Status: **Proposed — awaiting owner approval. No application code exists yet.**
Date: 2026-11-21. Base: `main` @ `c0ff62836826f04717707679632f4cb05a82a86d` (only branch; docs-only).

## 1. Verified facts (with source)

| Item | Finding | Source |
|---|---|---|
| TorrentSearch license | MIT, © 2026 Prajwal Chapagain. Copyright + license text must be kept in copied code and in an in-app notices screen. | `LICENSE` in clone @ `f12ddea` (2026-11-20) |
| TorrentSearch version | 0.5.2 (versionCode 19), minSdk 25, targetSdk 37 | `app/build.gradle.kts` |
| TorrentSearch structure | A single `:app` module, **not a library**. Search code lives in `provider/` (abstraction: `SearchProvider`, `TorrentDetailsProvider`, `MagnetUriProvider`…) and `providers/` (~28 site scrapers incl. a built-in `TorznabSearchProvider`). Its UI is Compose + Material 3, with Koin DI, Room, Ktor/OkHttp, Jsoup. | source tree |
| libtorrent4j license | MIT | GitHub repo page |
| libtorrent4j version | `org.libtorrent4j:libtorrent4j:2.1.0-39` is the latest on Maven Central (index last updated 2026-02-07). Per-ABI artifacts `libtorrent4j-android-{arm,arm64,x86,x86_64}`. ABIs: armeabi-v7a, arm64-v8a, x86, x86_64. | Maven Central metadata; README |
| Not yet verified | libtorrent4j minSdk; **16 KB page-size alignment of its `.so` files** (matters for Android 15+ devices with 16 KB pages); exact libtorrent core version; transitive licenses (libtorrent is BSD-3, Boost, OpenSSL/Apache-2 terms apply to the native bundle). | needs Gradle resolution on CI |
| Not yet verified | Which of the ~28 providers currently work. Provider sites change often; this needs live requests from a device/CI with open internet. | cannot be done from this session |

## 2. Integration approach (proposed)

TorrentSearch cannot be added as a dependency. Proposed: **vendor its search layer** (`provider/`, `providers/`, `domain/model`, `network`, `torznab`) into a separate Gradle module `:search`, keeping per-file MIT headers and adding `THIRD_PARTY_NOTICES.md`. Its UI, ViewModels and DI are not copied; we write our own.

Module layout (keeps the required separation):

- `:search` — vendored providers, result model, dedup, timeouts, cancellation. No Android UI.
- `:engine` — libtorrent4j wrapper: session, magnet/.torrent metadata, file selection, speed limits, resume data, alerts to Kotlin Flows. No UI, no search.
- `:media` — (Phase 2) name normalization, metadata/artwork sources, caches. Independent of `:engine`/`:search`.
- `:app` — foreground service, Room persistence, Compose screens, theme tokens in one replaceable package for Phase 3.

## 3. Proposed decisions (need approval; recorded as Proposed in DECISIONS.md once approved)

1. Package ID: `com.mundymorning.touchtorrent`.
2. minSdk 26 (Android 8.0; simpler notification channels and Java time) vs TorrentSearch's 25. targetSdk 35 initially, since libtorrent4j native 16 KB support is unverified; raise after verification.
3. Download location: default app-specific external dir (`getExternalFilesDir`), which needs no permission. User-chosen folder through the Storage Access Framework; because libtorrent needs file paths, SAF folders will download to app storage first and then copy, which makes this a documented limitation. No `MANAGE_EXTERNAL_STORAGE`.
4. Background: foreground service type `dataSync`, with `POST_NOTIFICATIONS` runtime permission on Android 13+. Note that Android 15 limits `dataSync` foreground services to about 6 hours per 24 h, so long transfers need handling; a plan is to be documented, not hidden.
5. Metadata sources for Phase 2 are not chosen. Candidates to audit: TMDB and MusicBrainz + Cover Art Archive. My recollection (unverified, to be checked against their current terms before any adoption) is that TMDB needs an API key and attribution and restricts commercial use, and that MusicBrainz has a roughly 1 request/second limit and requires a descriptive User-Agent. Nothing is adopted until terms are reviewed.

## 4. Limits of this working session

- No Android SDK in the sandbox; Maven Central and Google Maven are blocked from the shell, so **nothing can be compiled or unit-tested here**.
- The sandbox GitHub token is invalid for the `gh` CLI, so I cannot read Actions runs or artifacts directly.
- No device or emulator, so every runtime acceptance item (download, pause/resume, restart recovery, network loss, low storage, permissions) must be tested on your phone or in CI-run instrumented tests.

Consequence: I can write code and CI, push a branch, and you (or a connected tool) report back the Actions result. I will **not** claim an item works because it compiles, and I cannot attach an APK I did not see built.

## 5. Phase 1 milestones (proposed order)

1. Gradle skeleton + CI workflow (debug APK artifact) — first build proves toolchain and dependency resolution.
2. `:engine` + Room persistence + foreground service (add magnet, metadata, file select, pause/resume, recovery).
3. `:search` vendoring + provider list/errors + sort/filter.
4. Settings (folder, limits, Wi-Fi only, seeding), storage checks, open/share.
5. Test plan with lawful torrents (e.g. Ubuntu/Debian ISOs, Internet Archive public-domain items) and a device-test checklist.

Per-milestone CI result is recorded in `docs/BRANCH_STATUS.md` only after verification.
