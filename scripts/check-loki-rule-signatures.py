#!/usr/bin/env python3
"""Check Loki alerts and the Keycloak errors panel against representative log lines.

Each alert in :data:`SIGNATURES` lists log lines it must fire on and must stay silent on
(REQ-OBS-014): HotSpot lines recorded verbatim from the pinned Temurin image, Keycloak severity
fixtures and recorded SPI and acme lines, application lines in their Logstash encoder's shape, and
edge access lines in the edge's ``krt_no_query`` format. An alert in :data:`CLEARED_BY` also lists
the lines its ``unless`` leg must match, and :data:`WRITTEN_BY` names the repository file that must
still hold a recorded line, or the format that writes it, verbatim. The lines are recorded as Loki
stores them, after Alloy cut the newline the journal ends each one with. The line filters are
applied in pipeline order, with Python's ``re`` standing in for RE2 and each ``$`` held to RE2's
end of text. After a Temurin or lego bump or a change of the logging code, re-record the lines
rather than editing them to fit the filter.

Usage:
    check-loki-rule-signatures.py            # check the committed rules
    check-loki-rule-signatures.py --selftest
Exit: 0 = every recorded line is matched as expected; 1 = a mismatch or a missing alert.
"""

from __future__ import annotations

import json
import re
import sys
import tempfile
from pathlib import Path

import yaml

REPO = Path(__file__).resolve().parents[1]
RULES = REPO / "monitoring" / "loki" / "rules" / "fake" / "basetool-log-alerts.yml"
LOGS_DASHBOARD = REPO / "monitoring" / "grafana" / "dashboards" / "10-logs-errors.json"

