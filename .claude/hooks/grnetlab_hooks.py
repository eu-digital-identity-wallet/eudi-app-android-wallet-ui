#!/usr/bin/env python3
#
# Copyright (c) 2026 GRNET
#
# Licensed under the EUPL, Version 1.2 or - as soon they will be approved by the European
# Commission - subsequent versions of the EUPL (the "Licence"); You may not use this work
# except in compliance with the Licence.
#
# You may obtain a copy of the Licence at:
# https://joinup.ec.europa.eu/software/page/eupl
#
# Unless required by applicable law or agreed to in writing, software distributed under
# the Licence is distributed on an "AS IS" basis, WITHOUT WARRANTIES OR CONDITIONS OF
# ANY KIND, either express or implied. See the Licence for the specific language
# governing permissions and limitations under the Licence.
#
"""Claude Code hooks for this fork (.claude/settings.json runs them; see --help).

Each subcommand reads the hook's JSON on stdin and answers in Claude Code's hook format. The
rules come from the guard (grnetlab/tools/guard.py) and grnetlab/upstream-paths.toml, so the
hooks and the guard never disagree about what is ours, an upstream file or a check.
"""

from __future__ import annotations

import datetime
import importlib.util
import json
import os
import re
import shlex
import subprocess
import sys
import tempfile
import tomllib
from pathlib import Path

HELP = """\
Usage: python3 .claude/hooks/grnetlab_hooks.py <hook> < hook-input.json

Claude Code runs these hooks in this repository (.claude/settings.json):
  session-start  says whether the private notes (grnetlab/notes/) are loaded
  pre-edit       before Edit/Write: refuses while the notes are missing; asks the maintainer
                 before an edit to an upstream file not on the hook list or to
                 .claude/settings.local.json; adds the rule card for the area (check files
                 do not ask: their pull request waits for ok-to-merge)
  post-edit      after Edit/Write of our Kotlin: header, package, forbidden calls (G4, G5)
                 and detekt (S1) on that file; findings go back to Claude
  pre-push       before `git push` in this repository: refuses until the reviewer agent's
                 report for each commit being pushed is saved (and its verdict is not
                 "changes needed")
  stop           before Claude stops: a quick guard run on a feat/ or port/ branch, and a
                 reminder when the fork has a commit newer than the notes (once per fork
                 commit and session); blocks once per stop; a guard that did not run is
                 reported as SKIP or NO ANSWER
  config-change  refuses to reload .claude/settings.json changed during a session; the
                 change applies from the next session

The hooks know that the maintainer's private notes exist (grnetlab/notes/, linked and
gitignored): they check that the link is there and compare commit times; they never read
the notes' content.

Reviewer reports: $GRNETLAB_REVIEW_DIR, default ~/scratch/outbox/eudi-app-android-wallet-ui
when ~/scratch/outbox exists, else grnetlab-reviews/ in the repository's git folder; file
name YYYY-MM-DD_review-<first 12 characters of the commit id>.md, with the line
"Verdict: ok", "Verdict: ok with notes" or "Verdict: changes needed" above its findings.

The push check is a helper, not a wall: it reads `git push` and `git -C <dir> push`, also
after `cd`, `env` or VAR=value and inside ( ), with quotes and heredoc text read as text, not
as commands; not `bash -c "..."` or scripts. --all and --mirror are checked for HEAD only. CI
and the required checks still decide.

The hooks need a POSIX machine (Linux, macOS, WSL) with python3 and bash.

If a hook gets in the way by mistake: start Claude with
  claude --settings '{"disableAllHooks": true}'
fix the hook in a pull request (it waits for the label ok-to-merge), and say so to the
maintainer. Tests: python3 -m unittest discover -s .claude/hooks -p 'test_*.py'
"""

NOTES_CLAUDE = "grnetlab/notes/CLAUDE.md"
LINK_TOOL = "~/src/thodoris/eudi-app-android-wallet-ui-notes/tools/link-fork.sh"
VERDICT_RE = re.compile(r"^Verdict:\s*(ok with notes|ok|changes needed)\s*$", re.M | re.I)

