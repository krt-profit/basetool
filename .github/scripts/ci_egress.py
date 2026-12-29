"""Limit new runner-user connections during reviewed signing and publication steps."""

from __future__ import annotations

import hashlib
import http.client
import ipaddress
import json
import os
import re
import socket
import subprocess
import sys
import urllib.parse
import urllib.request
from collections import Counter
from pathlib import Path

REPO = "krt-profit/basetool"
OBSERVATION_ERRORS = (OSError, ValueError, subprocess.SubprocessError)
UNAVAILABLE = "::warning::Egress observation unavailable. This run cannot qualify for enforcement."
CHAIN = "BASETOOL_EGRESS"
TOOLS = ("/usr/sbin/iptables", "/usr/sbin/ip6tables")
SERVICES = {
    "actions": (
        "pipelines.actions.githubusercontent.com",
        "results-receiver.actions.githubusercontent.com",
    ),
    "github": ("api.github.com", "github.com"),
    "registry": ("ghcr.io", "pkg-containers.githubusercontent.com"),
    "release": ("uploads.github.com", "release-assets.githubusercontent.com"),
    "tuf": ("tuf-repo-cdn.sigstore.dev",),
    "sigstore": (
        "fulcio.sigstore.dev",
        "rekor.sigstore.dev",
        "log2025-1.rekor.sigstore.dev",
        "timestamp.sigstore.dev",
    ),
}
SIGNING = ("tuf", "registry", "sigstore")
VERIFICATION = ("tuf", "registry")
MODULES = ("backend", "frontend", "ingest", "keycloak", "config", "keycloak-spi")
MATRIX_JOBS = {
    "release-images/sign": "Sign and attest ({})",
    "promote-testing/promote": "Promote {}",
}
JOBS = {
    "ansible-controller/sign": SIGNING,
    "release-images/sign": SIGNING,
    "release-images/publish": ("registry",),
    "release-publish/tag": (),
    "release-publish/publish": ("tuf", "release", "sigstore"),
    "promote/promote": VERIFICATION,
    "promote/sync-testing": ("registry",),
    "promote-testing/promote": VERIFICATION,
    "base-images/sign": SIGNING,
    "base-images/propose": VERIFICATION,
}


def job_key(env):
    """Require a hosted disposable Linux VM and an enrolled workflow/job pair."""
    expected = {
        "GITHUB_ACTIONS": "true",
        "GITHUB_REPOSITORY": REPO,
        "RUNNER_ENVIRONMENT": "github-hosted",
        "RUNNER_OS": "Linux",
    }
    workflow = env["GITHUB_WORKFLOW_REF"].split("@")[0]
    key = f"{Path(workflow).stem}/{env['GITHUB_JOB']}"
    if (
        any(env.get(k) != v for k, v in expected.items())
        or key not in JOBS
        or workflow != f"{REPO}/.github/workflows/{Path(workflow).stem}.yml"
    ):
        raise ValueError("unexpected execution context")
    return key


def github(path):
    """Read public workflow records without credentials."""
    with urllib.request.urlopen(
        f"https://api.github.com/repos/{REPO}/actions/runs/{path}", timeout=15
    ) as result:
        return json.load(result)


def complete_trial(key, marker, response):
    """Match one successful marker per expected matrix job in an untruncated attempt."""
    if response["total_count"] != len(response["jobs"]):
        return False
    verified = [
        task
        for task in response["jobs"]
        if task["conclusion"] == "success"
        for step in task["steps"]
        if step["name"] == marker and step["conclusion"] == "success"
    ]
    if key not in MATRIX_JOBS:
        return len(verified) == 1
    expected = Counter(MATRIX_JOBS[key].format(module) for module in MODULES)
    return Counter(task["name"] for task in verified) == expected


