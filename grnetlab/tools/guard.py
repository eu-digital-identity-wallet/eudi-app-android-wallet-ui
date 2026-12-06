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
"""The guard: checks a change against the fork's rules (grnetlab/docs/ARCHITECTURE.md).

It reads only git objects (commits, trees, diffs) and grnetlab/upstream-paths.toml as found in
the change itself, so it can check a pull request without running any of its code. Only G7
reads the working tree, and only when HEAD is the commit checked out.

Each check prints one line: PASS, FAIL, WAIT (needs the label ok-to-merge) or SKIP (did not
run; never counts as PASS). Exit code 1 if any check FAILs, or WAITs with --ci.
"""

from __future__ import annotations

import argparse
import fnmatch
import os
import re
import shutil
import subprocess
import sys
import tomllib
from dataclasses import dataclass, field

PATHS_FILE = "grnetlab/upstream-paths.toml"
LABEL = "ok-to-merge"

PREFIXES = ("hook", "build", "profile", "trust", "setup", "brand", "guard", "ci", "docs", "meta")
SUBJECT_RE = re.compile(r"^(?:(?:fixup|squash|amend)! )?(" + "|".join(PREFIXES) + r"): \S")
PATCH_RE = re.compile(r"^Patch: ([a-z0-9]+(?:-[a-z0-9]+)*)$", re.M)
HOOK_RE = re.compile(r"^Hook: (H\d+)$", re.M)
UPSTREAM_STATUS_RE = re.compile(r"^Upstream-Status: \S", re.M)

# Paths whose change is a change to the checks (G8 kind 1, G3).
CHECK_FILES = (
    "grnetlab/tools/**",
    "grnetlab/quality/**",
    PATHS_FILE,
    ".github/workflows/**",
    ".claude/**",
    "CLAUDE.md",
    ".pre-commit-config.yaml",
    ".secrets.baseline",
)

# Added lines that weaken a check (G3).
WEAKENING = (
    ("@Suppress", re.compile(r"@Suppress(?:Lint|Warnings)?\b")),
    ("@Ignore/@Disabled", re.compile(r"@(?:Ignore|Disabled)\b")),
    ("ktlint-disable", re.compile(r"ktlint-disable")),
    ("noinspection", re.compile(r"noinspection")),
    ("tools:ignore", re.compile(r"tools:ignore")),
    ("pragma: allowlist", re.compile(r"pragma: allowlist")),
    ("continue-on-error", re.compile(r"continue-on-error:\s*true")),
    ("|| true", re.compile(r"\|\|\s*true\b")),
)
BASELINE_FILE = re.compile(r"(^|/)[^/]*baseline[^/]*\.(xml|json|txt)$", re.I)

# Calls not allowed in our main code (G5).
FORBIDDEN = (
    ("runBlocking", re.compile(r"\brunBlocking\b")),
    ("GlobalScope", re.compile(r"\bGlobalScope\b")),
    ("KoinComponent", re.compile(r"\bKoinComponent\b")),
    ("inject()", re.compile(r"\bby\s+inject\b|\binject<")),
    ("KoinPlatform", re.compile(r"\bKoinPlatform\b|\bGlobalContext\b")),
)

HEADER_COPYRIGHT = re.compile(r"Copyright \(c\) 20\d\d GRNET")
HEADER_LICENCE = re.compile(r"Licensed under the EUPL, Version 1\.2")
PACKAGE_RE = re.compile(r"^package\s+gr\.grnet\.eudiwallet(\.|\s|$)", re.M)
TEST_DIR_RE = re.compile(r"/src/(test|androidTest)[^/]*/")
COORDINATE_RE = re.compile(r"[\"'][\w.\-]+:[\w.\-]+:[\w.\-+]+[\"']")


class GuardError(Exception):
    pass


def git(*args: str, check: bool = True) -> str:
    result = subprocess.run(["git", *args], capture_output=True, text=True)
    if check and result.returncode != 0:
        raise GuardError(f"git {' '.join(args)}: {result.stderr.strip()}")
    return result.stdout


def glob_to_re(pattern: str) -> re.Pattern[str]:
    out, i = "", 0
    while i < len(pattern):
        if pattern.startswith("**", i):
            out, i = out + ".*", i + 2
        elif pattern[i] == "*":
            out, i = out + "[^/]*", i + 1
        elif pattern[i] == "?":
            out, i = out + "[^/]", i + 1
        else:
            out, i = out + re.escape(pattern[i]), i + 1
    return re.compile("^" + out + "$")


