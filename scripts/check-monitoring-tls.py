#!/usr/bin/env python3
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
"""Fail when a monitoring configuration loosens the internal mutual TLS 1.3 (REQ-SEC-093).

Every listener of the monitoring plane demands a client certificate from the internal CA, and
every call it makes verifies the server against that CA, presents its own leaf and accepts TLS 1.3
only. The rules read the configurations the release ships.

Usage::

    python3 scripts/check-monitoring-tls.py [--monitoring-dir DIR]
    python3 scripts/check-monitoring-tls.py --selftest
"""

from __future__ import annotations

import argparse
import pathlib
import re
import sys
from collections.abc import Callable

import yaml

ROOT = pathlib.Path(__file__).resolve().parent.parent
REQUIRE_CLIENT_CERT = "RequireAndVerifyClientCert"


def _missing(where: str, block: dict, keys: tuple[str, ...]) -> list[str]:
    """Name each key of ``keys`` that ``block`` leaves empty."""
    return [f"{where}: {key} is not set" for key in keys if not block.get(key)]


def client_tls(where: str, tls: object) -> list[str]:
    """Check a Prometheus-style client ``tls_config``: own leaf, internal CA, TLS 1.3, verified."""
    if not isinstance(tls, dict):
        return [f"{where}: no tls_config"]
    problems = _missing(where, tls, ("ca_file", "cert_file", "key_file"))
    if tls.get("min_version") != "TLS13":
        problems.append(f"{where}: min_version is {tls.get('min_version')!r}, not TLS13")
    if tls.get("insecure_skip_verify"):
        problems.append(f"{where}: insecure_skip_verify turns server verification off")
    return problems


def check_prometheus(doc: dict) -> list[str]:
    """Every scrape job and every Alertmanager is reached over https with the client leaf."""
    targets = [
        (f"alertmanagers[{i}]", am)
        for i, am in enumerate((doc.get("alerting") or {}).get("alertmanagers") or [])
    ]
    targets += [(f"job {job.get('job_name')}", job) for job in doc.get("scrape_configs") or []]
    problems = []
    for where, target in targets:
        if target.get("scheme") != "https":
            problems.append(f"{where}: scheme is {target.get('scheme', 'http')!r}, not https")
        problems += client_tls(where, target.get("tls_config"))
    return problems


def check_blackbox(doc: dict) -> list[str]:
    """The internal probe module demands HTTP/2 over TLS 1.3 with a client leaf; none skips verify."""
    modules = doc.get("modules") or {}
    problems = [
        f"module {name}: insecure_skip_verify turns server verification off"
        for name, module in modules.items()
        if ((module.get("http") or {}).get("tls_config") or {}).get("insecure_skip_verify")
    ]
    internal = (modules.get("https_internal") or {}).get("http")
    if not isinstance(internal, dict):
        return [*problems, "module https_internal: missing"]
    if internal.get("valid_http_versions") != ["HTTP/2.0"]:
        problems.append("module https_internal: valid_http_versions is not exactly HTTP/2.0")
    if internal.get("fail_if_not_ssl") is not True:
        problems.append("module https_internal: fail_if_not_ssl is not true")
    return problems + client_tls("module https_internal", internal.get("tls_config"))


def check_web_config(doc: dict) -> list[str]:
    """An exporter-toolkit listener demands a verified client leaf with an allowed SAN."""
    server = doc.get("tls_server_config")
    if not isinstance(server, dict):
        return ["no tls_server_config"]
    problems = _missing(
        "tls_server_config",
        server,
        ("cert_file", "key_file", "client_ca_file", "client_allowed_sans"),
    )
    if server.get("client_auth_type") != REQUIRE_CLIENT_CERT:
        problems.append(f"tls_server_config: client_auth_type is not {REQUIRE_CLIENT_CERT}")
    if server.get("min_version") != "TLS13":
        problems.append("tls_server_config: min_version is not TLS13")
    return problems


def check_http_client(doc: dict) -> list[str]:
    """A tool's HTTP client configuration presents the leaf over TLS 1.3."""
    return client_tls("tls_config", doc.get("tls_config"))


