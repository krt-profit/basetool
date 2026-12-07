#!/usr/bin/env python3
"""Profit Basetool - external conformance suite.

Asserts invariants against a running host rather than against configuration files. The edge
deny families are covered by ``.github/workflows/edge-deny-probe.yml``, not here. Every check is
read-only except the opt-in ``--include-load`` rate-limiter burst. No credential is ever read
out of the host.

Usage
-----
::

    python scripts/check-conformance.py

    python scripts/check-conformance.py --ssh greluc@198.51.100.10 --sudo

    python scripts/check-conformance.py --ssh greluc@198.51.100.10 --sudo --include-load

    python scripts/check-conformance.py --json
    python scripts/check-conformance.py --list

Exit codes: ``0`` all selected checks passed, ``1`` at least one failed, ``2`` bad invocation.
Skipped checks never fail the run, and the report says why each was skipped.
"""

from __future__ import annotations

import argparse
import concurrent.futures
import dataclasses
import datetime as dt
import getpass
import ipaddress
import json
import os
import re
import shlex
import shutil
import socket
import ssl
import subprocess
import sys
import urllib.parse
import uuid
from collections.abc import Iterable, Sequence
from typing import Callable

DEFAULT_HOSTS = {
    "frontend": "profit-base.online",
    "ingest": "ingest.profit-base.online",
    "grafana": "grafana.profit-base.online",
}

CERT_MIN_DAYS = 21

UNPRIVILEGED_CONTAINERS = {
    "db-backend": 70,
    "db-keycloak": 70,
    "redis-session": 999,
    "redis-shared": 999,
}

# Each Redis instance and the host ACL file it loads (ADR-0388).
REDIS_ACL_FILES = {
    "redis-session": "/etc/basetool/redis/session-users.acl",
    "redis-shared": "/etc/basetool/redis/shared-users.acl",
}

# Redis listens on TLS only and asks for a client certificate (REQ-SEC-093); a probe inside the
# container connects as the unit's own HealthCmd does.
REDIS_CLI = (
    "redis-cli --tls --cacert /run/secrets/tls/ca.crt --cert /run/secrets/tls/server.crt "
    "--key /run/secrets/tls/server.key -h localhost --no-auth-warning"
)

# Each service database and the service that logs in to it (REQ-DATA-050).
SERVICE_DATABASES = {
    "db-backend": "backend",
    "db-keycloak": "keycloak",
}

# The databases whose service serves as a runtime role that owns nothing (REQ-DATA-051); Keycloak
# migrates its own schema with Liquibase and stays on its owner role.
RUNTIME_ROLE_DATABASES = frozenset({"db-backend"})

# The application_name the PostgreSQL JDBC driver reports; both the backend's and Keycloak's pools.
JDBC_APPLICATION_NAME = "PostgreSQL JDBC Driver"

# The session store's network and who may be on it (REQ-SEC-089): the exporter only while the
# monitoring stack runs.
SESSION_NETWORK = "net-redis-session"
SESSION_NETWORK_REQUIRED = frozenset({"redis-session", "frontend"})
SESSION_NETWORK_ALLOWED = SESSION_NETWORK_REQUIRED | {"redis-session-exporter"}

EXPECTED_APP_CONTAINERS = (
    "edge",
    "acme",
    "keycloak",
    "backend",
    "frontend",
    "ingest",
    "db-backend",
    "db-keycloak",
    "redis-session",
    "redis-shared",
)

REQUIRED_CONTAINER_SERIES = (
    "basetool_container_memory_working_set_bytes",
    "basetool_container_memory_limit_bytes",
    "basetool_container_pids",
    "basetool_container_pids_max",
    "basetool_container_oom_kills_total",
    "basetool_container_cpu_usage_seconds_total",
    "basetool:container:start_time_seconds",
)

UNIQUE_LOCAL_V6 = ipaddress.ip_network("fc00::/7")

# Prints "key <fingerprint> <path>" for every PEM private key under /etc/basetool and
# "ca <fingerprint> <path>" for every CA certificate there. A fingerprint is the SHA-256 of the DER
# public key, so no private material leaves the host; a key that cannot be read is "unreadable".
CA_KEY_SCAN = (
    "find /etc/basetool -xdev -type f -size -256k -print0 2>/dev/null"
    " | while IFS= read -r -d '' f; do"
    "   if grep -qs -e '-----BEGIN [A-Z ]*PRIVATE KEY-----' \"$f\"; then"
    '     fp=$(set -o pipefail; openssl pkey -in "$f" -passin pass: -pubout -outform DER'
    "       2>/dev/null | sha256sum | cut -d' ' -f1) || fp=unreadable;"
    '     printf \'key %s %s\\n\' "$fp" "$f";'
    "   fi;"
    "   if grep -qs -e '-----BEGIN CERTIFICATE-----' \"$f\"; then"
    '     awk \'/-----BEGIN CERTIFICATE-----/{c=""} {c=c $0 "|"}'
    ' /-----END CERTIFICATE-----/{print c}\' "$f"'
    "     | while IFS= read -r pem; do"
    "       cert=$(printf '%s' \"$pem\" | tr '|' '\\n');"
    "       if printf '%s\\n' \"$cert\" | openssl x509 -noout -ext basicConstraints 2>/dev/null"
    "         | grep -q 'CA:TRUE'; then"
    "         fp=$(printf '%s\\n' \"$cert\" | openssl x509 -noout -pubkey 2>/dev/null"
    "           | openssl pkey -pubin -outform DER 2>/dev/null | sha256sum | cut -d' ' -f1);"
    '         printf \'ca %s %s\\n\' "$fp" "$f";'
    "       fi;"
    "     done;"
    "   fi;"
    " done"
)

# "<type> <uid> <octal mode> <path>" for the internal TLS directory and every file in it.
INTERNAL_TLS_DIR = "/etc/basetool/secrets/tls"
TLS_FILE_SCAN = (
    f"find {INTERNAL_TLS_DIR} -maxdepth 1 \\( -type d -o -type f \\) -printf '%y %U %m %p\\n'"
    " 2>/dev/null"
)

PROMETHEUS_WEB_CONFIG = "/etc/basetool/monitoring/secrets/prometheus-web.yml"
PROMETHEUS_WEB_TLS = "/opt/basetool/monitoring/prometheus/web-tls.yml"
# One word about the secret web configuration, never its content: "missing", "no-auth",
# "differs", or "same" when its part before basic_auth_users is the release's TLS half.
PROMETHEUS_WEB_TLS_COMPARE = (
    f"f={PROMETHEUS_WEB_CONFIG}; t={PROMETHEUS_WEB_TLS}; "
    'if [ ! -r "$f" ] || [ ! -r "$t" ]; then echo missing; '
    "elif ! grep -q '^basic_auth_users:' \"$f\"; then echo no-auth; "
    'elif sed \'/^basic_auth_users:/,$d\' "$f" | cmp -s - "$t"; then echo same; '
    "else echo differs; fi"
)

# The kernel redirect to the edge (ADR-0439): protocol, public port, the edge's own port.
EDGE_REDIRECTS = frozenset({("tcp", 80, 8080), ("tcp", 443, 8443), ("udp", 443, 8443)})
EDGE_REDIRECT_CHAINS = ("redirect_inbound", "redirect_local")
EDGE_HEALTH_PORT = 8081
# Each upstream the edge proxies to, and the loopback port that upstream publishes.
EDGE_UPSTREAMS = {"frontend": 18081, "ingest": 11262, "keycloak": 18443, "grafana": 3000}
EDGE_TABLE_LIST = "nft --json list table inet basetool_edge 2>/dev/null || echo MISSING"
FIREWALLD_INPUT_LIST = "nft list chain inet firewalld filter_INPUT 2>/dev/null || true"
# One published mapping of ``podman ps``: ``<host address>:<port>-><container port>/<proto>``.
PUBLISHED_MAPPING = re.compile(r"^(?P<host>.+):(?P<port>\d+)(?:-\d+)?->")
LOOPBACK_HOSTS = frozenset({"127.0.0.1", "[::1]"})
REPLY_STATES = frozenset({"established", "related"})

FAIL2BAN_JAIL = "/etc/fail2ban/jail.local"
FAIL2BAN_ACTIONS = {"banaction": "nftables-multiport", "banaction_allports": "nftables-allports"}

# Permission bits a key file must not carry: group write or execute, and any access by others.
KEY_FORBIDDEN_BITS = 0o137
# Permission bits no file of the material may carry: write access beyond its owner.
SHARED_WRITE_BITS = 0o022

NEVER_A_CLIENT = (
    ipaddress.ip_network("10.0.0.0/8"),
    ipaddress.ip_network("172.16.0.0/12"),
    ipaddress.ip_network("192.168.0.0/16"),
    UNIQUE_LOCAL_V6,
)

QUADLET_SOURCE_DIRS = (
    "/etc/containers/systemd",
    "/etc/containers/systemd/users/*",
    "/home/*/.config/containers/systemd",
)

# The address podman gives host-gateway under pasta. A configured --map-guest-addr replaces
# podman's own mapping instead of adding to it (ADR-0196), so the role restates this one.
PASTA_HOST_GATEWAY = ipaddress.ip_address("169.254.1.2")

PROBE_HEADER = "X-Basetool-Conformance"

HTTPS_PORT = int(os.environ.get("BASETOOL_CONFORMANCE_HTTPS_PORT", "443"))
HTTP_PORT = int(os.environ.get("BASETOOL_CONFORMANCE_HTTP_PORT", "80"))
CA_BUNDLE = os.environ.get("BASETOOL_CONFORMANCE_CA_BUNDLE") or None


def _ssl_context() -> ssl.SSLContext:
    """Build the TLS context the external checks verify certificates with.

    Returns:
        A verifying context (TLS 1.2+), with ``BASETOOL_CONFORMANCE_CA_BUNDLE`` as an extra
        anchor when set.
    """
    ctx = ssl.create_default_context()
    ctx.minimum_version = ssl.TLSVersion.TLSv1_2
    if CA_BUNDLE:
        ctx.load_verify_locations(cafile=CA_BUNDLE)
    return ctx


@dataclasses.dataclass
class Result:
    """The outcome of one check.

    Attributes:
        check: the check's stable id, as ``--list`` prints it.
        requirement: the requirement or decision the check exists to defend.
        status: ``pass``, ``fail`` or ``skip``.
        detail: one actionable line; on a failure, what was observed.
    """

    check: str
    requirement: str
    status: str
    detail: str

    @property
    def failed(self) -> bool:
        """Whether this result should fail the run.

        Returns:
            ``True`` only for ``fail``; a skip is not a failure.
        """
        return self.status == "fail"


class Skip(Exception):
    """Raised by a check that cannot run here, carrying the reason for the report."""


class CheckFailed(Exception):
    """Raised by a check that ran and found the invariant broken."""


class HostRunner:
    """Runs read-only commands on the deployment host.

    Shells out to ``ssh``, or to a local stub script (as ``check-conformance.test.sh`` does).

    Args:
        ssh_target: ``user@host`` for the real runner, or ``None``.
        stub: a command line, split with :func:`shlex.split`, that receives the host command
            as its last argument; takes precedence over ``ssh_target``.
        timeout: seconds before a command is abandoned.
        sudo_password: the login account's sudo password; when given, every privileged command
            runs as root through ``sudo -k -S``, which reads it from the command's stdin.
    """

    def __init__(
        self,
        ssh_target: str | None,
        stub: str | None,
        timeout: int = 45,
        sudo_password: str | None = None,
    ) -> None:
        self.ssh_target = ssh_target
        self.stub = stub
        self.timeout = timeout
        self._sudo_password = sudo_password
        self._container_cli: str | None = None

    @property
    def sudo(self) -> bool:
        """Whether privileged commands run as root through ``sudo``.

        Returns:
            ``True`` when the runner was given a sudo password.
        """
        return self._sudo_password is not None

    def verify_sudo(self) -> None:
        """Prove the sudo password once, before any check depends on it.

        Raises:
            Skip: when no host access is configured.
            CheckFailed: when sudo refuses the password or the account has no grant.
        """
        self.run("true")

    @property
    def available(self) -> bool:
        """Whether host-side checks can run at all.

        Returns:
            ``True`` when either an SSH target or a stub was configured.
        """
        return bool(self.stub or self.ssh_target)

    def run(self, command: str, privileged: bool = True) -> str:
        """Execute one read-only command on the host and return its stdout.

        Args:
            command: a shell command line, run by the remote login shell (bash).
            privileged: run it as root through ``sudo -k -S`` when the runner has a sudo
                password; ``False`` keeps the login account's own environment.

        Returns:
            The command's stdout, with trailing whitespace stripped.

        Raises:
            Skip: when no host access is configured.
            CheckFailed: when the command cannot be executed or exits non-zero.
        """
        if not self.available:
            raise Skip("no --ssh target and no --host-stub")

        command = f"cd /; {command}"
        stdin = None
        if self._sudo_password is not None and privileged:
            command = f"cd /; sudo -k -S -p '' bash -c {shlex.quote(command)}"
            stdin = self._sudo_password + "\n"

        if self.stub:
            argv = shlex.split(self.stub) + [command]
        else:
            ssh = shutil.which("ssh")
            if not ssh:
                raise Skip("ssh not found on PATH")
            argv = [
                ssh,
                "-o",
                "BatchMode=yes",
                "-o",
                "ConnectTimeout=15",
                self.ssh_target or "",
                command,
            ]

        try:
            proc = subprocess.run(
                argv,
                input=stdin.encode() if stdin is not None else None,
                capture_output=True,
                timeout=self.timeout,
                check=False,
            )
        except subprocess.TimeoutExpired as exc:
            raise CheckFailed(f"host command timed out after {self.timeout}s: {command}") from exc
        stdout = proc.stdout.decode("utf-8", errors="replace").replace("\r\n", "\n")
        stderr = proc.stderr.decode("utf-8", errors="replace").replace("\r\n", "\n")
        if proc.returncode != 0:
            err = (stderr or stdout).strip().splitlines()
            raise CheckFailed(
                f"host command failed ({proc.returncode}): {err[-1] if err else command}"
            )
        return stdout.strip()

    @property
    def container_cli(self) -> str:
        """The command prefix that reaches this host's containers, detected once and cached.

        Tries plain ``podman`` first, then each lingering user's rootless ``podman``, and takes
        the first that lists containers.

        Returns:
            ``podman``, or a ``sudo -n -u <user> XDG_RUNTIME_DIR=… podman`` prefix for a rootless
            deployment the runner does not itself own.

        Raises:
            Skip: when no host access is configured, or the host has neither runtime.
        """
        if self._container_cli is None:
            probe = (
                "if command -v podman >/dev/null 2>&1; then "
                "  if podman ps --format '{{.Names}}' 2>/dev/null | grep -q .; then echo podman; "
                "  else "
                "    found=; "
                "    for u in $(ls -1 /var/lib/systemd/linger 2>/dev/null); do "
                '      uid=$(id -u "$u" 2>/dev/null) || continue; '
                '      if sudo -n -u "$u" XDG_RUNTIME_DIR=/run/user/$uid podman ps '
                "           --format '{{.Names}}' 2>/dev/null | grep -q .; then "
                '        found="sudo -n -u $u XDG_RUNTIME_DIR=/run/user/$uid podman"; break; '
                "      fi; "
                "    done; "
                '    echo "${found:-podman}"; '
                "  fi; "
                "else echo NONE; fi"
            )
            answer = self.run(probe).strip().splitlines()[-1].strip()
            if answer == "NONE" or not answer:
                raise Skip("this host has no podman binary")
            self._container_cli = answer
        return self._container_cli

    def container_log_cmd(self, name: str, minutes: int) -> str:
        """A command that prints one container's logs, bounded by time.

        The container's log driver decides the form: ``journalctl`` for ``journald``, ``logs``
        otherwise, both when the driver cannot be read. Stderr is never merged.

        Args:
            name: the container name.
            minutes: how far back to read.

        Returns:
            A shell command line printing the log, one line per entry, stdout only.
        """
        cli = self.container_cli

        driver = self.run(
            f"{cli} inspect {name} --format '{{{{.HostConfig.LogConfig.Type}}}}' 2>/dev/null"
        ).strip()

        journal = (
            f"journalctl CONTAINER_NAME={name} --since '{minutes} min ago' "
            "--no-pager -o cat 2>/dev/null"
        )
        podman_logs = f"{cli} logs {name} --since {minutes}m 2>/dev/null"
        if driver == "journald":
            return journal
        if driver:
            return podman_logs
        return f"{{ {podman_logs}; {journal}; }}"

    def ssh_client_address(self) -> str | None:
        """Report the address this machine presents to the host over SSH.

        Returns:
            The client address from ``SSH_CONNECTION``/``SSH_CLIENT``, or ``None`` when unavailable.
        """
        try:
            out = self.run("echo ${SSH_CONNECTION:-${SSH_CLIENT:-}}", privileged=False)
        except (Skip, CheckFailed):
            return None
        return out.split()[0] if out.split() else None