def matches(path: str, patterns) -> bool:
    return any(glob_to_re(p).match(path) for p in patterns)


@dataclass
class Result:
    check: str
    title: str
    status: str = "PASS"
    notes: list[str] = field(default_factory=list)

    def fail(self, note: str) -> None:
        self.status = "FAIL"
        self.notes.append(note)

    def skip(self, note: str) -> None:
        if self.status == "PASS":
            self.status = "SKIP"
        self.notes.append(note)


@dataclass
class Change:
    """The change under check: the PR range base..head, and the whole series since upstream."""

    base: str
    head: str
    labels: set[str]
    config: dict
    upstream_base: str

    @property
    def labelled(self) -> bool:
        return LABEL in self.labels

    def commits(self) -> list[str]:
        return git("rev-list", "--reverse", f"{self.base}..{self.head}").split()

    def changed(self, since: str | None = None) -> list[tuple[str, str]]:
        """(status, path) changed between `since` (default: PR base) and head."""
        since = since or git("merge-base", self.base, self.head).strip()
        out = git("diff", "--no-renames", "--name-status", since, self.head)
        rows = []
        for line in out.splitlines():
            status, path = line.split("\t", 1)
            rows.append((status[0], path))
        return rows

    def added_lines(self, path: str) -> list[str]:
        since = git("merge-base", self.base, self.head).strip()
        out = git("diff", "--no-renames", "-U0", since, self.head, "--", path)
        return [l[1:] for l in out.splitlines() if l.startswith("+") and not l.startswith("+++")]

    def show(self, rev: str, path: str) -> str | None:
        result = subprocess.run(["git", "show", f"{rev}:{path}"], capture_output=True, text=True)
        return result.stdout if result.returncode == 0 else None

    def is_own(self, path: str) -> bool:
        return matches(path, self.config.get("own", {}).get("paths", []))


def load_config(head: str) -> dict:
    text = subprocess.run(["git", "show", f"{head}:{PATHS_FILE}"], capture_output=True, text=True)
    if text.returncode != 0:
        raise GuardError(f"{PATHS_FILE} not found at {head}")
    try:
        return tomllib.loads(text.stdout)
    except tomllib.TOMLDecodeError as e:
        raise GuardError(f"{PATHS_FILE}: {e}") from e


# --- G1: upstream files ------------------------------------------------------------------------


def check_g1(ch: Change) -> Result:
    r = Result("G1", "upstream files change only as upstream-paths.toml allows")
    base = ch.upstream_base
    if subprocess.run(["git", "merge-base", "--is-ancestor", base, ch.head]).returncode != 0:
        r.fail(f"base_commit_id {base[:12]} is not an ancestor of the change")
        return r
    tag = ch.config.get("base_tag")
    if tag:
        tag_commit = subprocess.run(["git", "rev-parse", "-q", "--verify", f"refs/tags/{tag}^{{commit}}"],
                                    capture_output=True, text=True).stdout.strip()
        if not tag_commit:
            r.notes.append(f"base_tag {tag} not in this clone; not compared with base_commit_id")
        elif tag_commit != base:
            r.fail(f"base_tag {tag} is {tag_commit[:12]}, not base_commit_id {base[:12]}")

    allowed = {}
    for kind in ("hook", "edit"):
        for entry in ch.config.get(kind, []):
            allowed.setdefault(entry["path"], []).append((kind, entry))
    for status, path in ch.changed(since=base):
        in_base = ch.show(base, path) is not None
        if ch.is_own(path):
            if in_base:
                r.fail(f"{path}: listed as ours but exists upstream")
            continue
        if path not in allowed:
            what = "new file outside our folders" if not in_base else "upstream file changed"
            r.fail(f"{path}: {what}, not listed as a hook or edit")
            continue
        for kind, entry in allowed[path]:
            check_budget(ch, r, path, kind, entry)
    return r