# Rule cards, shown once per session the first time Claude edits in the area. Ids are the checks
# of grnetlab/docs/ARCHITECTURE.md.
CARDS = {
    "hook": "Upstream file on the hook list (G1): add lines only, next to the anchor in "
            "upstream-paths.toml, never at the end of the file; mark the block grnetlab:H<n>; "
            "stay within the budget. Its own commit: prefix hook:, lines Hook: H<n>, "
            "Upstream-Status:, Patch:. A test that fails when the hook is missing (T1).",
    "core": "Core module (A1): plain Kotlin on project.jvm.library; no Android, upstream or "
            "wallet-core imports. Rules and models only; tests next to the code (G6).",
    "adapter": "Adapter module (A2, A4): translates to upstream and wallet-core; never imports "
               "upstream screen code; interface + Impl, Koin DSL in di/, constructor injection "
               "only (G5). Tests with the code (G6).",
    "feature": "Screen module (A3): depends on adapters and core, uses upstream's screen "
               "components; view model -> interactor -> controller; `when (profile)` only in "
               "wiring code.",
    "kotlin": "Our Kotlin: EUPL-1.2 header with 'Copyright (c) 2026 GRNET', package "
              "gr.grnet.eudiwallet (G4); no runBlocking, GlobalScope, KoinComponent, inject(), "
              "KoinPlatform (G5); tests with the change (G6); detekt clean (S1).",
    "gradle": "Gradle: libraries we add go in grnetlab/gradle/grnetlab.versions.toml, never "
              "upstream's catalog (A4); a new library waits for ok-to-merge (G8). Check the "
              "library's API in its source at the pinned version.",
    "checks": "A check file (G8): the pull request waits for the label ok-to-merge. Never "
              "reach green by weakening a check: no new suppression, ignore, baseline or "
              "exclusion, no deleted test (G3).",
}


# --- shared ------------------------------------------------------------------------------------


def root() -> Path:
    env = os.environ.get("CLAUDE_PROJECT_DIR")
    return Path(env).resolve() if env else Path(__file__).resolve().parents[2]


def load_guard():
    spec = importlib.util.spec_from_file_location("guard", root() / "grnetlab/tools/guard.py")
    module = importlib.util.module_from_spec(spec)
    sys.modules["guard"] = module
    spec.loader.exec_module(module)
    return module


def load_paths() -> dict:
    with open(root() / "grnetlab/upstream-paths.toml", "rb") as f:
        return tomllib.load(f)


def notes_loaded() -> bool:
    local = root() / "CLAUDE.local.md"
    return (root() / NOTES_CLAUDE).is_file() and local.is_file() and \
        "eudi-app-android-wallet-ui-notes/CLAUDE.md" in local.read_text(encoding="utf-8")


def rel_path(file_path: str | None) -> str | None:
    """The path relative to the fork, or None when it is outside (the notes link resolves out)."""
    if not file_path:
        return None
    real = Path(os.path.realpath(file_path))
    try:
        rel = real.relative_to(root())
    except ValueError:
        return None
    return None if rel.parts[:1] == (".git",) else rel.as_posix()


def git(*args: str, cwd: Path | None = None, timeout: int = 30) -> subprocess.CompletedProcess:
    return subprocess.run(["git", *args], cwd=cwd or root(), capture_output=True, text=True,
                          timeout=timeout)


def emit(obj: dict) -> int:
    print(json.dumps(obj))
    return 0


def state_file(data: dict) -> Path:
    if data.get("scratchpad_dir"):
        base = Path(data["scratchpad_dir"]) / "grnetlab-hooks"
    else:
        user = os.getuid() if hasattr(os, "getuid") else os.environ.get("USERNAME", "user")
        base = Path(tempfile.gettempdir()) / f"grnetlab-hooks-{user}"
    session = re.sub(r"[^A-Za-z0-9_-]", "_", str(data.get("session_id", "none")))
    return base / f"{session}.json"


