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
"""Tests for the Claude Code hooks: each hook refuses a deliberate violation and lets a good
change through. Every test builds a throwaway repository with this fork's guard and hooks.

Run: python3 -m unittest discover -s .claude/hooks -p 'test_*.py' -v
"""

from __future__ import annotations

import json
import os
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
FORK = HERE.parents[1]
HOOKS = HERE / "grnetlab_hooks.py"

PATHS_TOML = """\
base_tag = ""
base_commit_id = "BASE"

[own]
paths = ["grnetlab/**", ".claude/**", "CLAUDE.md"]

[[hook]]
id = "H1"
path = "settings.gradle.kts"
anchor = "rootProject.name"
budget = 2
"""

HEADER = """/*
 * Copyright (c) 2026 GRNET
 *
 * Licensed under the EUPL, Version 1.2 or - as soon they will be approved by the European
 * Commission - subsequent versions of the EUPL (the "Licence").
 */
"""

GIT_ENV = {"GIT_AUTHOR_NAME": "t", "GIT_AUTHOR_EMAIL": "t@example.org",
           "GIT_COMMITTER_NAME": "t", "GIT_COMMITTER_EMAIL": "t@example.org",
           "GIT_CONFIG_GLOBAL": os.devnull, "GIT_CONFIG_NOSYSTEM": "1"}


class Fork:
    """A throwaway fork: guard, hooks, upstream-paths.toml, optional notes, origin/grnetlab ref."""

    def __init__(self, notes: bool = True):
        self.tmp = Path(tempfile.mkdtemp(prefix="grnetlab-hooks-"))
        self.root = self.tmp / "fork"
        self.root.mkdir()
        self.reviews = self.tmp / "reviews"
        self.reviews.mkdir()
        self.git("init", "-q", "-b", "main")
        self.write("settings.gradle.kts", 'rootProject.name = "EUDI Wallet"\ninclude(":app")\n')
        self.write("README.md", "upstream\n")
        self.write(".gitignore", "CLAUDE.local.md\n/grnetlab/notes\n")
        self.git("add", "-A")
        self.git("commit", "-q", "-m", "upstream")
        base = self.git("rev-parse", "HEAD").strip()
        (self.root / "grnetlab/tools").mkdir(parents=True)
        shutil.copy(FORK / "grnetlab/tools/guard.py", self.root / "grnetlab/tools/guard.py")
        detekt = self.root / "grnetlab/tools/detekt.sh"
        detekt.write_text("#!/bin/sh\necho fake detekt finding; exit 1\n")
        detekt.chmod(0o755)
        self.write("grnetlab/upstream-paths.toml", PATHS_TOML.replace("BASE", base))
        (self.root / ".claude/hooks").mkdir(parents=True)
        shutil.copy(HOOKS, self.root / ".claude/hooks/grnetlab_hooks.py")
        self.git("add", "-A")
        self.git("commit", "-q", "-m", "guard: tools\n\nPatch: tools")
        self.git("update-ref", "refs/remotes/origin/grnetlab/2026.12.44", "HEAD")
        self.git("switch", "-q", "-c", "feat/x")
        if notes:
            self.notes = self.tmp / "notes"
            self.notes.mkdir()
            (self.notes / "CLAUDE.md").write_text("notes\n")
            self.git("init", "-q", "-b", "main", cwd=self.notes)
            self.git("add", "-A", cwd=self.notes)
            self.git("commit", "-q", "-m", "notes", cwd=self.notes)
            (self.root / "grnetlab/notes").symlink_to(self.notes)
            self.write("CLAUDE.local.md", f"@{self.notes}/eudi-app-android-wallet-ui-notes/CLAUDE.md\n")

    def git(self, *args: str, cwd: Path | None = None, date: str | None = None) -> str:
        env = {**os.environ, **GIT_ENV}
        if date:
            env.update(GIT_AUTHOR_DATE=date, GIT_COMMITTER_DATE=date)
        return subprocess.run(["git", *args], cwd=cwd or self.root, env=env, check=True,
                              capture_output=True, text=True).stdout

    def write(self, rel: str, text: str) -> Path:
        path = self.root / rel
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        return path

    def commit(self, message: str, date: str | None = None, **files: str) -> str:
        for rel, text in files.items():
            self.write(rel, text)
        self.git("add", "-A")
        self.git("commit", "-q", "-m", message, date=date)
        return self.git("rev-parse", "HEAD").strip()

    def hook(self, name: str, data: dict, **env: str) -> tuple[int, dict | None, str]:
        data = {"session_id": "test", "cwd": str(self.root), "scratchpad_dir": str(self.tmp), **data}
        full_env = {**os.environ, **GIT_ENV, "CLAUDE_PROJECT_DIR": str(self.root),
                    "GRNETLAB_REVIEW_DIR": str(self.reviews), **env}
        run = subprocess.run([sys.executable, str(self.root / ".claude/hooks/grnetlab_hooks.py"), name],
                             input=json.dumps(data), capture_output=True, text=True, env=full_env,
                             cwd=self.root)
        out = json.loads(run.stdout) if run.stdout.strip() else None
        return run.returncode, out, run.stderr

    def cleanup(self) -> None:
        shutil.rmtree(self.tmp, ignore_errors=True)


