"""Limit new runner-user connections during reviewed signing and publication steps."""

from __future__ import annotations

import hashlib
import http.client
import ipaddress
import json
import os
import queue
import re
import shlex
import socket
import subprocess
import sys
import threading
import time
import urllib.parse
import urllib.request
from collections import Counter
from pathlib import Path

REPO = "krt-profit/basetool"
LOOKUP_ERRORS = (OSError, ValueError)
OBSERVATION_ERRORS = (*LOOKUP_ERRORS, subprocess.SubprocessError)
UNAVAILABLE = "::warning::Egress observation unavailable. This run cannot qualify for enforcement."
SETUP_RETRY_SECONDS = 3
MAX_HOSTS_BYTES = 1024 * 1024
MAX_RESOLVER_BYTES = 64 * 1024
CACHE_READ_SECONDS = 1
RESOLVED_STUBS = {"127.0.0.53", "127.0.0.54"}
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


OPERATIONS = {
    "ansible-controller/sign": 3,
    "release-images/sign": 4,
    "release-images/publish": 3,
    "release-publish/tag": 3,
    "release-publish/publish": 5,
    "promote/promote": 7,
    "promote/sync-testing": 4,
    "promote-testing/promote": 2,
    "base-images/sign": 2,
    "base-images/propose": 3,
}
PORT_CLASSES = (("tcp", 443, "https"), ("tcp", 53, "dns"), ("udp", 53, "dns"))
UNKNOWN = ("unclassifiedhttps", "unclassifieddns", "other")
GROUPS = (*SERVICES, "dns", *UNKNOWN)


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


class InvalidResolver(ValueError):
    """The runner's configured nameservers cannot be used."""


class InvalidEndpoint(ValueError):
    """An assigned Actions control endpoint failed validation."""


class EmptyAnswer(ValueError):
    """The resolver returned no addresses."""


class InvalidAddress(ValueError):
    """A service answer failed address validation."""

    def __init__(self, group, address=None, *, detail=""):
        self.has_loopback_detail = bool(detail)
        family = f"ipv{address.version}" if address is not None else "unknown"
        super().__init__(f"dns-address {group} {family} {address_failure(address)}{detail}")


def address_failure(address):
    """Distinguish rejected answers using only fixed classes."""
    if address is None:
        return "malformed"
    if address.is_multicast:
        return "multicast"
    if address.is_unspecified:
        return "unspecified"
    if address.is_loopback:
        return "loopback"
    if address.is_link_local:
        return "link-local"
    return "non-global"


def hosts_mapping(host, address):
    """Check for the exact loopback mapping in a bounded local hosts file."""
    try:
        with Path("/etc/hosts").open("rb") as source:
            data = source.read(MAX_HOSTS_BYTES + 1)
        if len(data) > MAX_HOSTS_BYTES:
            return "unknown"
        name = host.rstrip(".").lower().encode("ascii")
        status = "absent"
        for line in data.splitlines():
            fields = line.partition(b"#")[0].lower().split()
            if not any(alias.rstrip(b".") == name for alias in fields[1:]):
                continue
            try:
                if ipaddress.ip_address(fields[0].decode("ascii")) == address:
                    return "match"
            except ValueError:
                status = "unknown"
        return status
    except (OSError, ValueError):
        return "unknown"


def loopback_detail(host, address, answers):
    """Summarize the same lookup without recording names or addresses."""
    try:
        kinds = {ipaddress.ip_address(addr[0]).is_loopback for *_, addr in answers}
        answer = "mixed" if False in kinds else "only"
    except (IndexError, TypeError, ValueError):
        answer = "unknown"
    return f" hosts={hosts_mapping(host, address)} answer={answer}"


def resolver_targets(resolvers):
    """Build DNS grants for the configured nameservers."""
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
    return targets


def resolver_file(path):
    """Bound a local configuration read without forwarding file contents."""
    with Path(path).open("rb") as source:
        data = source.read(MAX_RESOLVER_BYTES + 1)
    if len(data) > MAX_RESOLVER_BYTES:
        raise ValueError("Oversized resolver configuration")
    return data.decode("ascii")