def enforce(key, env):
    """Bind the operator's per-job approval to a full, clean main trial of this policy."""
    approvals = json.loads(env.get("CI_EGRESS_APPROVALS") or "{}")
    if not isinstance(approvals, dict) or set(approvals) - JOBS.keys():
        raise ValueError("invalid approval map")
    if key not in approvals:
        return False
    digest = hashlib.sha256(Path(__file__).read_bytes()).hexdigest()
    pin, trial = approvals[key].split("/")
    if (
        pin != digest
        or not re.fullmatch(r"[1-9][0-9]{0,19}", trial)
        or trial == env["GITHUB_RUN_ID"]
    ):
        raise ValueError("invalid trial receipt")
    workflow, job = key.split("/")
    run = github(trial)
    if (
        run["head_repository"]["full_name"] != REPO
        or run["head_branch"] != "main"
        or run["path"] != f".github/workflows/{workflow}.yml"
        or run["event"] not in {"push", "workflow_dispatch", "schedule"}
        or run["status"] != "completed"
        or run["conclusion"] != "success"
    ):
        raise ValueError("invalid trial run")
    response = github(f"{trial}/attempts/{int(run['run_attempt'])}/jobs?per_page=100")
    marker = f"Clean egress trial {job} {digest}"
    if not complete_trial(key, marker, response):
        raise ValueError("incomplete trial")
    return True


def endpoints(key, env):
    """Select fixed service names and the assigned Actions control endpoints."""
    hosts = {host: group for group in ("actions", "github", *JOBS[key]) for host in SERVICES[group]}
    for var in ("ACTIONS_ID_TOKEN_REQUEST_URL", "ACTIONS_RUNTIME_URL", "ACTIONS_RESULTS_URL"):
        if var in env:
            url = urllib.parse.urlsplit(env[var])
            if url.scheme != "https" or not (url.hostname or "").endswith(
                ".actions.githubusercontent.com"
            ):
                raise ValueError("unexpected Actions endpoint")
            hosts[url.hostname] = "actions"
    return hosts


def destinations(key, env, resolvers):
    """Resolve A and AAAA records afresh without broadening to an entire CDN."""
    targets = {}
    for line in resolvers.splitlines():
        fields = line.split()
        if fields[:1] == ["nameserver"]:
            if len(fields) < 2:
                raise ValueError("missing resolver address")
            ip = ipaddress.ip_address(fields[1])
            for proto in ("tcp", "udp"):
                targets[ip, proto, 53] = "dns"
    if not targets:
        raise ValueError("missing resolver")
    for host, group in endpoints(key, env).items():
        for *_, addr in socket.getaddrinfo(host, 443, type=socket.SOCK_STREAM):
            ip = ipaddress.ip_address(addr[0])
            if not ip.is_global or ip.is_multicast:
                raise ValueError("unexpected service address")
            targets[ip, "tcp", 443] = group
    return targets


def rules(version, targets, block, uid):
    """Use a private user chain and preserve active runner sessions and loopback."""
    lines = [
        f":{CHAIN} - [0:0]",
        f"-I OUTPUT 1 -m owner --uid-owner {uid} -j {CHAIN}",
        f"-A {CHAIN} -o lo -j RETURN",
        f"-A {CHAIN} -m conntrack --ctstate ESTABLISHED,RELATED -j RETURN",
    ]
    for (ip, proto, port), group in targets.items():
        if ip.version == version:
            lines.append(
                f"-A {CHAIN} -d {ip} -p {proto} --dport {port} "
                f"-m comment --comment dst-{group} -j RETURN"
            )
    verdict = "REJECT" if block else "RETURN"
    lines.append(f"-A {CHAIN} -m comment --comment dst-other -j {verdict}")
    return lines


def kernel(*args, changes=None):
    """Run fixed netfilter operations without exposing diagnostic output."""
    return subprocess.run(
        ["sudo", "-n", *args],
        input=changes,
        text=True,
        capture_output=True,
        check=True,
        timeout=15,
    ).stdout


