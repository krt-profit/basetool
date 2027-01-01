#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2027 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
"""Check container readiness commands and JVM diagnostics."""

import json
import os
import subprocess
import tempfile
import unittest
from pathlib import Path

import yaml
from check_pid1_reaping import REPO_ROOT, dockerfile_probe

PORTS = {"backend": (11261, 11271), "frontend": (18081, 18091), "ingest": (11262, 11272)}


def url(port: int) -> str:
    """Return the container-local readiness endpoint."""
    return f"https://localhost:{port}/actuator/health/readiness"


class ProbePackaging(unittest.TestCase):
    def test_only_backend_jvms_log_gc_and_safepoints_to_the_container_stream(self):
        services = yaml.safe_load((REPO_ROOT / "docker-compose.yml").read_bytes())["services"]
        logging = (
            "-Xlog:gc=info,gc+cpu=info,gc+task=info,gc+phases=info,safepoint=info"
            ":stdout:utctime,uptimemillis,level,tags"
        )
        for app in (*PORTS, "backend-migrate"):
            expected = [logging] if app in ("backend", "backend-migrate") else []
            for name in (app, f"{app}-dev"):
                with self.subTest(service=name):
                    options = services[name]["environment"]["JAVA_TOOL_OPTIONS"].split()
                    self.assertEqual([opt for opt in options if opt.startswith("-Xlog:")], expected)

    def test_prod_compose_and_quadlet_use_only_the_native_management_probe(self):
        services = yaml.safe_load((REPO_ROOT / "docker-compose.yml").read_bytes())["services"]
        for app, (api, management) in PORTS.items():
            with self.subTest(app=app):
                command = ["/app/healthcheck", url(management)]
                self.assertEqual(services[app]["healthcheck"]["test"], ["CMD", *command])
                unit = REPO_ROOT / "quadlet/systemd" / f"{app}.container"
                lines = unit.read_text(encoding="utf-8").splitlines()
                self.assertEqual(
                    [line for line in lines if line.startswith("HealthCmd=")],
                    ["HealthCmd=" + " ".join(command)],
                )
                self.assertEqual(
                    json.loads(dockerfile_probe(f"basetool-{app}")),
                    ["/app/healthcheck-dev", url(api)],
                )

    def test_sandbox_load_probes_the_development_management_listeners(self):
        path = REPO_ROOT / "docker-compose.sandbox-load.yml"
        services = yaml.safe_load(path.read_bytes())["services"]
        for app in ("backend", "ingest"):
            self.assertEqual(
                services[f"{app}-dev"]["healthcheck"]["test"],
                ["CMD", "/app/healthcheck-dev", url(PORTS[app][1])],
            )

    def test_java_wrapper_requires_the_single_dev_profile(self):
        wrapper = REPO_ROOT / "docker/app/healthcheck.sh"
        with tempfile.TemporaryDirectory() as work:
            java = Path(work) / "java"
            java.write_text("#!/bin/sh\nexit 42\n", encoding="utf-8")
            java.chmod(0o755)
            for profile in ("prod", "prod,dev", "", "dev"):
                with self.subTest(profile=profile):
                    result = subprocess.run(
                        ["sh", wrapper, url(11261)],
                        env={
                            "PATH": work + os.pathsep + os.defpath,
                            "SPRING_PROFILES_ACTIVE": profile,
                        },
                        check=False,
                        capture_output=True,
                    )
                    self.assertEqual(result.returncode, 42 if profile == "dev" else 1)
                    self.assertEqual(result.stdout + result.stderr, b"")


if __name__ == "__main__":
    unittest.main()