def _https_get(
    host: str,
    path: str = "/",
    family: int = 0,
    timeout: int = 20,
    headers: dict[str, str] | None = None,
) -> tuple[int, dict[str, str]]:
    """Issue one HTTPS GET and return the status and response headers.

    Pins the address family and never follows redirects.

    Args:
        host: the vhost name, used for SNI, ``Host`` and certificate validation.
        path: the request path.
        family: ``socket.AF_INET``, ``socket.AF_INET6``, or ``0`` for whatever resolves first.
        timeout: socket timeout in seconds.
        headers: extra request headers.

    Returns:
        ``(status_code, headers)``.

    Raises:
        OSError: on a connection or TLS failure, so the caller can report it verbatim.
    """
    import http.client

    ctx = _ssl_context()
    sock = _connect(host, HTTPS_PORT, family, timeout)
    conn = http.client.HTTPSConnection(host, HTTPS_PORT, timeout=timeout, context=ctx)
    conn.sock = ctx.wrap_socket(sock, server_hostname=host)
    try:
        conn.request("GET", path, headers={"Host": host, **(headers or {})})
        resp = conn.getresponse()
        resp.read()
        return resp.status, {k.lower(): v for k, v in resp.getheaders()}
    finally:
        conn.close()


def _connect(host: str, port: int, family: int, timeout: int) -> socket.socket:
    """Open a TCP connection to ``host`` in the requested address family.

    Args:
        host: hostname to resolve.
        port: destination port.
        family: ``socket.AF_INET``, ``socket.AF_INET6`` or ``0`` for either.
        timeout: connect timeout in seconds.

    Returns:
        A connected socket.

    Raises:
        OSError: when the name does not resolve in that family, or nothing answers.
    """
    infos = socket.getaddrinfo(host, port, family, socket.SOCK_STREAM)
    if not infos:
        raise OSError(f"{host}:{port} does not resolve in the requested address family")
    last: Exception | None = None
    for af, socktype, proto, _canon, addr in infos:
        try:
            sock = socket.socket(af, socktype, proto)
            sock.settimeout(timeout)
            sock.connect(addr)
            return sock
        except OSError as exc:
            last = exc
    raise OSError(getattr(last, "errno", None), f"{host}:{port} unreachable: {last}") from last


def _peer_certificate(host: str, family: int = 0, timeout: int = 20) -> dict:
    """Fetch and parse the leaf certificate a vhost serves.

    Args:
        host: the vhost name, sent as SNI.
        family: address family to pin, or ``0``.
        timeout: socket timeout in seconds.

    Returns:
        A dict with ``not_after`` (``datetime``), ``sans`` (tuple of DNS names) and
        ``fingerprint`` (SHA-256 hex of the DER).

    Raises:
        OSError: on a connection or TLS failure.
    """
    import hashlib

    ctx = _ssl_context()
    sock = _connect(host, HTTPS_PORT, family, timeout)
    with ctx.wrap_socket(sock, server_hostname=host) as tls:
        cert = tls.getpeercert()
        der = tls.getpeercert(binary_form=True) or b""
    not_after = dt.datetime.strptime(cert["notAfter"], "%b %d %H:%M:%S %Y %Z").replace(
        tzinfo=dt.timezone.utc
    )
    sans = tuple(v for k, v in cert.get("subjectAltName", ()) if k == "DNS")
    return {"not_after": not_after, "sans": sans, "fingerprint": hashlib.sha256(der).hexdigest()}


def _san_covers(host: str, sans: Sequence[str]) -> bool:
    """Whether any DNS SAN entry covers this host name.

    A leftmost ``*`` matches exactly one label (RFC 6125 §6.4.3); comparison is case-insensitive
    and ignores a trailing dot.

    Args:
        host: the vhost name being checked.
        sans: the certificate's DNS subject-alternative names.

    Returns:
        ``True`` when at least one entry covers ``host``.
    """
    h = host.lower().rstrip(".")
    for raw in sans:
        san = raw.lower().rstrip(".")
        if san == h:
            return True
        if san.startswith("*."):
            suffix = san[1:]
            if h.endswith(suffix) and "." not in h[: -len(suffix)]:
                return True
    return False


def _parse_address(text: str) -> ipaddress._BaseAddress | None:
    """Parse one log field into an address, unwrapping the IPv4-mapped IPv6 form.

    Args:
        text: a candidate address, as it appears as the first field of an access-log line.

    Returns:
        The address, with ``::ffff:a.b.c.d`` reduced to ``a.b.c.d``, or ``None`` when the text is
        not an address.
    """
    candidate = text.strip().lower().rstrip(",")
    if not candidate:
        return None
    candidate = candidate.split("%", 1)[0]
    try:
        parsed = ipaddress.ip_address(candidate)
    except ValueError:
        return None
    mapped = getattr(parsed, "ipv4_mapped", None)
    return mapped or parsed


def _is_private(address: str) -> bool:
    """Whether an address is one a first-hop edge must never report as a client.

    The address is parsed (IPv4-mapped IPv6 unwrapped) and checked against
    :data:`NEVER_A_CLIENT`, not ``ipaddress.is_private``, so documentation ranges count as public.

    Args:
        address: an IPv4 or IPv6 address in text form, in any spelling.

    Returns:
        ``True`` for loopback, unspecified, link-local, RFC 1918 and RFC 4193 addresses, and for
        anything that is not an address.
    """
    parsed = _parse_address(address)
    if parsed is None:
        return True
    if parsed.is_loopback or parsed.is_link_local or parsed.is_unspecified:
        return True
    return any(parsed in net for net in NEVER_A_CLIENT if net.version == parsed.version)


@dataclasses.dataclass
class Context:
    """Everything a check needs to run.

    Attributes:
        hosts: role -> vhost name, e.g. ``{"frontend": "profit-base.online"}``.
        runner: host access, possibly unavailable.
        include_load: whether the opt-in load check may run.
        log_window: how far back host-side log reads look, in minutes.
    """

    hosts: dict[str, str]
    runner: HostRunner
    include_load: bool
    log_window: int = 10


def check_vhost_reachable(ctx: Context) -> str:
    """Every configured vhost answers over HTTPS with a status below 500.

    Args:
        ctx: the run context.

    Returns:
        A one-line summary naming each host and the status it returned.

    Raises:
        CheckFailed: when any host does not answer.
    """
    seen, broken = [], []
    for role, host in sorted(ctx.hosts.items()):
        try:
            status, _ = _https_get(host, "/")
            seen.append(f"{host}={status}")
            if status >= 500:
                broken.append(f"{host} answered {status} - the edge is up and its upstream is not")
        except OSError as exc:
            broken.append(f"{host}: {exc}")
    if broken:
        raise CheckFailed("; ".join(broken))
    return ", ".join(seen)


def check_certificate_valid(ctx: Context) -> str:
    """Each vhost serves a certificate that covers it and is not near expiry.

    Args:
        ctx: the run context.

    Returns:
        A summary naming the soonest expiry in days.

    Raises:
        CheckFailed: on a SAN mismatch or fewer than ``CERT_MIN_DAYS`` days remaining.
    """
    now = dt.datetime.now(dt.timezone.utc)
    problems, margins = [], []
    for role, host in sorted(ctx.hosts.items()):
        try:
            cert = _peer_certificate(host)
        except OSError as exc:
            raise CheckFailed(f"{host}: {exc}") from exc
        if not _san_covers(host, cert["sans"]):
            problems.append(f"{host} not covered by SAN list {cert['sans']}")
        days = (cert["not_after"] - now).days
        margins.append((days, host))
        if days < CERT_MIN_DAYS:
            problems.append(f"{host} expires in {days}d (floor {CERT_MIN_DAYS}d)")
    if problems:
        raise CheckFailed("; ".join(problems))
    days, host = min(margins)
    return f"all {len(ctx.hosts)} vhosts covered; soonest expiry {days}d ({host})"


def check_certificate_shared(ctx: Context) -> str:
    """All vhosts are served the same multi-SAN certificate.

    Applies only where the ``acme`` container issues certificates (non-empty ``ACME_HOSTS``;
    REQ-OPS-026).

    Args:
        ctx: the run context.

    Returns:
        The shared fingerprint, abbreviated.

    Raises:
        Skip: when the host does not issue its own certificates, or says nothing about it.
        CheckFailed: when more than one distinct leaf is served.
    """
    if ctx.runner.available:
        try:
            managed = ctx.runner.run(
                f"{ctx.runner.container_cli} inspect acme "
                '--format "{{range .Config.Env}}{{println .}}{{end}}" '
                '| grep "^ACME_HOSTS=" | cut -d= -f2-'
            )
        except (Skip, CheckFailed):
            managed = ""
        if not managed.strip():
            raise Skip(
                "this host issues no certificates of its own (ACME_HOSTS is empty, so the acme "
                "container idles) - a single shared leaf is not claimed here"
            )
    prints: dict[str, list[str]] = {}
    for role, host in sorted(ctx.hosts.items()):
        try:
            fp = _peer_certificate(host)["fingerprint"]
        except OSError as exc:
            raise CheckFailed(f"{host}: {exc}") from exc
        prints.setdefault(fp, []).append(host)
    if len(prints) != 1:
        groups = " | ".join(f"{fp[:12]}: {', '.join(hosts)}" for fp, hosts in prints.items())
        raise CheckFailed(f"{len(prints)} distinct leaf certificates served - {groups}")
    fp = next(iter(prints))
    return f"one leaf across all vhosts (sha256 {fp[:16]}...)"


def check_http_redirects(ctx: Context) -> str:
    """Port 80 redirects to HTTPS instead of serving anything.

    Args:
        ctx: the run context.

    Returns:
        A summary of the status each host returned on port 80.

    Raises:
        CheckFailed: when a host answers on 80 with something other than a redirect.
    """
    import http.client

    bad = []
    for role, host in sorted(ctx.hosts.items()):
        try:
            conn = http.client.HTTPConnection(host, HTTP_PORT, timeout=20)
            conn.request("GET", "/", headers={"Host": host})
            status = conn.getresponse().status
            conn.close()
        except OSError as exc:
            raise CheckFailed(f"{host}: {exc}") from exc
        if status not in (301, 302, 307, 308):
            bad.append(f"{host}={status}")
    if bad:
        raise CheckFailed(f"port 80 did not redirect: {', '.join(bad)}")
    return f"all {len(ctx.hosts)} vhosts redirect :80 to HTTPS"