SIGNATURES: dict[str, tuple[list[str], list[str]]] = {
    "JvmStartupCacheRejected": (
        [
            "[0.014s][warning][aot] Unable to use AOT cache.",
            "[0.014s][error  ][aot] Loading static archive failed.",
            "[warning][cds] Unable to use shared archive file.",
            "[error  ][cds] Loading dynamic archive failed.",
        ],
        [
            "Picked up JAVA_TOOL_OPTIONS: -XX:+UseContainerSupport -XX:+UseG1GC -XX:+UseCompactObjectHeaders",
            "[AOT] Cache accepted by a start under -XX:AOTMode=on -XX:+UseCompactObjectHeaders",
            "2026-09-23 10:00:00.000  INFO --- [main] d.g.k.p.b.backend.BackendApplication : Started BackendApplication in 7.1 seconds",
        ],
    ),
    "JvmNativeThreadExhaustion": (
        [
            '[0.031s][warning][os,thread] Failed to start thread "Unknown thread" - pthread_create failed (EAGAIN) for attributes: stacksize: 1024k, guardsize: 4k, detached.',
            'Exception in thread "main" java.lang.OutOfMemoryError: unable to create native thread: possibly out of memory or process/resource limits reached',
        ],
        [
            '[0.031s][warning][os,thread] Failed to start the native thread for java.lang.Thread "Thread-42"',
        ],
    ),
    "KeycloakErrorRateHigh": (
        [
            (
                "2026-11-13 09:06:49,400 traceId=, parentId=, spanId=, sampled= ERROR "
                "[org.keycloak.services] (main) Service failed"
            ),
            (
                "2026-11-13 09:06:49,401 traceId=1234, parentId=abcd, spanId=5678, sampled=true "
                "ERROR [org.keycloak.services] (executor-thread-1) Request failed"
            ),
            "2026-11-13 09:06:49,402 ERROR [org.keycloak.services] (main) Startup failed",
        ],
        [
            (
                "2026-11-13 09:06:49,403 traceId=1234, parentId=, spanId=5678, sampled=false WARN  "
                "[org.keycloak.quarkus.runtime.services.BootstrapFilter] (main) 503 error"
            ),
            '2026-11-13 09:06:49,404 INFO  [org.keycloak.events] type="IDENTITY_PROVIDER_LOGIN_ERROR"',
            '2026-11-13 09:06:49,405 INFO  [org.keycloak.events] error="cookie_not_found"',
            "2026-11-13 09:06:49,406 WARN  [org.keycloak.services] Message contains ERROR [text]",
        ],
    ),
    "KeycloakBackendTruststoreUnreadable": (
        [
            (
                "2026-11-13 09:06:49,400 traceId=, parentId=, spanId=, sampled= WARN  "
                "[de.greluc.krt.profit.basetool.keycloak.spi.gate.BackendTrustSupport] (build-7) Failed to load "
                "the backend truststore or the client keystore (Stores[truststore=/run/secrets/internal-truststore.p12, "
                "keystore=/run/secrets/keystore.p12]); the Discord account-existence precheck will fail open until "
                "they are fixed.: java.nio.file.NoSuchFileException: /run/secrets/internal-truststore.p12"
            ),
        ],
        [
            (
                "2026-11-13 09:06:49,421 traceId=, parentId=, spanId=, sampled= WARN  [org.keycloak.services] "
                "(build-7) KC-SERVICES0047: discord-guild-role-gate "
                "(de.greluc.krt.profit.basetool.keycloak.spi.gate.DiscordGuildRoleGateAuthenticatorFactory) is "
                "implementing the internal SPI authenticator. This SPI is internal and may change without notice"
            ),
        ],
    ),
    "KeycloakAccountExistenceProbeFailing": (
        [
            (
                "2026-11-12 08:27:52,026 traceId=557ba1e505862830f19b66f754f21205, parentId=16b72ad0e382fedb, "
                "spanId=f0b32fbd8524aa0b, sampled=true WARN  "
                "[de.greluc.krt.profit.basetool.keycloak.spi.gate.BackendAccountChecker] (executor-thread-19) "
                "Account-existence probe could not reach the backend (SSLHandshakeException); skipping the "
                "check.: javax.net.ssl.SSLHandshakeException: (certificate_unknown) PKIX path building failed"
            ),
        ],
        [
            (
                "2026-11-13 09:06:49,400 traceId=, parentId=, spanId=, sampled= WARN  "
                "[de.greluc.krt.profit.basetool.keycloak.spi.gate.BackendTrustSupport] (build-7) Failed to load "
                "the backend truststore or the client keystore (Stores[truststore=/run/secrets/internal-truststore.p12, "
                "keystore=/run/secrets/keystore.p12]); the Discord account-existence precheck will fail open until "
                "they are fixed.: java.nio.file.NoSuchFileException: /run/secrets/internal-truststore.p12"
            ),
        ],
    ),
    "InternalClientCertificateRefused": (
        [
            (
                '{"@timestamp":"2026-12-06T21:30:00.000Z","@version":"1","message":"Refused an '
                'internal client certificate: service grafana is not admitted","logger_name":'
                '"de.greluc.krt.profit.basetool.tls.ServiceAllowListTrustManager","thread_name":'
                '"https-jsse-nio-11271-exec-3","level":"WARN","level_value":30000}'
            ),
        ],
        [
            (
                '{"@timestamp":"2026-12-06T21:30:00.000Z","@version":"1","message":"Handshake '
                'failed","logger_name":"org.apache.tomcat.util.net.NioEndpoint","thread_name":'
                '"https-jsse-nio-11271-exec-3","level":"DEBUG","level_value":10000}'
            ),
        ],
    ),
    "AcmeRenewalFailing": (
        [
            "acme: run/renew failed, will retry on the next pass",
        ],
        [
            (
                '2026-11-29T08:35:19.525909930Z ERROR Error error="renew certificate: could not obtain the '
                'certificate for \\"profit-base.online\\": resolver: one or more domains had a problem: '
                "[api.profit-base.online: invalid authorization: acme: error: 400 :: "
                "urn:ietf:params:acme:error:dns :: no valid A records found for api.profit-base.online; "
                'no valid AAAA records found for api.profit-base.online]"'
            ),
            "acme: migrate failed, will retry on the next pass",
            (
                "2026-11-29T08:31:44.016781520Z INFO  Trying renewal. cert-name=profit-base.online "
                "time-remaining=12d7h25m59s983230228ns"
            ),
        ],
    ),
    "EdgeRateLimitSpike": (
        [
            (
                '203.0.113.7 - - [20/Dec/2026:20:00:00 +0000] "POST /missions HTTP/2.0" 429 18 "-" '
                '"Mozilla/5.0" - profit-base.online X25519MLKEM768'
            ),
            (
                '203.0.113.8 - - [20/Dec/2026:20:00:01 +0000] "GET /exchange/v1/catalog/manufacturers '
                'HTTP/2.0" 429 120 "-" "curl/8.18.0" - ingest.profit-base.online X25519'
            ),
        ],
        [
            (
                '203.0.113.9 - - [20/Dec/2026:20:00:02 +0000] "GET /catalog/v1/public/manufacturers '
                'HTTP/2.0" 429 139 "-" "curl/8.18.0" - ingest.profit-base.online X25519'
            ),
            (
                '203.0.113.9 - - [20/Dec/2026:20:00:03 +0000] "HEAD /catalog/v1/public/manufacturers/v/3/1 '
                'HTTP/1.1" 429 0 "-" "curl/8.18.0" - ingest.profit-base.online X25519'
            ),
            (
                '203.0.113.7 - - [20/Dec/2026:20:00:04 +0000] "GET /missions HTTP/2.0" 200 5120 "-" '
                '"Mozilla/5.0" - profit-base.online X25519MLKEM768'
            ),
        ],
    ),
    "EdgePostQuantumKeyExchangeAbsent": (
        [
            (
                '203.0.113.7 - - [09/Dec/2026:20:00:00 +0000] "GET /missions HTTP/2.0" 200 5120 "-" '
                '"Mozilla/5.0 (X11; Linux x86_64; rv:140.0) Gecko/20100101 Firefox/140.0" '
                "profit-base.online X25519"
            ),
            (
                '203.0.113.8 - - [09/Dec/2026:20:00:01 +0000] "GET /exchange/v1/openapi.json HTTP/1.1" '
                '200 20480 "-" "curl/8.18.0" - ingest.profit-base.online prime256v1'
            ),
            (
                '203.0.113.9 - - [09/Dec/2026:20:00:02 +0000] "GET / HTTP/1.1" 200 512 "-" '
                '"probe X25519MLKEM768" profit-base.online X25519'
            ),
        ],
        [
            (
                '203.0.113.7 - - [09/Dec/2026:20:00:03 +0000] "GET /.well-known/acme-challenge/x '
                'HTTP/1.1" 200 87 "-" "Mozilla/5.0" - profit-base.online -'
            ),
            (
                '203.0.113.7 - - [09/Dec/2026:20:00:04 +0000] "GET / HTTP/2.0" 200 512 "-" '
                '"Mozilla/5.0" profit-base.online'
            ),
            "edge: the error log runs through the redaction filter",
        ],
    ),
}

