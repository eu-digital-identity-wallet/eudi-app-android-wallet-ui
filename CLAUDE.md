# eudi-app-android-wallet-ui (fork: GRNET Wallet Lab)

The maintainer's working guide, status and decisions for this fork are private. They are linked
into this folder as `grnetlab/notes/` and loaded through `CLAUDE.local.md`; git ignores both.

- If `grnetlab/notes/` is missing, the guide is not loaded. Stop and ask Thodoris to run
  `~/src/thodoris/eudi-app-android-wallet-ui-notes/tools/link-fork.sh` (after cloning that repo).
- Until then: never run `./gradlew` on the devbox (6 GB RAM; the build needs about 10 GB), and
  change nothing.

## Code rules
Ids match the checks in `grnetlab/docs/ARCHITECTURE.md`. Read it, `grnetlab/docs/COMMITS.md`
and `grnetlab/docs/adr/` before changing code.
- G1 Upstream files change only as `grnetlab/upstream-paths.toml` allows: added lines, next to
  the anchor, marked `grnetlab:H<n>`, within the budget, never at the end of a file.
- G2 Every commit: a prefix from COMMITS.md, a `Patch:` line (and `Hook:`, `Upstream-Status:`,
  `Origin:` or `Experiment:` where they apply), exactly one parent.
- G3 Never reach green by weakening a check: no new `@Suppress`, `@Ignore`, `tools:ignore`,
  `ktlint-disable`, `pragma: allowlist`, baseline or exclusion, no deleted test. Stop and ask.
- G4 New Kotlin files: upstream's EUPL-1.2 header with "Copyright (c) 2026 GRNET"; package
  `gr.grnet.eudiwallet`.
- G5 Not in our code: `runBlocking`, `GlobalScope`, `KoinComponent`, `inject()`, `KoinPlatform`.
- G6 Changed code comes with changed or new tests.
- G7 This repository is public: no secrets, keys or member-only pilot material.
- G8 Changes to checks (guard, workflows, `.claude/`, these rules), a new upstream file or a hook
  over budget, and a new library wait for the maintainer's `ok-to-merge` label.
- A1 Core modules (`*-core`) depend on no Android, upstream or wallet-core code.
- A2 Adapters (`*-adapter`) translate to upstream and wallet-core and never import upstream
  screen code; our screens are `*-feature` modules.
- A3 Screens → adapters → core; pilots, derived, lab → platform; nothing → pilot or lab code;
  `when (profile)` only in wiring code.
- A4 Upstream's patterns: view model → interactor → controller, interface + `Impl`, Koin DSL in
  `di/`. Libraries we add go in `grnetlab/gradle/grnetlab.versions.toml`, never upstream's catalog.
- S1 detekt (`grnetlab/quality/`) passes on our Kotlin; no compiler warnings in our modules.
- Check a library API in its source at the pinned version, not from memory.

## Hooks
`.claude/settings.json` runs `.claude/hooks/grnetlab_hooks.py` (`--help`). A refusal or a
question from a hook is a rule, not a fault: follow it or stop and ask. Before every push, run
the `grnetlab-reviewer` agent and save its report where the push hook says.