def edit(path: Path | str) -> dict:
    return {"tool_name": "Edit", "tool_input": {"file_path": str(path)}}


def decision(out: dict | None) -> str | None:
    return (out or {}).get("hookSpecificOutput", {}).get("permissionDecision")


class Base(unittest.TestCase):
    notes = True

    def setUp(self):
        self.fork = Fork(notes=self.notes)
        self.addCleanup(self.fork.cleanup)


class SessionStart(Base):
    def test_says_notes_loaded(self):
        code, out, _ = self.fork.hook("session-start", {})
        self.assertEqual(code, 0)
        self.assertIn("notes loaded", out["hookSpecificOutput"]["additionalContext"])


class WithoutNotes(Base):
    notes = False

    def test_session_start_says_not_loaded(self):
        _, out, _ = self.fork.hook("session-start", {})
        self.assertIn("NOT loaded", out["hookSpecificOutput"]["additionalContext"])

    def test_edit_refused_without_notes(self):
        _, out, _ = self.fork.hook("pre-edit", edit(self.fork.root / "grnetlab/a.txt"))
        self.assertEqual(decision(out), "deny")


class PreEdit(Base):
    def test_own_file_passes(self):
        code, out, _ = self.fork.hook("pre-edit", edit(self.fork.root / "grnetlab/doc.txt"))
        self.assertEqual(code, 0)
        self.assertIsNone(decision(out))

    def test_unlisted_upstream_file_asks(self):
        _, out, _ = self.fork.hook("pre-edit", edit(self.fork.root / "README.md"))
        self.assertEqual(decision(out), "ask")
        self.assertIn("G1", out["hookSpecificOutput"]["permissionDecisionReason"])

    def test_new_file_outside_our_folders_asks(self):
        _, out, _ = self.fork.hook("pre-edit", edit(self.fork.root / "core-logic/New.kt"))
        self.assertEqual(decision(out), "ask")

    def test_hook_file_passes_with_its_card(self):
        _, out, _ = self.fork.hook("pre-edit", edit(self.fork.root / "settings.gradle.kts"))
        self.assertIsNone(decision(out))
        self.assertIn("grnetlab:H<n>", out["hookSpecificOutput"]["additionalContext"])

    def test_personal_settings_file_asks(self):
        _, out, _ = self.fork.hook("pre-edit", edit(self.fork.root / ".claude/settings.local.json"))
        self.assertEqual(decision(out), "ask")
        self.assertIn("disableAllHooks", out["hookSpecificOutput"]["permissionDecisionReason"])

    def test_check_file_does_not_ask_but_shows_its_card(self):
        _, first, _ = self.fork.hook("pre-edit", edit(self.fork.root / "grnetlab/tools/guard.py"))
        self.assertIsNone(decision(first))
        self.assertIn("ok-to-merge", first["hookSpecificOutput"]["additionalContext"])
        for rel in (".claude/settings.json", "CLAUDE.md"):
            _, out, _ = self.fork.hook("pre-edit", edit(self.fork.root / rel))
            self.assertIsNone(out, rel)  # no question, and the card was already shown

    def test_card_shown_once_per_session(self):
        path = self.fork.root / "grnetlab/platform/profile-core/src/main/kotlin/A.kt"
        _, first, _ = self.fork.hook("pre-edit", edit(path))
        self.assertIn("Core module", first["hookSpecificOutput"]["additionalContext"])
        _, second, _ = self.fork.hook("pre-edit", edit(path))
        self.assertIsNone(second)

    def test_outside_the_fork_and_notes_link_ignored(self):
        for path in (self.fork.tmp / "elsewhere.txt", self.fork.root / "grnetlab/notes/STATUS.md"):
            code, out, _ = self.fork.hook("pre-edit", edit(path))
            self.assertEqual((code, out), (0, None), path)


