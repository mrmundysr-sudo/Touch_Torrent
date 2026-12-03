# Third-Party Notices

Keep this file and per-file headers current. An in-app "Open-source notices" screen will be added in Phase 1.

## libtorrent4j
- Source: https://github.com/aldenml/libtorrent4j, version 2.1.0-39 (Maven Central `org.libtorrent4j`)
- License: MIT (per repository page; full text to be copied from the project's LICENSE before release)
- Bundles native libtorrent and its dependencies (Boost, OpenSSL and others). Their licenses are **not yet audited**; see docs/FEASIBILITY_AUDIT.md.

## TorrentSearch (toolchain reference; provider/result design adapted in the `:search` module)
- Source: https://github.com/prajwalch/TorrentSearch @ f12ddea69b63f1eb6d97561e87cc192f4b4d1e62 (toolchain) and read at fb9e66cd137d4ed85284cae35aac1414b5b4fd57 (search layer design)
- License: MIT, Copyright (c) 2026 Prajwal Chapagain
- Reused: Gradle wrapper files and the version numbers in `gradle/libs.versions.toml`. The `:search` module (`search/`) re-implements TorrentSearch's `SearchProvider` interface, result model and parallel provider search in a reduced form with its own HTTP helper; no TorrentSearch source file is copied verbatim the restored LinuxTracker, TorrentsCSV, Nyaa, 1337x and The Pirate Bay providers adapt its endpoint layouts, selectors and category mappings in RestoredProviders.kt.

## Internet Archive (search provider)
- Service: https://archive.org public advanced-search API, used by the `InternetArchive` provider in `:search`. Subject to the Internet Archive's terms of use; each item has its own license.

MIT License text (applies to both projects above, each under its own copyright holder):

Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
documentation files (the "Software"), to deal in the Software without restriction, including without limitation the
rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit
persons to whom the Software is furnished to do so, subject to the following conditions: The above copyright notice and
this permission notice shall be included in all copies or substantial portions of the Software. THE SOFTWARE IS PROVIDED
"AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF
MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT
HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING
FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.

## jsoup
- Dependency: org.jsoup:jsoup:1.24.1 (same version as inspected TorrentSearch upstream).
- Copyright © Jonathan Hedley; MIT license: https://jsoup.org/license
- Used to parse static HTML using data-only CSS selector definitions. Provider imports use original code; restored built-in site adapters are attributed above.