def check_budget(ch: Change, r: Result, path: str, kind: str, entry: dict) -> None:
    budget = int(entry.get("budget", 0))
    numstat = git("diff", "--no-renames", "--numstat", ch.upstream_base, ch.head, "--", path).split()
    used = int(numstat[0]) + int(numstat[1]) if numstat and numstat[0] != "-" else 0
    name = entry.get("id", kind)
    if used > budget:
        r.fail(f"{path}: {name} changes {used} lines, budget {budget}")
    if kind != "hook":
        return
    marker = f"grnetlab:{entry['id']}"
    diff = git("diff", "--no-renames", "-U0", ch.upstream_base, ch.head, "--", path)
    base_text = ch.show(ch.upstream_base, path) or ""
    base_lines = len(base_text.splitlines())
    for hunk in re.split(r"(?m)^(?=@@ )", diff):
        m = re.match(r"@@ -(\d+)(?:,(\d+))? \+\d+(?:,\d+)? @@", hunk)
        if not m:
            continue
        start, count = int(m.group(1)), int(m.group(2) or "1")
        if marker not in hunk:
            r.fail(f"{path}: a block of {name} lacks the marker {marker}")
        if count == 0 and start >= base_lines:
            r.fail(f"{path}: {name} adds lines at the end of the file")
        if count > 0:
            r.fail(f"{path}: {name} edits upstream lines (hooks only add lines)")


# --- G2: commits -------------------------------------------------------------------------------


def check_g2(ch: Change) -> Result:
    r = Result("G2", "commit prefix and lines; one parent per commit")
    commits = ch.commits()
    if not commits:
        r.skip("no commits in the range")
        return r
    for c in commits:
        parents = git("rev-list", "--parents", "-n", "1", c).split()[1:]
        msg = git("log", "-1", "--format=%B", c)
        subject = msg.splitlines()[0] if msg else ""
        short = f"{c[:8]} {subject[:60]}"
        if len(parents) != 1:
            r.fail(f"{short}: {len(parents)} parents (merge commits are not allowed)")
        if not SUBJECT_RE.match(subject):
            r.fail(f"{short}: subject must start with one of {', '.join(p + ':' for p in PREFIXES)}")
        if not PATCH_RE.search(msg):
            r.fail(f"{short}: no 'Patch: <slug>' line (lowercase words with hyphens)")
        if re.match(r"^(?:(?:fixup|squash|amend)! )?hook:", subject):
            if not HOOK_RE.search(msg):
                r.fail(f"{short}: hook commit without 'Hook: H<n>'")
            if not UPSTREAM_STATUS_RE.search(msg):
                r.fail(f"{short}: hook commit without 'Upstream-Status:'")
    return r


# --- G3: weakening a check ---------------------------------------------------------------------


def check_g3(ch: Change) -> Result:
    r = Result("G3", "no weakened checks (suppressions, ignores, baselines, deleted tests)")
    found = []
    for status, path in ch.changed():
        if status == "D" and TEST_DIR_RE.search("/" + path) and (ch.is_own(path)):
            found.append(f"{path}: test file deleted")
        if status != "D" and BASELINE_FILE.search(path):
            found.append(f"{path}: baseline file added or changed")
        if status == "D" or path.endswith(".md") or path.startswith("grnetlab/tools/"):
            continue  # documentation and the guard itself name these words; G8 holds guard changes
        for line in ch.added_lines(path):
            for name, rx in WEAKENING:
                if rx.search(line):
                    found.append(f"{path}: adds {name}: {line.strip()[:80]}")
    if found:
        r.status = "PASS" if ch.labelled else "WAIT"
        r.notes += found
        r.notes.append(f"allowed by the label {LABEL}" if ch.labelled else f"needs the label {LABEL}")
    return r


# --- G4: headers and package -------------------------------------------------------------------


def check_g4(ch: Change) -> Result:
    r = Result("G4", "licence header and package in new Kotlin files")
    for status, path in ch.changed():
        if status != "A" or not ch.is_own(path) or not path.endswith((".kt", ".kts")):
            continue
        text = ch.show(ch.head, path) or ""
        head = "\n".join(text.splitlines()[:20])
        if not (HEADER_COPYRIGHT.search(head) and HEADER_LICENCE.search(head)):
            r.fail(f"{path}: no EUPL-1.2 header with 'Copyright (c) <year> GRNET'")
        if path.endswith(".kt") and not PACKAGE_RE.search(text):
            r.fail(f"{path}: package is not gr.grnet.eudiwallet")
    return r