def check_ipv6_reachable(ctx: Context) -> str:
    """Every vhost has an AAAA record and answers over IPv6.

    A missing AAAA record or a failed connection fails (ADR-0112); no usable IPv6 route from this
    machine skips.

    Args:
        ctx: the run context.

    Returns:
        A summary naming each host's IPv6 status.

    Raises:
        Skip: when this machine has no IPv6 support or no route.
        CheckFailed: when a host has no AAAA record, or has one and does not answer on it.
    """
    if not socket.has_ipv6:
        raise Skip("this machine has no IPv6 support")

    missing_aaaa, unreachable, seen = [], [], []
    for role, host in sorted(ctx.hosts.items()):
        try:
            socket.getaddrinfo(host, HTTPS_PORT, socket.AF_INET6, socket.SOCK_STREAM)
        except OSError:
            missing_aaaa.append(host)
            continue
        try:
            status, _ = _https_get(host, "/", family=socket.AF_INET6)
            seen.append(f"{host}={status}")
        except OSError as exc:
            if getattr(exc, "errno", None) in (
                getattr(__import__("errno"), "ENETUNREACH", -1),
                getattr(__import__("errno"), "EAFNOSUPPORT", -2),
            ):
                raise Skip(
                    f"no usable IPv6 route from this machine "
                    f"({exc.strerror or exc}) - this says nothing about the "
                    f"deployment"
                ) from exc
            unreachable.append(f"{host}: {exc}")

    problems = []
    if missing_aaaa:
        problems.append(f"no AAAA record: {', '.join(missing_aaaa)}")
    if unreachable:
        problems.append("; ".join(unreachable))
    if problems:
        raise CheckFailed(" | ".join(problems))
    return ", ".join(seen)


def check_scrape_targets_up(ctx: Context) -> str:
    """Every application scrape target reports ``up``.

    Asserted separately from :func:`check_containers_running`, since a running container can
    still have a failing actuator.

    Args:
        ctx: the run context.

    Returns:
        A summary naming how many application targets were up.

    Raises:
        Skip: when no host access is configured.
        CheckFailed: when an expected target is down or absent entirely.
    """
    wanted = ("basetool-backend", "basetool-frontend", "basetool-ingest", "keycloak")
    state: dict[str, float] = {}
    for sample in _promql(ctx, "up"):
        job = sample.get("metric", {}).get("job")
        if job in wanted:
            try:
                state[job] = float(sample["value"][1])
            except (KeyError, IndexError, ValueError):
                state[job] = 0.0

    problems = [f"{job} absent from Prometheus" for job in wanted if job not in state]
    problems += [f"{job} is up=0" for job, v in sorted(state.items()) if v < 1]
    if problems:
        raise CheckFailed("; ".join(problems))
    return f"all {len(wanted)} application scrape targets up"


def check_client_address_visible(ctx: Context) -> str:
    """The edge logs the client's address, not a proxy's (REQ-SEC-023, ADR-0112).

    Issues a marked request and asserts that the edge logged it from a public address equal to
    our SSH source where comparable, and that the edge saw more than one distinct client
    address in the last hour.

    Args:
        ctx: the run context.

    Returns:
        A summary naming the observed address and the distinct-address count.

    Raises:
        Skip: when no host access is configured.
        CheckFailed: when the logged address is private, or only one distinct address appears.
    """
    marker = f"conformance-{uuid.uuid4().hex[:12]}"
    frontend = ctx.hosts.get("frontend") or next(iter(sorted(ctx.hosts.values())))
    try:
        _https_get(frontend, "/healthz", headers={PROBE_HEADER: marker, "User-Agent": marker})
    except OSError as exc:
        raise CheckFailed(f"could not issue the marked probe to {frontend}: {exc}") from exc

    logs = ctx.runner.run(
        f"{ctx.runner.container_log_cmd('edge', ctx.log_window)} | grep -F {marker} | head -5"
    )
    if not logs.strip():
        raise CheckFailed(
            f"the edge logged no line carrying our probe marker within {ctx.log_window}m - "
            "either the request did not reach this edge, or the access log format dropped it"
        )

    first_field = logs.splitlines()[0].split()[0]
    if _is_private(first_field):
        raise CheckFailed(
            f"the edge logged our request from {first_field}, a private/bridge address - a "
            "userland forwarder is rewriting the source, so the per-IP limiter and every "
            "$remote_addr allow-list are keyed on one bucket (see PODMAN_MIGRATION_PLAN.md §3.1)"
        )

    ssh_addr = ctx.runner.ssh_client_address()
    matched = ""
    logged = _parse_address(first_field)
    ssh_parsed = _parse_address(ssh_addr or "")
    if ssh_parsed is not None and logged is not None and ssh_parsed.version == logged.version:
        if ssh_parsed != logged:
            raise CheckFailed(
                f"the edge logged {first_field} but this machine reaches the host from "
                f"{ssh_addr} - the address is being rewritten in flight"
            )
        matched = ", and it matches our SSH source"

    raw_lines = ctx.runner.run(f"{ctx.runner.container_log_cmd('edge', 60)} | head -20000")
    addresses = set()
    for line in raw_lines.splitlines():
        fields = line.split()
        if not fields:
            continue
        parsed = _parse_address(fields[0])
        if parsed is not None:
            addresses.add(parsed)
    count = len(addresses)
    if count < 2:
        raise CheckFailed(
            f"the edge saw {count} distinct client address in the last hour - an edge behind a "
            "userland forwarder sees exactly one, and the per-IP limiter then applies to "
            "everybody at once"
        )
    return f"edge logged our probe from {first_field}{matched}; {count} distinct clients in 60m"


def check_redis_requires_auth(ctx: Context) -> str:
    """An unauthenticated client must not be able to talk to either Redis instance.

    Sends an unauthenticated ``PING`` over TLS (:data:`REDIS_CLI`) to each instance of
    :data:`REDIS_ACL_FILES`; ``-NOAUTH`` passes, ``+PONG`` fails. No Redis credential is used.

    Args:
        ctx: the run context.

    Returns:
        A summary naming the instances that refused.

    Raises:
        Skip: when no host access is configured.
        CheckFailed: when an instance answers an unauthenticated PING, or cannot be found.
    """
    for name, acl_file in REDIS_ACL_FILES.items():
        cmd = (
            f"{ctx.runner.container_cli} exec {name} sh -c "
            f"'env -u REDISCLI_AUTH {REDIS_CLI} ping 2>&1 | head -n 1' "
            "|| echo ABSENT"
        )
        reply = ctx.runner.run(cmd).strip()

        if reply == "ABSENT":
            raise CheckFailed(f"no running {name} container on this host")
        if reply in ("UNREACHABLE", "NO_REPLY", ""):
            raise CheckFailed(
                f"could not complete an unauthenticated probe against {name} "
                f"({reply or 'no output'}). That is not a pass: it says nothing about whether "
                "Redis requires authentication."
            )
        if reply.upper().startswith("+PONG"):
            raise CheckFailed(
                f"{name} answered +PONG to an UNAUTHENTICATED ping. Its keys -- the sessions with "
                "their OAuth2 refresh tokens, or the exchange's revocations -- are readable and "
                "writable by anything that can reach it on the internal network. The cause is "
                "almost certainly an ACL file with no `user default` line, which makes Redis reset "
                f"default to nopass at load: check with `grep -c '^user default ' {acl_file}`, "
                "which must answer 1."
            )
        if "NOAUTH" not in reply.upper():
            raise CheckFailed(
                f"{name} answered {reply!r} to an unauthenticated ping - expected -NOAUTH. That is "
                "neither the healthy answer nor the known failure, so it is worth reading before "
                "assuming either."
            )
    return f"an unauthenticated ping is refused with -NOAUTH by {' and '.join(REDIS_ACL_FILES)}"


def check_redis_default_user_off(ctx: Context) -> str:
    """A password-only ``AUTH`` must not open either Redis instance.

    Inside each container, over TLS (:data:`REDIS_CLI`), authenticates first as ``admin`` and then
    password-only (which is ``default``) with the instance's admin password from the unit's own
    environment. Both ACL users carry that password's hash, so ``admin`` answering ``PONG`` while
    the password-only ``AUTH`` is refused ``WRONGPASS`` proves ``default`` is off. The password
    never leaves the container; only the first line of each reply is printed.

    Args:
        ctx: the run context.

    Returns:
        A summary naming the instances whose ``default`` is off.

    Raises:
        Skip: when no host access is configured.
        CheckFailed: when ``default`` answers, the probe cannot prove anything, or an instance cannot
            be found.
    """
    for name, acl_file in REDIS_ACL_FILES.items():
        cmd = (
            f"{ctx.runner.container_cli} exec {name} sh -c "
            f'\'REDISCLI_AUTH="$REDIS_PASSWORD" {REDIS_CLI} --user admin ping 2>&1 '
            f'| head -n 1; REDISCLI_AUTH="$REDIS_PASSWORD" {REDIS_CLI} ping 2>&1 '
            "| head -n 1' || echo ABSENT"
        )
        lines = ctx.runner.run(cmd).strip().splitlines()

        if lines == ["ABSENT"]:
            raise CheckFailed(f"no running {name} container on this host")
        if len(lines) != 2 or lines[0].strip().upper() != "PONG":
            first = lines[0] if lines else "no output"
            raise CheckFailed(
                f"{name}'s admin user did not answer PONG to the unit's own REDIS_PASSWORD "
                f"({first!r}). Without that the password-only probe "
                "proves nothing about `default`; compare the unit's environment with "
                f"{acl_file} before reading anything into it."
            )
        password_only = lines[1].strip()
        if password_only.upper() == "PONG":
            raise CheckFailed(
                f"{name} answered PONG to a password-only AUTH: `default` is on, so the admin "
                "password works without a username and an application with an empty "
                "REDIS_<SVC>_USERNAME still reaches the whole instance. Render "
                f"{acl_file} with REDIS_DEFAULT_USER=off and ACL LOAD it."
            )
        if "WRONGPASS" not in password_only.upper():
            raise CheckFailed(
                f"{name} answered {password_only!r} to a password-only AUTH - expected WRONGPASS. "
                "That is neither the healthy answer nor the known failure."
            )
    return f"a password-only AUTH is refused by {' and '.join(REDIS_ACL_FILES)} (default off)"


def check_redis_session_isolated(ctx: Context) -> str:
    """Only the frontend and the session store's exporter share the session store's network.

    Lists the running containers attached to :data:`SESSION_NETWORK`. The store and the frontend
    must be there, the exporter may be, and nothing else: every container on that network reaches
    the sessions with every member's OAuth2 refresh token.

    Args:
        ctx: the run context.

    Returns:
        A summary naming the containers on the network.

    Raises:
        Skip: when no host access is configured.
        CheckFailed: when another container is attached, or the store or the frontend is missing.
    """
    out = ctx.runner.run(
        f"{ctx.runner.container_cli} ps --filter network={SESSION_NETWORK} "
        '--format "{{.Names}}"'
    )
    names = {line.strip() for line in out.splitlines() if line.strip()}
    missing = SESSION_NETWORK_REQUIRED - names
    if missing:
        raise CheckFailed(
            f"{', '.join(sorted(missing))} not found on {SESSION_NETWORK} (the filter saw "
            f"{', '.join(sorted(names)) or 'nothing'}). That is not a pass: it says nothing about "
            "who else is attached."
        )
    intruders = names - SESSION_NETWORK_ALLOWED
    if intruders:
        raise CheckFailed(
            f"{', '.join(sorted(intruders))} on {SESSION_NETWORK}: every container there reaches the "
            "session store, whose keys hold every member's OAuth2 refresh token (REQ-SEC-089, "
            "ADR-0388). Take the network off its unit."
        )
    return f"{SESSION_NETWORK} holds {', '.join(sorted(names))} only"


def check_database_logins_unprivileged(ctx: Context) -> str:
    """The services log in as roles that are no superusers, the backend as one that owns nothing.

    Inside each database of :data:`SERVICE_DATABASES`, as the bootstrap superuser over the local
    socket, lists the role, superuser flag and ownership of every session the JDBC driver opened:
    whether the role is, or is a member of, the owner of the database or of ``public``. No service
    may be a superuser (REQ-DATA-050); in :data:`RUNTIME_ROLE_DATABASES` none may own the schema
    either, because the serving backend logs in as its runtime role (REQ-DATA-051). Reads
    ``pg_stat_activity``, ``pg_roles``, ``pg_database`` and ``pg_namespace`` only; no credential is
    used or printed.

    Args:
        ctx: the run context.

    Returns:
        A summary naming the role each service logs in as.

    Raises:
        Skip: when no host access is configured.
        CheckFailed: when a service logs in as a superuser, the backend as a role that owns its
            schema, a database holds no session to read, or its container cannot be reached.
    """
    query = (
        "SET search_path = pg_catalog; "
        "SELECT DISTINCT r.rolname || '|' || r.rolsuper || '|' "
        "|| (pg_has_role(r.oid, d.datdba, 'MEMBER') OR pg_has_role(r.oid, n.nspowner, 'MEMBER')) "
        "FROM pg_stat_activity a JOIN pg_roles r ON r.oid = a.usesysid "
        "JOIN pg_database d ON d.datname = current_database() "
        "JOIN pg_namespace n ON n.nspname = 'public' "
        "WHERE a.datname = current_database() AND a.backend_type = 'client backend' "
        f"AND a.application_name = '{JDBC_APPLICATION_NAME}' ORDER BY 1"
    )
    inner = f'psql -X -qAt -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "{query}"'
    logins = []
    for container, service in SERVICE_DATABASES.items():
        out = ctx.runner.run(
            f"{ctx.runner.container_cli} exec {container} sh -c {shlex.quote(inner)}"
        )
        rows = [line.strip().rsplit("|", 2) for line in out.splitlines() if line.count("|") >= 2]
        if not rows:
            raise CheckFailed(
                f"{container} holds no session of the JDBC driver. That is not a pass: it says "
                f"nothing about the role {service} logs in as - check that {service} is running."
            )
        superusers = sorted(role for role, flag, _ in rows if flag.strip() == "true")
        if superusers:
            raise CheckFailed(
                f"{service} logs in to {container} as the superuser {', '.join(superusers)} "
                "(REQ-DATA-050): a compromised service could create roles, read the cluster's "
                "other databases and run programs in the database container. Point its login at "
                "the owner role (docs/deployment.md, Service database logins)."
            )
        owners = sorted(role for role, _, owns in rows if owns.strip() == "true")
        if container in RUNTIME_ROLE_DATABASES and owners:
            raise CheckFailed(
                f"{service} logs in to {container} as {', '.join(owners)}, which owns its schema "
                "(REQ-DATA-051): a compromised backend could change or drop it. Unless the "
                "one-shot backend-migrate step is running right now, point BACKEND_DB_APP_USER at "
                "the runtime role (docs/deployment.md, Backend runtime login and migration step)."
            )
        logins.append(f"{service} as {', '.join(sorted(role for role, _, _ in rows))}")
    return (
        "no service logs in as a superuser and the backend's runtime login owns nothing: "
        f"{'; '.join(logins)}"
    )


