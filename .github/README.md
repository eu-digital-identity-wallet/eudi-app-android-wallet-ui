# GRNET Wallet Lab: a fork of the EUDI reference wallet (Android)

An **unofficial** fork of the European Commission's EUDI Wallet reference implementation
([eu-digital-identity-wallet/eudi-app-android-wallet-ui](https://github.com/eu-digital-identity-wallet/eudi-app-android-wallet-ui)),
kept as close to upstream as possible. It is used to test EUDI Wallet scenarios in the Large
Scale Pilots GRNET takes part in (WE BUILD, APTITUDE) and for experiments. It is not the
official app and is not published in any app store.

Upstream's own documentation is unchanged: [README.md](../README.md) and [wiki/](../wiki/).

## What works today
- Branch `grnetlab/2026.12.44` is upstream's release `2026.12.44` (tag
  `Wallet/Demo_Version=2026.12.44-Demo_Build=44`) with no wallet code changed yet. It builds and
  behaves exactly like upstream's `demo` flavour.
- The safeguards come first (2026-12): every change arrives by pull request with checks; see
  "How changes get in" below.
- Planned, not built yet: an own flavour `grnetlab` (app ID `gr.grnet.eudiwallet.lab`, name
  "GRNET Wallet Lab") that installs beside the official app, and named profiles (Upstream demo,
  Upstream dev, APTITUDE, WE BUILD, Lab) chosen in a setup screen.

## Branches
| Branch | What it is |
| --- | --- |
| `main` | Mirror of upstream `main`, unchanged |
| `grnetlab/<release>` | One upstream release tag plus our short series of commits; a new branch for each upstream release, made by rebasing the series onto it. Old branches stay. |
| `feat/<topic>` | Work in progress, merged into the current `grnetlab/<release>` by pull request (rebase) |

Our changes are always `git log --oneline <upstream tag>..grnetlab/<release>`. Everything of
ours lives in `grnetlab/`, `app/src/grnetlab/` and a few small marked changes in upstream files,
listed in [grnetlab/upstream-paths.toml](../grnetlab/upstream-paths.toml).

## How changes get in
- Every change is a pull request into the current `grnetlab/<release>`; nobody pushes there
  directly (a GitHub ruleset refuses it). Required checks: build, unit tests, and the guard.
- Commit and pull request rules: [grnetlab/docs/COMMITS.md](../grnetlab/docs/COMMITS.md).
- Run the guard on your branch before pushing (Python 3.11 or newer, no build needed):
  `python3 grnetlab/tools/guard.py`; `--help` explains each result. Its tests:
  `python3 -m unittest grnetlab/tools/test_guard.py`. detekt on our Kotlin (Java 17 or newer):
  `grnetlab/tools/detekt.sh`, see `--help`.
- Claude Code sessions here run hooks that apply the same rules while working (asking before
  an upstream file outside the hook list is edited, detekt after each Kotlin edit, a review
  before each push):
  `python3 .claude/hooks/grnetlab_hooks.py --help`, which also says how to turn them off if one
  misbehaves.
- Architecture, rules and the checks that enforce them:
  [grnetlab/docs/ARCHITECTURE.md](../grnetlab/docs/ARCHITECTURE.md); decisions:
  [grnetlab/docs/adr/](../grnetlab/docs/adr/).

## Build it yourself
You need:
- JDK 17 (the build also uses JDK 21 for unit tests; Gradle downloads it if missing).
- The Android SDK with command-line tools; Gradle installs the platform it needs when the SDK
  licences are accepted (`sdkmanager --licenses`).
- About 10 GB of free RAM: the project asks Gradle for 8 GB (`gradle.properties`).

Get the code (one command at a time):
```bash
git clone https://github.com/thodoris/eudi-app-android-wallet-ui.git
```
```bash
cd eudi-app-android-wallet-ui
```
```bash
git switch grnetlab/2026.12.44
```

Build the debug APK:
```bash
./gradlew :app:assembleDemoDebug
```
Expected: `BUILD SUCCESSFUL` after several minutes; the APK is in
`app/build/outputs/apk/demo/debug/`.

Run the unit tests:
```bash
./gradlew testDemoDebugUnitTest
```
Expected: `BUILD SUCCESSFUL`. Reports: `*/build/reports/tests/testDemoDebugUnitTest/index.html`.

The same two commands run on every push in GitHub Actions (`.github/workflows/grnetlab-ci.yml`).
There the build adds `--init-script grnetlab/ci/abi-arm64.init.gradle`, so its APK carries
native code for `arm64-v8a` phones only (about 270 MB smaller; an x86_64 emulator cannot run it).

Common errors:
- `Java heap space` or the build is killed: less than about 10 GB of RAM is free.
- `SDK location not found`: set `ANDROID_HOME` or write `sdk.dir=...` into `local.properties`.

## Licence
EUPL-1.2, as upstream ([LICENSE.txt](../LICENSE.txt), [NOTICE.txt](../NOTICE.txt)).
