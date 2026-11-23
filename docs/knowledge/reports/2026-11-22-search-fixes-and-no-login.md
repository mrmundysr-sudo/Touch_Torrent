# Work report — Slice 17: search fixes and no-login decision

- Date: 2026-11-22. Branch `claude/phase1-foundation`, commit `b8bd1f0` (code), CI run 45089579321 (#43, success), artifact `Touch-Torrent-debug-43`.
- Owner punch list: "Nothing happens when I tap choose files, with or without allowing mobile network"; question "Should the app allow a user to login?" (answer: no, DEC-009, owner agreed).
- Root cause (confirmed from screenshots): the action did run and failed with HTTP 401/403; the message appeared only above the results list. The first result is an access-restricted archive.org item.
- Fixes: restricted-item filter in the query; per-result status line; clearer HTTP error text.
- Regression outcome: CI build passed. No device test and no unit tests for `:search`.
- Open: public-item torrent fetch unverified (KI-008); owner device test of slice 16 open/share intents still pending.
- APK: none attached (sandbox cannot download CI artifacts); owner gets it from the CI run page.
- Reusable findings: none promoted (nothing device-verified yet).
