# eudi-app-android-wallet-ui (fork: GRNET Wallet Lab)

## Purpose
Thodoris's fork of the official EU reference wallet
(`eu-digital-identity-wallet/eudi-app-android-wallet-ui`). It adds what GRNET's Large Scale
Pilots (WE BUILD, APTITUDE) and his own experiments need: named profiles chosen in a setup
screen, other trusted lists, branding, Greek. Everything else stays upstream. The plan, phases,
risks and decisions: `docs/wallet-variant-plan.md` in `~/src/thodoris/eudi-wallet-build` (the
PC build tool); this fork's own state: `grnetlab/docs/STATUS.md`, `grnetlab/docs/DECISIONS.md`.

## Never on the devbox
- Never build, test or run the wallet here: Gradle asks for 8 GB, the devbox has 6 GB. Do not run
  `./gradlew`.
- Builds and unit tests run on GitHub Actions (`.github/workflows/grnetlab-ci.yml`) and on
  Thodoris's PC (`eudi-wallet-build`, `pc/build.ps1`). Read CI results with
  `gh run list --branch <branch>` and `gh run view <id> --log-failed`.
- The devbox GitHub token is read-only: repo settings, enabling Actions, running a workflow by
  hand and PR merges are clicks Thodoris does in the browser. Git push goes over SSH.

## Label, branches, the series
- Label `grnetlab` for everything of ours (branches, flavour, folder, modules), never `grnet`:
  GRNET has its own fork (`grnet/eudi-app-android-wallet-ui`, branch `grnet`). We never build,
  push to or merge from GRNET's repos.
- `main`: mirror of upstream `main` (GitHub "Sync fork"). Never commit to it.
- `grnetlab/<release>`: an upstream release tag plus our short series of commits, one branch per
  release, made by rebasing the series onto the new tag. No force-push; old branches stay.
  Current: `grnetlab/2026.12.44` on `Wallet/Demo_Version=2026.12.44-Demo_Build=44` (`267e08b`).
- Work on `feat/<topic>` from the current `grnetlab/<release>`; back in by "Rebase and merge"
  (straight history) after CI passes and Thodoris agrees.
- Commit prefixes: `meta:` (devbox files), `docs:`, `ci:`, `hook:` (change in an upstream file),
  `build:`, `profile:`, `trust:`, `setup:`, `brand:`. Small fixes are folded into the commit
  they belong to at the next release rebase.
- Remotes: `origin` = the fork (SSH); `upstream` = the EU repo, fetch only (push URL `no_push`).

## Where our code goes
- Ours: `grnetlab/` (modules, Gradle scripts, docs, tools), `app/src/grnetlab/` (icon, logo,
  name, Greek), `.github/README.md`, `.github/workflows/grnetlab-ci.yml`, devbox files.
- Upstream files: only the hooks listed in the plan (H1-H5), each its own small `hook:` commit,
  plus the four devbox lines at the end of `.gitignore`. Anything else needs Thodoris's OK.
- Libraries (wallet-core, openid4vci, ETSI trust library) are used as published. A library
  change: public API first, then a PR to the library, a library fork only as the very last
  resort. GRNET fork features: a what/why note in `grnetlab/docs/features/` before any code.

## Conventions
- Follow upstream's code style (Kotlin official style, Koin DSL, Compose, upstream components).
- New files: EUPL-1.2 header as upstream's, with "Copyright (c) 2026 GRNET".
- Kotlin package of our code: `gr.grnet.eudiwallet`. App ID `gr.grnet.eudiwallet.lab`, name
  "GRNET Wallet Lab".
- The repo is public: no secrets, no member-only pilot documents. Keys only in `~/.config/` or
  CI secrets.
- EUDI work follows ARF v3.0.0 (`~/ref/eu-digital-identity-wallet/...`); quote file and section.

## How to test
- On the devbox only static checks: `pre-commit run --all-files`; YAML and shell syntax.
- Compile and unit tests: push a `feat/` or `grnetlab/` branch and read the CI run.
- On the PC (Thodoris): `build.ps1` builds this fork's newest `grnetlab/*` branch once Phase 1
  lands; until then `.\build.ps1 -Repo https://github.com/thodoris/eudi-app-android-wallet-ui.git -Ref grnetlab/2026.12.44`.