def name_sources():
    """Summarize common NSS hosts sequences without inferring which source answered."""
    try:
        lines = resolver_file("/etc/nsswitch.conf").splitlines()
    except (OSError, ValueError):
        return "unknown"
    rows = [line.partition("#")[0].split() for line in lines]
    sources = [row[1:] for row in rows if row[:1] == ["hosts:"]]
    if len(sources) != 1:
        return "unknown"
    return {
        ("files", "dns"): "files-dns",
        ("files", "resolve", "[!UNAVAIL=return]", "dns"): "files-resolve-dns",
        ("files", "resolve"): "files-resolve",
        ("dns",): "dns",
    }.get(tuple(sources[0]), "other")


def nameserver_class(targets):
    """Classify configured addresses without identifying any server."""
    kinds = {
        "stub" if str(ip) in RESOLVED_STUBS else "loopback" if ip.is_loopback else "nonloopback"
        for ip, _, _ in targets
    }
    return kinds.pop() if len(kinds) == 1 else "mixed"


def report_resolver(resolvers, targets, env):
    """Report only fixed configuration classes during observation setup."""
    servers = nameserver_class(targets)
    try:
        upstream = resolver_file("/run/systemd/resolve/resolv.conf")
        uplink = nameserver_class(resolver_targets(upstream))
    except (OSError, ValueError):
        uplink = "unknown"
    search = "implicit"
    ndots = "default-or-lower"
    for line in resolvers.splitlines():
        fields = re.split(r"[#;]", line, maxsplit=1)[0].split()
        if fields and fields[0] in ("search", "domain") and len(fields) > 1:
            search = "explicit"
        if fields[:1] == ["options"]:
            for option in fields[1:]:
                if option.startswith("ndots:"):
                    value = option.removeprefix("ndots:")
                    if not re.fullmatch(r"[0-9]{1,2}", value):
                        ndots = "unknown"
                    else:
                        ndots = "raised" if int(value) > 1 else "default-or-lower"
    overrides = "present" if "RES_OPTIONS" in env or "LOCALDOMAIN" in env else "absent"
    print(
        f"Egress resolver nss={name_sources()} servers={servers} uplink={uplink} "
        f"search={search} ndots={ndots} overrides={overrides}"
    )


def cache_statistics():
    """Read only machine-wide hit and miss counts without activating a resolver."""
    try:
        result = subprocess.run(
            [
                "/usr/bin/busctl",
                "--system",
                "--auto-start=no",
                "call",
                "org.freedesktop.resolve1",
                "/org/freedesktop/resolve1",
                "org.freedesktop.DBus.Properties",
                "Get",
                "ss",
                "org.freedesktop.resolve1.Manager",
                "CacheStatistics",
            ],
            check=True,
            stdin=subprocess.DEVNULL,
            capture_output=True,
            env={"LC_ALL": "C"},
            timeout=CACHE_READ_SECONDS,
        )
    except (OSError, subprocess.SubprocessError):
        return None
    match = re.fullmatch(rb"v \(ttt\) [0-9]{1,20} ([0-9]{1,20}) ([0-9]{1,20})\n?", result.stdout)
    return (int(match[1]), int(match[2])) if match else None


def cache_activity(before):
    """Classify changes in shared cache counters, including resets."""
    after = cache_statistics() if before is not None else None
    if after is None or any(end < start for start, end in zip(before, after)):
        return "unknown"
    hits, misses = (end > start for start, end in zip(before, after))
    if hits and misses:
        return "both"
    if hits:
        return "hit-only"
    return "miss-only" if misses else "none"


def observed_github_lookup(host):
    """Bracket an existing setup lookup with read-only local statistics."""
    before = cache_statistics()
    try:
        return lookup(host)
    finally:
        print(f"Egress resolver github cache={cache_activity(before)}")