def first_time(data: dict, kind: str, items: list[str]) -> list[str]:
    """The items not yet seen in this session under `kind`; remembers them as seen. When the
    state cannot be kept, every item counts as new (a card or reminder too many, never lost)."""
    try:
        path = state_file(data)
        try:
            state = json.loads(path.read_text())
        except (OSError, ValueError):
            state = {}
        if not isinstance(state, dict):
            state = {}
        seen = set(state.get(kind, []))
        new = [i for i in items if i not in seen]
        if new:
            state[kind] = sorted(seen | set(new))
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(json.dumps(state))
        return new
    except OSError:
        return list(items)


def cards_to_show(data: dict, areas: list[str]) -> list[str]:
    return first_time(data, "cards", areas)


# --- session-start -----------------------------------------------------------------------------


def session_start(data: dict) -> int:
    if notes_loaded():
        text = f"grnetlab hooks: private notes loaded ({NOTES_CLAUDE})."
    else:
        text = (f"grnetlab hooks: private notes NOT loaded ({NOTES_CLAUDE} or the line in "
                f"CLAUDE.local.md is missing). Edits in this repository are refused until "
                f"Thodoris runs {LINK_TOOL}. Never run ./gradlew on the devbox.")
    return emit({"hookSpecificOutput": {"hookEventName": "SessionStart",
                                        "additionalContext": text}})


# --- pre-edit ----------------------------------------------------------------------------------


def areas_of(rel: str, guard, config: dict) -> list[str]:
    own = guard.matches(rel, config.get("own", {}).get("paths", []))
    areas = []
    if any(e["path"] == rel for e in config.get("hook", [])):
        areas.append("hook")
    if guard.matches(rel, guard.CHECK_FILES):
        areas.append("checks")
    for kind in ("core", "adapter", "feature"):
        if own and re.search(rf"(^|/)[^/]*-{kind}/", rel):
            areas.append(kind)
    if own and rel.endswith((".kt", ".kts")):
        areas.append("kotlin")
    if rel.endswith(".gradle.kts") or rel.startswith("grnetlab/gradle/"):
        areas.append("gradle")
    return areas


def pre_edit(data: dict) -> int:
    tool_input = data.get("tool_input") or {}
    rel = rel_path(tool_input.get("file_path") or tool_input.get("notebook_path"))
    if rel is None:
        return 0
    if not notes_loaded():
        return emit({"hookSpecificOutput": {
            "hookEventName": "PreToolUse", "permissionDecision": "deny",
            "permissionDecisionReason": f"The private notes are not loaded ({NOTES_CLAUDE}). "
            f"Change nothing; ask Thodoris to run {LINK_TOOL}."}})
    guard, config = load_guard(), load_paths()
    own = guard.matches(rel, config.get("own", {}).get("paths", []))
    listed = any(e["path"] == rel for k in ("hook", "edit") for e in config.get(k, []))
    ask = None
    # Check files do not ask: their pull request waits for the label ok-to-merge (G8), and the
    # rule card says so. An upstream file outside the hook list asks, and so does the personal
    # settings file: it can turn the hooks off and never reaches a pull request.
    if rel == ".claude/settings.local.json":
        ask = ("This edits .claude/settings.local.json, which can turn these hooks off "
               "(disableAllHooks) and never reaches a pull request. Allow this edit?")
    elif not own and not listed:
        ask = (f"{rel} is an upstream file (or a new file outside our folders) that "
               f"upstream-paths.toml does not list as a hook or edit (G1). Allow this edit?")
    out = {"hookEventName": "PreToolUse"}
    if ask:
        out.update(permissionDecision="ask", permissionDecisionReason=ask)
    shown = cards_to_show(data, areas_of(rel, guard, config))
    if shown:
        out["additionalContext"] = "Rule card(s): " + " | ".join(CARDS[a] for a in shown)
    return emit({"hookSpecificOutput": out}) if len(out) > 1 else 0


