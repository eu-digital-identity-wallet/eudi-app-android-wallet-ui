# Architecture of the GRNET Wallet Lab fork

How our code sits beside upstream's, the rules it follows and how they are checked. Upstream's
own architecture is described in its [README](../../README.md) and [wiki](../../wiki/); this file
covers only what this fork adds. Decisions are in [adr/](adr/); commit and PR rules in
[COMMITS.md](COMMITS.md).

**State (2026-12-06):** no wallet code of ours exists yet. This file describes the structure every
change must follow from the first module on. "Planned" marks what is not built.

## Principles
1. **Upstream stays upstream.** Upstream's code and its `demo` configuration compile unchanged.
   Our work lives in our own folders; upstream files change only at a few listed hooks.
2. **Every port is cheap and proven.** Our commits are a short series rebased onto each upstream
   release; a port routine proves that nothing of ours was lost (ADR-0001).
3. **Our logic does not depend on upstream.** Rules and models live in plain Kotlin core modules;
   thin adapters translate to upstream and wallet-core (ADR-0002).
4. **Rules are checks.** Each rule below has an id; the guard, detekt, the compiler or a test
   enforces it, in CI and on every pull request.

## The build
- One added flavour, `grnetlab` (app ID `gr.grnet.eudiwallet.lab`, name "GRNET Wallet Lab"),
  declared only in the app module. Every library module falls back to upstream's `demo`
  flavour, so upstream's demo classes and resources are used without copies. (Planned, Phase 1.)
- Our Gradle scripts live in `grnetlab/gradle/`, applied by hooks H1 and H2.
- Libraries we add go in our own version list `grnetlab/gradle/grnetlab.versions.toml`;
  upstream's `gradle/libs.versions.toml` is never edited. (Planned.)
- The app name comes from `tools:replace="android:label"` in
  `app/src/grnetlab/AndroidManifest.xml`. (Planned.)

## Kinds of change
Each change belongs to one kind. The kind decides its folder, its commit lines and its place in
the series.

| Kind | What | Where | Active | Commit lines |
| --- | --- | --- | --- | --- |
| Hooks | the few lines in upstream files | listed in [`upstream-paths.toml`](../upstream-paths.toml) | always | `Hook:`, `Upstream-Status:` |
| Platform | profiles, profile switch, setup screen, trust building blocks, diagnostics | `grnetlab/platform/` | always | `Patch:` |
| Pilots | profiles and adapters for a Large Scale Pilot | `grnetlab/pilots/<name>/` | only in that pilot's profile | `Patch:` |
| Derived | features re-built from a study of another fork | `grnetlab/derived/<feature>/` | per profile or setting | `Patch:`, `Origin:` |
| Lab | experiments | `grnetlab/lab/<experiment>/` | only in the Lab profile | `Patch:`, `Experiment:` |

Series order at every port: hooks, platform, pilots, derived, lab. An experiment can be dropped
from the top without touching anything below it.