def check_containers_running(ctx: Context) -> str:
    """Every prod-profile container is up, and none is unhealthy.

    Args:
        ctx: the run context.

    Returns:
        A summary naming how many containers were found up.

    Raises:
        Skip: when no host access is configured.
        CheckFailed: when a container is missing, exited, restarting or unhealthy.
    """
    out = ctx.runner.run(
        f'{ctx.runner.container_cli} ps -a --format "{{{{.Names}}}}|{{{{.Status}}}}"'
    )
    status_by_name = {}
    for line in out.splitlines():
        if "|" in line:
            name, status = line.split("|", 1)
            status_by_name[name.strip()] = status.strip()

    problems = []
    for name in EXPECTED_APP_CONTAINERS:
        status = status_by_name.get(name)
        if status is None:
            problems.append(f"{name} is absent")
        elif not status.startswith("Up") or "unhealthy" in status:
            problems.append(f"{name} is {status!r}")
    if problems:
        raise CheckFailed("; ".join(problems))
    return f"all {len(EXPECTED_APP_CONTAINERS)} prod containers up and healthy"


PROMTOOL_QUERY = (
    "exec prometheus promtool query instant -o json "
    "--http.config.file=/etc/prometheus/promtool-http.yml https://localhost:9090"
)


def _promql(ctx: Context, query: str) -> list[dict]:
    """Run one instant PromQL query on the host and return the result vector.

    ``promtool`` runs inside the ``prometheus`` container and asks it over mutual TLS 1.3 with
    Prometheus's own leaf and the basic-auth password file mounted there, so no credential leaves
    the container.

    Args:
        ctx: the run context.
        query: the PromQL expression.

    Returns:
        The samples of the instant vector, each with ``metric`` and ``value``.

    Raises:
        Skip: when no host access is configured.
        CheckFailed: when Prometheus cannot be reached, rejects the query or answers no vector.
    """
    cmd = f"{ctx.runner.container_cli} {PROMTOOL_QUERY} {shlex.quote(query)}"
    try:
        raw = ctx.runner.run(cmd)
    except CheckFailed as exc:
        text = str(exc).lower()
        if "no such object" in text or "no such container" in text:
            raise CheckFailed(
                "no running prometheus container on this host - there is no monitoring plane "
                "here to read, which is a finding about the host rather than about the query"
            ) from exc
        raise
    try:
        vector = json.loads(raw)
    except json.JSONDecodeError as exc:
        raise CheckFailed(f"Prometheus did not return JSON for {query!r}: {raw[:120]!r}") from exc
    if not isinstance(vector, list):
        raise CheckFailed(f"Prometheus answered no instant vector for {query!r}: {raw[:120]!r}")
    return vector


def _translate_uid(host_uid: int, uid_map: list) -> int | None:
    """Translate a host uid into the uid a container sees, using that container's ``uid_map``.

    Each row is ``(container_start, host_start, count)``, as ``/proc/<pid>/uid_map`` prints it.

    Args:
        host_uid: the uid the host sees the process running as.
        uid_map: the parsed rows of the container's uid_map.

    Returns:
        The uid inside the container, or ``None`` when the host uid is in no mapped range.
    """
    for container_start, host_start, count in uid_map:
        if host_start <= host_uid < host_start + count:
            return container_start + (host_uid - host_start)
    return None


def check_containers_unprivileged(ctx: Context) -> str:
    """The stateful containers run as their own uid, not as root inside the container.

    Reads pid 1's host uid and ``uid_map`` from the host and translates the uid into the
    container's view.

    Args:
        ctx: the run context.

    Returns:
        A summary naming each container and the container-side uid it runs as.

    Raises:
        Skip: when no host access is configured.
        CheckFailed: when a container is absent, unreadable, or running as a uid other than
            the one in :data:`UNPRIVILEGED_CONTAINERS`.
    """
    problems, good = [], []
    for name, expected in sorted(UNPRIVILEGED_CONTAINERS.items()):
        cmd = (
            f"pid=$({ctx.runner.container_cli} inspect --format '{{{{.State.Pid}}}}' "
            + name
            + " 2>/dev/null); "
            'if [ -z "$pid" ] || [ "$pid" = 0 ]; then echo ABSENT; exit 0; fi; '
            "grep ^Uid: /proc/$pid/status; "
            "sed 's/^/MAP /' /proc/$pid/uid_map"
        )
        out = ctx.runner.run(cmd).strip()
        if "ABSENT" in out:
            problems.append(f"{name} is not running, so nothing can be said about its uid")
            continue

        host_uid, uid_map = None, []
        for line in out.splitlines():
            fields = line.split()
            if fields[:1] == ["Uid:"] and len(fields) >= 2 and fields[1].isdigit():
                host_uid = int(fields[1])
            elif (
                fields[:1] == ["MAP"] and len(fields) == 4 and all(f.isdigit() for f in fields[1:])
            ):
                uid_map.append(tuple(int(f) for f in fields[1:]))
        if host_uid is None or not uid_map:
            problems.append(
                f"{name}: could not read the uid of pid 1 ({out!r}). That is not a pass -- it "
                "says nothing about whether the process dropped its privileges"
            )
            continue

        inside = _translate_uid(host_uid, uid_map)
        if inside is None:
            problems.append(
                f"{name}: host uid {host_uid} is outside the container's own uid_map {uid_map}, "
                "which should be impossible for its own pid 1"
            )
        elif inside != expected:
            extra = " -- it is running as ROOT inside the container" if inside == 0 else ""
            problems.append(f"{name} runs as container uid {inside}, expected {expected}{extra}")
        else:
            good.append(f"{name}={inside}")

    if problems:
        raise CheckFailed("; ".join(problems))
    return "container-side uid of pid 1: " + ", ".join(good)


def check_containers_read_only(ctx: Context) -> str:
    """Every app container runs on a read-only root filesystem.

    Args:
        ctx: the run context.

    Returns:
        A summary naming how many containers were verified read-only.

    Raises:
        Skip: when no host access is configured.
        CheckFailed: when a container is not read-only, or when one cannot be read at all.
    """
    out = ctx.runner.run(
        f"{ctx.runner.container_cli} inspect "
        '--format "{{.Name}}|{{.HostConfig.ReadonlyRootfs}}" ' + " ".join(EXPECTED_APP_CONTAINERS)
    )
    state: dict[str, str] = {}
    for line in out.splitlines():
        if "|" in line:
            name, value = line.split("|", 1)
            state[name.strip().lstrip("/")] = value.strip().lower()

    problems = []
    verified = 0
    for name in EXPECTED_APP_CONTAINERS:
        value = state.get(name)
        if value is None:
            problems.append(f"{name}: no container, so its root filesystem says nothing")
        elif value != "true":
            problems.append(f"{name} has a writable root filesystem")
        else:
            verified += 1
    if problems:
        raise CheckFailed("; ".join(problems))
    return f"all {verified} app containers on a read-only root filesystem"


def check_internal_ca_key_absent(ctx: Context) -> str:
    """No private key of the internal CA lies anywhere under ``/etc/basetool``.

    The CA is minted on the owner's workstation and its key exists only in memory there
    (REQ-SEC-070); the host compares public-key fingerprints, so no key leaves it.

    Args:
        ctx: the run context.

    Returns:
        A summary naming how many private keys were compared against how many CA certificates.

    Raises:
        Skip: when no host access is configured, or the runner has no ``--sudo``.
        CheckFailed: when a key is the CA's, a key cannot be read, or no CA certificate is found.
    """
    if not ctx.runner.sudo:
        raise Skip("the TLS material under /etc/basetool is readable by root only; pass --sudo")
    keys: list[tuple[str, str]] = []
    ca_paths: dict[str, str] = {}
    for line in ctx.runner.run(CA_KEY_SCAN).splitlines():
        kind, _, rest = line.partition(" ")
        fingerprint, _, path = rest.partition(" ")
        if kind == "key":
            keys.append((fingerprint, path))
        elif kind == "ca":
            ca_paths.setdefault(fingerprint, path)
    if not ca_paths:
        raise CheckFailed(
            "no CA certificate under /etc/basetool, so no key can be told apart from the CA's"
        )

    problems = []
    for fingerprint, path in keys:
        if fingerprint == "unreadable":
            problems.append(f"{path}: an encrypted or unreadable private key, maybe the CA's")
        elif fingerprint in ca_paths:
            problems.append(
                f"{path}: the private key of the internal CA in {ca_paths[fingerprint]}; "
                "it belongs on no host"
            )
    if problems:
        raise CheckFailed("; ".join(problems))
    return (
        f"none of the {len(keys)} private keys under /etc/basetool is the key of one of "
        f"{len(ca_paths)} CA certificates"
    )


def holds_private_key(path: str) -> bool:
    """Report whether a file of the internal TLS material holds a private key.

    Args:
        path: the file's path.

    Returns:
        `True` for a PEM key and for every keystore except the CA-only `truststore.p12`.
    """
    name = path.rsplit("/", 1)[-1]
    return name.endswith(".key") or (name.endswith(".p12") and name != "truststore.p12")


def tls_file_problems(directory_uid: str, files: list[tuple[str, int, str]]) -> list[str]:
    """Name every file of the internal TLS material whose owner or mode is wrong.

    A PEM key belongs to the service user that owns the directory, because PostgreSQL and
    ``lib/pq`` accept a group-readable key only from root inside the container; a key or
    keystore admits at most its owner's write and its group's read; nothing is writable beyond
    its owner.

    Args:
        directory_uid: the numeric owner of :data:`INTERNAL_TLS_DIR`.
        files: ``(uid, mode, path)`` of every regular file in it.

    Returns:
        One problem per offending file; empty when every file conforms.
    """
    problems = []
    for uid, mode, path in files:
        if holds_private_key(path) and mode & KEY_FORBIDDEN_BITS:
            problems.append(f"{path}: mode {mode:04o} exposes a private key; at most 0640")
        elif mode & SHARED_WRITE_BITS:
            problems.append(f"{path}: mode {mode:04o} lets others than its owner write it")
        if path.endswith(".key") and uid != directory_uid:
            problems.append(
                f"{path}: owned by uid {uid}, not by the service user {directory_uid} "
                "that owns the directory"
            )
    return problems


def check_internal_tls_file_modes(ctx: Context) -> str:
    """Every private key of the internal TLS material is readable only by its holder.

    Args:
        ctx: the run context.

    Returns:
        A summary naming how many files were checked.

    Raises:
        Skip: when no host access is configured, or the runner has no ``--sudo``.
        CheckFailed: when the directory is missing or a file's owner or mode is wrong.
    """
    if not ctx.runner.sudo:
        raise Skip(f"{INTERNAL_TLS_DIR} holds private keys readable by root only; pass --sudo")
    directory_uid = None
    files: list[tuple[str, int, str]] = []
    for line in ctx.runner.run(TLS_FILE_SCAN).splitlines():
        kind, uid, mode, path = line.split(" ", 3)
        if kind == "d" and path.rstrip("/") == INTERNAL_TLS_DIR:
            directory_uid = uid
        elif kind == "f":
            files.append((uid, int(mode, 8), path))
    if directory_uid is None or not files:
        raise CheckFailed(f"no internal TLS material in {INTERNAL_TLS_DIR}")
    problems = tls_file_problems(directory_uid, files)
    if problems:
        raise CheckFailed("; ".join(problems))
    keys = sum(1 for _, _, path in files if holds_private_key(path))
    return (
        f"{len(files)} files in {INTERNAL_TLS_DIR}, {keys} of them key material, "
        "with their holder's owner and mode"
    )


def check_prometheus_web_tls(ctx: Context) -> str:
    """Prometheus serves the release's mutual-TLS half of its web configuration.

    The secret web configuration is the release's ``web-tls.yml`` followed by
    ``basic_auth_users`` (REQ-SEC-093). Only a one-word verdict leaves the host.

    Args:
        ctx: the run context.

    Returns:
        A summary naming the two files that agree.

    Raises:
        Skip: when no host access is configured, or the runner has no ``--sudo``.
        CheckFailed: when a file is missing, the basic-auth user is absent, or the TLS half
            differs from the release's.
    """
    if not ctx.runner.sudo:
        raise Skip(f"{PROMETHEUS_WEB_CONFIG} is readable by its holder only; pass --sudo")
    verdict = ctx.runner.run(PROMETHEUS_WEB_TLS_COMPARE).strip()
    if verdict == "same":
        return f"{PROMETHEUS_WEB_CONFIG} opens with the release's {PROMETHEUS_WEB_TLS}"
    reasons = {
        "missing": f"{PROMETHEUS_WEB_CONFIG} or {PROMETHEUS_WEB_TLS} is missing",
        "no-auth": (
            f"{PROMETHEUS_WEB_CONFIG} names no basic_auth_users, so a client leaf alone "
            "reaches Prometheus's admin API"
        ),
        "differs": (
            f"the part of {PROMETHEUS_WEB_CONFIG} before basic_auth_users is not the release's "
            f"{PROMETHEUS_WEB_TLS}; re-assemble it (monitoring/README.md, step 1)"
        ),
    }
    raise CheckFailed(reasons.get(verdict, f"the comparison answered {verdict!r}"))


