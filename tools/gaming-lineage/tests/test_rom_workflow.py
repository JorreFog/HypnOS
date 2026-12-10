"""Host checks for the self-hosted image build: .github/workflows/rom-build.yml and runner/setup-runner.sh.

A self-hosted runner in a public repository runs whatever a workflow gives it, so the rules that keep strangers
off the owner's machine are checked here, not left to review.
"""
import os
import re
import subprocess
import unittest

import yaml

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", ".."))
WF = os.path.join(ROOT, ".github", "workflows", "rom-build.yml")
SETUP = os.path.join(ROOT, "tools", "gaming-lineage", "runner", "setup-runner.sh")


def load():
    with open(WF) as f:
        text = f.read()
    doc = yaml.safe_load(text)
    # PyYAML reads the key "on" as True
    triggers = doc.get("on", doc.get(True))
    return text, doc, triggers


class Workflow(unittest.TestCase):
    def test_started_by_hand_only(self):
        _, _, triggers = load()
        self.assertEqual(list(triggers), ["workflow_dispatch"],
                         "only workflow_dispatch may start a job on the self-hosted runner")

    def test_owner_only_and_labelled_runner(self):
        _, doc, _ = load()
        job = doc["jobs"]["build"]
        self.assertEqual(job["if"].replace(" ", ""), "github.actor==github.repository_owner")
        self.assertEqual(job["runs-on"], ["self-hosted", "linux", "x64", "hypnos-rom"])

    def test_inputs_are_choices_and_reach_shell_through_env(self):
        text, doc, triggers = load()
        for name, spec in triggers["workflow_dispatch"]["inputs"].items():
            self.assertIn(spec["type"], ("choice", "boolean"), name)
        for step in doc["jobs"]["build"]["steps"]:
            run = step.get("run", "")
            self.assertNotRegex(run, r"\$\{\{\s*(inputs|github\.event)\.", step.get("name", run[:40]))

    def test_one_build_at_a_time_never_cancelled(self):
        _, doc, _ = load()
        self.assertEqual(doc["concurrency"], {"group": "rom-build", "cancel-in-progress": False})

    def test_keys_never_uploaded(self):
        _, doc, _ = load()
        for step in doc["jobs"]["build"]["steps"]:
            path = (step.get("with") or {}).get("path", "")
            self.assertNotIn("keys", str(path).lower())
            self.assertNotIn("KEYS", str(path))

    def test_build_script_options_exist(self):
        text, _, _ = load()
        help_text = subprocess.run(["bash", os.path.join(ROOT, "tools", "gaming-lineage", "build-rom.sh"), "--help"],
                                   capture_output=True, text=True).stdout
        for opt in set(re.findall(r"(--[a-z][a-z-]+)", text)):
            if opt in ("--draft", "--target", "--title", "--notes"):   # gh release's
                continue
            self.assertIn(opt, help_text, opt)


class Setup(unittest.TestCase):
    def test_syntax(self):
        self.assertEqual(subprocess.run(["bash", "-n", SETUP]).returncode, 0)

    def test_dry_run_changes_nothing_and_hides_the_token(self):
        r = subprocess.run(["bash", SETUP, "--url", "https://github.com/o/r", "--token", "SECRET123", "--dry-run"],
                           capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stderr)
        self.assertIn("--labels hypnos-rom", r.stdout)
        self.assertNotIn("SECRET123", r.stdout + r.stderr)

    def test_bad_options(self):
        for args in (["--dry-run"], ["--url", "http://example.com/x", "--dry-run"],
                     ["--url", "https://github.com/o/r", "--user", "Bad User", "--dry-run"]):
            r = subprocess.run(["bash", SETUP, *args], capture_output=True, text=True)
            self.assertEqual(r.returncode, 2, args)


if __name__ == "__main__":
    unittest.main()
