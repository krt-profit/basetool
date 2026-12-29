#!/usr/bin/env python3
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
"""Exercise the dependency gate and the boundary between Gradle and the snapshot writer."""

import itertools
import json
import subprocess
import unittest
from pathlib import Path

import yaml

WORKFLOW = Path(__file__).resolve().parents[1] / "workflows" / "dependency-submission.yml"
REPOSITORY = "owner/project"
HEAD = "a" * 40
REF = "refs/pull/42/merge"
RUN = "123"
CORRELATOR = "dependency_graph-submit"


def execute(script, env, data=""):
    """Run a workflow step on the Linux runner with only the supplied environment."""
    return subprocess.run(
        ["/bin/bash", "--noprofile", "--norc", "-eo", "pipefail", "-c", script],
        capture_output=True,
        text=True,
        env=env,
        input=data,
        check=False,
    )


class DependencyReview(unittest.TestCase):
    """Check the real workflow against the event and snapshot contracts."""

    @classmethod
    def setUpClass(cls):
        """Parse Actions expressions and booleans as strings."""
        workflow = yaml.load(WORKFLOW.read_text(encoding="utf-8"), Loader=yaml.BaseLoader)
        cls.jobs = workflow["jobs"]
        cls.concurrency = workflow["concurrency"]

    def test_snapshot_concurrency(self):
        """Keep exact base snapshots independent and supersede only the same pull request."""

        def group(event, sha, pull_request=None):
            ref = f"refs/pull/{pull_request}/merge" if pull_request else "refs/heads/main"
            key = self.concurrency["group"].replace("${{ github.event_name }}", event)
            key = key.replace("${{ github.ref }}", ref)
            key = key.replace(
                "${{ github.event.pull_request.number || github.sha }}", pull_request or sha
            )
            self.assertNotIn("${{", key)
            return key

        commits = [digit * 40 for digit in "abc"]
        groups = {group("push", sha) for sha in commits}
        self.assertEqual(len(groups), len(commits))
        for event in ("workflow_dispatch", "merge_group"):
            self.assertNotIn(group(event, HEAD), groups)
        first = group("pull_request", HEAD, "42")
        self.assertEqual(first, group("pull_request", commits[1], "42"))
        self.assertNotEqual(first, group("pull_request", HEAD, "43"))
        self.assertNotIn(first, groups)
        self.assertEqual(
            self.concurrency["cancel-in-progress"], "${{ github.event_name == 'pull_request' }}"
        )

    def test_isolation(self):
        """Only the job handling the fixed artifact can write."""
        self.assertEqual(set(self.jobs), {"generate", "submit", "review", "gate"})
        for name, job in self.jobs.items():
            contents = "write" if name == "submit" else "read"
            self.assertEqual(job["permissions"], {} if name == "gate" else {"contents": contents})
            self.assertNotIn("continue-on-error", job)
            for step in job["steps"]:
                self.assertNotIn("continue-on-error", step)
                self.assertNotIn("if", step)
        generator = self.jobs["generate"]["steps"][-1]
        self.assertEqual(generator["with"]["dependency-graph"], "generate-and-upload")
        self.assertEqual(
            generator["with"]["additional-arguments"], "--dependency-verification strict"
        )
        self.assertEqual(generator["env"]["GITHUB_DEPENDENCY_GRAPH_JOB_CORRELATOR"], CORRELATOR)
        self.assertEqual(self.jobs["submit"]["needs"], "generate")
        download, publish = self.jobs["submit"]["steps"]
        self.assertTrue(download["uses"].startswith("actions/download-artifact@"))
        self.assertEqual(download["with"], {"name": f"dependency-graph_{CORRELATOR}.json"})
        self.assertEqual(publish["env"]["GRAPH"], f"dependency-graph-reports/{CORRELATOR}.json")
        review = self.jobs["review"]
        self.assertIn("submit", review["needs"])
        policy = review["steps"][-2]
        self.assertTrue(policy["uses"].startswith("actions/dependency-review-action@"))
        self.assertEqual(policy["with"]["fail-on-severity"], "high")
        self.assertEqual(policy["with"]["fail-on-scopes"], "runtime, development, unknown")
        self.assertNotIn("warn-only", policy["with"])

    def test_required_check(self):
        """Every unexpected error, omission or cancellation must fail the required check."""
        (gate,) = [job for job in self.jobs.values() if job["name"] == "Dependency review"]
        self.assertEqual(gate["if"], "always()")
        self.assertEqual(gate["needs"], ["generate", "submit", "review"])
        (judge,) = gate["steps"]
        self.assertEqual(
            judge["env"],
            {
                "SOURCE": "${{ github.event.pull_request.head.repo.full_name }}",
                "RESULTS": " ".join(f"${{{{ needs.{name}.result }}}}" for name in gate["needs"]),
            },
        )
        events = [
            ("pull_request", REPOSITORY, "success success success"),
            ("pull_request", "fork/project", "skipped skipped success"),
            ("pull_request", "", None),
            ("merge_group", "", "skipped skipped skipped"),
            ("workflow_dispatch", "", "success success skipped"),
            ("push", "", "success success skipped"),
            ("unrecognised", "", None),
        ]
        for event, source, expected in events:
            for results in itertools.product(
                ("success", "failure", "cancelled", "skipped"), repeat=3
            ):
                env = {
                    "SOURCE": source,
                    "GITHUB_EVENT_NAME": event,
                    "GITHUB_REPOSITORY": REPOSITORY,
                    "RESULTS": " ".join(results),
                }
                with self.subTest(**env):
                    outcome = execute(judge["run"], env)
                    self.assertEqual(outcome.returncode == 0, env["RESULTS"] == expected)

    def test_comparison(self):
        """Missing responses or persistent snapshot warnings block the internal review."""
        step = self.jobs["review"]["steps"][0]
        self.assertEqual(step["env"]["BASE"], "${{ github.event.pull_request.base.sha }}")
        self.assertEqual(step["env"]["HEAD"], "${{ github.event.pull_request.head.sha }}")
        wait = step["run"]
        env = {
            "BASE": "b" * 40,
            "HEAD": HEAD,
            "SOURCE": REPOSITORY,
            "GITHUB_REPOSITORY": REPOSITORY,
        }
        response = "HTTP/2.0 200 OK\nX-Github-Dependency-Graph-Snapshot-Warnings: "
        for reply, allowed in (
            ("return 1", False),
            ("echo ''", False),
            (f"echo '{response}d2FybmluZw=='", False),
            (f"echo '{response}'", True),
            ("echo 'HTTP/2.0 200 OK'", True),
        ):
            with self.subTest(reply=reply):
                command = f"sleep() {{ :; }}\ngh() {{ {reply}; }}\n" + wait
                self.assertEqual(execute(command, env).returncode == 0, allowed)
        fork = env | {"SOURCE": "fork/project"}
        self.assertEqual(execute("gh() { return 1; }\n" + wait, fork).returncode, 0)

    def test_actual_comparison(self):
        """A clean preflight cannot substitute for evidence from the advisory action."""
        wait, action, confirm = self.jobs["review"]["steps"]
        self.assertEqual(action["id"], "advisories")
        self.assertEqual(
            confirm["env"],
            {
                "SOURCE": "${{ github.event.pull_request.head.repo.full_name }}",
                "CLEAN": "${{ steps.advisories.outputs.vulnerable-changes == '[]' }}",
                "REPORTED": "${{ steps.advisories.outputs.comment-content != '' }}",
                "WARNINGS": "${{ contains(steps.advisories.outputs.comment-content, 'Snapshot Warnings') }}",
            },
        )
        for source, clean, reported, warnings in itertools.product(
            (REPOSITORY, "fork/project"),
            ("true", "false", ""),
            ("true", "false"),
            ("true", "false"),
        ):
            env = {
                "GITHUB_REPOSITORY": REPOSITORY,
                "SOURCE": source,
                "BASE": "b" * 40,
                "HEAD": HEAD,
                "CLEAN": clean,
                "REPORTED": reported,
                "WARNINGS": warnings,
            }
            with self.subTest(**env):
                preflight = "gh() { echo 'HTTP/2.0 200 OK'; }\n" + wait["run"]
                self.assertEqual(execute(preflight, env).returncode, 0)
                expected = clean == reported == "true" and (
                    source != REPOSITORY or warnings == "false"
                )
                self.assertEqual(execute(confirm["run"], env).returncode == 0, expected)

    def test_submission(self):
        """Send exactly one correctly attributed, nonempty snapshot to the local API stub."""
        publish = self.jobs["submit"]["steps"][-1]
        self.assertIn("run", publish)
        env = {
            "GRAPH": "/dev/stdin",
            "GITHUB_RUN_ID": RUN,
            "GITHUB_REF": REF,
            "GITHUB_REPOSITORY": REPOSITORY,
            "EXPECTED_SHA": HEAD,
        }
        package = {"package_url": "pkg:maven/org.springframework.boot/spring-boot@1.2.3?type=jar"}
        manifest = {"name": CORRELATOR, "resolved": {"dep": package}}
        snapshot = {
            "version": 0,
            "job": {"id": RUN, "correlator": CORRELATOR},
            "ref": REF,
            "sha": HEAD,
            "scanned": "2026-01-01T00:00:00Z",
            "detector": {
                "name": "GitHub Dependency Graph Gradle Plugin",
                "version": "1.5.1",
                "url": "https://github.com/gradle/github-dependency-graph-gradle-plugin",
            },
            "manifests": {CORRELATOR: manifest},
        }
        stub = """gh() {
            echo "$*" >&2
            cat >&2
            echo '{"id":42}'
        }
        """
        command = stub + publish["run"]
        valid = json.dumps(snapshot)
        result = execute(command, env, valid)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn(f"repos/{REPOSITORY}/dependency-graph/snapshots", result.stderr)
        self.assertEqual(json.loads(result.stderr.splitlines()[-1]), snapshot)
        for record in ({}, {"package_url": ""}, {"package_url": "pkg:maven/group/artifact"}):
            malformed = manifest | {"resolved": {"dep": package, "missing": record}}
            body = json.dumps(snapshot | {"manifests": {CORRELATOR: malformed}})
            result = execute(command, env, body)
            self.assertNotEqual(result.returncode, 0)
            self.assertNotIn("dependency-graph/snapshots", result.stderr)
        build_tool = {"package_url": "pkg:maven/org.gradle/gradle-core@9.9.4"}
        unresolved = manifest | {"resolved": {"tool": build_tool}}
        for invalid in (
            json.dumps(snapshot | {"manifests": {CORRELATOR: unresolved}}),
            json.dumps(snapshot | {"scanned": ""}),
            json.dumps(snapshot | {"detector": snapshot["detector"] | {"version": ""}}),
            "",
            "{",
            valid + valid,
            json.dumps(snapshot | {"sha": "b" * 40}),
            json.dumps(snapshot | {"ref": "refs/heads/main"}),
            json.dumps(snapshot | {"job": {"id": "456", "correlator": CORRELATOR}}),
            json.dumps(snapshot | {"job": {"id": RUN, "correlator": "unknown"}}),
            json.dumps(snapshot | {"detector": {"name": "other"}}),
            json.dumps(snapshot | {"manifests": {}}),
            json.dumps(snapshot | {"manifests": {CORRELATOR: manifest | {"resolved": {}}}}),
            json.dumps(snapshot | {"manifests": {CORRELATOR: manifest | {"name": "other"}}}),
        ):
            with self.subTest(invalid=invalid):
                result = execute(command, env, invalid)
                self.assertNotEqual(result.returncode, 0)
                self.assertNotIn("dependency-graph/snapshots", result.stderr)
        for error in ("return 1", "echo '{}'", "echo ''"):
            result = execute(f"gh() {{ {error}; }}\n" + publish["run"], env, valid)
            self.assertNotEqual(result.returncode, 0)


if __name__ == "__main__":
    unittest.main()