def check_container_metrics(ctx: Context) -> str:
    """The container metric series the alert rules read are present and populated.

    Each series in :data:`REQUIRED_CONTAINER_SERIES` must carry at least one sample.

    Args:
        ctx: the run context.

    Returns:
        A summary naming how many required series carried samples.

    Raises:
        Skip: when no host access is configured.
        CheckFailed: when a required series is absent or empty.
    """
    missing = []
    for series in REQUIRED_CONTAINER_SERIES:
        results = _promql(ctx, f"count({series})")
        if not results:
            missing.append(series)
            continue
        try:
            value = float(results[0]["value"][1])
        except (KeyError, IndexError, ValueError):
            missing.append(series)
            continue
        if value <= 0:
            missing.append(series)
    if missing:
        raise CheckFailed(
            f"{len(missing)} of {len(REQUIRED_CONTAINER_SERIES)} required container series carry "
            f"no samples: {', '.join(missing)} - every alert reading them is silently disarmed"
        )
    return f"all {len(REQUIRED_CONTAINER_SERIES)} required container series populated"


def check_log_streams(ctx: Context) -> str:
    """Loki has ingested lines within the last five minutes.

    Args:
        ctx: the run context.

    Returns:
        A summary naming the ingestion rate observed.

    Raises:
        Skip: when no host access is configured.
        CheckFailed: when Loki has ingested nothing in the recent window.
    """
    results = _promql(ctx, "sum(rate(loki_distributor_lines_received_total[5m]))")
    if not results:
        raise CheckFailed(
            "loki_distributor_lines_received_total has no samples - either Loki is not being "
            "scraped or it has stopped receiving altogether"
        )
    rate = float(results[0]["value"][1])
    if rate <= 0:
        raise CheckFailed(
            f"Loki ingested {rate} lines/s over the last 5m - the log pipeline has stopped, and "
            "nothing downstream will say so"
        )
    return f"Loki ingesting {rate:.2f} lines/s"


def check_trace_pipeline(ctx: Context) -> str:
    """Spans reach Alloy's OTLP receiver, when the apps are configured to emit any.

    Skips unless ``MONITORING_TRACING_ENABLED=true`` in the host ``.env`` (read by one narrow
    grep). An absent span counter counts as a failure, not as "nothing yet".

    Args:
        ctx: the run context.

    Returns:
        A summary naming the spans observed.

    Raises:
        Skip: when no host access is configured, or tracing is switched off on this host.
        CheckFailed: when tracing is on and no span has reached the receiver.
    """
    raw = ctx.runner.run(
        "grep -E '^MONITORING_TRACING_ENABLED=' /etc/basetool/basetool.env 2>/dev/null || true"
    )
    if not raw.strip():
        if not ctx.runner.run("test -e /etc/basetool/basetool.env && echo yes || true").strip():
            raise Skip(
                "no /etc/basetool/basetool.env on this host yet -- it arrives with the restore, so "
                "before that there is nothing to read and nothing to conclude"
            )
        if not ctx.runner.run("test -r /etc/basetool/basetool.env && echo yes || true").strip():
            raise Skip(
                "/etc/basetool/basetool.env is not readable by this SSH account (0640 "
                "deploy:deploy) -- rerun with an account that can read it"
            )
        raise Skip(
            "the .env does not set MONITORING_TRACING_ENABLED; it defaults to false "
            "(REQ-OBS, tracing is inert by default) so there are no spans to expect"
        )
    value = raw.split("=", 1)[1].strip().strip('"').strip("'").lower()
    if value != "true":
        raise Skip(
            f"MONITORING_TRACING_ENABLED={value} on this host -- the apps emit no spans, "
            "so the pipeline has nothing to carry"
        )

    results = _promql(ctx, "sum(otelcol_receiver_accepted_spans_total)")
    if not results:
        raise CheckFailed(
            "otelcol_receiver_accepted_spans_total has no samples at all while tracing is ON - "
            "no span has ever reached Alloy's OTLP receiver. The usual cause on a Podman host is "
            "that the app containers cannot resolve `alloy`: it is a HOST service there, so the "
            "name needs AddHost=alloy:host-gateway (generate-quadlet.py's PODMAN_HOST_ALIASES). "
            "The spans are dropped in each app's own exporter, which logs nothing"
        )
    spans = float(results[0]["value"][1])
    if spans <= 0:
        raise CheckFailed(
            "Alloy's OTLP receiver has accepted 0 spans while tracing is ON - the apps are "
            "emitting nowhere and no alert covers this path"
        )
    return f"Alloy has accepted {spans:.0f} spans"


def check_rate_limit_active(ctx: Context) -> str:
    """A burst past the per-IP cap is refused with 429.

    Sends 400 requests against the REQ-SEC-023 limit (50 r/s, burst 150). Opt-in, since it is
    load against the target.

    Args:
        ctx: the run context.

    Returns:
        A summary naming how many of the burst were refused.

    Raises:
        Skip: when ``--include-load`` was not given.
        CheckFailed: when nothing was refused.
    """
    if not ctx.include_load:
        raise Skip("load checks are opt-in; pass --include-load")
    host = ctx.hosts.get("frontend") or next(iter(sorted(ctx.hosts.values())))

    def one(_i: int) -> int:
        try:
            status, _ = _https_get(
                host, "/healthz", timeout=10, headers={PROBE_HEADER: "rate-limit-probe"}
            )
            return status
        except OSError:
            return 0

    with concurrent.futures.ThreadPoolExecutor(max_workers=64) as pool:
        statuses = list(pool.map(one, range(400)))
    refused = sum(1 for s in statuses if s == 429)
    if refused == 0:
        raise CheckFailed(
            f"400 requests drew no 429 (statuses seen: {sorted(set(statuses))}) - the per-IP "
            "limiter is not in the request path, or its bucket is not keyed on this client"
        )
    return f"{refused}/400 refused with 429"


@dataclasses.dataclass(frozen=True)
class Check:
    """One registered check.

    Attributes:
        name: stable id used by ``--only`` and printed in the report.
        requirement: the requirement or decision it defends.
        needs_host: whether it requires host access.
        fn: the callable implementing it.
    """

    name: str
    requirement: str
    needs_host: bool
    fn: Callable[[Context], str]


BAKED_INTO_UNITS = {
    "BASETOOL_IMAGE_NAMESPACE": "Image=",
    "BASETOOL_VERSION": "Image=",
    "BASETOOL_KEYCLOAK_HOST_ALIAS": "AddHost=",
    "BASETOOL_KEYSTORE_HOST_PATH": "Volume=",
    "BASETOOL_BACKEND_KEYSTORE_HOST_PATH": "Volume=",
    "BASETOOL_FRONTEND_KEYSTORE_HOST_PATH": "Volume=",
    "BASETOOL_INGEST_KEYSTORE_HOST_PATH": "Volume=",
    "BASETOOL_KEYCLOAK_KEYSTORE_HOST_PATH": "Volume=",
    "BASETOOL_INTERNAL_TRUSTSTORE_HOST_PATH": "Volume=",
    "BASETOOL_TRUSTSTORE_HOST_PATH": "Volume=",
    "BASETOOL_INTERNAL_TLS_HOST_DIR": "Volume=",
    "BASETOOL_REDIS_SESSION_ACL_HOST_PATH": "Volume=",
    "BASETOOL_REDIS_SHARED_ACL_HOST_PATH": "Volume=",
}

# Variables nothing reads any more, with what took their place (ADR-0439).
RETIRED_ENV = {
    "EDGE_TRUSTED_PROXY": "the edge sees each client's own address in the host network namespace",
    "EDGE_GRAFANA_UPSTREAM_VERIFY": "the edge always verifies Grafana against the internal CA",
    "BASETOOL_UPSTREAM_CA_HOST_PATH": "the edge mounts /etc/basetool/secrets/tls/ca.crt",
    "BASETOOL_GRAFANA_UPSTREAM_CERT_HOST_PATH": "the edge verifies Grafana against the internal CA",
}


def _quadlet_sources_cmd(*patterns: str) -> str:
    """Build a host command that prints every Quadlet source matching the patterns.

    Args:
        patterns: file globs relative to each of :data:`QUADLET_SOURCE_DIRS`, e.g. ``*.network``.

    Returns:
        A ``cat`` command line that prints nothing, rather than failing, when no file matches.
    """
    paths = " ".join(
        f"{directory}/{pattern}" for directory in QUADLET_SOURCE_DIRS for pattern in patterns
    )
    return f"cat {paths} 2>/dev/null || true"


def _pasta_alias_addresses(units: str) -> set[ipaddress._BaseAddress]:
    """Collect the ``AddHost=`` targets that only pasta's guest-address mapping makes reachable.

    ``host-gateway`` stands for :data:`PASTA_HOST_GATEWAY`. A link-local or IPv6 unique-local
    target outside every ``Subnet=`` of the network units exists for a container only through such
    a mapping; any other target is routed normally and is left out.

    Args:
        units: the concatenated ``.container``, drop-in and ``.network`` sources.

    Returns:
        The addresses the running pasta has to map.

    Raises:
        CheckFailed: when a ``Subnet=`` line does not parse.
    """
    subnets: list[ipaddress._BaseNetwork] = []
    targets: list[str] = []
    for line in units.splitlines():
        key, _, value = line.strip().partition("=")
        if key == "Subnet":
            try:
                subnets.append(ipaddress.ip_network(value.strip(), strict=False))
            except ValueError as exc:
                raise CheckFailed(
                    f"a network unit carries an unreadable Subnet={value.strip()}"
                ) from exc
        elif key == "AddHost" and ":" in value:
            targets.append(value.split(":", 1)[1].strip())

    needed: set[ipaddress._BaseAddress] = set()
    for target in targets:
        if target == "host-gateway":
            needed.add(PASTA_HOST_GATEWAY)
            continue
        address = _parse_address(target)
        if address is None:
            continue
        local_only = address.is_link_local or address in UNIQUE_LOCAL_V6
        if local_only and not any(
            address in net for net in subnets if net.version == address.version
        ):
            needed.add(address)
    return needed


def _pasta_effective_maps(args: list[str]) -> set[ipaddress._BaseAddress]:
    """Return the guest addresses one pasta command line actually maps to the host.

    pasta keeps one ``--map-guest-addr`` per IP version, the last one given, and redirects it to
    the address ``-a``/``--address`` assigns for that version when one is given, the host's own
    address only otherwise (pasta(1)). Podman 6 assigns ``fc00::3`` to the rootless netns, so an
    IPv6 mapping there reaches no host service.

    Args:
        args: the whitespace-split command line of one pasta process.

    Returns:
        The mapped addresses that lead to the host.
    """
    last: dict[int, ipaddress._BaseAddress] = {}
    assigned: set[int] = set()
    for flag, value in zip(args, args[1:]):
        address = _parse_address(value)
        if address is None:
            continue
        if flag == "--map-guest-addr":
            last[address.version] = address
        elif flag in ("-a", "--address"):
            assigned.add(address.version)
    return {address for version, address in last.items() if version not in assigned}


def check_pasta_maps_host_aliases(ctx: Context) -> str:
    """Every host alias in the Quadlet sources must be an address pasta maps to the host.

    The mapping comes from the service user's ``containers.conf.d`` drop-in (ADR-0196). The check
    reads the arguments of the running pasta and applies pasta's own rules to them, so a setting
    that is on disk but not in force, overridden by a later argument or redirected by ``-a`` fails.

    Args:
        ctx: the run context.

    Returns:
        A summary naming the alias addresses pasta maps.

    Raises:
        Skip: when no host access is configured, no unit aliases a name to such an address, or no
            pasta process runs.
        CheckFailed: when the running pasta does not map an alias address.
    """
    needed = _pasta_alias_addresses(
        ctx.runner.run(_quadlet_sources_cmd("*.container", "*.container.d/*.conf", "*.network"))
    )
    if not needed:
        raise Skip("no Quadlet unit aliases a name to host-gateway or a host-mapped address")

    pasta = ctx.runner.run(
        r"ps -eo args= | grep -E '(^|/)pasta(\.avx2)? ' || true", privileged=False
    )
    if not pasta.strip():
        raise Skip("no pasta process runs, so no rootless container network is up to read")

    mapped: set[ipaddress._BaseAddress] = set()
    for line in pasta.splitlines():
        mapped |= _pasta_effective_maps(line.split())

    missing = sorted(str(address) for address in needed - mapped)
    if missing:
        raise CheckFailed(
            f"pasta maps {', '.join(sorted(str(a) for a in mapped)) or 'nothing'} to the host, but "
            f"the units alias names to {', '.join(missing)}: those names are unreachable from "
            "every container. Under Podman 6 an IPv6 alias has to be the host's own public "
            "address (ADR-0196 Amendment 3); otherwise check the service user's "
            "containers.conf.d drop-in, then restart the rootless network."
        )
    return f"pasta maps every host-alias address ({', '.join(sorted(str(a) for a in needed))})"


