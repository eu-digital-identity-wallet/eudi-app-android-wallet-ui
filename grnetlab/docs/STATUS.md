# Status (GRNET Wallet Lab fork)

## 2026-12-05
- Phase 0 of the plan (`docs/wallet-variant-plan.md` in `eudi-wallet-build`): fork created by
  Thodoris in the browser; cloned on the devbox; branch `grnetlab/2026.12.44` from the upstream
  release tag `Wallet/Demo_Version=2026.12.44-Demo_Build=44` (`267e08b`, wallet-core 1.0.0).
- Added: devbox project files, `.github/README.md`, CI workflow `grnetlab-ci.yml` (builds
  `:app:assembleDemoDebug` and runs `testDemoDebugUnitTest`; switches to our flavour in Phase 1).
- No wallet code changed yet: the branch builds exactly upstream's release.

## Next
1. Thodoris, in the browser: enable Actions on the fork, disable upstream's three workflows
   (`code_coverage.yml`, `codeql.yml`, `sonar.yml`), run `grnetlab CI` on `grnetlab/2026.12.44`,
   and (optional) make `grnetlab/2026.12.44` the default branch so the repo page shows our README.
2. Phase 0 is done when that CI run is green.
3. Then Phase 1 (skeleton): flavour `grnetlab`, ServiceLoader hook, profile module with
   "Upstream demo", `build.ps1` default switched to this fork.