def dskit_server(doc: dict) -> list[str]:
    """A Loki or Tempo server demands a client leaf over TLS 1.3 and keeps gRPC on loopback."""
    server = doc.get("server") or {}
    http = server.get("http_tls_config") or {}
    problems = _missing("server.http_tls_config", http, ("cert_file", "key_file", "client_ca_file"))
    if http.get("client_auth_type") != REQUIRE_CLIENT_CERT:
        problems.append(f"server.http_tls_config: client_auth_type is not {REQUIRE_CLIENT_CERT}")
    if server.get("tls_min_version") != "VersionTLS13":
        problems.append("server: tls_min_version is not VersionTLS13")
    if server.get("grpc_listen_address") != "127.0.0.1":
        problems.append("server: grpc_listen_address leaves loopback without TLS")
    return problems


def check_loki(doc: dict) -> list[str]:
    """Loki's server and its ruler's calls to Alertmanager are mutual TLS 1.3."""
    ruler = doc.get("ruler") or {}
    client = ruler.get("alertmanager_client") or {}
    problems = dskit_server(doc)
    if not str(ruler.get("alertmanager_url", "")).startswith("https://"):
        problems.append("ruler: alertmanager_url is not https")
    problems += _missing(
        "ruler.alertmanager_client", client, ("tls_cert_path", "tls_key_path", "tls_ca_path")
    )
    if client.get("tls_min_version") != "VersionTLS13":
        problems.append("ruler.alertmanager_client: tls_min_version is not VersionTLS13")
    if client.get("tls_insecure_skip_verify"):
        problems.append("ruler.alertmanager_client: tls_insecure_skip_verify is set")
    return problems


def check_tempo(doc: dict) -> list[str]:
    """Tempo's server, its OTLP receiver and its remote write are mutual TLS 1.3."""
    protocols = (((doc.get("distributor") or {}).get("receivers") or {}).get("otlp") or {}).get(
        "protocols"
    ) or {}
    problems = dskit_server(doc)
    if set(protocols) != {"grpc"}:
        problems.append(f"otlp receiver: protocols are {sorted(protocols)}, not only grpc")
    tls = (protocols.get("grpc") or {}).get("tls") or {}
    problems += _missing("otlp grpc tls", tls, ("cert_file", "key_file", "client_ca_file"))
    if str(tls.get("min_version")) != "1.3":
        problems.append("otlp grpc tls: min_version is not 1.3")
    writes = ((doc.get("metrics_generator") or {}).get("storage") or {}).get("remote_write") or []
    for i, write in enumerate(writes):
        if not str(write.get("url", "")).startswith("https://"):
            problems.append(f"remote_write[{i}]: url is not https")
        problems += client_tls(f"remote_write[{i}]", write.get("tls_config"))
    return problems


def check_grafana_datasources(doc: dict) -> list[str]:
    """Every data source is https with Grafana's leaf, verified under the service's name."""
    problems = []
    for source in doc.get("datasources") or []:
        where = f"datasource {source.get('name')}"
        data = source.get("jsonData") or {}
        secure = source.get("secureJsonData") or {}
        if not str(source.get("url", "")).startswith("https://"):
            problems.append(f"{where}: url is not https")
        if data.get("tlsAuth") is not True or data.get("tlsAuthWithCACert") is not True:
            problems.append(f"{where}: tlsAuth and tlsAuthWithCACert are not both true")
        if data.get("tlsSkipVerify"):
            problems.append(f"{where}: tlsSkipVerify turns server verification off")
        problems += _missing(f"{where} jsonData", data, ("serverName",))
        problems += _missing(
            f"{where} secureJsonData", secure, ("tlsCACert", "tlsClientCert", "tlsClientKey")
        )
    return problems


ALLOY_TLS_BLOCK = re.compile(r"\b(tls|tls_config)\s*\{")