class PostEdit(Base):
    NO_DETEKT = {"GRNETLAB_HOOKS_NO_DETEKT": "1"}

    def kt(self, rel: str, text: str) -> tuple[int, dict | None, str]:
        path = self.fork.write(rel, text)
        return self.fork.hook("post-edit", edit(path), **self.NO_DETEKT)

    def test_good_file_passes(self):
        _, out, _ = self.kt("grnetlab/m/src/main/kotlin/A.kt", HEADER + "package gr.grnet.eudiwallet\n")
        self.assertNotEqual((out or {}).get("decision"), "block")
        self.assertIn("SKIP S1", out["hookSpecificOutput"]["additionalContext"])

    def test_missing_header_and_package_blocked(self):
        _, out, _ = self.kt("grnetlab/m/src/main/kotlin/A.kt", "package com.example\n")
        self.assertEqual(out["decision"], "block")
        self.assertIn("header", out["reason"])
        self.assertIn("package", out["reason"])

    def test_forbidden_call_blocked(self):
        _, out, _ = self.kt("grnetlab/m/src/main/kotlin/A.kt",
                            HEADER + "package gr.grnet.eudiwallet\nfun f() = runBlocking { }\n")
        self.assertEqual(out["decision"], "block")
        self.assertIn("G5", out["reason"])

    def test_forbidden_call_allowed_in_tests(self):
        _, out, _ = self.kt("grnetlab/m/src/test/kotlin/ATest.kt",
                            HEADER + "package gr.grnet.eudiwallet\nfun f() = runBlocking { }\n")
        self.assertNotEqual((out or {}).get("decision"), "block")

    def test_detekt_finding_blocked(self):
        path = self.fork.write("grnetlab/m/src/main/kotlin/A.kt", HEADER + "package gr.grnet.eudiwallet\n")
        _, out, _ = self.fork.hook("post-edit", edit(path))
        self.assertEqual(out["decision"], "block")
        self.assertIn("fake detekt finding", out["reason"])

    def test_upstream_kotlin_not_checked(self):
        _, out, _ = self.kt("core-logic/src/main/java/A.kt", "package eu.europa\n")
        self.assertIsNone(out)


