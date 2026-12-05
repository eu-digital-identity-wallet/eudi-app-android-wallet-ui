# Decisions (GRNET Wallet Lab fork)

The decisions behind this fork (why a fork, app only, branches per release, label, profiles,
app identity, builds, WE BUILD route) are recorded in `eudi-wallet-build`
(`docs/DECISIONS.md`, 2026-12-05, and `docs/wallet-variant-plan.md`). This file records the
fork's own decisions from Phase 0 on.

## 2026-12-05: Devbox project files in a fork
- Upstream's files stay untouched: our README is `.github/README.md` (GitHub shows it before the
  root README), our docs are in `grnetlab/docs/`, `CLAUDE.md` and `.devbox` are new files.
- The only edit to an upstream file in Phase 0: four devbox lines appended to `.gitignore`.
- `.devbox` has no build, test or run commands: the wallet never builds on the devbox.
- The fork was created in the browser: the devbox GitHub token is read-only by design.

## 2026-12-05: CI on GitHub Actions
- Our workflow `grnetlab-ci.yml` runs on pushes to `grnetlab/**` and `feat/**`, on PRs and by
  hand. Public repos get 4 vCPU / 16 GB runners for free; upstream's build asks for 8 GB.
- JDK 21 and 17 are installed (upstream compiles for 17 and runs unit tests on a 21 toolchain).
- Upstream's three workflows are disabled in the fork: `sonar.yml` fails without a SonarCloud
  token; `codeql.yml` and `code_coverage.yml` are not needed for our checks.
- Thodoris may move any case to the PC (`build.ps1`); if CI proves unreliable or slow, the PC
  becomes the main path.
