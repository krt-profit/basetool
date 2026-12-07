#!/usr/bin/env python3
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
# SPDX-License-Identifier: GPL-3.0-only
"""Profit Basetool - whether the edge's nftables redirect and egress limit are loaded.

Reads the ``inet basetool_edge`` table the basetool_host role loads (ADR-0439, REQ-SEC-093) and
reports, per chain, whether it is present with its hook and the rule that decides it, how many
packets the edge's egress limit has refused, and whether every socket bound to a port the table
redirects to belongs to a uid that limit covers.

What it emits
-------------
::

    basetool_edge_firewall_chain_loaded{chain}
    basetool_edge_firewall_egress_refused_packets_total
    basetool_edge_firewall_redirect_listeners{owner="edge"|"other"}
    basetool_edge_firewall_metrics_timestamp_seconds

A missing table reports every chain as ``0`` and leaves the counter and the listeners out.

Usage
-----
::

    python3 scripts/edge-firewall-metrics.py --output /var/lib/basetool/textfile/edge-firewall.prom

    python3 scripts/edge-firewall-metrics.py --dry-run

Exit codes: ``0`` wrote (or would have written) a file, ``1`` nft could not be read or the write
failed, ``2`` bad invocation.
"""

from __future__ import annotations

import argparse
import json
import subprocess
import sys
import time
from collections.abc import Callable, Sequence
from pathlib import Path
from typing import Any, NamedTuple

from textfile_metrics import CollectorError, write_atomically

FAMILY = "inet"
TABLE = "basetool_edge"
COUNTER = "edge_egress_refused"
EGRESS_CHAIN = "edge_egress"
EGRESS_TARGET = "edge_only"
REDIRECT_CHAINS = ("redirect_inbound", "redirect_local")
METRIC = "basetool_edge_firewall"

PROC_NET = "/proc/net"
SOCKET_TABLES = {"tcp": ("tcp", "tcp6"), "udp": ("udp", "udp6")}
# The st column of /proc/net/<table>: TCP_LISTEN for a listening TCP socket, TCP_CLOSE for an
# unconnected bound UDP socket.
BOUND_STATE = {"tcp": "0A", "udp": "07"}

Rule = dict[str, Any]


def _statements(rule: Rule) -> list[dict[str, Any]]:
    """Return the statements of one rule in the order nft evaluates them.

    Args:
        rule: one ``rule`` object of ``nft --json`` output.

    Returns:
        Its ``expr`` list, empty when the rule has none.
    """
    return rule.get("expr", [])


def redirects(rules: Sequence[Rule]) -> bool:
    """Whether a chain redirects anything to a local port.

    Args:
        rules: the chain's rules in order.

    Returns:
        True when at least one rule carries a ``redirect`` statement.
    """
    return any("redirect" in statement for rule in rules for statement in _statements(rule))


def limited_uids(rules: Sequence[Rule]) -> frozenset[int]:
    """The socket owners whose packets a chain sends to the egress allow-list.

    Args:
        rules: the chain's rules in order.

    Returns:
        The ``meta skuid`` value of each rule that also jumps to the allow-list chain.
    """
    uids = set()
    for rule in rules:
        statements = _statements(rule)
        if not any(
            statement.get("jump", {}).get("target") == EGRESS_TARGET for statement in statements
        ):
            continue
        uids.update(
            statement["match"]["right"]
            for statement in statements
            if statement.get("match", {}).get("left") == {"meta": {"key": "skuid"}}
            and isinstance(statement["match"].get("right"), int)
        )
    return frozenset(uids)


def limits_the_edge(rules: Sequence[Rule]) -> bool:
    """Whether a chain sends the edge's own sockets to its egress allow-list.

    Args:
        rules: the chain's rules in order.

    Returns:
        True when one rule both matches a single ``meta skuid`` and jumps to the allow-list chain.
    """
    return bool(limited_uids(rules))


def ends_in_reject(rules: Sequence[Rule]) -> bool:
    """Whether a regular chain refuses whatever its earlier rules did not accept.

    A regular chain that runs out of rules returns to its caller, whose policy is ``accept``.

    Args:
        rules: the chain's rules in order.

    Returns:
        True when the last rule carries a ``reject`` statement.
    """
    return bool(rules) and any("reject" in statement for statement in _statements(rules[-1]))


class ChainSpec(NamedTuple):
    """What one chain of the table must be to count as loaded."""

    kind: str | None
    hook: str | None
    decides: Callable[[Sequence[Rule]], bool]


CHAINS: dict[str, ChainSpec] = {
    REDIRECT_CHAINS[0]: ChainSpec("nat", "prerouting", redirects),
    REDIRECT_CHAINS[1]: ChainSpec("nat", "output", redirects),
    EGRESS_CHAIN: ChainSpec("filter", "output", limits_the_edge),
    EGRESS_TARGET: ChainSpec(None, None, ends_in_reject),
}


