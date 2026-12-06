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
"""Tests for guard.py: each check passes a clean change and refuses a deliberate violation.

Run: python3 -m unittest grnetlab/tools/test_guard.py -v
Each test builds a throwaway git repository (an "upstream" commit, our release commit with
grnetlab/upstream-paths.toml, then the change under test) in a temporary folder.
"""

import contextlib
import importlib.util
import io
import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location("guard", HERE / "guard.py")
guard = importlib.util.module_from_spec(spec)
sys.modules["guard"] = guard
spec.loader.exec_module(guard)

HEADER = """/*
 * Copyright (c) 2026 GRNET
 *
 * Licensed under the EUPL, Version 1.2 or - as soon they will be approved by the European
 * Commission - subsequent versions of the EUPL (the "Licence").
 */
"""

UPSTREAM_FILES = {
    "settings.gradle.kts": 'pluginManagement {}\nrootProject.name = "EUDI Wallet"\ninclude(":app")\ninclude(":core")\n',
    "app/build.gradle.kts": "plugins {}\nandroid {}\n",
    "core/src/main/java/Foo.kt": "package eu.europa.ec\nclass Foo\n",
    ".gitignore": "build/\n.kotlin/*",
}

PATHS_TOML = """base_tag = "T1"
base_commit_id = "{base}"
[own]
paths = ["grnetlab/**", "app/src/grnetlab/**", "CLAUDE.md", ".github/workflows/grnetlab-*.yml"]
[[hook]]
id = "H1"
path = "settings.gradle.kts"
anchor = 'rootProject.name = "EUDI Wallet"'
budget = 2
status = "planned"
[[edit]]
path = ".gitignore"
budget = 3
"""

GOOD_MSG = "docs: a change\n\nPatch: a-change\n"
GIT_ENV = {
    "GIT_AUTHOR_NAME": "Test", "GIT_AUTHOR_EMAIL": "test@example.invalid",
    "GIT_COMMITTER_NAME": "Test", "GIT_COMMITTER_EMAIL": "test@example.invalid",
    "GIT_CONFIG_GLOBAL": os.devnull, "GIT_CONFIG_NOSYSTEM": "1",
}


class Repo:
    def __init__(self, root: Path):
        self.root = root

    def git(self, *args: str) -> str:
        return subprocess.run(["git", *args], cwd=self.root, check=True, capture_output=True,
                              text=True).stdout.strip()

    def write(self, path: str, text: str) -> None:
        p = self.root / path
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(text)

    @staticmethod
    def path_of(key: str) -> str:
        """grnetlab__m__A_kt -> grnetlab/m/A.kt: '__' is '/', the last '_' is '.'."""
        *dirs, name = key.split("__")
        if "_" in name:
            i = name.rindex("_")
            name = name[:i] + "." + name[i + 1:]
        return "/".join([*dirs, name])

    def commit(self, msg: str = GOOD_MSG, **files: str) -> str:
        for key, text in files.items():
            self.write(self.path_of(key), text)
        self.git("add", "-A")
        self.git("commit", "-q", "--allow-empty", "-m", msg)
        return self.git("rev-parse", "HEAD")


