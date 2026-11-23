# Branch Status and Development Handoff

> This file is a handoff guide, not the source of truth. Verify every branch, PR, commit, and CI result against GitHub before acting. Never infer that the default branch or most recent branch contains the newest app code.

## Current handoff (fill with verified facts)
- Default branch: `main` (verified at initialization)
- Active development branch: `claude/phase1-foundation` (verified 2026-11-22 via git fetch: remote head d3eea42 after slice 13; no other remote branches after git fetch; open PRs were not checked because `gh pr list` needs GraphQL, which is blocked in this environment)
- Latest verified APK branch / commit: **Not established**
- Note: branch history after commit 660d47b was rewritten on 2026-11-22 (owner-approved), so later commit hashes quoted in the docs (for example b8bd1f0, 4d36738) refer to pre-rewrite commits with the same content; the slice 17 code is now ca44377. Slice 24 (`1c8fa6d`): CI run 45106759961 (#68) succeeded; artifact `Touch-Torrent-debug-68`; CI only, not run on a device. Slice 23 (`560ce93`): CI run 45104348941 (#65) succeeded; artifact `Touch-Torrent-debug-65`; CI only, not run on a device. Slice 22 (`f750977`): CI run 45103659020 (#63) succeeded; artifact `Touch-Torrent-debug-63`; CI only, not run on a device. Slice 21 (`7c35458`): CI run 45100703117 (#59) succeeded; artifact `Touch-Torrent-debug-59`; CI only, not run on a device. Slice 20 (`b40d091`): CI run 45099418049 (#57) succeeded; artifact `Touch-Torrent-debug-57`; CI only, not run on a device. Slice 19 (`f2f64eb`): CI run 45097732591 (#55) succeeded; artifact `Touch-Torrent-debug-55`; CI only, not run on a device. Slice 18 (`a39cec2`): CI run 45096764631 (#53) succeeded; artifact `Touch-Torrent-debug-53`; CI only, not run on a device. Verified after the rewrite: CI run 45096046555 (#51) succeeded on de43131; artifact `Touch-Torrent-debug-51` (31,254,379 bytes), same code as -43, not yet installed or run on a device. CI run 45089579321 / `Touch-Torrent-debug-43` was built from the pre-rewrite hash.
- Latest successful GitHub Actions run / artifact: run 45089579321 / `Touch-Torrent-debug-43` (commit b8bd1f0, slice 17, CI only, not yet run on a device; slice 16 was run 45088478807 / -41, commit 660d47b). Last device-verified: `Touch-Torrent-debug-37` (commit 607931c, run 45086550951)
- Open PRs and their base/head: **Check GitHub**
- Recommended starting ref for next task: **Determine after verification**
- Current approved task: **See docs/DEVELOPMENT_PLAN.md and owner instructions**
- Last reviewed (UTC): 2026-11-22 UTC (client date 2026-11-21)
- Evidence links: https://github.com/mrmundysr-sudo/Touch_Torrent — initialization baseline e3d01e5f3fa66af9eb4668dedbb5ab636a6fbdba

## Mandatory session startup
1. Confirm exact repository and default branch with GitHub.
2. Read this file, `CLAUDE.md`, the development plan, decision log, and relevant work reports.
3. Enumerate remote branches and open PRs. Fetch remote refs; a docs-only checkout does **not** prove the app source is missing.
4. Locate app source, build workflow, and recent successful APK artifacts. Check branch relationships, commit ancestry, and unmerged changes.
5. Compare this handoff against live GitHub data. If stale or ambiguous, report the conflict and choose no branch until it is resolved.
6. Select an appropriate verified base; create an isolated task branch. Do not overwrite existing development work.
7. Before coding, report chosen repository, base branch, commit SHA, and rationale.

## Mandatory task completion
- Record development branch and HEAD SHA; base branch; PR link if any.
- Record workflow name, run URL, conclusion, and artifact link **only after verification**.
- Summarize changes, tests actually executed, known limitations, and next task.
- Update this handoff in the task branch or an approved documentation branch; avoid overwriting concurrent edits.
- A successful build is not proof that its branch contains the latest changes.
- Never automatically merge, reset, force-push, delete branches, or release.

## Future automation contract
A reusable workflow may produce **read-only** branch/build status as a CI artifact after a completed successful APK build. Prefer this to auto-committing status changes to `main`. Include repository, source ref, SHA, run ID/URL, conclusion, timestamp, and APK artifact name. Treat the result as a historical build record, not as the authoritative active development branch. Do not install a workflow until its permissions, existing build triggers, and artifact names are inspected and verified.