def apply(tool, lines):
    """Commit this family's changes atomically without replacing other rules."""
    changes = "\n".join(["*filter", *lines, "COMMIT", ""])
    kernel(f"{tool}-restore", "--wait", "5", "--noflush", changes=changes)


def remove(tools, uid):
    """Attempt cleanup of both families even if one command fails."""
    failed = False
    for tool in tools:
        try:
            apply(
                tool,
                [
                    f"-D OUTPUT -m owner --uid-owner {uid} -j {CHAIN}",
                    f"-F {CHAIN}",
                    f"-X {CHAIN}",
                ],
            )
        except (OSError, subprocess.SubprocessError):
            failed = True
    if failed:
        raise RuntimeError("guard cleanup failed")


def start(key, env, uid):
    """Only allow observation failures to continue without an active guard."""
    block = enforce(key, env)
    installed = []
    try:
        targets = destinations(key, env, Path("/etc/resolv.conf").read_text())
        for version, tool in zip((4, 6), TOOLS):
            apply(tool, rules(version, targets, block, uid))
            installed.append(tool)
    except OBSERVATION_ERRORS:
        remove(installed, uid)
        if block:
            raise
        print(UNAVAILABLE)
        return "unavailable"
    return "enforce" if block else "report"


def counters(tool, uid):
    """Read only the private chain and retain counts by fixed destination category."""
    kernel(tool, "--wait", "5", "-C", "OUTPUT", "-m", "owner", "--uid-owner", str(uid), "-j", CHAIN)
    data = kernel(tool, "--wait", "5", "-xnvL", CHAIN)
    counts = Counter()
    for line in data.splitlines():
        match = re.search(r"/\* dst-([a-z]+) \*/", line)
        if match and match[1] in {*SERVICES, "dns", "other"}:
            counts[match[1]] += int(line.split()[0])
    if "other" not in counts:
        raise ValueError("unavailable counters")
    return counts


def finish(key, mode, uid):
    """Emit bounded aggregate counts, never addresses or untrusted endpoint names."""
    if mode == "unavailable":
        return False
    if mode not in {"report", "enforce"}:
        raise ValueError("invalid mode")
    counts = Counter()
    try:
        for tool in TOOLS:
            counts.update(counters(tool, uid))
    except OBSERVATION_ERRORS:
        if mode == "enforce":
            raise
        print(UNAVAILABLE)
        return False
    finally:
        remove(TOOLS, uid)
    summary = ", ".join(f"{group}={counts[group]}" for group in sorted(counts))
    with Path(os.environ["GITHUB_STEP_SUMMARY"]).open("a") as out:
        print(f"Egress {mode} · new outbound packets by destination · {summary}", file=out)
    if counts["other"]:
        if mode == "enforce":
            raise ValueError("unexpected egress blocked")
        print("::warning::Unexpected egress observed. Review the policy before activation.")
        return False
    # Cosign can reuse trust metadata cached during installation.
    required = JOBS[key] or ("github",)
    if not all(counts[group] for group in required if group != "tuf"):
        print("::warning::Incomplete egress trial. Exercise every required service.")
        return False
    return mode == "report"


def main(action, env):
    """Expose the mode and trial result only to subsequent steps."""
    key = job_key(env)
    uid = os.getuid()
    if not uid:
        raise ValueError("unexpected root runner")
    with Path(env["GITHUB_OUTPUT"]).open("a") as out:
        if action == "start":
            print(f"mode={start(key, env, uid)}", file=out)
        elif action == "finish":
            clean = finish(key, env["CI_EGRESS_MODE"], uid)
            print(f"clean={str(clean).lower()}", file=out)
        else:
            raise ValueError("invalid action")


if __name__ == "__main__":
    try:
        main(sys.argv[1], os.environ)
    except (
        AttributeError,
        http.client.HTTPException,
        LookupError,
        OSError,
        RuntimeError,
        subprocess.SubprocessError,
        TypeError,
        ValueError,
    ):
        sys.exit(
            "::error::Egress policy failed. Check the approval, runner capabilities and destination counters."
        )