# --- post-edit ---------------------------------------------------------------------------------


def post_edit(data: dict) -> int:
    tool_input = data.get("tool_input") or {}
    rel = rel_path(tool_input.get("file_path"))
    if rel is None or not rel.endswith((".kt", ".kts")):
        return 0
    guard, config = load_guard(), load_paths()
    if not guard.matches(rel, config.get("own", {}).get("paths", [])):
        return 0
    path = root() / rel
    if not path.is_file():
        return 0
    text = path.read_text(encoding="utf-8")
    findings, notes = [], []
    head = "\n".join(text.splitlines()[:20])
    if not (guard.HEADER_COPYRIGHT.search(head) and guard.HEADER_LICENCE.search(head)):
        findings.append("G4: no EUPL-1.2 header with 'Copyright (c) 2026 GRNET' in the first lines")
    if rel.endswith(".kt") and not guard.PACKAGE_RE.search(text):
        findings.append("G4: package is not gr.grnet.eudiwallet")
    if rel.endswith(".kt") and not guard.TEST_DIR_RE.search("/" + rel):
        for n, line in enumerate(text.splitlines(), 1):
            if line.lstrip().startswith(("//", "*", "/*")):
                continue
            for name, rx in guard.FORBIDDEN:
                if rx.search(line):
                    findings.append(f"G5: line {n}: {name}")
    if os.environ.get("GRNETLAB_HOOKS_NO_DETEKT") == "1":
        notes.append("SKIP S1 detekt: turned off (GRNETLAB_HOOKS_NO_DETEKT=1)")
    else:
        try:
            # Through bash, so a checkout that lost the exec bit still runs it.
            run = subprocess.run(["bash", str(root() / "grnetlab/tools/detekt.sh"), rel],
                                 cwd=root(), capture_output=True, text=True, timeout=150)
            if run.returncode == 1:
                findings.append("S1 detekt:\n" + (run.stdout + run.stderr).strip()[-2500:])
            elif run.returncode != 0:
                notes.append("SKIP S1 detekt did not run: " + run.stderr.strip()[-300:])
        except subprocess.TimeoutExpired:
            notes.append("NO ANSWER S1 detekt: no answer within 150 s")
        except OSError as e:
            notes.append(f"SKIP S1 detekt did not run: {e}")
    if findings:
        reason = f"{rel}: fix before going on:\n- " + "\n- ".join(findings)
        if notes:
            reason += "\n" + "\n".join(notes)
        return emit({"decision": "block", "reason": reason})
    if notes:
        return emit({"hookSpecificOutput": {"hookEventName": "PostToolUse",
                                            "additionalContext": f"{rel}: " + "; ".join(notes)}})
    return 0


# --- pre-push ----------------------------------------------------------------------------------


def push_targets(command: str, cwd: str) -> list[tuple[str, list[str]]]:
    """(directory, push arguments) for each `git push` in a shell command."""
    found = []
    here, outer = cwd, []
    for words, opens, closes in simple_commands(command):
        for _ in range(opens):
            outer.append(here)  # a subshell: its `cd` ends with it
        while words and (words[0] == "env" or re.fullmatch(r"[A-Za-z_][A-Za-z0-9_]*=.*", words[0])):
            words = words[1:]  # `env` and VAR=value prefixes
        if words and words[0] == "cd" and len(words) > 1:
            here = os.path.join(here, os.path.expanduser(words[1]))
        elif words and words[0] == "git":
            push_target(words, here, found)
        for _ in range(closes):
            here = outer.pop() if outer else here
    return found


HEREDOC_RE = re.compile(r"<<-?\s*(['\"]?)(\w+)\1([^\n]*)\n.*?^\s*\2[ \t]*$", re.S | re.M)
OPERATORS = "();&|\n"