def destinations(key, env, resolvers, *, report=False):
    """Resolve A and AAAA records afresh without broadening to an entire CDN."""
    try:
        targets = resolver_targets(resolvers)
    except ValueError as error:
        raise InvalidResolver from error
    if report:
        report_resolver(resolvers, targets, env)
    for ip, group in resolve_services(key, env, report=report, setup=True).items():
        targets[ip, "tcp", 443] = group
    return targets


def lookup(host):
    """Use the runner's stream resolver for an enrolled HTTPS service."""
    return socket.getaddrinfo(host, 443, type=socket.SOCK_STREAM)


def retry_lookup(host):
    """Bound a blocking resolver retry to the lifetime of the setup process."""
    print("Egress setup retry resolver")
    deadline = time.monotonic() + SETUP_RETRY_SECONDS
    result = queue.SimpleQueue()

    def resolve():
        try:
            result.put(lookup(host))
        except LOOKUP_ERRORS as error:
            result.put(error)

    # A blocked system lookup must not keep the one-shot setup process alive.
    try:
        threading.Thread(target=resolve, daemon=True).start()
    except RuntimeError as error:
        raise OSError("resolver unavailable") from error
    try:
        answers = result.get(timeout=max(0, deadline - time.monotonic()))
    except queue.Empty as error:
        raise TimeoutError("resolver retry timed out") from error
    if time.monotonic() > deadline:
        raise TimeoutError("late resolver result")
    if isinstance(answers, LOOKUP_ERRORS):
        raise answers
    return answers


def resolve_services(key, env, *, report, setup=False):
    """Use the same service precedence for shared addresses at every boundary."""
    targets = {}
    try:
        hosts = endpoints(key, env)
    except ValueError as error:
        raise InvalidEndpoint from error
    retry = report and setup
    for host, group in hosts.items():
        try:
            if report and setup and group == "github":
                answers = observed_github_lookup(host)
            else:
                answers = lookup(host)
        except socket.gaierror as error:
            if not retry or error.errno != socket.EAI_AGAIN:
                raise
            retry = False
            answers = retry_lookup(host)
        if not answers:
            raise EmptyAnswer
        for *_, addr in answers:
            try:
                ip = ipaddress.ip_address(addr[0])
            except ValueError as error:
                raise InvalidAddress(group) from error
            if not ip.is_global or ip.is_multicast:
                detail = loopback_detail(host, ip, answers) if report and ip.is_loopback else ""
                raise InvalidAddress(group, ip, detail=detail)
            targets[ip] = group
    return targets


def installed_services():
    """Read host-specific HTTPS grants from the two private chains in memory."""
    services = {}
    for version, tool in zip((4, 6), TOOLS):
        listing = kernel(tool, "--wait", "5", "-S", CHAIN)
        lines = listing.splitlines()
        terminal = ["--comment", "dst-other", "-j", "RETURN"]
        if not lines or shlex.split(lines[-1])[-4:] != terminal:
            raise ValueError("incomplete private chain")
        for line in lines[:-1]:
            fields = shlex.split(line)
            if "--dport" not in fields:
                continue
            if fields[fields.index("--dport") + 1] != "443" or fields[-2:] != ["-j", "RETURN"]:
                continue
            label = fields[fields.index("--comment") + 1]
            group = label.removeprefix("dst-")
            address = ipaddress.ip_interface(fields[fields.index("-d") + 1])
            if (
                not label.startswith("dst-")
                or group not in SERVICES
                or address.version != version
                or address.network.num_addresses != 1
                or address.ip in services
            ):
                raise ValueError("invalid service rule")
            services[address.ip] = group
    if not services:
        raise ValueError("missing service rules")
    return services