## Modules: core, adapters, screens (ADR-0002)
| Kind of module | Name ends in | Built with (upstream's recipe) | May depend on | Holds |
| --- | --- | --- | --- | --- |
| Core | `-core` | `project.jvm.library` | other core modules, Kotlin standard library, coroutines | rules and models: no Android, no upstream, no wallet-core |
| Adapter | `-adapter` | `project.android.library` (+ Koin) | core, upstream logic modules, wallet-core | translation to upstream and wallet-core, Koin wiring, storage on the phone, restart |
| Screens | `-feature` | `project.android.feature` | adapters, core, upstream's screen components | our screens |

Planned platform modules (Kotlin package `gr.grnet.eudiwallet`):
- `:grnetlab-profile-core`: profile model (closed types, stable ids), built-in profiles, the
  switch rules behind interfaces.
- `:grnetlab-trust-core`: trust settings as our own types, certificate checks with
  `java.security`; knows nothing about profiles.
- `:grnetlab-upstream-adapter`: our `WalletCoreConfig` wrapper (delegation), our `ConfigLogic`
  wrapper, the profile store, the restart, the profile switcher, our Koin modules.
- `:grnetlab-setup-feature`: the setup screen, the Settings entry, the diagnostics card.

Pilots, derived features and lab follow the same rule: a core part and, only if they touch
upstream or wallet-core, an adapter part.

### Dependency directions
- Screens → adapters → core. Core depends on nothing of upstream (enforced by the compiler: the
  dependency is not there).
- Pilots, derived and lab → platform → upstream. Nothing depends on pilot or lab code.
- Trust code knows nothing about profiles.
- Only wiring code (Koin modules) decides by profile; `when (profile)` appears nowhere else.

### One wiring point
Our Koin modules are listed in one place, in `app/src/grnetlab/`, in a fixed order, and found
through one ServiceLoader entry (hook H3). Contributors to lists (navigation graphs, Settings
entries) have an explicit order and names; our routes start with `GRNETLAB_`. A test lists the
exact upstream bindings we replace and fails on any other. (Planned, Phase 1.)

## Extension points in upstream code (hooks)
Each hook is its own `hook:` commit at the bottom of the series. The full list, with line budgets
and anchors, is [`upstream-paths.toml`](../upstream-paths.toml).

| Id | Where | What | State |
| --- | --- | --- | --- |
| H1 | `settings.gradle.kts`, after `rootProject.name` | apply our settings script | planned, Phase 1 |
| H2 | `app/build.gradle.kts` | apply our app script | planned, Phase 1 |
| H3 | `AssemblyModule.kt` (+ a small contributor interface) | load our Koin modules after upstream's; expose upstream's module list for our graph test | planned, Phase 1 |
| H4 | `MainActivity.kt` (+ a small contributor interface) | include contributed navigation graphs | planned, Phase 3 |
| H5 | Settings (`SettingsInteractor` and its view model) | one enum value, one default method, one `when` branch; our Koin module wraps upstream's interactor | planned, Phase 3 |

Hook rules (check G1):
- add lines, don't edit them; anchor next to a line that does not change; never at the end of a
  file;
- one marker comment `grnetlab:H<n>` on each changed block;
- within the line budget in `upstream-paths.toml`, raised only through an ADR;
- a test per hook that fails when the hook is missing.

## Upstream paths
[`upstream-paths.toml`](../upstream-paths.toml) is the single list of where our work meets
upstream:
- `base_tag`, `base_commit_id`: the upstream release under our series;
- `[own]`: our own paths, our folders included;
- `[[hook]]` and `[[edit]]`: the only upstream files we may change, with budgets (a hook that
  spans several files has one entry per file);
- `[[watch]]`: upstream files and folders our work depends on, with their git object id at the
  base. When one changes at a port, a commit must acknowledge it before the port finishes.

Any other path outside our folders is an upstream file and must not change (check G1).

## Patterns
Follow upstream's patterns; these files show them:

| Pattern | Upstream exemplar |
| --- | --- |
| View model → interactor → controller | `dashboard-feature/.../ui/settings/SettingsViewModel.kt` → `.../interactor/SettingsInteractor.kt` → `core-logic/.../controller/` |
| Interface plus `Impl` in the same file | `SettingsInteractor` / `SettingsInteractorImpl` |
| Koin DSL in `di/`, with `provide…` functions | `dashboard-feature/.../di/FeatureDashboardModule.kt` |
| Configuration behind an interface | `core-logic/.../config/WalletCoreConfig.kt` |

Our code is stricter than some upstream code (rule G5): constructor injection only, no
`runBlocking`, no `GlobalScope`, no service-locator calls.

## Checks
| Id | Rule | Checked by | From |
| --- | --- | --- | --- |
| G1 | Upstream files change only as `upstream-paths.toml` allows, within budget, marked | guard | Phase 0.5 |
| G2 | Commit prefix and lines; exactly one parent per commit | guard, commit-msg hook | Phase 0.5 |
| G3 | No new suppressions, ignores, baselines or exclusions; no deleted tests; no edits to checks without `ok-to-merge` | guard, run from the base branch | Phase 0.5 |
| G4 | Licence header and package in new Kotlin files | guard | Phase 0.5 |
| G5 | No `runBlocking`, `GlobalScope`, `KoinComponent`, `inject()`, `KoinPlatform` in our code | guard, detekt | Phase 0.5 |
| G6 | Changed code comes with changed or new tests | guard | Phase 0.5 |
| G7 | No secrets | pre-commit hooks, in CI on our paths | Phase 0.5 |
| G8 | The three kinds of change that wait for `ok-to-merge` | guard | Phase 0.5 |
| S1 | detekt (with its ktlint rules) on our Kotlin; no compiler warnings in our modules | `grnetlab/tools/detekt.sh` (configuration `grnetlab/quality/detekt.yml`), compiler | Phase 0.5 / 1 |
| A1 | Core modules depend on no Android, upstream or wallet-core code | compiler, dependency check | Phase 1 |
| A2 | Adapters never import upstream screen code | guard | Phase 1 |
| A3 | Dependency directions and `when (profile)` only in wiring | dependency check, Konsist tests | Phase 1 |
| A4 | Our Koin graph resolves with upstream's real module list; we replace only the expected bindings | composition tests | Phase 1 |
| T1 | A test per hook; a test per profile that builds its final wallet configuration | unit tests | Phase 1 / 3 |

The guard (`python3 grnetlab/tools/guard.py`, see `--help`) prints one line per check: PASS,
FAIL, WAIT (needs the label `ok-to-merge`) or SKIP. SKIP means the check did not run; it never
counts as PASS. It reads only git objects, so it can check a pull request without running its
code; its tests (`grnetlab/tools/test_guard.py`) prove each check refuses a deliberate violation.

Claude Code sessions in this repository run hooks (`.claude/settings.json`,
`.claude/hooks/grnetlab_hooks.py`, see `--help`) that apply the same rules while the code is
written, from the guard's own definitions: before an edit they ask before an upstream file not on
the hook list is changed and show the rules for the area (check files do not ask: their pull
request waits for `ok-to-merge`); after an edit of our Kotlin they run G4, G5 and detekt on that
file; before a push they require the report of the read-only reviewer agent
(`.claude/agents/grnetlab-reviewer.md`) for the commit being pushed; before Claude stops on a
`feat/` or `port/` branch they run the guard (without G7). They help; CI still decides. Besides the
`CLAUDE.md` stub, the hooks are the only part of the repository that knows about the maintainer's
private notes (`grnetlab/notes/`, linked and gitignored): they check that the link is there and
compare commit times, and never read the notes' content.

## Definition of Done
A change is done when:
- CI is green: build, unit tests, and every guard check PASS;
- the code changed comes with tests, and no check was weakened;
- upstream files changed only within the listed hooks and budgets;
- a decision that shapes the code is an ADR in the same PR;
- this file, `upstream-paths.toml` and the README are still true;
- for the three flagged kinds, the maintainer added `ok-to-merge`.

A release (a new `grnetlab/<version>` or a port) is done when, in addition, the port routine's
checks pass, the app passes the phone check list, and the state is tagged
`grnetlab/<version>-r<n>`.
