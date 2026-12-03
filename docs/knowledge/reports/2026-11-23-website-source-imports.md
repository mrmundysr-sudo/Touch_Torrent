# Work Report — 2026-11-23 UTC — Website source imports

**Status:** CI verified; awaiting owner device test
**Repository / branch / source commit:** mrmundysr-sudo/Touch_Torrent / claude/phone-provider-imports / 15de8f5303101c4b2099878648ace4956be0ec06
**Scope authorized by owner:** Add on-device source imports on a new branch; preserve feeds and optional Torznab.

## Assignment and baseline
- Base: claude/phase1-foundation, b10acbee31c4b833f5880214eb8a956a99b25539 (slice 25).
- Live discovery: main is docs-only; dev/phase1-foundation is 72 commits behind the base with no unique commits; no open PRs at startup.
- Baseline CI: run 45108891920 (#72) succeeded for b10acbe.
- Consulted project scope, decisions, branch handoff, component registry, knowledge patterns, lessons, issues and testing history.
- Central Touch-Modules registry is empty; no compatible reusable provider-import component listed.
- Inspected upstream TorrentSearch's built-in provider architecture and jsoup dependency; no provider code copied.

## Changes made
- Version 1 data-only JSON definitions and static HTML result parser using jsoup 1.24.1 (MIT).
- Android document picker and HTTPS definition import; name/host review; actual test search and up to three preview titles before Save is enabled.
- Imported definitions persist with stable IDs and use the existing enable/remove controls; existing RSS/Torznab source records remain compatible.
- Website is the first add-source option; RSS separate; optional Torznab under Advanced connections.
- Schema/selector/size validation, HTTPS link filtering, bounded responses/results, explicit unsupported-layout errors.
- HTTP helper follows at most five redirects, applying protocol rules on every hop; website imports/searches require HTTPS on every hop.
- Fixed pre-existing source validation rejecting the documented RSS `{q}` placeholder.
- CI now runs :search:testDebugUnitTest before assembling, instead of only assembling.
- Schema, neutral template (not a functioning provider) and limitations documented in docs/WEBSITE_SOURCES.md.

## Tests and evidence
| Test | Environment | Result | Evidence |
|---|---|---|---|
| git diff --check | Local checkout | Passed | No whitespace errors |
| Search-module tests and APK assembly | GitHub Actions | Passed | https://github.com/mrmundysr-sudo/Touch_Torrent/actions/runs/45111265792 |
| Android UI / real imported website | Device | Not tested | Owner device needed |

New tests exercise relative links, unsafe-link rejection, magnet parsing, deduplication, malformed/unsupported definitions, saved-source compatibility, clear layout errors and RSS query placeholders.

## Owner punch list
| Request | Implementation | Retest |
|---|---|---|
| Add sources from the phone without a server | Definition file/link import, test and save | Device pending |
| Keep feeds and Jackett/Prowlarr | Existing providers retained; advanced placement | Device pending |
| New branch | claude/phone-provider-imports from verified app head | Verified remotely |

## Knowledge updates
- Testing history and known limitations recorded with this report; no new studio-wide pattern claimed.
- No other repository modified.

## Outstanding work
- First version supports static result pages containing direct magnet or HTTPS torrent links. No login, JavaScript/browser challenges, detail-page crawling, pagination, size/seed extraction or category mappings.
- Definitions must use this app's documented JSON schema, not Jackett YAML or executable providers. No actual site definitions ship in this change.
- Updates use remove/reimport; no automatic remote updates.
- Existing API-key storage issue KI-009 is unchanged.
- APK has not been tested on a physical device.
- Merge/release authorized: No. This branch is for review and testing.

## Verified delivery evidence
- Run 45111265792 (#74) succeeded for source commit 15de8f5; `:search:testDebugUnitTest` executed and APK assembly passed.
- Artifact: Touch-Torrent-debug-74, ID 14789108512; ZIP SHA-256 dc07bcfeda850a53b9b27bffa69de3432ec4ff028024e8cb1086a03c76a47626.
- Downloaded through the GitHub connector, then validated using the unmodified shared delivery script and Android build-tools 36. The downloaded ZIP was served to that script over an ephemeral loopback HTTP server with the published digest supplied; it remains the original CI artifact.
- First delivery attempt could not reach a loopback server from a separate tool execution; its local-build fallback also failed on network access. Running the server and validator in the same execution resolved the transport issue; no source changes or CI reruns were needed.
- APK: 59,875,278 bytes; SHA-256 starts 8d847f3d7fe1a337 (see delivery report for full digest/actual size).
- Validation passed: expected debug package, launchable activity, signature, classes.dex and size.
- Draft PR: https://github.com/mrmundysr-sudo/Touch_Torrent/pull/1. No merge/release performed.
- Compilation warnings only: redundant cast and deprecated PasswordVisualTransformation API; no test/build failure.
- Later documentation commits do not change the APK source. Device import/search/restart verification remains pending.