class PrePush(Base):
    def push(self, command: str, cwd: Path | None = None):
        data = {"tool_name": "Bash", "tool_input": {"command": command}}
        if cwd:
            data["cwd"] = str(cwd)
        return self.fork.hook("pre-push", data)

    def report(self, verdict: str) -> None:
        short = self.fork.git("rev-parse", "HEAD").strip()[:12]
        (self.fork.reviews / f"2026-12-06_review-{short}.md").write_text(f"# Review\nVerdict: {verdict}\n")

    def test_other_commands_pass(self):
        self.assertEqual(self.push("git status && ls")[:2], (0, None))

    def test_push_without_report_refused(self):
        _, out, _ = self.push("git push -u origin feat/x")
        self.assertEqual(decision(out), "deny")
        self.assertIn("grnetlab-reviewer", out["hookSpecificOutput"]["permissionDecisionReason"])

    def test_push_with_ok_report_passes(self):
        self.report("ok with notes")
        self.assertEqual(self.push("git push")[:2], (0, None))

    def test_changes_needed_refused(self):
        self.report("changes needed")
        _, out, _ = self.push("git push")
        self.assertEqual(decision(out), "deny")

    def test_report_for_an_older_commit_refused(self):
        self.report("ok")
        self.fork.commit("docs: more\n\nPatch: more", **{"grnetlab/b.txt": "b\n"})
        self.assertEqual(decision(self.push("git push")[1]), "deny")

    def test_push_in_another_repository_ignored(self):
        cmd = f"cd {self.fork.notes} && git push"
        self.assertEqual(self.push(cmd)[:2], (0, None))
        self.assertEqual(self.push(f"git -C {self.fork.notes} push")[:2], (0, None))

    def test_push_from_elsewhere_into_the_fork_checked(self):
        _, out, _ = self.push(f"cd {self.fork.root} && git push", cwd=self.fork.tmp)
        self.assertEqual(decision(out), "deny")

    def test_branch_deletion_not_reviewed(self):
        self.assertEqual(self.push("git push origin --delete feat/x")[:2], (0, None))


class Stop(Base):
    def test_good_branch_with_notes_up_to_date_passes(self):
        self.fork.commit("docs: a\n\nPatch: a", date="2026-01-01T10:00:00", **{"grnetlab/a.txt": "a\n"})
        self.assertEqual(self.fork.hook("stop", {})[:2], (0, None))

    def test_guard_failure_blocks(self):
        self.fork.commit("no prefix here", date="2026-01-01T10:00:00", **{"grnetlab/a.txt": "a\n"})
        _, out, _ = self.fork.hook("stop", {})
        self.assertEqual(out["decision"], "block")
        self.assertIn("G2", out["reason"])

    def test_fork_newer_than_notes_reminds(self):
        self.fork.commit("docs: a\n\nPatch: a", date="2099-01-01T10:00:00", **{"grnetlab/a.txt": "a\n"})
        _, out, _ = self.fork.hook("stop", {})
        self.assertEqual(out["decision"], "block")
        self.assertIn("STATUS or DECISIONS", out["reason"])

    def test_blocks_only_once(self):
        self.fork.commit("no prefix here", date="2099-01-01T10:00:00", **{"grnetlab/a.txt": "a\n"})
        self.assertEqual(self.fork.hook("stop", {"stop_hook_active": True})[:2], (0, None))

    def test_branch_without_commits_of_its_own_passes(self):
        self.fork.git("commit", "-q", "--amend", "--no-edit", date="2099-01-01T10:00:00")
        self.fork.git("update-ref", "refs/remotes/origin/grnetlab/2026.12.44", "HEAD")
        self.assertEqual(self.fork.hook("stop", {})[:2], (0, None))


class ConfigChange(Base):
    def test_project_settings_refused(self):
        code, _, err = self.fork.hook("config-change", {"source": "project_settings"})
        self.assertEqual(code, 2)
        self.assertIn("next session", err)

    def test_other_sources_pass(self):
        for source in ("user_settings", "local_settings", "skills"):
            self.assertEqual(self.fork.hook("config-change", {"source": source})[0], 0)