CLEARED_BY: dict[str, list[str]] = {
    "AcmeRenewalFailing": [
        "acme: run/renew succeeded",
    ],
    "EdgePostQuantumKeyExchangeAbsent": [
        (
            '203.0.113.10 - - [09/Dec/2026:20:00:05 +0000] "GET / HTTP/3.0" 200 512 "-" '
            '"Blackbox-Exporter/0.30.0" - profit-base.online X25519MLKEM768'
        ),
        (
            '203.0.113.11 - - [09/Dec/2026:20:00:06 +0000] "GET /login HTTP/2.0" 302 0 "-" '
            '"Mozilla/5.0" - grafana.profit-base.online SecP256r1MLKEM768'
        ),
    ],
}

WRITTEN_BY: dict[str, str] = {
    "acme: run/renew failed, will retry on the next pass": "docker/acme/publish-loop.sh",
    "acme: run/renew succeeded": "docker/acme/publish-loop.sh",
    "Refused an internal client certificate: service {} is not admitted": (
        "tls-support/src/main/java/de/greluc/krt/profit/basetool/tls/ServiceAllowListTrustManager.java"
    ),
    "$upstream_cache_status $host $ssl_curve';": "docker/edge/nginx.conf",
}

FILTER = re.compile(r'(\|~|\|=|!~|!=)\s*"((?:[^"\\]|\\.)*)"')
UNLESS = re.compile(r'"(?:[^"\\]|\\.)*"|`[^`]*`|\bunless\b')
RANGE = re.compile(r'"(?:[^"\\]|\\.)*"|`[^`]*`|\[')
MULTILINE_FLAG = re.compile(r"\(\?[a-zA-Z]*m")