def simple_commands(command: str) -> list[tuple[list[str], int, int]]:
    """The simple commands of a shell line, quote-aware, heredoc bodies dropped: (words,
    subshells opened before them, subshells closed after them)."""
    command = HEREDOC_RE.sub(lambda m: m.group(3), command)
    lexer = shlex.shlex(command, posix=True, punctuation_chars=OPERATORS)
    lexer.whitespace, lexer.whitespace_split = " \t\r", True
    try:
        tokens = list(lexer)
    except ValueError:  # unbalanced quotes: the shell would refuse it too
        return []
    result, words, opens = [], [], 0
    for token in tokens + [";"]:
        if token and all(c in OPERATORS for c in token):
            closes = token.count(")")
            if words or closes:
                result.append((words, opens, closes))
                words, opens = [], 0
            opens += token.count("(")
        else:
            words.append(token)
    return result


def push_target(words: list[str], here: str, found: list) -> None:
    """Adds (directory, push arguments) to `found` when `words` is a `git ... push`."""
    rest, where = words[1:], here
    while rest and rest[0].startswith("-"):
        if rest[0] == "-C" and len(rest) > 1:
            where = os.path.join(where, os.path.expanduser(rest[1]))
            rest = rest[2:]
        elif rest[0] == "-c" and len(rest) > 1:
            rest = rest[2:]
        else:
            rest = rest[1:]
    if rest and rest[0] == "push":
        found.append((where, rest[1:]))


def pushed_commits(args: list[str]) -> list[str] | None:
    """Commit ids a push sends, from its refspecs (HEAD when none names a local commit), or None
    for a push that only deletes."""
    if any(a in ("--delete", "-d") for a in args):
        return None
    positional, rest = [], list(args)
    while rest:
        a = rest.pop(0)
        if a in ("-o", "--push-option", "--repo", "--receive-pack", "--exec"):
            rest = rest[1:]  # the option's value
        elif not a.startswith("-"):
            positional.append(a)
    sources = [r.lstrip("+").split(":", 1)[0] for r in positional[1:]]
    if positional[1:] and all(s == "" for s in sources):
        return None  # ":branch" deletes
    commits = []
    for src in (s for s in sources if s):
        run = git("rev-parse", "-q", "--verify", f"{src}^{{commit}}")
        if run.returncode == 0:
            commits.append(run.stdout.strip())
    return commits or [git("rev-parse", "HEAD").stdout.strip()]


def review_dir() -> Path:
    env = os.environ.get("GRNETLAB_REVIEW_DIR")
    if env:
        return Path(env)
    outbox = Path.home() / "scratch/outbox"
    if outbox.is_dir():
        return outbox / "eudi-app-android-wallet-ui"
    common = git("rev-parse", "--git-common-dir").stdout.strip() or ".git"
    return (root() / common).resolve() / "grnetlab-reviews"


def verdict_of(report: Path) -> str | None:
    """The verdict in the report's header: the first Verdict line before the first section."""
    header = report.read_text(encoding="utf-8").split("\n## ", 1)[0]
    m = VERDICT_RE.search(header)
    return m.group(1).lower() if m else None


def pre_push(data: dict) -> int:
    command = (data.get("tool_input") or {}).get("command", "")
    if "push" not in command:
        return 0
    for where, args in push_targets(command, data.get("cwd") or str(root())):
        top = git("rev-parse", "--show-toplevel", cwd=Path(where)) if os.path.isdir(where) else None
        if top is None or top.returncode != 0 or Path(top.stdout.strip()).resolve() != root():
            continue
        for commit in pushed_commits(args) or []:
            reason = review_problem(commit)
            if reason:
                return emit({"hookSpecificOutput": {"hookEventName": "PreToolUse",
                                                    "permissionDecision": "deny",
                                                    "permissionDecisionReason": reason}})
    return 0