class ReviewReportsAndState(Base):
    """Verdict parsing, pushed refs, report folder, cards, guard SKIP, reminder once."""

    def push(self, command: str, **env: str):
        return self.fork.hook("pre-push", {"tool_name": "Bash", "tool_input": {"command": command}},
                              **env)

    def report(self, commit: str, text: str) -> None:
        (self.fork.reviews / f"2026-12-06_review-{commit[:12]}.md").write_text(text)

    def test_verdict_is_read_from_the_header_only(self):
        head = self.fork.git("rev-parse", "HEAD").strip()
        self.report(head, "# Review\nVerdict: changes needed\n\n## Findings\n1. quotes\nVerdict: ok\n")
        self.assertEqual(decision(self.push("git push")[1]), "deny")

    def test_verdict_below_the_header_does_not_count(self):
        head = self.fork.git("rev-parse", "HEAD").strip()
        self.report(head, "# Review\n\n## Findings\nVerdict: ok\n")
        self.assertEqual(decision(self.push("git push")[1]), "deny")

    def test_the_pushed_branch_is_checked_not_head(self):
        other = self.fork.git("rev-parse", "HEAD").strip()
        self.fork.git("branch", "other")
        head = self.fork.commit("docs: b\n\nPatch: b", **{"grnetlab/b.txt": "b\n"})
        self.report(head, "# Review\nVerdict: ok\n")
        self.assertEqual(decision(self.push("git push origin other")[1]), "deny")
        self.report(other, "# Review\nVerdict: ok\n")
        self.assertEqual(self.push("git push origin other")[:2], (0, None))

    def test_fallback_report_folder_is_in_the_git_folder(self):
        _, out, _ = self.push("git push", GRNETLAB_REVIEW_DIR="", HOME=str(self.fork.tmp))
        reason = out["hookSpecificOutput"]["permissionDecisionReason"]
        self.assertIn(str(self.fork.root / ".git/grnetlab-reviews"), reason)

    def test_screen_card_only_for_our_modules(self):
        _, out, _ = self.fork.hook("pre-edit", edit(self.fork.root / "dashboard-feature/src/main/A.kt"))
        self.assertEqual(decision(out), "ask")
        self.assertNotIn("Screen module", out["hookSpecificOutput"].get("additionalContext", ""))

    def test_guard_that_did_not_run_is_reported_not_passed(self):
        self.fork.git("update-ref", "-d", "refs/remotes/origin/grnetlab/2026.12.44")
        code, out, _ = self.fork.hook("stop", {})
        self.assertEqual(code, 0)
        self.assertIn("SKIP", out["systemMessage"])
        self.assertNotIn("decision", out)

    def test_notes_reminder_once_per_fork_commit(self):
        self.fork.commit("docs: a\n\nPatch: a", date="2099-01-01T10:00:00", **{"grnetlab/a.txt": "a\n"})
        self.assertEqual(self.fork.hook("stop", {})[1]["decision"], "block")
        self.assertEqual(self.fork.hook("stop", {})[:2], (0, None))
        self.fork.commit("docs: b\n\nPatch: b", date="2099-01-02T10:00:00", **{"grnetlab/b.txt": "b\n"})
        self.assertEqual(self.fork.hook("stop", {})[1]["decision"], "block")


