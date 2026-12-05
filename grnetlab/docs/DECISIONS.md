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