def check_env_reaches_the_units(ctx: Context) -> str:
    """A value set in the host `.env` must actually be in the units, or be absent from both.

    Quadlet does not interpolate the ``.env``, so each :data:`BAKED_INTO_UNITS` value set there
    must appear in a unit or a systemd drop-in, and no :data:`RETIRED_ENV` variable may be set.

    Args:
        ctx: the run context.

    Returns:
        A summary naming each variable and where its effective value came from.

    Raises:
        Skip: when no host access is configured, or the host carries no `.env`.
        CheckFailed: when the `.env` sets a value that neither the unit nor a drop-in carries, or
            a variable nothing reads any more.
    """
    wanted = "|".join(sorted(BAKED_INTO_UNITS.keys() | RETIRED_ENV.keys()))
    env_raw = ctx.runner.run(
        f"grep -E '^({wanted})=' /etc/basetool/basetool.env 2>/dev/null || true"
    )
    if not env_raw.strip():
        if not ctx.runner.run("test -f /etc/basetool/basetool.env && echo yes || true").strip():
            raise Skip("no /etc/basetool/basetool.env on this host")
        if not ctx.runner.run("test -r /etc/basetool/basetool.env && echo yes || true").strip():
            raise Skip(
                "/etc/basetool/basetool.env is not readable by this SSH account (it is 0640 "
                "deploy:deploy) -- rerun with an account that can read it, or this check "
                "says nothing"
            )
        raise Skip("the .env on this host sets none of the variables the units bake in")

    env = {}
    for line in env_raw.splitlines():
        line = line.strip()
        if line and not line.startswith("#") and "=" in line:
            key, value = line.split("=", 1)
            env[key.strip()] = value.strip()

    units = ctx.runner.run(_quadlet_sources_cmd("*.container", "*.container.d/*.conf"))
    if not units.strip():
        raise Skip("no Quadlet units found under /etc/containers/systemd or any home directory")

    problems = [
        f"{var} is set in .env but nothing reads it any more: {successor} (ADR-0439). Remove "
        f"the line."
        for var, successor in sorted(RETIRED_ENV.items())
        if var in env
    ]
    good = []
    for var, directive in sorted(BAKED_INTO_UNITS.items()):
        value = env.get(var, "")
        if not value:
            continue
        if value in units:
            good.append(f"{var} ({directive})")
        else:
            problems.append(
                f"{var}={value} is set in .env but appears in no unit or drop-in. Quadlet does not "
                f"interpolate, so the units carry the generator's baked default in {directive} and "
                f"this line has no effect. Add a drop-in under "
                f"~/.config/containers/systemd/<service>.container.d/ or remove the line."
            )

    if problems:
        raise CheckFailed("; ".join(problems))
    if not good:
        return "no per-host override is set, so the units' baked defaults are uncontested"
    return f"{len(good)} override(s) reach the units: {', '.join(good)}"


def _nft_rules(objects: Sequence[dict], chain: str) -> list[list[dict]]:
    """The statements of each rule of one chain of ``nft --json`` output, in rule order.

    Args:
        objects: the ``nftables`` array.
        chain: the chain's name.

    Returns:
        One statement list per rule.
    """
    return [
        item["rule"].get("expr", [])
        for item in objects
        if isinstance(item.get("rule"), dict) and item["rule"].get("chain") == chain
    ]


def _nft_equalities(statements: Sequence[dict]) -> list[tuple[object, object]]:
    """The ``(left, right)`` of every ``==`` match of one rule.

    Args:
        statements: the rule's statements.

    Returns:
        The pairs, in statement order.
    """
    return [
        (statement["match"].get("left"), statement["match"].get("right"))
        for statement in statements
        if isinstance(statement.get("match"), dict) and statement["match"].get("op") == "=="
    ]


def _accepts_replies_only(statements: Sequence[dict]) -> bool:
    """Whether one rule matches only conntrack states that belong to an existing connection.

    Args:
        statements: the rule's statements.

    Returns:
        True when the rule carries a positive ``ct state`` match on ``established`` and/or
        ``related`` alone, so it cannot admit a new connection.
    """
    for statement in statements:
        match = statement.get("match")
        if not isinstance(match, dict) or match.get("left") != {"ct": {"key": "state"}}:
            continue
        right = match.get("right")
        states = set(right) if isinstance(right, list) else {right}
        return match.get("op") in {"==", "in"} and states <= REPLY_STATES
    return False


def nft_redirects(objects: Sequence[dict], chain: str) -> set[tuple[str, int, int]]:
    """Every port redirect one chain makes.

    Args:
        objects: the ``nftables`` array.
        chain: the chain's name.

    Returns:
        ``(protocol, matched destination port, redirect target port)`` per redirecting rule.
    """
    found: set[tuple[str, int, int]] = set()
    for statements in _nft_rules(objects, chain):
        target = next(
            (s["redirect"].get("port") for s in statements if isinstance(s.get("redirect"), dict)),
            None,
        )
        for left, right in _nft_equalities(statements):
            payload = left.get("payload", {}) if isinstance(left, dict) else {}
            if (
                payload.get("field") == "dport"
                and isinstance(right, int)
                and isinstance(target, int)
            ):
                found.add((str(payload.get("protocol")), right, target))
    return found


def nft_egress_uids(objects: Sequence[dict]) -> set[int]:
    """The socket owners the egress chain sends through ``edge_only``.

    Args:
        objects: the ``nftables`` array.

    Returns:
        Each host uid a ``meta skuid`` match jumps to ``edge_only`` for.
    """
    uids: set[int] = set()
    for statements in _nft_rules(objects, "edge_egress"):
        if not any(s.get("jump", {}).get("target") == "edge_only" for s in statements):
            continue
        uids.update(
            right
            for left, right in _nft_equalities(statements)
            if left == {"meta": {"key": "skuid"}} and isinstance(right, int)
        )
    return uids


def nft_egress_allowances(objects: Sequence[dict]) -> tuple[set[int], int]:
    """What ``edge_only`` accepts besides replies to connections it already has.

    Args:
        objects: the ``nftables`` array.

    Returns:
        The loopback TCP ports it accepts new connections to, and how many other accepting rules
        it holds.
    """
    ports: set[int] = set()
    others = 0
    loopback = [
        ({"meta": {"key": "oifname"}}, "lo"),
        ({"payload": {"protocol": "ip", "field": "daddr"}}, "127.0.0.1"),
    ]
    for statements in _nft_rules(objects, "edge_only"):
        if not any("accept" in statement for statement in statements):
            continue
        if _accepts_replies_only(statements):
            continue
        equalities = _nft_equalities(statements)
        if not all(pair in equalities for pair in loopback):
            others += 1
            continue
        for left, right in equalities:
            if left == {"payload": {"protocol": "tcp", "field": "dport"}}:
                values = right.get("set", []) if isinstance(right, dict) else [right]
                ports.update(value for value in values if isinstance(value, int))
    return ports, others


def nft_ends_in_counted_reject(objects: Sequence[dict]) -> bool:
    """Whether ``edge_only`` ends in the reject its refused-packet counter counts.

    Args:
        objects: the ``nftables`` array.

    Returns:
        True when the chain's last rule both counts into ``edge_egress_refused`` and rejects.
    """
    rules = _nft_rules(objects, "edge_only")
    if not rules:
        return False
    last = rules[-1]
    return any(s.get("counter") == "edge_egress_refused" for s in last) and any(
        "reject" in s for s in last
    )


def _redirect_text(redirects: Iterable[tuple[str, int, int]]) -> str:
    """Spell redirects the way the ADR does.

    Args:
        redirects: ``(protocol, public port, edge port)`` triples.

    Returns:
        ``80/tcp -> 8080, ...`` in a stable order.
    """
    return ", ".join(f"{public}/{proto} -> {edge}" for proto, public, edge in sorted(redirects))


def edge_firewall_problems(objects: Sequence[dict], edge_uids: set[int]) -> list[str]:
    """Compare the loaded ``inet basetool_edge`` table with what ADR-0439 requires.

    Args:
        objects: the table's ``nftables`` array.
        edge_uids: the host uids the edge's processes run as.

    Returns:
        One sentence per difference, empty when the table is as required.
    """
    problems = []
    for chain in EDGE_REDIRECT_CHAINS:
        found = nft_redirects(objects, chain)
        if found != EDGE_REDIRECTS:
            problems.append(
                f"{chain} redirects {_redirect_text(found) or 'nothing'}, "
                f"not {_redirect_text(EDGE_REDIRECTS)}"
            )
    limited = nft_egress_uids(objects)
    if not edge_uids:
        problems.append("no edge process runs, so the egress limit cannot be matched to one")
    elif limited != edge_uids:
        problems.append(
            f"edge_egress limits the sockets of uid {sorted(limited) or 'none'}, but the edge "
            f"runs as host uid {sorted(edge_uids)}"
        )
    ports, others = nft_egress_allowances(objects)
    wanted = {EDGE_HEALTH_PORT, *EDGE_UPSTREAMS.values()}
    if ports != wanted:
        problems.append(
            f"edge_only admits loopback ports {sorted(ports) or 'none'}, not {sorted(wanted)}"
        )
    if others:
        problems.append(f"edge_only holds {others} further accepting rule(s)")
    if not nft_ends_in_counted_reject(objects):
        problems.append(
            "edge_only does not end in its counted reject, so a refused connection falls through "
            "to the output policy's accept"
        )
    return problems


def _edge_host_uids(ctx: Context) -> set[int]:
    """Read the host uids the edge container's processes run as.

    Args:
        ctx: the run context.

    Returns:
        The uids, empty when the edge runs no process.
    """
    out = ctx.runner.run(f"{ctx.runner.container_cli} top edge huser 2>/dev/null || true")
    return {int(line.strip()) for line in out.splitlines()[1:] if line.strip().isdigit()}


def check_edge_firewall(ctx: Context) -> str:
    """The kernel redirects 80 and 443 to the edge and holds the edge to its upstreams.

    Reads the ``inet basetool_edge`` table (ADR-0439, REQ-SEC-093) and firewalld's input chain,
    which must admit the redirected traffic ahead of its zones.

    Args:
        ctx: the run context.

    Returns:
        A summary naming the redirects and the limited uid.

    Raises:
        Skip: when no host access is configured, or the runner has no ``--sudo``.
        CheckFailed: when the table is missing or differs, or firewalld would drop the redirect.
    """
    if not ctx.runner.sudo:
        raise Skip("nft lists the ruleset to root only; pass --sudo")
    raw = ctx.runner.run(EDGE_TABLE_LIST).strip()
    if raw == "MISSING":
        raise CheckFailed(
            "the kernel holds no inet basetool_edge table: 80 and 443 reach nothing and the edge's "
            "egress is unlimited. Start basetool-edge-firewall.service (role tag edge)."
        )
    try:
        objects = json.loads(raw)["nftables"]
    except (ValueError, KeyError, TypeError) as exc:
        raise CheckFailed("nft printed no JSON for inet basetool_edge") from exc
    edge_uids = _edge_host_uids(ctx)
    problems = edge_firewall_problems(objects, edge_uids)
    if "ct status dnat accept" not in ctx.runner.run(FIREWALLD_INPUT_LIST):
        problems.append(
            "firewalld's filter_INPUT does not accept redirected traffic ahead of its zones, so "
            "it refuses 80 and 443 (StrictForwardPorts must stay off)"
        )
    if problems:
        raise CheckFailed("; ".join(problems))
    return (
        f"{_redirect_text(EDGE_REDIRECTS)} in both directions; uid {min(edge_uids)} may "
        f"reach loopback {sorted({EDGE_HEALTH_PORT, *EDGE_UPSTREAMS.values()})} only"
    )


def published_mappings(ps_output: str) -> dict[str, list[tuple[str, int]]]:
    """Parse ``podman ps --format '{{.Names}}|{{.Ports}}'`` into each container's host bindings.

    Args:
        ps_output: one ``name|ports`` line per container.

    Returns:
        ``(host address, host port)`` per published mapping, keyed by container; a port that is
        only exposed binds nothing on the host and is left out.
    """
    mappings: dict[str, list[tuple[str, int]]] = {}
    for line in ps_output.splitlines():
        if "|" not in line:
            continue
        name, ports = line.split("|", 1)
        bound = mappings.setdefault(name.strip(), [])
        for entry in ports.split(","):
            match = PUBLISHED_MAPPING.match(entry.strip())
            if match:
                bound.append((match["host"], int(match["port"])))
    return mappings


def check_edge_host_network(ctx: Context) -> str:
    """The edge serves from the host's network namespace and every other port stays on loopback.

    Under ADR-0439 the edge binds the host's addresses itself, so it sees each client's own
    address, and reaches its upstreams on the loopback ports they publish.

    Args:
        ctx: the run context.

    Returns:
        A summary naming the upstream publishes.

    Raises:
        Skip: when no host access is configured.
        CheckFailed: when the edge is not on the host network, an upstream does not publish its
            loopback port, or any container publishes on a routable address.
    """
    cli = ctx.runner.container_cli
    mode = ctx.runner.run(
        f"{cli} inspect edge --format '{{{{.HostConfig.NetworkMode}}}}' 2>/dev/null || echo absent"
    ).strip()
    mappings = published_mappings(
        ctx.runner.run(f'{cli} ps --format "{{{{.Names}}}}|{{{{.Ports}}}}"')
    )
    problems = []
    if mode != "host":
        problems.append(f"the edge runs in network mode {mode!r}, not in the host's namespace")
    for name, port in EDGE_UPSTREAMS.items():
        if ("127.0.0.1", port) not in mappings.get(name, []):
            problems.append(f"{name} does not publish 127.0.0.1:{port}, where the edge reaches it")
    for name, bound in sorted(mappings.items()):
        routable = sorted(f"{host}:{port}" for host, port in bound if host not in LOOPBACK_HOSTS)
        if routable:
            problems.append(f"{name} publishes on a routable address: {', '.join(routable)}")
    if problems:
        raise CheckFailed("; ".join(problems))
    return (
        "the edge serves from the host network; "
        + ", ".join(f"{name} on 127.0.0.1:{port}" for name, port in EDGE_UPSTREAMS.items())
        + "; nothing else publishes off loopback"
    )


