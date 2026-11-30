# Work Report — 2026-11-30 — Restore APK rebuild

Status: CI verified; device test pending.
Repository: mrmundysr-sudo/Touch_Torrent.
Branch: claude/phone-provider-imports.
Original application baseline: bc58841916d1e8662248c0ef591ea7dadad88ae1.
CI source commit: 0c5272e9c5941d851986a564d2c3680489b629c7.

Owner requested a fresh APK of the existing application.
Run 45116114600 attempt 2 failed because GitHub could not resolve the pinned shared workflow. Copied the exact readable pinned hub workflow into this repository and called it locally, preserving tests, build, signing and integrity validation. Artifact retention: 14 days. Central registry was empty.

Run 46397993737 attempt 1 was blocked before any runner jobs by GitHub billing. Owner made repository public. Visibility verified public and failed jobs rerun; attempt 2 succeeded, including search unit tests, assembly, APK validation and upload.
Run: https://github.com/mrmundysr-sudo/Touch_Torrent/actions/runs/46397993737
Artifact: Touch-Torrent-debug-80, ID 15368871699, expires December 14, 2026.
Retrieved CI artifact archive; verified archive SHA-256 against GitHub digest and checked ZIP integrity. Extracted APK: Touch-Torrent-debug-80-0c5272e-ci.apk, 59891662 bytes.
APK SHA-256: 0186e59769529c1e176af44d041283529443bd43cf1471c4960a0d4658a7c055.
Extracted APK ZIP integrity, manifest and classes.dex verified locally; signing/package validation passed in CI.

No app/provider changes; no 1337x fix. Later documentation-only commits are excluded from the APK. No merge or production release. Not tested on a physical device.