def review_problem(commit: str) -> str | None:
    short = commit[:12]
    folder = review_dir()
    reports = sorted(folder.glob(f"*_review-{short}.md")) if folder.is_dir() else []
    if not reports:
        name = f"{datetime.date.today().isoformat()}_review-{short}.md"
        return (f"No reviewer report for {short}. Run the grnetlab-reviewer agent on this "
                f"branch, save its report unchanged as {folder / name}, then push again.")
    verdict = verdict_of(reports[-1])
    if verdict is None:
        return (f"{reports[-1]} has no line 'Verdict: ok | ok with notes | changes needed' above "
                f"its findings. Run the reviewer again and save its report unchanged.")
    if verdict == "changes needed":
        return (f"The reviewer asked for changes ({reports[-1]}). Fix them in a new commit, "
                f"review that commit, then push.")
    return None


# --- stop --------------------------------------------------------------------------------------


def stop(data: dict) -> int:
    if data.get("stop_hook_active"):
        return 0
    branch = git("rev-parse", "--abbrev-ref", "HEAD").stdout.strip()
    if not branch.startswith(("feat/", "port/")):
        return 0
    reasons, notices = [], []
    try:
        run = subprocess.run([sys.executable, str(root() / "grnetlab/tools/guard.py"),
                              "--only", "G1,G2,G3,G4,G5,G6,G8"], cwd=root(),
                             capture_output=True, text=True, timeout=60)
        if run.returncode == 1:
            reasons.append("The guard FAILs on this branch:\n" + run.stdout.strip()[-2500:])
        elif run.returncode != 0:
            notices.append("grnetlab stop hook: SKIP, the guard did not run: "
                           + (run.stderr or run.stdout).strip()[-300:])
    except subprocess.TimeoutExpired:
        notices.append("grnetlab stop hook: NO ANSWER, the guard took over 60 s")
    os.chdir(root())
    try:
        base = load_guard().default_base()
    except Exception:  # no origin/grnetlab/<version> here: nothing to compare with
        base = None
    ahead = git("rev-list", "--count", f"{base}..HEAD").stdout.strip() if base else ""
    notes = root() / "grnetlab/notes"
    fork_time = git("log", "-1", "--format=%ct").stdout.strip() if ahead not in ("", "0") else ""
    notes_time = git("log", "-1", "--format=%ct", cwd=notes).stdout.strip() if notes.is_dir() else ""
    head = git("rev-parse", "HEAD").stdout.strip()
    if fork_time and notes_time and int(fork_time) > int(notes_time) \
            and first_time(data, "reminded", [head]):
        subject = git("log", "-1", "--format=%h %s").stdout.strip()
        reasons.append(f"Fork commit {subject} is newer than the notes' last commit: if it is a "
                       f"change, add its STATUS or DECISIONS line in the notes (fork first, then "
                       f"notes citing the fork commit), or say why not.")
    out = {}
    if reasons:
        out.update(decision="block", reason="\n\n".join(reasons))
    if notices:
        out["systemMessage"] = "\n".join(notices)
    return emit(out) if out else 0


# --- config-change -----------------------------------------------------------------------------


def config_change(data: dict) -> int:
    # Only the committed project settings: Claude Code itself writes the personal file
    # (.claude/settings.local.json) when the maintainer answers a permission prompt with
    # "always allow"; pre-edit asks before Claude edits that file.
    if data.get("source") == "project_settings":
        print("grnetlab: .claude/settings.json changed during the session; not reloaded. It "
              "applies from the next session.", file=sys.stderr)
        return 2
    return 0


HOOKS = {
    "session-start": session_start, "pre-edit": pre_edit, "post-edit": post_edit,
    "pre-push": pre_push, "stop": stop, "config-change": config_change,
}


def main(argv: list[str]) -> int:
    if len(argv) != 1 or argv[0] in ("-h", "--help") or argv[0] not in HOOKS:
        print(HELP, file=sys.stdout if argv[:1] in (["-h"], ["--help"]) else sys.stderr)
        return 0 if argv[:1] in (["-h"], ["--help"]) else 2
    raw = sys.stdin.read()
    data = json.loads(raw) if raw.strip() else {}
    return HOOKS[argv[0]](data)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
