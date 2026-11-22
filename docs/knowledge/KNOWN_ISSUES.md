# Known Issues


Track issue ID, affected version/component, symptoms, reproduction, severity, current status, workaround, owner and evidence links. Preserve unresolved issues and update them after retesting.

## KI-001 — Transfers stay at 0% with 0 peers (open)
- Component: `:engine` / `TorrentEngine`, test screen. Severity: blocks Phase 1 downloads.
- Symptom (owner screenshots 2026-11-21 21:59 and 22:01 local, Galaxy S26 Ultra): after "Download selected files", both the Ubuntu 26.04.1 ISO (6.4 GB) and a small archive.org item (`smb_nes_4`, a few hundred KB) show `DOWNLOADING 0% down 0 B/s peers 0 seeds 0`. Pause/Resume does not change it. No crash banner is visible in these screenshots.
- Earlier symptom (process death within seconds on the Ubuntu ISO) is not reproduced in these two screenshots; it is not confirmed fixed.
- Evidence still missing: the engine log (alerts, listen/DHT/tracker state). The log was only displayed after an abnormal exit, so nothing could be read. Build with slice 4 (always-visible engine log) is meant to capture it.
- Not yet known: whether the cause is network (Wi-Fi/cellular, VPN, data saver), listen/DHT failure, tracker failure, or something in the add flow. No fix attempted yet.