def redirect_targets(rules: Sequence[Rule]) -> frozenset[tuple[str, int]]:
    """The local ports a redirect chain hands traffic to, with their transport protocol.

    Args:
        rules: the chain's rules in order.

    Returns:
        One ``(protocol, port)`` per redirect whose rule matches a TCP or UDP destination port.
    """
    targets = set()
    for rule in rules:
        statements = _statements(rule)
        protocols = {
            statement["match"]["left"]["payload"].get("protocol")
            for statement in statements
            if isinstance(statement.get("match", {}).get("left"), dict)
            and statement["match"]["left"].get("payload", {}).get("field") == "dport"
        }
        ports = {
            statement["redirect"]["port"]
            for statement in statements
            if isinstance(statement.get("redirect"), dict)
            and isinstance(statement["redirect"].get("port"), int)
        }
        targets.update(
            (protocol, port) for protocol in protocols & SOCKET_TABLES.keys() for port in ports
        )
    return frozenset(targets)


class Assessment(NamedTuple):
    """The table as this collector found it."""

    loaded: dict[str, bool]
    refused_packets: int | None
    targets: frozenset[tuple[str, int]] = frozenset()
    uids: frozenset[int] = frozenset()


def assess(objects: Sequence[dict[str, Any]] | None) -> Assessment:
    """Decide, per chain, whether the table holds it with its hook and its deciding rule.

    Args:
        objects: the ``nftables`` array of ``nft --json list table``, or ``None`` when the table
            is not loaded.

    Returns:
        Each chain's verdict, the refused-packet counter (``None`` when it is absent), the ports
        the redirect chains hand traffic to and the uids the egress limit covers.
    """
    if objects is None:
        return Assessment(dict.fromkeys(CHAINS, False), None)
    chains = {item["chain"]["name"]: item["chain"] for item in objects if "chain" in item}
    rules: dict[str, list[Rule]] = {}
    for item in objects:
        if "rule" in item:
            rules.setdefault(item["rule"]["chain"], []).append(item["rule"])
    loaded = {}
    for name, spec in CHAINS.items():
        chain = chains.get(name)
        loaded[name] = (
            chain is not None
            and chain.get("type") == spec.kind
            and chain.get("hook") == spec.hook
            and spec.decides(rules.get(name, []))
        )
    refused = next(
        (
            int(item["counter"].get("packets", 0))
            for item in objects
            if item.get("counter", {}).get("name") == COUNTER
        ),
        None,
    )
    targets = frozenset().union(
        *(redirect_targets(rules.get(name, [])) for name in REDIRECT_CHAINS)
    )
    return Assessment(loaded, refused, targets, limited_uids(rules.get(EGRESS_CHAIN, [])))


class Listeners(NamedTuple):
    """Sockets bound to a redirect target, by whether the egress limit covers their owner."""

    edge: int
    other: int


def count_listeners(
    proc_net: Path, targets: frozenset[tuple[str, int]], uids: frozenset[int]
) -> Listeners:
    """Count the sockets bound to a redirect target, split by owner.

    Args:
        proc_net: the ``/proc/net`` of the host's network namespace.
        targets: the ``(protocol, port)`` pairs the redirect chains hand traffic to.
        uids: the socket owners the egress limit covers.

    Returns:
        How many listening TCP and bound UDP sockets on a target the covered uids own, and how
        many anyone else owns.

    Raises:
        CollectorError: when a socket table cannot be read or holds a line it cannot parse.
    """
    edge = other = 0
    for protocol, names in SOCKET_TABLES.items():
        ports = {port for target_protocol, port in targets if target_protocol == protocol}
        if not ports:
            continue
        for name in names:
            path = proc_net / name
            try:
                lines = path.read_text(encoding="ascii").splitlines()[1:]
            except FileNotFoundError:
                # A kernel without IPv6 has no tcp6 or udp6 table, and so no socket in it.
                continue
            except OSError as exc:
                raise CollectorError(f"cannot read {path}: {exc}") from exc
            for line in lines:
                fields = line.split()
                try:
                    state = fields[3]
                    port = int(fields[1].rsplit(":", 1)[1], 16)
                    owner = int(fields[7])
                except (IndexError, ValueError) as exc:
                    raise CollectorError(f"unexpected line in {path}: {line.strip()}") from exc
                if state != BOUND_STATE[protocol] or port not in ports:
                    continue
                if owner in uids:
                    edge += 1
                else:
                    other += 1
    return Listeners(edge, other)