def re2(pattern: str) -> str:
    """Translate an RE2 pattern into Python's ``re`` where the two dialects differ.

    Without the ``m`` flag RE2's ``$`` matches only at the very end of the text, while Python's
    also matches before a final newline, so each unescaped ``$`` outside a character class becomes
    ``\\Z``.

    :param pattern: the RE2 pattern.
    :return: a Python pattern that matches the same lines.
    """
    if MULTILINE_FLAG.search(pattern):
        return pattern
    out: list[str] = []
    i = 0
    in_class = False
    while i < len(pattern):
        c = pattern[i]
        if c == "\\":
            out.append(pattern[i : i + 2])
            i += 2
            continue
        if in_class:
            in_class = c != "]"
        elif c == "[":
            in_class = True
        elif c == "$":
            c = r"\Z"
        out.append(c)
        i += 1
    return "".join(out)


def logql_string(raw: str) -> str:
    """Decode a LogQL double-quoted string body (Go escape rules) into its value.

    :param raw: the characters between the quotes.
    :return: the decoded string.
    """
    return re.sub(r"\\(.)", lambda m: {"n": "\n", "t": "\t"}.get(m.group(1), m.group(1)), raw)


def line_filters(expr: str) -> list[tuple[str, str]]:
    """Extract the line-filter stages of a LogQL expression, in pipeline order.

    Only the part after the stream selector's closing brace and before the range is read; a
    bracket inside a string literal, such as a regex character class, does not open the range.

    :param expr: the rule's ``expr``.
    :return: ``(operator, operand)`` pairs.
    """
    selector_end = expr.index("}")
    range_start = next(
        (m.start() for m in RANGE.finditer(expr, selector_end + 1) if m.group() == "["),
        len(expr),
    )
    pipeline = expr[selector_end + 1 : range_start]
    return [(op, logql_string(value)) for op, value in FILTER.findall(pipeline)]


def split_unless(expr: str) -> tuple[str, str | None]:
    """Split a LogQL expression at its first ``unless`` keyword outside a string literal.

    :param expr: the rule's ``expr``.
    :return: the firing leg and the clearing leg, or the whole expression and ``None``.
    """
    for match in UNLESS.finditer(expr):
        if match.group() == "unless":
            return expr[: match.start()], expr[match.end() :]
    return expr, None


def passes(line: str, filters: list[tuple[str, str]]) -> bool:
    """Whether a log line survives every line filter.

    :param line: the log line.
    :param filters: the output of :func:`line_filters`.
    :return: ``True`` when Loki would keep the line.
    """
    for op, value in filters:
        if op == "|=" and value not in line:
            return False
        if op == "!=" and value in line:
            return False
        if op == "|~" and not re.search(re2(value), line):
            return False
        if op == "!~" and re.search(re2(value), line):
            return False
    return True


def load_exprs(path: Path) -> dict[str, str]:
    """Read every alert's expression from a Loki rule file.

    :param path: the rule file.
    :return: alert name mapped to its ``expr``.
    """
    doc = yaml.safe_load(path.read_text(encoding="utf-8")) or {}
    return {
        rule["alert"]: rule["expr"]
        for group in doc.get("groups", [])
        for rule in group.get("rules", [])
        if "alert" in rule
    }


def check(exprs: dict[str, str], signatures: dict[str, tuple[list[str], list[str]]]) -> list[str]:
    """Compare each alert's filters against its recorded lines.

    :param exprs: alert name to expression.
    :param signatures: alert name to (must-fire, must-not-fire) lines.
    :return: human-readable failures; empty when everything matches.
    """
    failures = []
    for alert, (fire, silent) in signatures.items():
        if alert not in exprs:
            failures.append(f"{alert}: no such alert in the rule file")
            continue
        filters = line_filters(split_unless(exprs[alert])[0])
        if not filters:
            failures.append(f"{alert}: no line filter found in its expression")
            continue
        failures += [
            f"{alert}: does NOT fire on {line!r}" for line in fire if not passes(line, filters)
        ]
        failures += [
            f"{alert}: fires on {line!r}, which it must ignore"
            for line in silent
            if passes(line, filters)
        ]
    return failures