class GuardTest(unittest.TestCase):
    def setUp(self):
        self._env = {k: os.environ.get(k) for k in GIT_ENV}
        os.environ.update(GIT_ENV)
        self._cwd = os.getcwd()
        self._tmp = tempfile.TemporaryDirectory()
        self.repo = Repo(Path(self._tmp.name))
        self.repo.git("init", "-q", "-b", "main")
        for path, text in UPSTREAM_FILES.items():
            self.repo.write(path, text)
        self.upstream = self.repo.commit("upstream release")
        self.repo.git("tag", "T1")
        self.repo.write("grnetlab/upstream-paths.toml", PATHS_TOML.format(base=self.upstream))
        self.release = self.repo.commit("guard: paths\n\nPatch: paths\n")

    def tearDown(self):
        os.chdir(self._cwd)
        self._tmp.cleanup()
        for k, v in self._env.items():
            if v is None:
                os.environ.pop(k, None)
            else:
                os.environ[k] = v

    def guard(self, *extra: str, only: str = "", base: str | None = None) -> tuple[int, str]:
        os.chdir(self.repo.root)
        args = ["--base", base or self.release, *extra]
        if only:
            args += ["--only", only]
        out = io.StringIO()
        with contextlib.redirect_stdout(out), contextlib.redirect_stderr(out):
            code = guard.run(args)
        return code, out.getvalue()

    def status(self, check: str, output: str) -> str:
        for line in output.splitlines():
            parts = line.split()
            if len(parts) >= 2 and parts[1] == check:
                return parts[0]
        self.fail(f"{check} not in output:\n{output}")

    # --- G1 ---
    def test_g1_our_folder_passes(self):
        self.repo.commit(grnetlab__x__README_md="ours\n")
        code, out = self.guard(only="G1")
        self.assertEqual(self.status("G1", out), "PASS", out)
        self.assertEqual(code, 0)

    def test_g1_upstream_file_fails(self):
        self.repo.commit(core__src__main__java__Foo_kt="package eu.europa.ec\nclass Foo2\n")
        code, out = self.guard(only="G1")
        self.assertEqual(self.status("G1", out), "FAIL", out)
        self.assertIn("upstream file changed", out)
        self.assertEqual(code, 1)

    def test_g1_new_file_in_upstream_area_fails(self):
        self.repo.commit(core__src__main__java__Bar_kt="class Bar\n")
        _, out = self.guard(only="G1")
        self.assertIn("new file outside our folders", out)

    def test_g1_hook_with_marker_passes(self):
        text = UPSTREAM_FILES["settings.gradle.kts"].replace(
            'rootProject.name = "EUDI Wallet"\n',
            'rootProject.name = "EUDI Wallet"\napply(from = "grnetlab/gradle/settings.gradle.kts") // grnetlab:H1\n')
        self.repo.write("settings.gradle.kts", text)
        self.repo.commit("hook: apply our settings\n\nPatch: h1\nHook: H1\nUpstream-Status: ours only\n")
        _, out = self.guard(only="G1")
        self.assertEqual(self.status("G1", out), "PASS", out)

    def test_g1_hook_without_marker_fails(self):
        text = UPSTREAM_FILES["settings.gradle.kts"].replace(
            'rootProject.name = "EUDI Wallet"\n', 'rootProject.name = "EUDI Wallet"\napply(from = "x")\n')
        self.repo.write("settings.gradle.kts", text)
        self.repo.commit()
        _, out = self.guard(only="G1")
        self.assertIn("lacks the marker grnetlab:H1", out)

    def test_g1_hook_at_end_of_file_fails(self):
        self.repo.write("settings.gradle.kts", UPSTREAM_FILES["settings.gradle.kts"] + "apply(from = \"x\") // grnetlab:H1\n")
        self.repo.commit()
        _, out = self.guard(only="G1")
        self.assertIn("at the end of the file", out)

    def test_g1_hook_editing_a_line_fails(self):
        self.repo.write("settings.gradle.kts", UPSTREAM_FILES["settings.gradle.kts"].replace(
            'include(":core")', 'include(":core") // grnetlab:H1'))
        self.repo.commit()
        _, out = self.guard(only="G1")
        self.assertIn("edits upstream lines", out)

    def test_g1_hook_over_budget_fails(self):
        extra = "".join(f"// grnetlab:H1 line {i}\n" for i in range(3))
        self.repo.write("settings.gradle.kts", UPSTREAM_FILES["settings.gradle.kts"].replace(
            'rootProject.name = "EUDI Wallet"\n', 'rootProject.name = "EUDI Wallet"\n' + extra))
        self.repo.commit()
        _, out = self.guard(only="G1")
        self.assertIn("budget 2", out)

    def test_g1_edit_within_budget_passes(self):
        self.repo.commit(_gitignore="build/\n.kotlin/*\n.env\n")
        _, out = self.guard(only="G1")
        self.assertEqual(self.status("G1", out), "PASS", out)

    def test_g1_own_path_that_exists_upstream_fails(self):
        toml = PATHS_TOML.format(base=self.upstream).replace('"CLAUDE.md"', '"CLAUDE.md", "app/build.gradle.kts"')
        self.repo.commit(**{"grnetlab__upstream-paths_toml": toml, "app__build.gradle_kts": "changed\n"})
        _, out = self.guard(only="G1")
        self.assertIn("listed as ours but exists upstream", out)

    def test_g1_wrong_base_tag_fails(self):
        self.repo.git("tag", "-f", "T1", self.release)
        _, out = self.guard(only="G1")
        self.assertIn("base_tag T1", out)

    # --- G2 ---
    def test_g2_good_commit_passes(self):
        self.repo.commit()
        _, out = self.guard(only="G2")
        self.assertEqual(self.status("G2", out), "PASS", out)

    def test_g2_bad_subject_fails(self):
        self.repo.commit("Update things\n\nPatch: x\n")
        _, out = self.guard(only="G2")
        self.assertIn("subject must start", out)

    def test_g2_missing_patch_fails(self):
        self.repo.commit("docs: no patch line\n")
        _, out = self.guard(only="G2")
        self.assertIn("no 'Patch: <slug>'", out)

    def test_g2_hook_lines_required(self):
        self.repo.commit("hook: something\n\nPatch: h\n")
        _, out = self.guard(only="G2")
        self.assertIn("without 'Hook: H<n>'", out)
        self.assertIn("without 'Upstream-Status:'", out)

    def test_g2_merge_commit_fails(self):
        self.repo.git("switch", "-q", "-c", "side")
        self.repo.commit(grnetlab__a="a\n")
        self.repo.git("switch", "-q", "-")
        self.repo.commit(grnetlab__b="b\n")
        self.repo.git("merge", "-q", "--no-ff", "-m", "docs: merge\n\nPatch: m", "side")
        _, out = self.guard(only="G2")
        self.assertIn("2 parents", out)

    # --- G3 ---
    def test_g3_suppress_waits_for_label(self):
        self.repo.commit(grnetlab__m__src__main__A_kt='@Suppress("x")\nclass A\n')
        code, out = self.guard(only="G3")
        self.assertEqual(self.status("G3", out), "WAIT", out)
        self.assertEqual(code, 0)
        code, out = self.guard("--ci", only="G3")
        self.assertEqual(code, 1)
        code, out = self.guard("--labels", "ok-to-merge", "--ci", only="G3")
        self.assertEqual(self.status("G3", out), "PASS", out)
        self.assertEqual(code, 0)

    def test_g3_ignores_markdown(self):
        self.repo.commit(grnetlab__docs__X_md="Never use @Suppress.\n")
        _, out = self.guard(only="G3")
        self.assertEqual(self.status("G3", out), "PASS", out)

    def test_g3_deleted_test_waits(self):
        self.repo.commit(grnetlab__m__src__test__ATest_kt="class ATest\n")
        base = self.repo.git("rev-parse", "HEAD")
        (self.repo.root / "grnetlab/m/src/test/ATest.kt").unlink()
        self.repo.commit()
        _, out = self.guard(only="G3", base=base)
        self.assertIn("test file deleted", out)

    def test_g3_or_true_in_workflow_waits(self):
        self.repo.commit(**{".github__workflows__grnetlab-ci_yml": "run: ./check || true\n"})
        _, out = self.guard(only="G3")
        self.assertIn("|| true", out)

    # --- G4 ---
    def test_g4_header_and_package_pass(self):
        self.repo.commit(grnetlab__m__src__main__A_kt=HEADER + "package gr.grnet.eudiwallet.m\nclass A\n")
        _, out = self.guard(only="G4")
        self.assertEqual(self.status("G4", out), "PASS", out)

    def test_g4_missing_header_and_wrong_package_fail(self):
        self.repo.commit(grnetlab__m__src__main__A_kt="package eu.europa.ec\nclass A\n")
        _, out = self.guard(only="G4")
        self.assertIn("no EUPL-1.2 header", out)
        self.assertIn("package is not gr.grnet.eudiwallet", out)

    # --- G5 ---
    def test_g5_run_blocking_in_main_fails(self):
        self.repo.commit(grnetlab__m__src__main__A_kt="fun a() = runBlocking { }\n")
        _, out = self.guard(only="G5")
        self.assertIn("runBlocking", out)
        self.assertEqual(self.status("G5", out), "FAIL", out)

    def test_g5_service_locator_fails(self):
        self.repo.commit(grnetlab__m__src__main__A_kt="class A : KoinComponent { val b: B by inject() }\n")
        _, out = self.guard(only="G5")
        self.assertIn("KoinComponent", out)
        self.assertIn("inject()", out)

    def test_g5_tests_and_comments_allowed(self):
        self.repo.commit(grnetlab__m__src__test__ATest_kt="fun t() = runBlocking { }\n",
                         grnetlab__m__src__main__B_kt="// never runBlocking here\nclass B\n")
        _, out = self.guard(only="G5")
        self.assertEqual(self.status("G5", out), "PASS", out)

    # --- G6 ---
    def test_g6_code_without_test_waits(self):
        self.repo.commit(grnetlab__m__src__main__A_kt="class A\n")
        _, out = self.guard(only="G6")
        self.assertEqual(self.status("G6", out), "WAIT", out)

    def test_g6_code_with_test_passes(self):
        self.repo.commit(grnetlab__m__src__main__A_kt="class A\n", grnetlab__m__src__test__ATest_kt="class ATest\n")
        _, out = self.guard(only="G6")
        self.assertEqual(self.status("G6", out), "PASS", out)

    # --- G7 ---
    def test_g7_skips_when_head_is_not_checked_out(self):
        change = self.repo.commit(grnetlab__x="x\n")
        self.repo.git("checkout", "-q", self.release)
        _, out = self.guard("--head", change, only="G7")
        self.assertEqual(self.status("G7", out), "SKIP", out)

    # --- G8 ---
    def test_g8_check_file_waits(self):
        self.repo.commit(CLAUDE_md="rules\n")
        _, out = self.guard(only="G8")
        self.assertEqual(self.status("G8", out), "WAIT", out)
        self.assertIn("a change to the checks", out)

    def test_g8_new_hook_and_budget_raise_wait(self):
        toml = PATHS_TOML.format(base=self.upstream).replace("budget = 3", "budget = 9")
        toml += '[[hook]]\nid = "H9"\npath = "core/src/main/java/Foo.kt"\nbudget = 1\n'
        self.repo.commit(**{"grnetlab__upstream-paths_toml": toml})
        _, out = self.guard(only="G8")
        self.assertIn("a new upstream file", out)
        self.assertIn("budget raised 3 -> 9", out)

    def test_g8_new_library_waits(self):
        self.repo.commit(**{"grnetlab__m__build.gradle_kts": 'dependencies { implementation("com.example:lib:1.0") }\n'})
        _, out = self.guard(only="G8")
        self.assertIn("a new library", out)

    def test_g8_plain_code_passes(self):
        self.repo.commit(grnetlab__m__src__main__A_kt="class A\n")
        _, out = self.guard(only="G8")
        self.assertEqual(self.status("G8", out), "PASS", out)

    # --- whole run ---
    def test_clean_change_passes_everything_but_g7(self):
        self.repo.commit(grnetlab__m__src__main__A_kt=HEADER + "package gr.grnet.eudiwallet.m\nclass A\n",
                         grnetlab__m__src__test__ATest_kt=HEADER + "package gr.grnet.eudiwallet.m\nclass ATest\n")
        code, out = self.guard("--ci", only="G1,G2,G3,G4,G5,G6,G8")
        self.assertEqual(code, 0, out)


if __name__ == "__main__":
    unittest.main()
