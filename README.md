# Touch Torrent

Custom Android torrent search/download app planned for Mundy Morning Studios.

**Status: planning initialized; no Android source, workflow or APK yet.**

Start with [CLAUDE.md](CLAUDE.md), [product vision](docs/PRODUCT_VISION.md), [decision log](docs/DECISIONS.md), and the [three-phase build plan](docs/DEVELOPMENT_PLAN.md).

1. Essential search and reliable downloads.
2. Advanced downloads plus movie posters, TV artwork and music album covers.
3. Final visual experience supplied through our visual app builder.

Selected foundation: [TorrentSearch](https://github.com/prajwalch/TorrentSearch) + [libtorrent4j](https://github.com/aldenml/libtorrent4j). Source/dependency integration remains to be audited and implemented.

## Studio template reference

# Mundy Morning Studios — App Project Template

Reusable **planning-first** foundation for new Android apps. This repository is a **template**, not a finished application.

## Start a new project
1. Click **Use this template → Create a new repository** in GitHub (or use Touch Developer's future **New App Project** action).
2. Name the new repository and choose **Private**.
3. Brainstorm the app and complete `docs/PRODUCT_VISION.md`.
4. Record approved decisions in `docs/DECISIONS.md`.
5. Audit feasibility and prepare `docs/DEVELOPMENT_PLAN.md`.
6. Ask Claude to read `CLAUDE.md` and the three docs **before** proposing implementation.
7. Approve scope, then build on a separate branch and validate via GitHub Actions.

## Planning documents
- [Product vision](docs/PRODUCT_VISION.md)
- [Development plan](docs/DEVELOPMENT_PLAN.md)
- [Decision log](docs/DECISIONS.md)
- [Claude working rules](CLAUDE.md)

**Important:** Creating a repository is not approval to code, merge, or release. Bracketed placeholders are not requirements.

## Touch Developer integration (future)
Add a **New App Project** button that requests the app/repo name and privacy setting, creates a new repository from this GitHub template via an authenticated GitHub API call, confirms files exist, and opens the new project. Do not embed personal access tokens in the APK; use secure auth and least-privilege scopes. Handle name collisions, failures, and permissions explicitly.

## Persistent development knowledge
Every new project includes [docs/knowledge/](docs/knowledge/README.md): reusable patterns, lessons, known issues, testing history, and a Markdown work-report template. Claude reads relevant history before authorized work and records evidenced results afterward. Project-specific knowledge systems may extend this structure. Studio-wide sharing requires separate review and approval.

## Reusable component discovery
All new apps inherit [component-first development rules](docs/COMPONENT_REGISTRY.md), pointing to the central [Touch-Modules component registry](https://github.com/mrmundysr-sudo/Touch-Modules/tree/main/registry). The catalog is maintained separately from project-specific lessons.

## Branch discovery and development handoff
- [Branch status and session handoff](docs/BRANCH_STATUS.md) records the last known development starting point, PRs, and verified APK evidence.
- Claude must compare that file against **live GitHub branches, PRs, commits, and Actions** before coding; it is not a replacement for verification.
- A docs-only default branch is normal for a planning-first template. App source may be on another branch. Never assume the latest successful APK branch is the latest source branch.
- Future automated build-status metadata should be a CI artifact rather than an automatic commit to the default branch, avoiding merge conflicts and recursive runs.

## APK delivery
New apps inherit the shared APK delivery standard: finished work is delivered as a tappable APK attached to the chat. See `CLAUDE.md` ("Mandatory APK delivery"), `.autobuild/deliver.conf` and the hub's [APK-DELIVERY.md](https://github.com/mrmundysr-sudo/touch-development/blob/main/autobuild/APK-DELIVERY.md).
