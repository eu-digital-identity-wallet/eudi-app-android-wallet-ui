# 0002. Core modules, adapters and screens

- Status: accepted
- Date: 2026-12-06

## Context
- Upstream's modules are built with recipes from `build-logic/` that set SDK levels, the Java
  version and Kotlin options. Using them keeps our modules in step with upstream at no cost.
- Upstream's library recipe has a side effect. `AndroidLibraryConventionPlugin.kt` adds
  `implementation(project(":common-feature"))` to every library module unless its
  `moduleConfig.module` is an entry of the `LibraryModule` enum (`LibraryPluginConfig.kt`) whose
  name contains "Logic". The enum is upstream's; we cannot add an entry.
- `:common-feature` is a screen module: Compose, every upstream logic module, the RQES SDK,
  camera and zxing. A logic module of ours built with that recipe compiles against all of it:
  slower builds, and nothing stops logic code from using screen code.
- Upstream's SDK levels and Java version are written directly in its recipe (`KotlinAndroid.kt`:
  `compileSdk = 37`, `minSdk = 29`, Java 17), so an own recipe would copy them.
- Upstream also has `project.jvm.library` (`JvmLibraryConventionPlugin.kt`): the Kotlin JVM
  plugin, Java 17 and Kotlin options, nothing else. The Kotlin JVM plugin is on the root build's
  classpath. Upstream uses no such module itself.
- Read in the fork at tag `Wallet/Demo_Version=2026.12.44-Demo_Build=44` on 2026-12-06.

## Decision
Three kinds of module, one direction (screens → adapters → core):
- **Core** (`*-core`, `project.jvm.library`): our rules and models. No dependency on Android,
  upstream or wallet-core, so any such import does not compile.
- **Adapter** (`*-adapter`, `project.android.library`): translates between our core and upstream
  and wallet-core; Koin wiring, storage on the phone, restart. It keeps upstream's
  `:common-feature` dependency unused: a check forbids imports from upstream screen packages.
- **Screens** (`*-feature`, `project.android.feature`): our screens, using upstream's components.

## Consequences
- Our logic is tested as plain JVM tests: fast, no Android.
- An upstream change can break only adapters, and loudly: compile errors, composition and
  per-profile tests. Every upstream file an adapter relies on is a watched path in
  `grnetlab/upstream-paths.toml`.
- Cost: translation code from our types to wallet-core's, and a few more modules.
- Enforced by: the compiler (core has no such dependency), the dependency check (A1, A3), the
  guard (A2).
- To prove in the first CI run of Phase 1: an Android module of ours builds on a core module.

## If a case fails: alternatives, cleanest first
Each step applies only to the module or case that needs it, after CI shows the failure, and is
recorded in a new ADR.
1. Core and adapters as above.
2. Code that needs an Android or wallet-core type: an interface in core, its implementation in
   the adapter. If that makes the code worse, the piece moves into the adapter.
3. `project.jvm.library` changes or disappears: our own five-line core recipe in
   `grnetlab/gradle/` (Kotlin JVM plugin, Java 17), with `KotlinAndroid.kt` watched for a Java
   version change.
4. An Android module cannot build on a core module: the core code becomes Android modules with
   upstream's library recipe, and our script removes the `:common-feature` dependency
   (`withDependencies`), with a check that fails if it comes back.
5. That removal does not hold: keep the dependency, with the check that forbids its use.
6. Last resort, only if upstream's library recipe becomes unusable for us: our own Android recipe,
   its copied values compared with upstream's at each port through the watched paths.

Not chosen at any step: registering our module under one of upstream's logic names. It works
today, because only that check reads the setting, but it mislabels the module, and any later
upstream use of the setting would treat ours as that module.