def _alloy_blocks(text: str) -> list[str]:
    """Return the body of every ``tls`` and ``tls_config`` block of an Alloy configuration."""
    bodies = []
    for match in ALLOY_TLS_BLOCK.finditer(text):
        depth, end = 1, match.end()
        while depth and end < len(text):
            depth += {"{": 1, "}": -1}.get(text[end], 0)
            end += 1
        bodies.append(text[match.end() : end - 1])
    return bodies


def _alloy_code(text: str) -> str:
    """Drop the ``//`` comments of an Alloy configuration, leaving ``//`` inside strings."""
    lines = []
    for line in text.splitlines():
        in_string = False
        for i, char in enumerate(line):
            if char == '"' and (i == 0 or line[i - 1] != "\\"):
                in_string = not in_string
            elif not in_string and line.startswith("//", i):
                line = line[:i]
                break
        lines.append(line)
    return "\n".join(lines)


def check_alloy(text: str) -> list[str]:
    """Every Alloy TLS block carries the leaf, the CA and TLS 1.3; its listener demands a leaf."""
    code = _alloy_code(text)
    blocks = _alloy_blocks(code)
    problems = [] if blocks else ["no tls block at all"]
    for i, body in enumerate(blocks):
        where = f"tls block {i + 1}"
        if not re.search(r"\bcert_file\s*=", body) or not re.search(r"\bkey_file\s*=", body):
            problems.append(f"{where}: no own leaf")
        if not re.search(r"\b(client_ca_file|ca_file)\s*=", body):
            problems.append(f"{where}: no internal CA")
        if not re.search(r'\bmin_version\s*=\s*"(TLS13|1\.3)"', body):
            problems.append(f"{where}: min_version is not TLS 1.3")
        if re.search(r"\binsecure(_skip_verify)?\s*=\s*true", body):
            problems.append(f"{where}: server verification is off")
    if f'client_auth_type = "{REQUIRE_CLIENT_CERT}"' not in re.sub(r"\s+", " ", code):
        problems.append(f"http server: client_auth_type is not {REQUIRE_CLIENT_CERT}")
    if "http://" in code:
        problems.append("a plain http:// address is configured")
    return problems


YamlRule = Callable[[dict], list[str]]
YAML_RULES: list[tuple[str, YamlRule]] = [
    ("prometheus/prometheus.yml", check_prometheus),
    ("blackbox/blackbox.yml", check_blackbox),
    ("tls/web-scraped.yml", check_web_config),
    ("alertmanager/web.yml", check_web_config),
    ("prometheus/web-tls.yml", check_web_config),
    ("prometheus/promtool-http.yml", check_http_client),
    ("alertmanager/amtool-http.yml", check_http_client),
    ("loki/loki-config.yml", check_loki),
    ("tempo/tempo.yaml", check_tempo),
    ("grafana/provisioning/datasources/datasources.yaml", check_grafana_datasources),
]
ALLOY_CONFIG = "alloy/config.alloy"


def check(monitoring_dir: pathlib.Path) -> list[str]:
    """Apply every rule to the configurations under ``monitoring_dir``."""
    problems = []
    for rel, rule in YAML_RULES:
        doc = yaml.safe_load((monitoring_dir / rel).read_text(encoding="utf-8")) or {}
        problems += [f"{rel}: {problem}" for problem in rule(doc)]
    alloy = (monitoring_dir / ALLOY_CONFIG).read_text(encoding="utf-8")
    problems += [f"{ALLOY_CONFIG}: {problem}" for problem in check_alloy(alloy)]
    return problems