def dns_changes(key, env):
    """Compare effective service assignments without retaining either address set."""
    try:
        installed = installed_services()
    except OBSERVATION_ERRORS + (IndexError,):
        return "unavailable rules"
    try:
        current = resolve_services(key, env, report=True)
    except InvalidAddress as error:
        if error.has_loopback_detail:
            return f"unavailable {error}"
        return "unavailable resolver"
    except OBSERVATION_ERRORS:
        return "unavailable resolver"
    changes = Counter()
    for ip, group in installed.items():
        if ip not in current:
            changes[group, ip.version, "removed"] += 1
        elif current[ip] != group:
            changes[group, ip.version, f"to-{current[ip]}"] += 1
    for ip in current.keys() - installed.keys():
        changes[current[ip], ip.version, "added"] += 1
    return (
        ", ".join(
            f"{group} ipv{version} {kind}={count}"
            for (group, version, kind), count in sorted(changes.items())
        )
        or "unchanged"
    )


def observe_dns():
    """Bound the entire diagnostic including blocking system resolver calls."""
    try:
        result = subprocess.run(
            [sys.executable, "-I", __file__, "dns"],
            check=True,
            text=True,
            capture_output=True,
            timeout=15,
        ).stdout.strip()
    except subprocess.TimeoutExpired:
        result = "unavailable timeout"
    except (OSError, subprocess.SubprocessError, UnicodeError):
        result = "unavailable reader"
    service = rf"(?:{'|'.join(SERVICES)})"
    change = rf"{service} ipv[46] (?:added|removed|to-{service})=[1-9][0-9]*"
    loopback = (
        rf"unavailable dns-address {service} ipv[46] loopback "
        r"hosts=(?:match|absent|unknown) answer=(?:only|mixed|unknown)"
    )
    if (
        result
        not in {
            "unchanged",
            "unavailable resolver",
            "unavailable rules",
            "unavailable timeout",
        }
        and not re.fullmatch(loopback, result)
        and not all(re.fullmatch(change, entry) for entry in result.split(", "))
    ):
        result = "unavailable reader"
    print(f"Egress DNS · {result}")
    return not result.startswith("unavailable")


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
    # Count unmatched port classes without terminating the chain or changing the verdict.
    for proto, port, kind in PORT_CLASSES:
        lines.append(
            f"-A {CHAIN} -p {proto} --dport {port} -m comment --comment dst-unclassified{kind}"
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


def resolution_failure(error):
    """Classify setup failures without reporting resolver text or numeric codes."""
    if isinstance(error, socket.gaierror):
        return {socket.EAI_AGAIN: "dns-temporary", socket.EAI_NONAME: "dns-name"}.get(
            error.errno, "dns-other"
        )
    if isinstance(error, InvalidAddress):
        return str(error)
    if isinstance(error, TimeoutError):
        return "dns-timeout"
    return {
        InvalidResolver: "resolver-config",
        InvalidEndpoint: "endpoint",
        EmptyAnswer: "dns-empty",
    }.get(type(error), "dns-system")


def start(key, env, uid):
    """Only allow observation failures to continue without an active guard."""
    block = enforce(key, env)
    installed = []
    phase = "resolver-config"
    try:
        resolvers = Path("/etc/resolv.conf").read_text()
        phase = None
        targets = destinations(key, env, resolvers, report=not block)
        phase = "rules"
        for version, tool in zip((4, 6), TOOLS):
            apply(tool, rules(version, targets, block, uid))
            installed.append(tool)
    except OBSERVATION_ERRORS as error:
        remove(installed, uid)
        if block:
            raise
        print(f"Egress setup unavailable {phase or resolution_failure(error)}")
        print(UNAVAILABLE)
        return "unavailable"
    return "enforce" if block else "report"


def counters(tool, uid):
    """Read only the private chain and retain counts by fixed destination category."""
    kernel(tool, "--wait", "5", "-C", "OUTPUT", "-m", "owner", "--uid-owner", str(uid), "-j", CHAIN)
    data = kernel(tool, "--wait", "5", "-xnvL", CHAIN)
    counts = Counter()
    expected = Counter(f"unclassified{kind}" for _, _, kind in PORT_CLASSES)
    expected["other"] = 1
    for line in data.splitlines():
        match = re.search(r"/\* dst-([a-z]+) \*/", line)
        if match and match[1] in GROUPS:
            packets = int(line.split()[0])
            if packets < 0:
                raise ValueError("invalid packet count")
            counts[match[1]] += packets
            if match[1] in expected:
                expected[match[1]] -= 1
    if any(expected.values()):
        raise ValueError("unavailable counters")
    counts["other"] -= counts["unclassifiedhttps"] + counts["unclassifieddns"]
    if counts["other"] < 0:
        raise ValueError("inconsistent packet counts")
    return counts


def observe_interval(key, uid, mode, *, final):
    """Report differences between cumulative snapshots without resetting enforcement counters."""
    available = mode != "report" or observe_dns()
    families = [counters(tool, uid) for tool in TOOLS]
    values = [counts.get(group, 0) for counts in families for group in GROUPS]
    previous = os.environ.get("CI_EGRESS_SNAPSHOT")
    state = json.loads(previous) if previous is not None else [0, [0] * len(values), True]
    if not isinstance(state, list) or len(state) != 3:
        raise ValueError("invalid interval state")
    index, before, complete = state
    if (
        type(complete) is not bool
        or type(index) is not int
        or not 0 <= index < OPERATIONS[key]
        or final != (index + 1 == OPERATIONS[key])
        or not isinstance(before, list)
        or len(before) != len(values)
        or any(type(n) is not int or not 0 <= n <= value for n, value in zip(before, values))
    ):
        raise ValueError("incomplete egress intervals")
    labels = [
        f"{family}/{group}/{port_class(group)}" for family in ("ipv4", "ipv6") for group in GROUPS
    ]
    delta = ", ".join(
        f"{label}={value - prior}"
        for label, value, prior in zip(labels, values, before)
        if value > prior
    )
    complete = complete and available
    if not final:
        save_interval([index + 1, values, complete])
    if not available:
        print(UNAVAILABLE)
    print(f"Egress interval {index + 1} · {delta or 'no new packets'}")
    total = Counter()
    for counts in families:
        total.update(counts)
    total["other"] += total.pop("unclassifiedhttps", 0) + total.pop("unclassifieddns", 0)
    return total, complete


def port_class(group):
    """Return a fixed destination port class, independent of packet contents."""
    if group in {"dns", "unclassifieddns"}:
        return "dns"
    return "other" if group == "other" else "https"


def save_interval(state):
    """A null snapshot invalidates all later intervals in this job."""
    with Path(os.environ["GITHUB_ENV"]).open("a") as out:
        print("CI_EGRESS_SNAPSHOT=" + json.dumps(state), file=out)


def sample(key, mode, uid):
    """Missing report samples invalidate the trial without interrupting publication."""
    if mode == "unavailable":
        return
    if mode not in {"report", "enforce"}:
        raise ValueError("invalid mode")
    try:
        observe_interval(key, uid, mode, final=False)
    except OBSERVATION_ERRORS:
        if mode != "report":
            raise
        save_interval(None)
        print("Egress unavailable interval")
        print(UNAVAILABLE)


def finish(key, mode, uid):
    """Emit bounded aggregate counts, never addresses or untrusted endpoint names."""
    if mode == "unavailable":
        return False
    if mode not in {"report", "enforce"}:
        raise ValueError("invalid mode")
    try:
        counts, complete = observe_interval(key, uid, mode, final=True)
    except OBSERVATION_ERRORS:
        if mode == "enforce":
            raise
        print("Egress unavailable interval")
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
    return mode == "report" and complete


def main(action, env):
    """Expose the mode and trial result only to subsequent steps."""
    key = job_key(env)
    uid = os.getuid()
    if not uid:
        raise ValueError("unexpected root runner")
    if action == "dns" and env["CI_EGRESS_MODE"] == "report":
        print(dns_changes(key, env))
        return
    with Path(env["GITHUB_OUTPUT"]).open("a") as out:
        if action == "start":
            print(f"mode={start(key, env, uid)}", file=out)
        elif action == "sample":
            sample(key, env["CI_EGRESS_MODE"], uid)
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