def check_keycloak_panel(path: Path) -> list[str]:
    """Apply the Keycloak error rate fixtures to the dashboard's log query."""
    title = "Keycloak errors"
    dashboard = json.loads(path.read_text(encoding="utf-8"))
    queries = [
        target["expr"]
        for panel in dashboard["panels"]
        if panel["title"] == title
        for target in panel["targets"]
    ]
    if len(queries) != 1:
        return [f"{title}: expected one log query in {path.name}, found {len(queries)}"]
    return check({title: queries[0]}, {title: SIGNATURES["KeycloakErrorRateHigh"]})


def check_clearing(
    exprs: dict[str, str],
    cleared_by: dict[str, list[str]],
    signatures: dict[str, tuple[list[str], list[str]]],
) -> list[str]:
    """Check that each clearing line matches the alert's ``unless`` leg and only that leg.

    :param exprs: alert name to expression.
    :param cleared_by: alert name to the lines that must clear it.
    :param signatures: alert name to (must-fire, must-not-fire) lines; a must-fire line must not
        clear the alert.
    :return: human-readable failures; empty when everything matches.
    """
    failures = []
    for alert, lines in cleared_by.items():
        if alert not in exprs:
            failures.append(f"{alert}: no such alert in the rule file")
            continue
        fire_leg, clear_leg = split_unless(exprs[alert])
        if clear_leg is None:
            failures.append(f"{alert}: its expression has no 'unless' leg, so nothing clears it")
            continue
        fire_filters, clear_filters = line_filters(fire_leg), line_filters(clear_leg)
        if not clear_filters:
            failures.append(f"{alert}: no line filter found in its 'unless' leg")
            continue
        failures += [
            f"{alert}: is NOT cleared by {line!r}"
            for line in lines
            if not passes(line, clear_filters)
        ]
        failures += [
            f"{alert}: counts {line!r}, which clears it, as a failure"
            for line in lines
            if passes(line, fire_filters)
        ]
        failures += [
            f"{alert}: is cleared by {line!r}, a line it must fire on"
            for line in signatures.get(alert, ([], []))[0]
            if passes(line, clear_filters)
        ]
    return failures


def check_written(written_by: dict[str, str], root: Path) -> list[str]:
    """Check that each recorded line is still written verbatim by the file named for it.

    :param written_by: recorded line to the path, relative to ``root``, of the file that writes it.
    :param root: the directory the paths are relative to.
    :return: human-readable failures; empty when every file still holds its line.
    """
    failures = []
    for line, relative in written_by.items():
        path = root / relative
        if not path.is_file():
            failures.append(f"{relative}: does not exist, but must write {line!r}")
        elif line not in path.read_text(encoding="utf-8"):
            failures.append(f"{relative}: no longer writes {line!r}")
    return failures


def selftest_clearing() -> int:
    """Check that a missing or crossed ``unless`` leg and a line no file writes are reported.

    :return: the number of cases that did not hold.
    """
    acme = {k: v for k, v in SIGNATURES.items() if k == "AcmeRenewalFailing"}
    count = 'sum(count_over_time({app="x"} |= "%s" [26h]))'
    broken = {
        "a rule without an 'unless' leg": count % "acme: run/renew failed",
        "a clearing leg that matches a firing line": (
            f"({count % 'acme: run/renew'} > 1) unless ({count % 'acme: run/renew'} > 0)"
        ),
    }
    failures = 0
    for case, expr in broken.items():
        if not check_clearing({"AcmeRenewalFailing": expr}, CLEARED_BY, acme):
            print(f"  [FAIL] {case} was not reported")
            failures += 1
    if split_unless(count % "unless")[1] is not None:
        print("  [FAIL] an 'unless' inside a string literal split the expression")
        failures += 1
    with tempfile.TemporaryDirectory() as tmp:
        Path(tmp, "loop.sh").write_text('echo "acme: run/renew"\n', encoding="utf-8")
        unwritten = {
            "a line the file no longer writes": "loop.sh",
            "a file that does not exist": "gone.sh",
        }
        for case, relative in unwritten.items():
            if not check_written({"acme: run/renew succeeded": relative}, Path(tmp)):
                print(f"  [FAIL] {case} was not reported")
                failures += 1
    return failures


