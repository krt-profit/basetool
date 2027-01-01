"""Check CI tool isolation and enforce the lock and runtime policy."""

import json
import os
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import yaml

GITHUB = Path(__file__).resolve().parents[1]
ACTION = GITHUB / "actions/setup-python-tools"
sys.path.insert(0, str(ACTION))
import install


class CiToolsTest(unittest.TestCase):
    """Cover both bootstrap decisions and the environments consumed by workflows."""

    def test_glob_and_minimatch_toolchain_locks(self):
        """Check the minimum patched versions and integrity of nested and hoisted packages."""
        floors = {"glob": (15, 0, 14), "minimatch": (11, 0, 25)}
        for directory in (GITHUB / "tools/markdownlint", GITHUB.parent / "frontend"):
            lock = json.loads((directory / "package-lock.json").read_text(encoding="utf-8"))
            for path, entry in lock["packages"].items():
                name = entry.get("name", path.rsplit("node_modules/", 1)[-1])
                if name not in floors:
                    continue
                if name == "minimatch" and not entry["version"].startswith("11."):
                    continue
                with self.subTest(tool=directory.name, package=path):
                    self.assertRegex(entry["version"], r"^\d+\.\d+\.\d+$")
                    self.assertGreaterEqual(
                        tuple(map(int, entry["version"].split("."))), floors[name]
                    )
                    self.assertRegex(entry["integrity"], r"^sha512-[A-Za-z0-9+/]{86}==$")

    def test_preinstalled_module_cannot_satisfy_the_lock(self):
        with tempfile.TemporaryDirectory() as directory:
            location = Path(directory)
            (location / "yaml.py").write_text(
                "raise RuntimeError('outside environment')\n", encoding="utf-8"
            )
            with self.assertRaises(FileExistsError):
                install.install(location, "pyyaml")
            with patch.dict(sys.modules), patch.object(sys, "path", [directory, *sys.path]):
                del sys.modules["yaml"]
                with self.assertRaisesRegex(SystemExit, "outside"):
                    install.verify_environment(Path(sys.prefix).resolve(), ("pyyaml",))

    def test_failed_installation_cannot_activate_a_tool(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            path = root / "path"
            env = root / "env"
            commands = {"RUNNER_TEMP": directory, "GITHUB_PATH": str(path), "GITHUB_ENV": str(env)}
            with patch.dict(os.environ, commands):
                with (
                    patch.object(install, "install", side_effect=SystemExit),
                    self.assertRaises(SystemExit),
                ):
                    install.install_for_job("pyyaml")
                self.assertFalse(path.exists() or env.exists())
                with patch.object(install, "install") as setup:
                    install.install_for_job("pyyaml")
                    expected = setup.call_args.args[0]
                    self.assertEqual(path.read_text().splitlines(), [f"{expected}/bin"])
                    self.assertIn(f"VIRTUAL_ENV={expected}", env.read_text().splitlines())
                os.environ["RUNNER_TEMP"] = directory + os.pathsep + "extra"
                with self.assertRaisesRegex(SystemExit, "invalid"):
                    install.install_for_job("pyyaml")

    def test_runtime_and_tool_pins(self):
        action = yaml.safe_load((ACTION / "action.yml").read_text(encoding="utf-8"))
        runtime, bootstrap = action["runs"]["steps"]
        self.assertRegex(runtime["uses"], r"^actions/setup-python@[a-f0-9]{40}$")
        self.assertEqual(runtime["with"]["python-version"], "3.15")
        self.assertNotIn("cache", runtime["with"])
        self.assertIn(" -I ", bootstrap["run"])
        with patch.object(sys, "version_info", (3, 14)), self.assertRaises(SystemExit):
            install.require_runtime()
        install.require_runtime()
        install.verify_environment(Path(sys.prefix).resolve(), ("pyyaml",))
        for tool in {name for packages in install.TOOL_SETS.values() for name in packages}:
            source = (install.REQUIREMENTS / f"{tool}.in").read_text(encoding="utf-8").strip()
            lock = (install.REQUIREMENTS / f"{tool}.txt").read_text(encoding="utf-8")
            self.assertRegex(source, rf"^{tool}==[0-9]+\.[0-9]+\.[0-9]+$")
            self.assertIn("--python-version 3.15 ", lock.splitlines()[1])
            self.assertIn(f"\n{source} ", lock)
            self.assertIn("--hash=sha256:", lock)

    def test_mismatched_pin_blocks_activation(self):
        with tempfile.TemporaryDirectory() as directory:
            inputs = Path(directory)
            (inputs / "pyyaml.in").write_text("pyyaml==0.0.0\n", encoding="utf-8")
            with (
                patch.object(install, "REQUIREMENTS", inputs),
                self.assertRaisesRegex(SystemExit, "input"),
            ):
                install.verify_environment(Path(sys.prefix).resolve(), ("pyyaml",))

    def test_consumers_depend_on_successful_bootstrap(self):
        workflows = GITHUB / "workflows"
        jobs = yaml.safe_load((workflows / "repo-lint.yml").read_text(encoding="utf-8"))["jobs"]
        for name in ("repo-gates", "self-tests", "container-checks", "linters"):
            with self.subTest(job=name):
                steps = jobs[name]["steps"]
                setup = next(step for step in steps if step.get("id") == "tools")
                self.assertEqual(setup["uses"], "./.github/actions/setup-python-tools")
                self.assertEqual(
                    setup["with"]["profile"], "zizmor" if name == "linters" else "pyyaml"
                )
                for step in steps[steps.index(setup) + 1 :]:
                    if name == "linters" and "zizmor" not in step["name"]:
                        continue
                    if "cancelled()" in step.get("if", ""):
                        self.assertIn("steps.tools.outcome == 'success'", step["if"])
        generators = []
        for path in workflows.glob("*.yml"):
            text = path.read_text(encoding="utf-8")
            if "compose_proposal.py pack" in text:
                generators.extend(
                    job["steps"]
                    for job in yaml.safe_load(text)["jobs"].values()
                    if "compose_proposal.py pack" in str(job)
                )
        self.assertEqual(len(generators), 1)
        steps = generators[0]
        before = steps[
            : next(
                i for i, step in enumerate(steps) if "generate-quadlet.py" in step.get("run", "")
            )
        ]
        self.assertTrue(
            any(
                step.get("uses") == "./.github/actions/setup-python-tools"
                and step["with"]["profile"] == "pyyaml"
                for step in before
            )
        )


if __name__ == "__main__":
    unittest.main()
