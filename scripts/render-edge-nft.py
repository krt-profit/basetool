#!/usr/bin/env python3
"""Profit Basetool - render the edge firewall template with the role's defaults, for its kernel check.

Renders ``basetool-edge.nft.j2`` the way Ansible's ``template`` module does (``trim_blocks``, the
plain ``comment`` filter, undefined variables refused) and prints what ``check-edge-firewall.sh``
exercises: the edge's host uid, every redirect, the health port and the upstream ports
(REQ-SEC-093, ADR-0439).

Usage
-----
::

    render-edge-nft.py TEMPLATE DEFAULTS OUT

Prints one ``key value…`` line per fact: ``edge_uid``, ``health``, ``upstream PORT`` and
``redirect PUBLIC EDGE PROTOCOL``.
"""

from __future__ import annotations

import sys
from pathlib import Path

import jinja2
import yaml


def ansible_comment(text: str) -> str:
    """Frame text as a ``#`` comment block, as Ansible's ``comment`` filter does with its defaults.

    Args:
        text: the text to frame.

    Returns:
        The block, one ``# `` line per input line between two bare ``#`` lines.
    """
    return "\n".join(["#", *(f"# {line}" for line in text.splitlines()), "#"])


def render(template: Path, defaults: dict[str, object]) -> str:
    """Render the firewall template.

    Args:
        template: the role's ``basetool-edge.nft.j2``.
        defaults: the role's defaults, the only variables the template may use.

    Returns:
        The nft ruleset.
    """
    # The output is an nft ruleset, not markup: only HTML and XML templates are escaped.
    autoescape = jinja2.select_autoescape(default_for_string=False, default=False)
    env = jinja2.Environment(
        undefined=jinja2.StrictUndefined, trim_blocks=True, autoescape=autoescape
    )
    env.filters["comment"] = ansible_comment
    return env.from_string(template.read_text(encoding="utf-8")).render(
        ansible_managed="Ansible managed", **defaults
    )


def facts(defaults: dict[str, object]) -> list[str]:
    """List what the kernel check needs to know about the rendered table.

    Args:
        defaults: the role's defaults.

    Returns:
        The manifest lines.
    """
    # A rootless container's uid N runs on the host as subuid base + N - 1.
    edge_uid = (
        int(defaults["basetool_host_subuid_base"])
        + int(defaults["basetool_host_edge_container_uid"])
        - 1
    )
    lines = [f"edge_uid {edge_uid}", f"health {defaults['basetool_host_edge_health_port']}"]
    lines += [f"upstream {port}" for port in defaults["basetool_host_edge_upstream_ports"]]
    lines += [
        f"redirect {entry['public']} {entry['edge']} {protocol}"
        for entry in defaults["basetool_host_edge_redirects"]
        for protocol in entry["protocols"]
    ]
    return lines


def main(argv: list[str]) -> int:
    """Write the ruleset and print the manifest.

    Args:
        argv: the template, the defaults file and the output path.

    Returns:
        ``0`` on success, ``2`` on a bad invocation.
    """
    if len(argv) != 3:
        print("usage: render-edge-nft.py TEMPLATE DEFAULTS OUT", file=sys.stderr)
        return 2
    template, defaults_file, out = (Path(arg) for arg in argv)
    defaults = yaml.safe_load(defaults_file.read_text(encoding="utf-8"))
    out.write_text(render(template, defaults) + "\n", encoding="utf-8")
    print("\n".join(facts(defaults)))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