def check_fail2ban_bans_through_nftables(ctx: Context) -> str:
    """fail2ban bans in its own nftables table, ahead of firewalld's zones.

    firewalld admits the redirected 80 and 443 before its zones, so a firewalld rich rule would not
    keep a banned source from the edge (REQ-OPS-053).

    Args:
        ctx: the run context.

    Returns:
        A summary naming the two actions.

    Raises:
        Skip: when no host access is configured.
        CheckFailed: when the jail names another action or the firewalld actions are installed.
    """
    jail = ctx.runner.run(f"cat {FAIL2BAN_JAIL} 2>/dev/null || true", privileged=False)
    seen = {}
    section = ""
    for raw in jail.splitlines():
        line = raw.strip()
        if line.startswith("[") and line.endswith("]"):
            section = line[1:-1]
            continue
        key, sep, value = line.partition("=")
        if section == "DEFAULT" and sep and key.strip() in FAIL2BAN_ACTIONS:
            seen[key.strip()] = value.strip()
    problems = [
        f"{key} is {seen.get(key, 'unset')!r}, not {wanted!r}"
        for key, wanted in FAIL2BAN_ACTIONS.items()
        if seen.get(key) != wanted
    ]
    installed = ctx.runner.run(
        "rpm -q fail2ban-firewalld >/dev/null 2>&1 && echo installed || echo absent",
        privileged=False,
    ).strip()
    if installed != "absent":
        problems.append("fail2ban-firewalld is installed and sets firewalld actions in jail.d")
    if problems:
        raise CheckFailed("; ".join(problems))
    return f"{FAIL2BAN_JAIL} bans through {' and '.join(FAIL2BAN_ACTIONS.values())}"


HOST_EXPORTERS = {
    "node-exporter": "node_exporter_build_info",
    "alloy": "alloy_build_info",
}

# podman's short image id, the form the exporter's ``id`` label carries.
PODMAN_SHORT_ID_LENGTH = 12

COMPOSE_MONITORING = os.path.join(
    os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "docker-compose.monitoring.yml"
)


def _compose_pinned_version(service: str, path: str = COMPOSE_MONITORING) -> str | None:
    """Read the version tag of one compose service's image, without a YAML parser.

    The ``image:`` line is found textually inside the service's two-space-indented block.

    Args:
        service: the compose service name.
        path: the compose file.

    Returns:
        The tag with any leading ``v`` removed (``1.12.1``), or ``None`` when the service or its
        image line cannot be found.
    """
    try:
        with open(path, encoding="utf-8") as handle:
            lines = handle.read().splitlines()
    except OSError:
        return None
    inside = False
    for line in lines:
        if line.startswith(f"  {service}:"):
            inside = True
            continue
        if inside and line.startswith("  ") and not line.startswith("   ") and line.strip():
            break
        if inside:
            match = re.match(r"\s+image:\s*\S+?:v?([0-9][^@\s]*)", line)
            if match:
                return match.group(1)
    return None


def check_host_exporter_versions(ctx: Context) -> str:
    """The host-native node_exporter and Alloy run the versions the compose file pins.

    Both are host packages; ``docker-compose.monitoring.yml`` is the one place their version is
    chosen. Each serves its metrics only to Prometheus's client certificate (REQ-SEC-093), so the
    build info is read from Prometheus.

    Args:
        ctx: the run context.

    Returns:
        A summary naming each component and the version it runs.

    Raises:
        Skip: when no host access is configured.
        CheckFailed: when a component's version differs from the pin, or cannot be read at all.
    """
    problems, good = [], []
    for service, metric in sorted(HOST_EXPORTERS.items()):
        pinned = _compose_pinned_version(service)
        if not pinned:
            problems.append(f"{service}: no image pin found in docker-compose.monitoring.yml")
            continue
        running = sorted(
            {
                str(sample.get("metric", {}).get("version", "")).removeprefix("v")
                for sample in _promql(ctx, metric)
            }
            - {""}
        )
        if not running:
            problems.append(
                f"{service}: Prometheus holds no {metric} -- the component is down, not scraped or "
                "not exporting its build info, so its version says nothing"
            )
        elif running != [pinned]:
            problems.append(
                f"{service} runs {', '.join(running)}, the compose pin is {pinned} -- update the "
                "host package (a tested maintenance) or the pin, so the configuration the release "
                "ships matches the process that reads it"
            )
        else:
            good.append(f"{service}={pinned}")
    if problems:
        raise CheckFailed("; ".join(problems))
    return "host packages match the compose pins: " + ", ".join(good)


def check_podman_exporter_images_current(ctx: Context) -> str:
    """Every image a running container uses is in the podman exporter's image series.

    The exporter re-reads the image list on each podman image event (ADR-0403). An exporter that
    cannot read the service user's event log keeps the list it read at start, so the images a
    deploy pulled never appear in it. The exporter serves only Prometheus's client certificate
    (REQ-SEC-093), so its image series are read from Prometheus.

    Args:
        ctx: the run context.

    Returns:
        A summary naming how many images in use the exporter reports.

    Raises:
        Skip: when no host access is configured or no container runs.
        CheckFailed: when the exporter reports no images, or misses an image in use.
    """
    listing = ctx.runner.run(f"{ctx.runner.container_cli} ps --format '{{{{.ImageID}}}}'")
    in_use = {
        line.strip()[:PODMAN_SHORT_ID_LENGTH] for line in listing.splitlines() if line.strip()
    }
    if not in_use:
        raise Skip("no container runs, so no image is in use")

    exported = {
        str(sample.get("metric", {}).get("id", ""))[:PODMAN_SHORT_ID_LENGTH]
        for sample in _promql(ctx, "podman_image_info")
    } - {""}
    if not exported:
        raise CheckFailed(
            "Prometheus holds no podman_image_info series -- the podman exporter is down, not "
            "scraped or reports no images, so its image list says nothing"
        )

    missing = sorted(in_use - exported)
    if missing:
        raise CheckFailed(
            f"{len(missing)} of {len(in_use)} image(s) in use are not in the exporter's image "
            f"list: {', '.join(missing)} -- it is not following podman's image events. The "
            "service user's `podman info --format '{{.Host.EventLogger}}'` must say file; then "
            "restart prometheus-podman-exporter.service (ADR-0403)"
        )
    return f"the exporter reports all {len(in_use)} image(s) in use"


UPDATE_EXCLUDED_RUNTIME = (
    "podman",
    "podman-*",
    "crun",
    "conmon",
    "netavark",
    "aardvark-dns",
    "containers-common",
    "containers-common-*",
    "passt",
    "passt-*",
    "skopeo",
)


def check_security_updates_enabled(ctx: Context) -> str:
    """The host applies security updates unattended, and only security updates.

    Checks both the ``dnf-automatic.timer`` state and ``/etc/dnf/automatic.conf``.

    Args:
        ctx: the run context.

    Returns:
        A summary of the timer state and the configuration it found.

    Raises:
        Skip: when no host access is configured.
        CheckFailed: when the timer is not enabled and active, when the configuration does not say
            ``upgrade_type = security`` and ``apply_updates = yes``, or when a name of
            ``UPDATE_EXCLUDED_RUNTIME`` is missing from its ``exclude`` (REQ-OPS-032).
    """
    enabled = ctx.runner.run("systemctl is-enabled dnf-automatic.timer 2>/dev/null || true").strip()
    active = ctx.runner.run("systemctl is-active dnf-automatic.timer 2>/dev/null || true").strip()
    conf = ctx.runner.run(
        "grep -E '^[[:space:]]*(upgrade_type|apply_updates|exclude)[[:space:]]*=' "
        "/etc/dnf/automatic.conf 2>/dev/null || true"
    )
    settings: dict[str, str] = {}
    for line in conf.splitlines():
        if "=" in line:
            key, value = line.split("=", 1)
            settings[key.strip()] = value.strip()

    problems = []
    if enabled != "enabled" or active != "active":
        problems.append(
            f"dnf-automatic.timer is {enabled or 'absent'}/{active or 'unknown'}, expected "
            "enabled/active -- the host receives no security updates"
        )
    if settings.get("upgrade_type") != "security":
        problems.append(
            f"upgrade_type is {settings.get('upgrade_type') or 'unset'}, expected security -- "
            "unattended feature updates are not what REQ-OPS-032 allows"
        )
    if settings.get("apply_updates") not in ("yes", "true", "1"):
        problems.append(
            f"apply_updates is {settings.get('apply_updates') or 'unset'} -- updates would be "
            "downloaded and never installed"
        )
    excluded = set(settings.get("exclude", "").split())
    missing = [name for name in UPDATE_EXCLUDED_RUNTIME if name not in excluded]
    if missing:
        problems.append(
            f"the container runtime is not excluded ({', '.join(missing)}) -- podman and its "
            "companions must move on a tested maintenance, not unattended"
        )
    if problems:
        raise CheckFailed("; ".join(problems))
    return f"dnf-automatic.timer {enabled}/{active}, security-only, runtime excluded"


# Runs on the host as the login account. Sets releasever, releasever_major and releasever_minor the
# way dnf's own CLI does (dnf/cli/cli.py, _read_conf_file), so the repositories print resolved.
EPEL_PROBE = """
import platform
import dnf
import dnf.rpm

base = dnf.Base()
conf = base.conf
releasever, major, minor = dnf.rpm.detect_releasevers(conf.installroot)
conf.releasever = releasever
if major is not None:
    conf.releasever_major = major
if minor is not None:
    conf.releasever_minor = minor
conf.substitutions.update_from_etc(conf.installroot, tuple(conf.varsdir))
base.read_all_repos()
print("VERSION_ID\\t" + platform.freedesktop_os_release().get("VERSION_ID", ""))
for repo in base.repos.values():
    urls = [repo.metalink or "", repo.mirrorlist or ""] + list(repo.baseurl)
    print("\\t".join(["REPO", repo.id, str(int(repo.enabled))] + urls))
base.fill_sack(load_system_repo=True, load_available_repos=False)
for pkg in base.sack.query().installed():
    print("\\t".join(["PKG", str(pkg), base.history.repo(pkg) or ""]))
"""

EPEL_DIST_TAG = re.compile(r"\.el(\d+)_(\d+)(?:\.|$)")


def _epel_branch(url: str) -> str | None:
    """Name the EPEL branch one repository URL points at.

    A metalink or mirrorlist names it in its ``repo`` parameter (``epel-10.3``, ``epel-z-10.3``,
    ``epel-10s``), a base URL in the path segment after ``/epel/``.

    Args:
        url: a metalink, mirrorlist or base URL with dnf's variables already resolved.

    Returns:
        The branch (``10.3``, ``10s``, ``10``), or ``None`` for a URL that is not EPEL's.
    """
    repo = urllib.parse.parse_qs(urllib.parse.urlsplit(url).query).get("repo", [""])[0]
    if repo.startswith("epel"):
        return repo.rsplit("-", 1)[-1]
    match = re.search(r"/epel/([^/]+)/", url)
    return match.group(1) if match else None


def check_epel_branch(ctx: Context) -> str:
    """EPEL resolves to the host's own minor release, and nothing from a later one is installed.

    Asks the host's dnf for its repositories with the variables resolved and compares every enabled
    EPEL repository's branch with ``VERSION_ID``; then reads the dist tag of every installed package
    dnf took from an EPEL repository. Runs without root; dnf reuses, or on a first run creates,
    the login account's own cache directory under ``/var/tmp``.

    Args:
        ctx: the run context.

    Returns:
        A summary naming the branch and the repositories that resolve to it.

    Raises:
        Skip: when no host access is configured.
        CheckFailed: when the release names no minor, no EPEL repository is enabled, one resolves to
            another branch, or a package from a later minor's branch is installed (REQ-OPS-062).
    """
    out = ctx.runner.run(f"python3 -c {shlex.quote(EPEL_PROBE)}", privileged=False)
    version, resolved, from_epel = "", [], []
    for line in out.splitlines():
        fields = line.split("\t")
        if fields[0] == "VERSION_ID" and len(fields) == 2:
            version = fields[1].strip()
        elif fields[0] == "REPO" and len(fields) >= 3 and fields[2] == "1":
            branches = {b for b in map(_epel_branch, fields[3:]) if b}
            resolved += [(fields[1], branch) for branch in sorted(branches)]
        elif fields[0] == "PKG" and len(fields) == 3 and fields[2].startswith("epel"):
            from_epel.append(fields[1])

    host = re.fullmatch(r"(\d+)\.(\d+)", version)
    if not host:
        raise CheckFailed(
            f"the host reports release {version or 'nothing'!r}, which names no minor -- EPEL "
            "keeps a branch per minor, so there is no branch to fix it to"
        )
    if not resolved:
        raise CheckFailed(
            "no enabled EPEL repository -- node_exporter, the podman exporter, fail2ban, restic "
            "and rclone come from EPEL and have no update source; run the role with --tags epel"
        )

    major, minor = int(host.group(1)), int(host.group(2))
    wrong = [
        f"{repo_id} resolves to EPEL {branch}, the host is {version}"
        for repo_id, branch in resolved
        if branch != version
    ]
    ahead = sorted(
        nevra
        for nevra in from_epel
        if (tag := EPEL_DIST_TAG.search(nevra))
        and int(tag.group(1)) == major
        and int(tag.group(2)) > minor
    )
    problems = []
    if wrong:
        problems.append(
            "; ".join(wrong) + " -- a build for another minor either fails to resolve against this "
            "host's libraries or installs one nobody tested here; the role writes epel.repo for "
            "the host's own minor (--tags epel)"
        )
    if ahead:
        problems.append(
            f"installed from a later EPEL branch than {version}: {', '.join(ahead)} -- "
            "`dnf distro-sync <name>` returns each to this branch's build"
        )
    if problems:
        raise CheckFailed("; ".join(problems))
    repos = ", ".join(sorted({repo_id for repo_id, _ in resolved}))
    return (
        f"EPEL resolves to {version}, the host's own minor ({repos}); nothing from a later branch"
    )


def check_ssh_root_login_refused(ctx: Context) -> str:
    """sshd refuses root, admits only the named admin account, and only by key.

    Reads the effective configuration with ``sshd -T`` for a root connection, through the admin
    account's password-free grant when the run is not already root.

    Args:
        ctx: the run context.

    Returns:
        The effective ``permitrootlogin``, ``allowusers`` and ``passwordauthentication``.

    Raises:
        Skip: when no host access is configured.
        CheckFailed: when root may log in, password authentication is on, or no ``AllowUsers``
            restricts the logins (REQ-OPS-052).
    """
    out = ctx.runner.run(
        "c='/usr/sbin/sshd -T -C user=root,host=conformance,addr=192.0.2.1'; "
        'if [ "$(id -u)" -eq 0 ]; then $c; else sudo -n $c; fi'
    )
    settings: dict[str, str] = {}
    for line in out.splitlines():
        key, _, value = line.partition(" ")
        settings.setdefault(key.lower(), value.strip())

    problems = []
    if settings.get("permitrootlogin") != "no":
        problems.append(
            f"permitrootlogin is {settings.get('permitrootlogin') or 'unset'}, expected no"
        )
    if settings.get("passwordauthentication") != "no":
        problems.append("passwordauthentication is not no")
    if not settings.get("allowusers"):
        problems.append("no AllowUsers -- every account with a shell and a key may log in")
    if problems:
        raise CheckFailed("; ".join(problems))
    return f"permitrootlogin no, allowusers {settings['allowusers']}, passwordauthentication no"