# --- G5: forbidden calls -----------------------------------------------------------------------


def check_g5(ch: Change) -> Result:
    r = Result("G5", "no runBlocking, GlobalScope, KoinComponent, inject(), KoinPlatform in our code")
    files = git("ls-tree", "-r", "--name-only", ch.head).splitlines()
    for path in files:
        if not path.endswith(".kt") or not ch.is_own(path) or TEST_DIR_RE.search("/" + path):
            continue
        text = ch.show(ch.head, path) or ""
        for n, line in enumerate(text.splitlines(), 1):
            if line.lstrip().startswith(("//", "*", "/*")):
                continue
            for name, rx in FORBIDDEN:
                if rx.search(line):
                    r.fail(f"{path}:{n}: {name}")
    return r


# --- G6: tests with code -----------------------------------------------------------------------


def module_of(path: str) -> str | None:
    return path.split("/src/", 1)[0] if "/src/" in path else None


def check_g6(ch: Change) -> Result:
    r = Result("G6", "changed code comes with changed or new tests")
    code, tests = {}, set()
    for status, path in ch.changed():
        if not ch.is_own(path) or not path.endswith(".kt"):
            continue
        module = module_of(path)
        if module is None:
            continue
        if TEST_DIR_RE.search("/" + path):
            tests.add(module)
        elif status != "D":
            code.setdefault(module, []).append(path)
    missing = [m for m in code if m not in tests]
    if missing:
        r.status = "PASS" if ch.labelled else "WAIT"
        r.notes += [f"{m}: code changed, no test changed" for m in missing]
        r.notes.append(f"allowed by the label {LABEL}" if ch.labelled else f"needs the label {LABEL}")
    return r


# --- G7: secrets -------------------------------------------------------------------------------


def check_g7(ch: Change) -> Result:
    r = Result("G7", "no secrets (pre-commit: detect-private-key, detect-secrets)")
    if git("rev-parse", "HEAD").strip() != git("rev-parse", ch.head).strip():
        r.skip("the checked change is not the commit checked out; runs in the pull_request workflow")
        return r
    if not shutil.which("pre-commit"):
        r.skip("pre-commit is not installed")
        return r
    paths = [p for s, p in ch.changed() if s != "D"]
    if not paths:
        return r
    for hook in ("detect-private-key", "detect-secrets"):
        result = subprocess.run(["pre-commit", "run", hook, "--files", *paths],
                                capture_output=True, text=True)
        if result.returncode != 0:
            r.fail(f"{hook} failed:\n" + (result.stdout + result.stderr).strip()[-1500:])
    return r


# --- G8: changes that wait for the label -------------------------------------------------------


def check_g8(ch: Change) -> Result:
    r = Result("G8", f"the three kinds of change that wait for {LABEL}")
    reasons = []
    for status, path in ch.changed():
        if matches(path, CHECK_FILES):
            reasons.append(f"{path}: a change to the checks")
    old = ch.show(git("merge-base", ch.base, ch.head).strip(), PATHS_FILE)
    if old is not None:
        try:
            before = tomllib.loads(old)
        except tomllib.TOMLDecodeError:
            before = {}
        for kind in ("hook", "edit"):
            prev = {(e.get("id"), e["path"]): int(e.get("budget", 0)) for e in before.get(kind, [])}
            for e in ch.config.get(kind, []):
                key = (e.get("id"), e["path"])
                if key not in prev:
                    reasons.append(f"{e['path']}: a new upstream file ({kind} {e.get('id', '')})".rstrip())
                elif int(e.get("budget", 0)) > prev[key]:
                    reasons.append(f"{e['path']}: budget raised {prev[key]} -> {e.get('budget')}")
    for status, path in ch.changed():
        if status == "D" or not ch.is_own(path):
            continue
        lines = ch.added_lines(path)
        if path.startswith("grnetlab/gradle/") and path.endswith(".toml"):
            section = None
            for line in (ch.show(ch.head, path) or "").splitlines():
                m = re.match(r"^\s*\[(\w+)\]", line)
                if m:
                    section = m.group(1)
                elif section in ("libraries", "plugins") and line in lines and "=" in line:
                    reasons.append(f"{path}: a new library: {line.strip()[:80]}")
        elif path.endswith(".gradle.kts"):
            for line in lines:
                if COORDINATE_RE.search(line):
                    reasons.append(f"{path}: a new library: {line.strip()[:80]}")
    if reasons:
        r.status = "PASS" if ch.labelled else "WAIT"
        r.notes += sorted(set(reasons))
        r.notes.append(f"label {LABEL} present" if ch.labelled else f"waits for the label {LABEL}")
    return r