def _nft(nft: str, *args: str) -> list[dict[str, Any]]:
    """Run one ``nft --json`` listing and return its ``nftables`` array.

    Args:
        nft: the nft executable.
        *args: the listing command, e.g. ``list tables inet``.

    Returns:
        The decoded ``nftables`` array.

    Raises:
        CollectorError: when nft is absent, fails or prints something that is not its JSON.
    """
    try:
        proc = subprocess.run(
            [nft, "--json", *args],
            capture_output=True,
            text=True,
            timeout=15,
            check=False,
        )
    except FileNotFoundError as exc:
        raise CollectorError(f"{nft} is not installed") from exc
    except subprocess.TimeoutExpired as exc:
        raise CollectorError(f"nft {' '.join(args)} timed out") from exc
    if proc.returncode != 0:
        raise CollectorError(f"nft {' '.join(args)} failed: {proc.stderr.strip()}")
    try:
        return json.loads(proc.stdout)["nftables"]
    except (ValueError, KeyError, TypeError) as exc:
        raise CollectorError(f"nft {' '.join(args)} printed no nftables JSON") from exc


def read_table(nft: str) -> list[dict[str, Any]] | None:
    """Read the table, telling a table that is not loaded apart from nft failing.

    Args:
        nft: the nft executable.

    Returns:
        The table's ``nftables`` array, or ``None`` when no such table is loaded.

    Raises:
        CollectorError: when nft cannot list the tables or the table.
    """
    tables = _nft(nft, "list", "tables", FAMILY)
    if not any(item.get("table", {}).get("name") == TABLE for item in tables):
        return None
    return _nft(nft, "list", "table", FAMILY, TABLE)


def render(assessment: Assessment, listeners: Listeners | None, now: int) -> str:
    """Render the exposition text.

    Args:
        assessment: the table's verdicts and counter.
        listeners: the sockets on the redirect targets, ``None`` when no table is loaded.
        now: the timestamp to stamp the run with.

    Returns:
        The full exposition text, ending in a newline.
    """
    lines = [
        (
            f"# HELP {METRIC}_chain_loaded 1 when the chain of {FAMILY} {TABLE} is loaded with "
            "its hook and its deciding rule."
        ),
        f"# TYPE {METRIC}_chain_loaded gauge",
    ]
    lines += [
        f'{METRIC}_chain_loaded{{chain="{name}"}} {int(loaded)}'
        for name, loaded in sorted(assessment.loaded.items())
    ]
    if assessment.refused_packets is not None:
        lines += [
            (
                f"# HELP {METRIC}_egress_refused_packets_total Packets the edge's egress limit "
                "refused since the table was loaded."
            ),
            f"# TYPE {METRIC}_egress_refused_packets_total counter",
            f"{METRIC}_egress_refused_packets_total {assessment.refused_packets}",
        ]
    if listeners is not None:
        lines += [
            (
                f"# HELP {METRIC}_redirect_listeners Sockets bound to a port the table redirects "
                "to, by whether the edge's egress limit covers their owner."
            ),
            f"# TYPE {METRIC}_redirect_listeners gauge",
            f'{METRIC}_redirect_listeners{{owner="edge"}} {listeners.edge}',
            f'{METRIC}_redirect_listeners{{owner="other"}} {listeners.other}',
        ]
    lines += [
        f"# HELP {METRIC}_metrics_timestamp_seconds Unix time of the last successful collection.",
        f"# TYPE {METRIC}_metrics_timestamp_seconds gauge",
        f"{METRIC}_metrics_timestamp_seconds {now}",
    ]
    return "\n".join(lines) + "\n"


def main(argv: Sequence[str] | None = None) -> int:
    """Read the table and write (or print) its metrics.

    Args:
        argv: command-line arguments, defaulting to ``sys.argv[1:]``.

    Returns:
        ``0`` wrote or would have written, ``1`` nft could not be read or the write failed, ``2``
        bad invocation.
    """
    parser = argparse.ArgumentParser(prog="edge-firewall-metrics.py")
    parser.add_argument("--nft", default="nft", help="the nft executable (default: nft)")
    parser.add_argument(
        "--proc-net",
        default=PROC_NET,
        type=Path,
        help=f"the host network namespace's socket tables (default: {PROC_NET})",
    )
    parser.add_argument("--output", help="the .prom file to write")
    parser.add_argument(
        "--dry-run", action="store_true", help="print what would be written and write nothing"
    )
    args = parser.parse_args(argv)

    if not args.output and not args.dry_run:
        parser.error("one of --output or --dry-run is required")

    try:
        objects = read_table(args.nft)
        assessment = assess(objects)
        listeners = (
            None
            if objects is None
            else count_listeners(args.proc_net, assessment.targets, assessment.uids)
        )
    except CollectorError as exc:
        print(f"edge-firewall-metrics: {exc}", file=sys.stderr)
        return 1

    content = render(assessment, listeners, int(time.time()))
    if args.dry_run:
        sys.stdout.write(content)
        return 0
    try:
        write_atomically(args.output, content)
    except CollectorError as exc:
        print(f"edge-firewall-metrics: {exc}", file=sys.stderr)
        return 1
    missing = sorted(name for name, loaded in assessment.loaded.items() if not loaded)
    summary = f"chains not loaded: {', '.join(missing)}" if missing else "every chain loaded"
    if listeners is not None and listeners.other:
        summary += f"; {listeners.other} socket(s) on a redirect target outside the egress limit"
    print(f"wrote {args.output}: {summary}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