NETWORK_SYSCTLS = {
    "net.ipv4.conf.all.accept_redirects": "0",
    "net.ipv4.conf.all.secure_redirects": "0",
    "net.ipv4.conf.all.send_redirects": "0",
    "net.ipv6.conf.all.accept_redirects": "0",
    "net.ipv4.conf.all.rp_filter": "1",
    "net.ipv4.conf.all.log_martians": "1",
}
NETWORK_INTERFACE_SYSCTLS = (
    "net.ipv4.conf.{iface}.accept_redirects",
    "net.ipv4.conf.{iface}.secure_redirects",
    "net.ipv4.conf.{iface}.send_redirects",
    "net.ipv6.conf.{iface}.accept_redirects",
)


def check_network_sysctls(ctx: Context) -> str:
    """The host's kernel refuses ICMP redirects, sends none, and filters spoofed sources.

    Reads the running values without root. For each physical interface (``eth*``/``en*``) the
    per-interface redirect switches are read too, because with forwarding off the kernel honours a
    redirect when either ``all`` or the interface allows it.

    Args:
        ctx: the run context.

    Returns:
        How many values were read and found as required.

    Raises:
        Skip: when no host access is configured.
        CheckFailed: when any value differs (REQ-OPS-053).
    """
    out = ctx.runner.run(
        "for i in $(ls /sys/class/net | grep -E '^(eth|en)[0-9a-z]+$'); do echo \"IFACE $i\"; done; "
        f"sysctl {' '.join(NETWORK_SYSCTLS)} 2>&1; "
        "for i in $(ls /sys/class/net | grep -E '^(eth|en)[0-9a-z]+$'); do "
        "sysctl "
        + " ".join(k.replace("{iface}", "$i") for k in NETWORK_INTERFACE_SYSCTLS)
        + " 2>&1; done",
        privileged=False,
    )
    wanted = dict(NETWORK_SYSCTLS)
    seen: dict[str, str] = {}
    for line in out.splitlines():
        if line.startswith("IFACE "):
            iface = line.split(None, 1)[1].strip()
            for key in NETWORK_INTERFACE_SYSCTLS:
                wanted[key.replace("{iface}", iface)] = "0"
        elif " = " in line:
            key, _, value = line.partition(" = ")
            seen[key.strip()] = value.strip()

    problems = [
        f"{key} is {seen.get(key, 'unreadable')}, expected {value}"
        for key, value in wanted.items()
        if seen.get(key) != value
    ]
    if problems:
        raise CheckFailed("; ".join(problems))
    return f"all {len(wanted)} redirect and source-filter values as required"


CHECKS: tuple[Check, ...] = (
    Check("vhost-reachable", "REQ-OPS-014", False, check_vhost_reachable),
    Check("certificate-valid", "REQ-OPS-026", False, check_certificate_valid),
    Check("certificate-shared", "REQ-OPS-026 / ADR-0162", True, check_certificate_shared),
    Check("http-redirects", "REQ-SEC-023", False, check_http_redirects),
    Check("ipv6-reachable", "ADR-0112", False, check_ipv6_reachable),
    Check("client-address-visible", "REQ-SEC-023 / ADR-0112", True, check_client_address_visible),
    Check("containers-running", "REQ-OPS-003", True, check_containers_running),
    Check("redis-requires-auth", "REQ-SEC-023 / ADR-0088", True, check_redis_requires_auth),
    Check("redis-default-user-off", "REQ-SEC-068 / ADR-0207", True, check_redis_default_user_off),
    Check("redis-session-isolated", "REQ-SEC-089 / ADR-0388", True, check_redis_session_isolated),
    Check(
        "database-logins-unprivileged",
        "REQ-DATA-050 / ADR-0428",
        True,
        check_database_logins_unprivileged,
    ),
    Check("scrape-targets-up", "REQ-OBS-005", True, check_scrape_targets_up),
    Check("container-metrics", "REQ-OBS-006", True, check_container_metrics),
    Check("log-streams", "REQ-OBS-005", True, check_log_streams),
    Check("trace-pipeline", "REQ-OBS-009 / REQ-OBS-019", True, check_trace_pipeline),
    Check("rate-limit-active", "REQ-SEC-023", False, check_rate_limit_active),
    Check("edge-host-network", "REQ-SEC-093 / ADR-0439", True, check_edge_host_network),
    Check("edge-firewall", "REQ-SEC-093 / ADR-0439", True, check_edge_firewall),
    Check(
        "fail2ban-bans-through-nftables",
        "REQ-OPS-053 / ADR-0439",
        True,
        check_fail2ban_bans_through_nftables,
    ),
    Check("containers-unprivileged", "REQ-OPS-014 / ADR-0189", True, check_containers_unprivileged),
    Check("env-reaches-the-units", "REQ-OPS-004 / REQ-OPS-022", True, check_env_reaches_the_units),
    Check("pasta-maps-host-aliases", "REQ-OPS-022 / ADR-0196", True, check_pasta_maps_host_aliases),
    Check("containers-read-only", "REQ-OPS-014 / ADR-0190", True, check_containers_read_only),
    Check("internal-ca-key-absent", "REQ-SEC-070", True, check_internal_ca_key_absent),
    Check("internal-tls-file-modes", "REQ-SEC-070", True, check_internal_tls_file_modes),
    Check("prometheus-web-tls", "REQ-SEC-093", True, check_prometheus_web_tls),
    Check("host-exporter-versions", "REQ-OBS-005 / OPS-SEC-06", True, check_host_exporter_versions),
    Check(
        "podman-exporter-images-current",
        "REQ-OBS-014 / ADR-0403",
        True,
        check_podman_exporter_images_current,
    ),
    Check("security-updates-enabled", "REQ-OPS-032", True, check_security_updates_enabled),
    Check("epel-branch", "REQ-OPS-062", True, check_epel_branch),
    Check("ssh-root-login-refused", "REQ-OPS-052", True, check_ssh_root_login_refused),
    Check("network-sysctls", "REQ-OPS-053", True, check_network_sysctls),
)


def run_checks(ctx: Context, selected: Sequence[str] | None) -> list[Result]:
    """Run the selected checks and collect their results.

    An unexpected exception is reported as a failure of that check instead of aborting the run.

    Args:
        ctx: the run context.
        selected: check names to run, or ``None`` for all of them.

    Returns:
        One :class:`Result` per check, in registry order.
    """
    results = []
    for check in CHECKS:
        if selected and check.name not in selected:
            continue
        if check.needs_host and not ctx.runner.available:
            results.append(
                Result(
                    check.name,
                    check.requirement,
                    "skip",
                    "needs host access (--ssh or --host-stub)",
                )
            )
            continue
        try:
            detail = check.fn(ctx)
            results.append(Result(check.name, check.requirement, "pass", detail))
        except Skip as exc:
            results.append(Result(check.name, check.requirement, "skip", str(exc)))
        except CheckFailed as exc:
            results.append(Result(check.name, check.requirement, "fail", str(exc)))
        except Exception as exc:  # noqa: BLE001
            results.append(
                Result(check.name, check.requirement, "fail", f"{type(exc).__name__}: {exc}")
            )
    return results


def _parse_args(argv: Sequence[str]) -> argparse.Namespace:
    """Parse the command line.

    Args:
        argv: arguments without the program name.

    Returns:
        The parsed namespace.
    """
    p = argparse.ArgumentParser(
        prog="check-conformance.py",
        description="External conformance suite for the Profit Basetool deployment.",
        epilog="Every check is read-only except rate-limit-active, which needs --include-load.",
    )
    p.add_argument(
        "--host",
        action="append",
        default=[],
        metavar="ROLE=NAME",
        help="override a vhost, e.g. --host frontend=staging.example. Repeatable.",
    )
    p.add_argument(
        "--ssh", metavar="USER@HOST", help="enable the host-side checks over read-only SSH"
    )
    p.add_argument(
        "--sudo",
        action="store_true",
        help="run each host command as root; asks for the login account's sudo "
        "password once and hands it to `sudo -S` on stdin (REQ-OPS-052)",
    )
    p.add_argument(
        "--sudo-password-stdin",
        action="store_true",
        help="with --sudo, read the password from the first line of stdin instead of prompting",
    )
    p.add_argument(
        "--host-stub",
        metavar="CMD",
        help="run host commands through this command line instead of ssh, "
        'e.g. "bash tools/stub.sh". The host command is appended as '
        "the last argument. Used by check-conformance.test.sh.",
    )
    p.add_argument(
        "--include-load",
        action="store_true",
        help="also run the rate-limiter burst - load against the target",
    )
    p.add_argument(
        "--only",
        action="append",
        default=[],
        metavar="CHECK",
        help="run only this check. Repeatable.",
    )
    p.add_argument(
        "--log-window",
        type=int,
        default=10,
        metavar="MIN",
        help="minutes of host log history the probe reads back (default: 10)",
    )
    p.add_argument("--json", action="store_true", help="emit results as JSON")
    p.add_argument("--list", action="store_true", help="list the checks and exit")
    return p.parse_args(argv)


def _resolve_hosts(overrides: Iterable[str]) -> dict[str, str]:
    """Build the vhost map from the defaults, the environment and ``--host`` overrides.

    Precedence is defaults < ``EDGE_HOST_*`` environment < ``--host``.

    Args:
        overrides: ``ROLE=NAME`` strings from the command line.

    Returns:
        role -> vhost name.

    Raises:
        SystemExit: on a malformed override or an unknown role.
    """
    hosts = dict(DEFAULT_HOSTS)
    for role in hosts:
        env = os.environ.get(f"EDGE_HOST_{role.upper()}")
        if env:
            hosts[role] = env
    for item in overrides:
        if "=" not in item:
            raise SystemExit(f"--host expects ROLE=NAME, got {item!r}")
        role, name = item.split("=", 1)
        if role not in hosts:
            raise SystemExit(f"unknown role {role!r}; known roles: {', '.join(sorted(hosts))}")
        hosts[role] = name
    return hosts


def _sudo_password(args: argparse.Namespace) -> str | None:
    """Obtain the sudo password once, without echoing it and without putting it on a command line.

    Args:
        args: the parsed command line.

    Returns:
        The password, or ``None`` without ``--sudo``.

    Raises:
        SystemExit: when ``--sudo-password-stdin`` finds no line on stdin.
    """
    if not args.sudo:
        return None
    if args.sudo_password_stdin:
        line = sys.stdin.readline()
        if not line:
            raise SystemExit("--sudo-password-stdin: stdin is empty")
        return line.rstrip("\r\n")
    target = args.ssh or "the host"
    return getpass.getpass(f"sudo password for {target}: ")


def _report(results: Sequence[Result], as_json: bool) -> None:
    """Print the run's results.

    Args:
        results: what :func:`run_checks` returned.
        as_json: emit JSON instead of the human report.
    """
    if as_json:
        print(json.dumps([dataclasses.asdict(r) for r in results], indent=2))
        return
    symbol = {"pass": "PASS", "fail": "FAIL", "skip": "SKIP"}
    width = max((len(r.check) for r in results), default=10)
    for r in results:
        print(f"{symbol[r.status]:4}  {r.check:<{width}}  {r.requirement:<22}  {r.detail}")
    failed = sum(1 for r in results if r.failed)
    skipped = sum(1 for r in results if r.status == "skip")
    passed = len(results) - failed - skipped
    print()
    if HTTPS_PORT != 443 or HTTP_PORT != 80 or CA_BUNDLE:
        print(
            f"NOTE: test seams active - https:{HTTPS_PORT} http:{HTTP_PORT} "
            f"ca:{CA_BUNDLE or 'system'}. This run did NOT probe production."
        )
    print(f"{passed} passed, {failed} failed, {skipped} skipped")


def main(argv: Sequence[str] | None = None) -> int:
    """List the checks, or run the selected ones and print the report.

    Args:
        argv: arguments without the program name, or ``None`` to read ``sys.argv``.

    Returns:
        ``0`` when nothing failed, ``1`` when at least one check failed.
    """
    args = _parse_args(list(sys.argv[1:] if argv is None else argv))

    if args.list:
        width = max(len(c.name) for c in CHECKS)
        for c in CHECKS:
            scope = "host" if c.needs_host else "external"
            print(f"{c.name:<{width}}  {scope:<8}  {c.requirement}")
        return 0

    known = {c.name for c in CHECKS}
    unknown = [n for n in args.only if n not in known]
    if unknown:
        raise SystemExit(f"unknown check(s): {', '.join(unknown)}")

    if args.sudo_password_stdin and not args.sudo:
        raise SystemExit("--sudo-password-stdin needs --sudo")
    runner = HostRunner(args.ssh, args.host_stub, sudo_password=_sudo_password(args))
    if runner.sudo and runner.available:
        try:
            runner.verify_sudo()
        except CheckFailed as exc:
            raise SystemExit(f"sudo did not accept the password, no check was run: {exc}") from None

    ctx = Context(
        hosts=_resolve_hosts(args.host),
        runner=runner,
        include_load=args.include_load,
        log_window=args.log_window,
    )
    results = run_checks(ctx, args.only or None)
    _report(results, args.json)
    return 1 if any(r.failed for r in results) else 0


if __name__ == "__main__":
    sys.exit(main())