def selftest() -> int:
    """Prove each rule passes the shipped configuration and fails one loosened setting."""
    mon = ROOT / "monitoring"

    def load(rel: str) -> dict:
        return yaml.safe_load((mon / rel).read_text(encoding="utf-8"))

    def loosened(rel: str, change: Callable[[dict], None]) -> dict:
        doc = load(rel)
        change(doc)
        return doc

    alloy = (mon / ALLOY_CONFIG).read_text(encoding="utf-8")
    cases = [
        ("the shipped configuration passes", not check(mon)),
        (
            "a scrape job over http fails",
            check_prometheus(
                loosened(
                    "prometheus/prometheus.yml", lambda d: d["scrape_configs"][0].pop("scheme")
                )
            ),
        ),
        (
            "a scrape job on TLS 1.2 fails",
            check_prometheus(
                loosened(
                    "prometheus/prometheus.yml",
                    lambda d: d["scrape_configs"][-1].__setitem__(
                        "tls_config",
                        {**d["scrape_configs"][-1]["tls_config"], "min_version": "TLS12"},
                    ),
                )
            ),
        ),
        (
            "an internal probe that accepts HTTP/1.1 fails",
            check_blackbox(
                loosened(
                    "blackbox/blackbox.yml",
                    lambda d: d["modules"]["https_internal"]["http"].__setitem__(
                        "valid_http_versions", ["HTTP/1.1", "HTTP/2.0"]
                    ),
                )
            ),
        ),
        (
            "an exporter that does not demand a client certificate fails",
            check_web_config(
                loosened(
                    "tls/web-scraped.yml",
                    lambda d: d["tls_server_config"].__setitem__(
                        "client_auth_type", "NoClientCert"
                    ),
                )
            ),
        ),
        (
            "an exporter that admits any client of the CA fails",
            check_web_config(
                loosened(
                    "alertmanager/web.yml",
                    lambda d: d["tls_server_config"].pop("client_allowed_sans"),
                )
            ),
        ),
        (
            "a tool client without its leaf fails",
            check_http_client(
                loosened("prometheus/promtool-http.yml", lambda d: d["tls_config"].pop("cert_file"))
            ),
        ),
        (
            "Loki's gRPC off loopback fails",
            check_loki(
                loosened(
                    "loki/loki-config.yml",
                    lambda d: d["server"].__setitem__("grpc_listen_address", "0.0.0.0"),
                )
            ),
        ),
        (
            "Loki's ruler over http fails",
            check_loki(
                loosened(
                    "loki/loki-config.yml",
                    lambda d: d["ruler"].__setitem__(
                        "alertmanager_url", "http://alertmanager:9093"
                    ),
                )
            ),
        ),
        (
            "a Tempo OTLP/HTTP receiver fails",
            check_tempo(
                loosened(
                    "tempo/tempo.yaml",
                    lambda d: d["distributor"]["receivers"]["otlp"]["protocols"].__setitem__(
                        "http", {"endpoint": "0.0.0.0:4318"}
                    ),
                )
            ),
        ),
        (
            "a data source that skips verification fails",
            check_grafana_datasources(
                loosened(
                    "grafana/provisioning/datasources/datasources.yaml",
                    lambda d: d["datasources"][1]["jsonData"].__setitem__("tlsSkipVerify", True),
                )
            ),
        ),
        (
            "an Alloy TLS block on TLS 1.2 fails",
            check_alloy(
                alloy.replace('min_version      = "TLS13"', 'min_version      = "TLS12"', 1)
            ),
        ),
        (
            "an Alloy listener that does not demand a client certificate fails",
            check_alloy(alloy.replace(f'"{REQUIRE_CLIENT_CERT}"', '"RequestClientCert"')),
        ),
        (
            "an Alloy write over plain http fails",
            check_alloy(alloy.replace('url = "https://"', 'url = "http://"', 1)),
        ),
    ]
    failed = [name for name, result in cases if not result]
    for name in failed:
        print(f"selftest FAILED: {name}", file=sys.stderr)
    if not failed:
        print(f"selftest OK ({len(cases)} cases)")
    return 1 if failed else 0


def main() -> int:
    """Run the check, or the self-test, and return the process exit code."""
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--monitoring-dir", type=pathlib.Path, default=ROOT / "monitoring")
    parser.add_argument("--selftest", action="store_true")
    args = parser.parse_args()
    if args.selftest:
        return selftest()
    problems = check(args.monitoring_dir)
    for problem in problems:
        print(f"::error title=monitoring-tls::{problem}")
    if not problems:
        print(
            "monitoring TLS OK: every listener demands a client leaf, every call is mutual TLS 1.3"
        )
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
