"""Check Alertmanager delivery, grouping and recovery with a loopback-only receiver."""

import datetime
import http.server
import json
import subprocess
import sys
import tempfile
import time
import urllib.request
from pathlib import Path

ALERTS = {
    "CiPolicyDrift": "critical",
    "CiPolicyEvidenceMissing": "warning",
    "CiPolicyEvidenceStale": "warning",
    "CiVerificationFailed": "critical",
    "CiVerificationMissing": "warning",
    "CiVerificationStale": "warning",
}
API = "http://127.0.0.1:9093/api/v2/alerts"


class Receiver(http.server.BaseHTTPRequestHandler):
    """Record only synthetic notification status and the alert group."""

    def do_POST(self):
        message = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        categories = sorted(item["labels"]["category"] for item in message["alerts"])
        self.server.notifications.append(
            (message["groupLabels"]["alertname"], message["status"], categories)
        )
        self.send_response(200)
        self.end_headers()


def send(alerts):
    """Submit one batch to the isolated Alertmanager API."""
    request = urllib.request.Request(
        API, data=json.dumps(alerts).encode(), headers={"Content-Type": "application/json"}
    )
    with urllib.request.urlopen(request, timeout=5) as response:
        if response.status != 200:
            raise RuntimeError("Alertmanager rejected the synthetic batch")


def probe():
    """Require one firing and one resolution per group after duplicate submissions."""
    now = datetime.datetime.now(datetime.UTC)
    events = [
        {
            "labels": {"alertname": name, "severity": severity, "category": category},
            "startsAt": now.isoformat(),
        }
        for name, severity in ALERTS.items()
        for category in ("actions", "rulesets")
    ]
    with http.server.HTTPServer(("127.0.0.1", 18080), Receiver) as server:
        server.notifications = []
        server.timeout = 0.25
        expected = []
        for state in ("firing", "resolved"):
            expected.extend((name, state, ["actions", "rulesets"]) for name in ALERTS)
            if state == "resolved":
                for event in events:
                    event["endsAt"] = datetime.datetime.now(datetime.UTC).isoformat()
            send(events)
            deadline = time.monotonic() + 15
            while len(server.notifications) < len(expected) and time.monotonic() < deadline:
                server.handle_request()
            send(events)
            # Observe two aggregation intervals after the duplicate batch.
            deadline = time.monotonic() + 2.5
            while time.monotonic() < deadline:
                server.handle_request()
            if sorted(server.notifications) != sorted(expected):
                raise RuntimeError(f"Unexpected notifications: {server.notifications}")
        print(f"Verified {len(expected)} notifications and duplicate suppression")


def docker(*args):
    """Keep the fixture independent of credentials and production endpoints."""
    return subprocess.check_output(["docker", *args], text=True, timeout=120).strip()


def exercise():
    """Reuse the actual routes with shortened group timing and a synthetic receiver."""
    import yaml

    root = Path(__file__).resolve().parents[2]
    compose = yaml.safe_load((root / "docker-compose.monitoring.yml").read_text(encoding="utf-8"))
    image = compose["services"]["alertmanager"]["image"]
    controller = (root / "ansible/controller.Dockerfile").read_text(encoding="utf-8")
    python = next(
        line.split()[1] for line in controller.splitlines() if line.startswith("FROM python:")
    )
    if not all("@sha256:" in ref for ref in (image, python)):
        raise ValueError("Both test images must be pinned")
    template = root / "monitoring/alertmanager/alertmanager.yml.tmpl"
    original = yaml.safe_load(template.read_text(encoding="utf-8"))
    route = original["route"]
    route.update(group_interval="1s", group_wait="500ms")
    for child in route["routes"]:
        child["group_wait"] = "500ms"
    target = next(item for item in original["receivers"] if item["name"] == "email")
    resolved = target["email_configs"][0]["send_resolved"]
    receivers = [
        {
            "name": "email",
            "webhook_configs": [{"url": "http://127.0.0.1:18080/", "send_resolved": resolved}],
        },
        {"name": "heartbeat"},
    ]
    with tempfile.TemporaryDirectory() as work:
        config = Path(work) / "routes.yml"
        config.write_text(
            yaml.safe_dump({"route": route, "receivers": receivers}), encoding="utf-8"
        )
        container = docker(
            "run",
            "-d",
            "--rm",
            "--network",
            "none",
            "-v",
            f"{config}:/routes.yml:ro",
            image,
            "--config.file=/routes.yml",
            "--cluster.listen-address=",
            "--storage.path=/alertmanager",
        )
        try:
            print(
                docker(
                    "run",
                    "--rm",
                    "--network",
                    f"container:{container}",
                    "-v",
                    f"{Path(__file__).resolve()}:/probe.py:ro",
                    python,
                    "python",
                    "-I",
                    "/probe.py",
                    "--probe",
                )
            )
        finally:
            docker("stop", "--time", "3", container)


if __name__ == "__main__":
    if sys.argv[1:] == ["--probe"]:
        probe()
    else:
        exercise()