def selftest() -> int:
    """Check that the matcher discriminates and that a dead filter or a missing alert is reported.

    :return: 0 when every case holds, 1 otherwise.
    """
    cases = [
        ('sum(count_over_time({app="x"} |~ "a|b" [5m])) > 0', "xa", True),
        ('sum(count_over_time({app="x"} |~ "a|b" [5m])) > 0', "xc", False),
        ('sum(rate({app="x"} |~ "FATAL" != "starting up" [5m]))', "FATAL: starting up", False),
        ('sum(rate({app="x"} |~ "FATAL" != "starting up" [5m]))', "FATAL: auth failed", True),
        ('sum(rate({app="x"} |~ "(?i)\\\\bERROR\\\\b" [5m]))', "an error here", True),
        ('sum(rate({app="x"} |~ "(?i)\\\\bERROR\\\\b" [5m]))', "terrors", False),
        ('sum(count_over_time({app="x"} |~ " [0-9]{3} " != "probe" [5m]))', "a 200 b", True),
        ('sum(count_over_time({app="x"} |~ " [0-9]{3} " != "probe" [5m]))', "a 20 b", False),
        ('sum(count_over_time({app="x"} |~ " [0-9]{3} " != "probe" [5m]))', "a 200 probe", False),
        ('sum(count_over_time({app="x"} |~ " [0-9A-Za-z]+$" [5m]))', "a X25519", True),
        ('sum(count_over_time({app="x"} |~ " [0-9A-Za-z]+$" [5m]))', "a X25519\n", False),
        ('sum(count_over_time({app="x"} !~ "MLKEM[0-9]+$" [5m]))', "a X25519MLKEM768\n", True),
        ('sum(count_over_time({app="x"} |~ "cost \\\\$5 [$]" [5m]))', "a cost $5 $", True),
        ('sum(count_over_time({app="x"} |~ "(?m)^b$" [5m]))', "a\nb\nc", True),
    ]
    failures = 0
    for expr, line, expected in cases:
        got = passes(line, line_filters(expr))
        ok = got == expected
        failures += not ok
        print(f"  [{'ok ' if ok else 'FAIL'}] {line!r} -> {got}")
    broken = {
        "JvmStartupCacheRejected": 'sum(count_over_time({app="x"} |~ "nothing like it" [5m]))'
    }
    if not check(broken, {k: v for k, v in SIGNATURES.items() if k == "JvmStartupCacheRejected"}):
        print("  [FAIL] a filter that matches none of the recorded lines was not reported")
        failures += 1
    if not check({}, SIGNATURES):
        print("  [FAIL] a missing alert was not reported")
        failures += 1
    failures += selftest_clearing()
    print("selftest: FAILED" if failures else "selftest: passed")
    return 1 if failures else 0


def main() -> int:
    """Run the check or the self-test.

    :return: the process exit code.
    """
    if "--selftest" in sys.argv:
        return selftest()
    exprs = load_exprs(RULES)
    failures = (
        check(exprs, SIGNATURES)
        + check_keycloak_panel(LOGS_DASHBOARD)
        + check_clearing(exprs, CLEARED_BY, SIGNATURES)
        + check_written(WRITTEN_BY, REPO)
    )
    for failure in failures:
        print(f"FAIL {failure}")
    if failures:
        return 1
    print(
        f"OK: {len(SIGNATURES)} alert(s) fire on their recorded lines and stay silent on the others,"
        f" {len(CLEARED_BY)} clear on theirs, and {len(WRITTEN_BY)} recorded line(s) are still"
        " written by their source."
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
