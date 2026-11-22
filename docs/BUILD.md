# Build Instructions

- Requires JDK 17+ and the Android SDK (platform 37.1). Gradle wrapper 9.9.1 is checked in.
- Local: `./gradlew assembleDebug` -> `app/build/outputs/apk/debug/app-debug.apk` (package `com.mundymorning.touchtorrent.debug`).
- CI: `.github/workflows/autobuild.yml` builds every push to a `claude/**` branch through the shared Touch AutoBuild workflow.
- Modules: `:app` (UI, service), `:engine` (libtorrent4j wrapper). `:search` and `:media` are added in later milestones.

## Status (milestone 1)
Skeleton only. **Not yet compiled by anyone**: written in a sandbox with no Android SDK or Maven access. First CI run is the first compile.
Unverified guesses to check on first build: `org.libtorrent4j.LibTorrent.version()` exists; artifact names `libtorrent4j-android-{arm,arm64,x86_64}`; AGP 9.5.1 plugin setup without a separate Kotlin plugin (copied from TorrentSearch's pattern).