CHECKS = {
    "G1": check_g1, "G2": check_g2, "G3": check_g3, "G4": check_g4,
    "G5": check_g5, "G6": check_g6, "G7": check_g7, "G8": check_g8,
}


def default_base() -> str:
    refs = git("for-each-ref", "--format=%(refname:short)", "refs/remotes/origin/grnetlab/").split()
    releases = [r for r in refs if re.fullmatch(r"origin/grnetlab/\d{4}\.\d{2}\.\d+", r)]
    if not releases:
        raise GuardError("no origin/grnetlab/<version> branch found; give --base")
    releases.sort(key=lambda r: [int(x) for x in r.rsplit("/", 1)[1].split(".")])
    return releases[-1]


def run(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        prog="guard.py",
        description="Check a change against the fork's rules (grnetlab/docs/ARCHITECTURE.md, "
                    "'Checks'). Reads git objects only; runs no code from the change.",
        epilog="Examples:\n"
               "  python3 grnetlab/tools/guard.py                 # this branch against the newest grnetlab/<version>\n"
               "  python3 grnetlab/tools/guard.py --only G1,G2    # some checks\n"
               "  python3 grnetlab/tools/guard.py --base <sha> --head <sha> --labels ok-to-merge --ci\n"
               "Results: PASS; FAIL (fix it); WAIT (needs the label ok-to-merge); SKIP (did not run;\n"
               "never a PASS). The tests are in grnetlab/tools/test_guard.py.",
        formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--base", help="PR base (default: newest origin/grnetlab/<version>)")
    parser.add_argument("--head", default="HEAD", help="the change to check (default: HEAD)")
    parser.add_argument("--labels", default="", help="comma-separated PR labels")
    parser.add_argument("--only", default="", help="comma-separated check ids (default: all)")
    parser.add_argument("--ci", action="store_true", help="WAIT counts as failure")
    parser.add_argument("--summary", help="also write a Markdown table to this file")
    args = parser.parse_args(argv)

    try:
        os.chdir(git("rev-parse", "--show-toplevel").strip())
        head = git("rev-parse", "--verify", f"{args.head}^{{commit}}").strip()
        base = git("rev-parse", "--verify", f"{args.base or default_base()}^{{commit}}").strip()
        config = load_config(head)
        upstream = config.get("base_commit_id")
        if not upstream:
            raise GuardError(f"{PATHS_FILE}: no base_commit_id")
        upstream = git("rev-parse", "--verify", f"{upstream}^{{commit}}").strip()
        labels = {l.strip() for l in args.labels.split(",") if l.strip()}
        ch = Change(base=base, head=head, labels=labels, config=config, upstream_base=upstream)
    except GuardError as e:
        print(f"guard: {e}", file=sys.stderr)
        return 2

    only = [c.strip().upper() for c in args.only.split(",") if c.strip()] or list(CHECKS)
    print(f"guard: {base[:12]}..{head[:12]}, upstream base {upstream[:12]}, labels: {', '.join(sorted(labels)) or 'none'}")
    results = []
    for cid in only:
        if cid not in CHECKS:
            print(f"guard: unknown check {cid}", file=sys.stderr)
            return 2
        try:
            res = CHECKS[cid](ch)
        except GuardError as e:
            res = Result(cid, "error")
            res.fail(str(e))
        results.append(res)
        print(f"{res.status:4}  {res.check}  {res.title}")
        for note in res.notes:
            for i, line in enumerate(note.splitlines()):
                print(("        - " if i == 0 else "          ") + line)

    failed = [r for r in results if r.status == "FAIL" or (args.ci and r.status == "WAIT")]
    if args.summary:
        with open(args.summary, "a", encoding="utf-8") as f:
            f.write("| Check | Result | Rule |\n| --- | --- | --- |\n")
            for res in results:
                f.write(f"| {res.check} | {res.status} | {res.title} |\n")
            f.write("\nWAIT needs the label `ok-to-merge`; SKIP did not run and is never a PASS.\n")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(run())