class DetektStartAndPushForms(Base):
    """detekt that cannot start, state without scratchpad, the shell forms of a push."""

    BAD = "package com.example\n"

    def post(self, rel: str = "grnetlab/m/src/main/kotlin/A.kt", text: str = BAD):
        return self.fork.hook("post-edit", edit(self.fork.write(rel, text)))

    def test_detekt_without_exec_bit_still_runs(self):
        (self.fork.root / "grnetlab/tools/detekt.sh").chmod(0o644)
        _, out, _ = self.post(text=HEADER + "package gr.grnet.eudiwallet\n")
        self.assertIn("fake detekt finding", out["reason"])

    def test_detekt_that_cannot_run_is_skip_and_other_findings_stay(self):
        (self.fork.root / "grnetlab/tools/detekt.sh").unlink()
        _, out, _ = self.post()
        self.assertEqual(out["decision"], "block")
        self.assertIn("G4", out["reason"])
        self.assertIn("SKIP S1 detekt did not run", out["reason"])

    def test_state_without_scratchpad_dir(self):
        path = self.fork.root / "grnetlab/platform/x-core/A.kt"
        env = {"TMPDIR": str(self.fork.tmp)}
        _, first, _ = self.fork.hook("pre-edit", {**edit(path), "scratchpad_dir": ""}, **env)
        self.assertIn("Core module", first["hookSpecificOutput"]["additionalContext"])
        _, second, _ = self.fork.hook("pre-edit", {**edit(path), "scratchpad_dir": ""}, **env)
        self.assertIsNone(second)

    def push(self, command: str):
        return self.fork.hook("pre-push", {"tool_name": "Bash", "tool_input": {"command": command}})

    def test_push_forms(self):
        fork, notes = self.fork.root, self.fork.notes
        for command in (f"git -C {fork} push", "env FOO=1 git push", "FOO=1 git push origin",
                        f"(cd {fork} && git push)", "git -c push.default=current push"):
            self.assertEqual(decision(self.push(command)[1]), "deny", command)
        for command in (f"(cd {notes} && git push)", "git push -d origin feat/x",
                        "git push origin :feat/x"):
            self.assertEqual(self.push(command)[:2], (0, None), command)

    def test_quoted_and_heredoc_text_is_not_a_push(self):
        for command in ('git commit -m "fix; git push later"',
                        "cat > notes.md <<'EOF'\ngit push origin x\nEOF",
                        "git commit -F - <<EOF\nsubject\n\ngit push\nEOF\necho done"):
            self.assertEqual(self.push(command)[:2], (0, None), command)

    def test_cd_in_a_subshell_does_not_leak(self):
        cmd = f"(cd {self.fork.notes} && git status); git push"
        self.assertEqual(decision(self.push(cmd)[1]), "deny")
        self.assertEqual(decision(self.push("git status\ngit push")[1]), "deny")

    def test_option_value_is_not_read_as_a_refspec(self):
        other = self.fork.git("rev-parse", "HEAD").strip()
        self.fork.git("branch", "other")
        self.fork.commit("docs: b\n\nPatch: b", **{"grnetlab/b.txt": "b\n"})
        # "origin" resolves to the unreviewed commit, as refs/remotes/origin/HEAD can: read as a
        # refspec, it would be refused.
        self.fork.git("update-ref", "refs/remotes/origin/main", "HEAD")
        self.fork.git("symbolic-ref", "refs/remotes/origin/HEAD", "refs/remotes/origin/main")
        (self.fork.reviews / f"2026-12-06_review-{other[:12]}.md").write_text("# R\nVerdict: ok\n")
        self.assertEqual(self.push("git push -o ci.skip origin other")[:2], (0, None))


class Settings(unittest.TestCase):
    def test_settings_call_only_existing_hooks(self):
        sys.path.insert(0, str(HERE))
        try:
            import grnetlab_hooks
        finally:
            sys.path.pop(0)
        settings = json.loads((HERE.parent / "settings.json").read_text())
        expected = {"SessionStart": {"session-start"}, "PreToolUse": {"pre-edit", "pre-push"},
                    "PostToolUse": {"post-edit"}, "Stop": {"stop"},
                    "ConfigChange": {"config-change"}}
        found = {}
        for event, groups in settings["hooks"].items():
            for group in groups:
                for hook in group["hooks"]:
                    name = hook["command"].rsplit(" ", 1)[1]
                    self.assertIn(name, grnetlab_hooks.HOOKS, hook["command"])
                    self.assertIn("${CLAUDE_PROJECT_DIR}/.claude/hooks/grnetlab_hooks.py", hook["command"])
                    found.setdefault(event, set()).add(name)
        self.assertEqual(found, expected)


class Help(unittest.TestCase):
    def test_help(self):
        run = subprocess.run([sys.executable, str(HOOKS), "--help"], capture_output=True, text=True)
        self.assertEqual(run.returncode, 0)
        self.assertIn("disableAllHooks", run.stdout)


if __name__ == "__main__":
    unittest.main()
