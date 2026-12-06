# Commits, pull requests and the series

How a change reaches a `grnetlab/<version>` branch, and what each commit must carry. The guard
checks all of it (checks G2 and G8 in [ARCHITECTURE.md](ARCHITECTURE.md)).

## How a change gets in
1. Work on a branch `feat/<topic>`, made from the current `grnetlab/<version>`.
2. Open a pull request into `grnetlab/<version>`.
3. The required checks run: build, unit tests, guard.
4. Green checks: the PR merges by itself, by rebase ("Rebase and merge"), so history stays a
   straight line.
5. Three kinds of change wait for the maintainer's label `ok-to-merge`:
   - a change to the checks: the guard and its configuration (`grnetlab/upstream-paths.toml`,
     `grnetlab/quality/`), workflows, `.claude/`, the code rules in `CLAUDE.md`;
   - a new upstream file, or a hook over its line budget;
   - a new library.

Nobody pushes to `grnetlab/*` directly: a GitHub ruleset refuses it, for everyone. Only rebase
merges are allowed, force-pushes and deletions are refused, and tags `grnetlab/*` cannot be
moved or deleted.

`feat/*` and `port/*` branches may be rebased and force-pushed; `grnetlab/*` never.

## Commit message
```
<prefix>: <what changed, in plain words>

<why, if it is not obvious>

Patch: <slug>
```

### Prefixes
| Prefix | For |
| --- | --- |
| `hook:` | a change in an upstream file (one hook per commit) |
| `build:` | our Gradle scripts and version list |
| `profile:` | profiles and the profile switch |
| `trust:` | trust lists, anchors, verification |
| `setup:` | the setup screen and diagnostics |
| `brand:` | name, icon, logo, Greek |
| `guard:` | the guard, its configuration, detekt, `.claude/` |
| `ci:` | GitHub Actions workflows |
| `docs:` | documentation |
| `meta:` | devbox and repository files |

### Lines at the end
| Line | On | Meaning |
| --- | --- | --- |
| `Patch: <slug>` | every commit | stable id of the change; survives every rebase, unlike the commit id. Lowercase words with hyphens. A later fix to the same change reuses its id; the next port folds them into one commit |
| `Hook: H<n>` | `hook:` commits | which hook of `upstream-paths.toml` |
| `Upstream-Status: <text>` | `hook:` commits | `ours only`, `offered upstream <link>`, `accepted upstream <link>` |
| `Origin: <link>` | derived features | the pull request or commit the feature was studied from |
| `Experiment: review at next port` | lab commits | reminds the port to keep or drop it |

Every commit has exactly one parent: no merge commits.

### References
Documents cite a change by its `Patch:` id plus a tag (`grnetlab/<version>-r<n>`), or by its
pull request number; never by a bare commit id, which changes at every rebase and port.

## The series
`git log --oneline <base tag>..grnetlab/<version>` lists everything we change, in this order:
1. hooks;
2. platform;
3. pilots;
4. derived;
5. lab.

Small fixes are folded into the commit they belong to at the next port, so the series stays short.

## Tags
Annotated tags `grnetlab/<version>-r<n>` mark each port result and each state checked on a
phone. They are never moved.
