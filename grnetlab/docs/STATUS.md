# Status (GRNET Wallet Lab fork)

## 2026-12-05
- Phase 0 of the plan (`docs/wallet-variant-plan.md` in `eudi-wallet-build`): fork created by
  Thodoris in the browser; cloned on the devbox; branch `grnetlab/2026.12.44` from the upstream
  release tag `Wallet/Demo_Version=2026.12.44-Demo_Build=44` (`267e08b`, wallet-core 1.0.0).
- Added: devbox project files, `.github/README.md`, CI workflow `grnetlab-ci.yml` (builds
  `:app:assembleDemoDebug` and runs `testDemoDebugUnitTest`; switches to our flavour in Phase 1).
- No wallet code changed yet: the branch builds exactly upstream's release.

- Pushed `grnetlab/2026.12.44` (commits `meta:` and `ci:` on top of the tag). Actions were
  already enabled on the fork, so the push started three workflows:
  - `grnetlab CI`: **green** (run 47546549435): `:app:assembleDemoDebug` 7 min 13 s, then
    `testDemoDebugUnitTest` 6 min 25 s, with a cold cache. **Phase 0 is done.**
  - upstream's `SAST - SonarCloud (BT) Caller`: failed (no `SONAR_TOKEN`), as expected;
  - upstream's `SAST - CodeQL Android`: green, 11 min; not needed.
- The devbox read-only token can list runs and read their logs (`gh run view <id> --log`), so
  CI results are readable from here; it cannot change Actions settings.
- `pre-commit run --all-files` passes; `.secrets.baseline` records 12 findings in upstream's own
  files (test data, sample tokens, keywords in config): new secrets are still caught.
- SKIP: the README's build commands were not run on the devbox (never build here); CI ran the
  same two Gradle commands green.

## Next
1. Thodoris, in the browser (the token is read-only):
   - Actions > "SAST - SonarCloud (BT) Caller" > "..." > Disable workflow; the same for
     "SAST - CodeQL Android", and "Code Coverage" if listed.
   - Optional: Settings > General > Default branch > `grnetlab/2026.12.44`, so the repo page shows
     our README (`.github/README.md`) instead of upstream's.
2. Phase 1 (skeleton): flavour `grnetlab` (fallback `demo`), ServiceLoader hook, profile module
   with "Upstream demo", CI on `assembleGrnetlabDebug`, `build.ps1` default switched to this fork.
