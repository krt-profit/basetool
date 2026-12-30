"""Exercise egress rules, approval checks and job wiring without network or privileges."""

from __future__ import annotations

import hashlib
import io
import ipaddress
import json
import os
import subprocess
import unittest
from contextlib import redirect_stdout
from pathlib import Path
from unittest.mock import call, mock_open, patch

import ci_egress as policy
import yaml

DIGEST = hashlib.sha256(Path(policy.__file__).read_bytes().replace(b"\r\n", b"\n")).hexdigest()
GITHUB = Path(__file__).resolve().parents[1]
JOB = "release-images/sign"
MODULES = ("backend", "frontend", "ingest", "keycloak", "config", "keycloak-spi")
MATRIX_NAMES = {
    JOB: "Sign and attest ({})",
    "promote-testing/promote": "Promote {}",
}
ENV = {
    "GITHUB_ACTIONS": "true",
    "GITHUB_REPOSITORY": policy.REPO,
    "GITHUB_WORKFLOW_REF": f"{policy.REPO}/.github/workflows/release-images.yml@refs/heads/main",
    "GITHUB_JOB": "sign",
    "RUNNER_ENVIRONMENT": "github-hosted",
    "RUNNER_OS": "Linux",
    "GITHUB_RUN_ID": "18",
}
UID = 1001
OTHER = "198.51.100.10"


def workflow(name):
    """Read the actual job definitions, resolving YAML step aliases."""
    return yaml.safe_load((GITHUB / "workflows" / f"{name}.yml").read_text(encoding="utf-8"))


def trial_jobs(key, modules):
    """Produce successful job records with one policy marker per matrix leg."""
    marker = f"Clean egress trial {key.split('/')[1]} {DIGEST}"
    return {
        "total_count": len(modules),
        "jobs": [
            {
                "name": MATRIX_NAMES[key].format(module),
                "conclusion": "success",
                "steps": [{"name": marker, "conclusion": "success"}],
            }
            for module in modules
        ],
    }


class TrialTests(unittest.TestCase):
    """Require a complete and reviewable observation before blocking any packets."""

    def setUp(self):
        self.approved = dict(ENV, CI_EGRESS_APPROVALS=json.dumps({JOB: f"{DIGEST}/17"}))
        self.run = {
            "head_repository": {"full_name": policy.REPO},
            "head_branch": "main",
            "path": ".github/workflows/release-images.yml",
            "status": "completed",
            "conclusion": "success",
            "event": "push",
            "run_attempt": 1,
        }
        self.jobs = trial_jobs(JOB, MODULES)

    def test_scoped_hosted_context(self):
        self.assertEqual(policy.job_key(ENV), JOB)
        for key in ("GITHUB_REPOSITORY", "RUNNER_ENVIRONMENT", "GITHUB_WORKFLOW_REF", "GITHUB_JOB"):
            with self.subTest(key=key), self.assertRaises(ValueError):
                policy.job_key({**ENV, key: "unrelated"})

    def test_initial_state_and_operator_rollback_require_no_api_call(self):
        with patch.object(policy, "github") as request:
            self.assertFalse(policy.enforce(JOB, ENV))
            self.assertFalse(policy.enforce("promote/promote", self.approved))
            self.assertFalse(policy.enforce(JOB, dict(self.approved, CI_EGRESS_APPROVALS="{}")))
            request.assert_not_called()

    def test_review_uses_the_complete_latest_attempt(self):
        with patch.object(policy, "github", side_effect=[self.run, self.jobs]) as request:
            self.assertTrue(policy.enforce(JOB, self.approved))
            self.assertEqual(
                request.call_args_list, [call("17"), call("17/attempts/1/jobs?per_page=100")]
            )

        self.jobs["total_count"] += 1
        with (
            patch.object(policy, "github", side_effect=[self.run, self.jobs]),
            self.assertRaises(ValueError),
        ):
            policy.enforce(JOB, self.approved)

    def test_only_one_success_per_expected_module_qualifies(self):
        for key, name in MATRIX_NAMES.items():
            source, job = key.split("/")
            matrix = workflow(source)["jobs"][job]
            self.assertCountEqual(matrix["strategy"]["matrix"]["module"], MODULES)
            self.assertEqual(matrix["name"], name.format("${{ matrix.module }}"))
            run = dict(self.run, path=f".github/workflows/{source}.yml")
            env = dict(ENV, CI_EGRESS_APPROVALS=json.dumps({key: f"{DIGEST}/17"}))
            with patch.object(policy, "github", side_effect=[run, trial_jobs(key, MODULES[::-1])]):
                self.assertTrue(policy.enforce(key, env))
            for modules in (
                MODULES[:1] * 6,
                MODULES[:-1],
                (*MODULES[:-1], MODULES[0]),
                (*MODULES, MODULES[0]),
                (*MODULES[:-1], "unexpected"),
            ):
                with (
                    self.subTest(key=key, modules=modules),
                    patch.object(policy, "github", side_effect=[run, trial_jobs(key, modules)]),
                    self.assertRaises(ValueError),
                ):
                    policy.enforce(key, env)

    def test_skipped_write_cannot_qualify(self):
        for key in ("promote/sync-testing", "release-publish/tag", "release-publish/publish"):
            with self.subTest(key=key):
                source, job = key.split("/")
                run = dict(self.run, path=f".github/workflows/{source}.yml")
                env = dict(ENV, CI_EGRESS_APPROVALS=json.dumps({key: f"{DIGEST}/17"}))
                marker = {"name": f"Clean egress trial {job} {DIGEST}", "conclusion": "skipped"}
                jobs = {"total_count": 1, "jobs": [{"conclusion": "success", "steps": [marker]}]}
                with (
                    patch.object(policy, "github", side_effect=[run, jobs]),
                    self.assertRaises(ValueError),
                ):
                    policy.enforce(key, env)
                marker["conclusion"] = "success"
                with patch.object(policy, "github", side_effect=[run, jobs]):
                    self.assertTrue(policy.enforce(key, env))

    def test_failed_untrusted_or_stale_trials_are_refused(self):
        for run in (
            dict(self.run, head_branch="topic"),
            dict(self.run, conclusion="failure"),
            dict(self.run, event="pull_request"),
        ):
            with patch.object(policy, "github", return_value=run), self.assertRaises(ValueError):
                policy.enforce(JOB, self.approved)
        for approval in (f"{DIGEST}/18", f"{DIGEST}/17/extra", "old/17"):
            with patch.object(policy, "github") as request, self.assertRaises(ValueError):
                policy.enforce(JOB, dict(ENV, CI_EGRESS_APPROVALS=json.dumps({JOB: approval})))
            request.assert_not_called()
        self.jobs["jobs"][0]["steps"][0]["conclusion"] = "skipped"
        with (
            patch.object(policy, "github", side_effect=[self.run, self.jobs]),
            self.assertRaises(ValueError),
        ):
            policy.enforce(JOB, self.approved)


class ResolverContextTests(unittest.TestCase):
    """Observe the normal setup path without contacting DNS or a system bus."""

    def setUp(self):
        self.files = {
            "/etc/nsswitch.conf": b"hosts: files dns # private\n",
            "/run/systemd/resolve/resolv.conf": b"nameserver 192.0.2.53\n",
            "/etc/hosts": b"::1 localhost\n",
        }
        self.enterContext(patch.object(Path, "open", autospec=True, side_effect=self.read))
        self.config = self.enterContext(
            patch.object(
                Path,
                "read_text",
                return_value="nameserver 127.0.0.53\nsearch private.test\noptions ndots:5",
            )
        )
        self.enforce = self.enterContext(patch.object(policy, "enforce", return_value=False))
        self.bus = self.enterContext(patch.object(policy.subprocess, "run"))
        self.kernel = self.enterContext(patch.object(policy, "kernel"))
        self.resolve = self.enterContext(patch.object(policy.socket, "getaddrinfo"))
        self.enterContext(patch.object(ipaddress.IPv4Address, "is_global", True))
        self.valid = [(("192.0.2.1", 443),)]
        self.resolve.return_value = self.valid
        self.out = self.enterContext(redirect_stdout(io.StringIO()))

    def read(self, path, mode):
        self.assertEqual(mode, "rb")
        return io.BytesIO(self.files[path.as_posix()])

    @staticmethod
    def stats(hits, misses):
        return subprocess.CompletedProcess([], 0, stdout=f"v (ttt) 321 {hits} {misses}\n".encode())

    def test_setup_classifies_existing_lookup_without_changing_rejection(self):
        hosts = list(policy.endpoints(JOB, ENV))
        prior = hosts.index(policy.SERVICES["github"][0])
        self.resolve.side_effect = [self.valid] * prior + [[(("::1", 443),)]]
        self.bus.side_effect = [self.stats(450, 98), self.stats(451, 98)]
        self.assertEqual(policy.start(JOB, ENV, UID), "unavailable")
        self.assertEqual([c.args[0] for c in self.resolve.call_args_list], hosts[: prior + 1])
        self.kernel.assert_not_called()
        self.assertEqual(
            self.out.getvalue(),
            "Egress resolver nss=files-dns servers=stub uplink=nonloopback search=explicit ndots=raised overrides=absent\n"
            "Egress resolver github cache=hit-only\n"
            "Egress setup unavailable dns-address github ipv6 loopback hosts=absent answer=only\n"
            f"{policy.UNAVAILABLE}\n",
        )
        self.assertEqual(self.bus.call_count, 2)
        for probe in self.bus.call_args_list:
            command = probe.args[0]
            self.assertEqual(command[0], "/usr/bin/busctl")
            self.assertIn("--auto-start=no", command)
            self.assertEqual(
                command[-4:], ["Get", "ss", "org.freedesktop.resolve1.Manager", "CacheStatistics"]
            )
            self.assertLessEqual(probe.kwargs["timeout"], 1)
            self.assertEqual(probe.kwargs["env"], {"LC_ALL": "C"})

    def test_normal_setup_reports_controls_without_repeating_queries(self):
        self.files["/etc/nsswitch.conf"] = b"hosts: files resolve [!UNAVAIL=return] dns\n"
        self.bus.side_effect = [
            self.stats(1, 2),
            self.stats(1, 3),
            self.stats(1, 3),
            self.stats(2, 4),
        ]
        self.assertEqual(policy.start(JOB, dict(ENV, RES_OPTIONS=OTHER), UID), "report")
        self.assertEqual(self.resolve.call_count, len(policy.endpoints(JOB, ENV)))
        self.assertEqual(self.kernel.call_count, 2)
        self.assertEqual(
            self.out.getvalue(),
            "Egress resolver nss=files-resolve-dns servers=stub uplink=nonloopback search=explicit ndots=raised overrides=present\n"
            "Egress resolver github cache=miss-only\n"
            "Egress resolver github cache=both\n",
        )

    def test_missing_local_evidence_is_never_a_cache_hit_or_a_grant(self):
        self.files["/etc/nsswitch.conf"] = b"hosts: files private-module dns"
        self.files["/run/systemd/resolve/resolv.conf"] = b"nameserver invalid"
        self.bus.side_effect = [
            subprocess.TimeoutExpired(OTHER, 1),
            self.stats(3, 5),
            self.stats(2, 6),
        ]
        self.assertEqual(policy.start(JOB, ENV, UID), "report")
        self.assertEqual(self.out.getvalue().count("cache=unknown"), 2)
        self.assertIn("nss=other servers=stub uplink=unknown", self.out.getvalue())
        self.assertNotIn(OTHER, self.out.getvalue())
        self.assertNotIn("private", self.out.getvalue())
        self.assertEqual(self.resolve.call_count, len(policy.endpoints(JOB, ENV)))

    def test_cache_activity_covers_only_the_first_attempt(self):
        hosts = list(policy.endpoints(JOB, ENV))
        prior = hosts.index(policy.SERVICES["github"][0])
        attempts = [self.valid] * len(hosts)
        attempts.insert(prior, policy.socket.gaierror(policy.socket.EAI_AGAIN, OTHER))
        self.resolve.side_effect = attempts
        self.bus.side_effect = [
            self.stats(1, 2),
            self.stats(1, 2),
            subprocess.CompletedProcess([], 0, stdout=b"unexpected private output"),
        ]
        self.files["/etc/nsswitch.conf"] = b"x" * (policy.MAX_RESOLVER_BYTES + 1)
        self.config.return_value = "nameserver 192.0.2.53"
        self.assertEqual(policy.start(JOB, ENV, UID), "report")
        self.assertEqual(self.resolve.call_count, len(hosts) + 1)
        self.assertEqual(
            self.out.getvalue().splitlines(),
            [
                "Egress resolver nss=unknown servers=nonloopback uplink=nonloopback search=implicit ndots=default-or-lower overrides=absent",
                "Egress resolver github cache=none",
                "Egress setup retry resolver",
                "Egress resolver github cache=unknown",
            ],
        )

    def test_enforcement_and_boundaries_do_not_inspect_resolver_context(self):
        self.enforce.return_value = True
        self.files.clear()
        self.assertEqual(policy.start(JOB, ENV, UID), "enforce")
        with patch.object(policy, "installed_services", return_value={}):
            self.assertIn("added=", policy.dns_changes(JOB, ENV))
        self.bus.assert_not_called()
        self.assertEqual(self.out.getvalue(), "")


class SetupRetryTests(unittest.TestCase):
    """Simulate temporary and permanent setup errors without using a live resolver."""

    def setUp(self):
        self.enterContext(patch.object(policy, "report_resolver"))
        self.enterContext(patch.object(policy, "observed_github_lookup", policy.lookup))
        self.hosts = list(policy.endpoints(JOB, ENV))
        self.temporary = policy.socket.gaierror(policy.socket.EAI_AGAIN, OTHER)
        self.valid = [(("192.0.2.1", 443),)]
        self.enterContext(patch.object(ipaddress.IPv4Address, "is_global", True))
        self.enterContext(patch.object(Path, "read_text", return_value="nameserver 192.0.2.53"))
        self.enforce = self.enterContext(patch.object(policy, "enforce", return_value=False))
        self.resolve = self.enterContext(patch.object(policy.socket, "getaddrinfo"))
        self.kernel = self.enterContext(patch.object(policy, "kernel"))
        self.output = self.enterContext(redirect_stdout(io.StringIO()))

    def test_setup_failure_classes_are_fixed_and_need_no_new_lookups(self):
        for answers, reason in (
            ([self.temporary, self.temporary], "dns-temporary"),
            ([policy.socket.gaierror(policy.socket.EAI_NONAME, OTHER)], "dns-name"),
            ([policy.socket.gaierror(policy.socket.EAI_FAIL, OTHER)], "dns-other"),
            ([OSError(OTHER)], "dns-system"),
            ([self.temporary, TimeoutError(OTHER)], "dns-timeout"),
            ([[]], "dns-empty"),
        ):
            with self.subTest(reason=reason), redirect_stdout(io.StringIO()) as output:
                self.resolve.reset_mock()
                self.resolve.side_effect = answers
                self.assertEqual(policy.start(JOB, ENV, UID), "unavailable")
                self.assertEqual(self.resolve.call_count, len(answers))
                self.kernel.assert_not_called()
                prefix = "Egress setup retry resolver\n" if len(answers) == 2 else ""
                self.assertEqual(
                    output.getvalue(),
                    f"{prefix}Egress setup unavailable {reason}\n{policy.UNAVAILABLE}\n",
                )

    def test_rejected_answers_identify_only_service_family_and_reason(self):
        for service, answer, detail in (
            ("actions", OTHER + "invalid", "unknown malformed"),
            ("registry", "2001:db8::1", "ipv6 non-global"),
            ("github", "::", "ipv6 unspecified"),
            ("tuf", "fe80::1", "ipv6 link-local"),
        ):
            with self.subTest(service=service), redirect_stdout(io.StringIO()) as output:
                prior = self.hosts.index(policy.SERVICES[service][0])
                self.resolve.reset_mock()
                self.resolve.side_effect = [self.valid] * prior + [[*self.valid, ((answer, 443),)]]
                self.assertEqual(policy.start(JOB, ENV, UID), "unavailable")
                self.assertEqual(self.resolve.call_count, prior + 1)
                self.kernel.assert_not_called()
                self.assertEqual(
                    output.getvalue(),
                    f"Egress setup unavailable dns-address {service} {detail}\n{policy.UNAVAILABLE}\n",
                )

    def test_loopback_setup_checks_only_the_local_mapping_and_existing_answer(self):
        host = policy.SERVICES["github"][0]
        prior = self.hosts.index(host)
        address = str(ipaddress.IPv4Address(0x7F000001))
        alias = f"{address} localhost {host.upper()}. # alias\n"
        local = [((address, 443),)]
        for data, answers, detail in (
            (alias, local * 2, "match answer=only"),
            (f"invalid {host}\n" + alias, local, "match answer=only"),
            (alias + f"invalid {host}\n", local, "match answer=only"),
            (f"{address} other # {host}\n", local + self.valid, "absent answer=mixed"),
            (f"{OTHER} {host}\n", self.valid + local, "absent answer=mixed"),
            (alias, local + [((OTHER + "invalid", 443),)], "match answer=unknown"),
        ):
            with (
                self.subTest(detail=detail),
                patch.object(
                    ipaddress.IPv4Address, "is_global", property(lambda ip: not ip.is_loopback)
                ),
                patch.object(Path, "open", mock_open(read_data=data.encode())) as hosts,
                redirect_stdout(io.StringIO()) as output,
            ):
                self.resolve.reset_mock()
                self.resolve.side_effect = [self.valid] * prior + [answers]
                self.assertEqual(policy.start(JOB, ENV, UID), "unavailable")
                self.assertEqual(self.resolve.call_count, prior + 1)
                hosts.assert_called_once_with("rb")
                self.kernel.assert_not_called()
                self.assertEqual(
                    output.getvalue(),
                    f"Egress setup unavailable dns-address github ipv4 loopback hosts={detail}\n"
                    f"{policy.UNAVAILABLE}\n",
                )

    def test_hosts_reader_bounds_input_and_discards_malformed_matches(self):
        self.resolve.return_value = [(("::1", 443),)]
        alias = self.hosts[0].encode()
        with patch.object(policy, "MAX_HOSTS_BYTES", 128):
            for data in (b"::1 " + alias + b"\n#" + b"x" * 128, b"invalid " + alias):
                with (
                    self.subTest(length=len(data)),
                    patch.object(Path, "open", mock_open(read_data=data)) as hosts,
                    redirect_stdout(io.StringIO()) as output,
                ):
                    self.assertEqual(policy.start(JOB, ENV, UID), "unavailable")
                    hosts.return_value.read.assert_called_once_with(129)
                    self.assertEqual(
                        output.getvalue(),
                        "Egress setup unavailable dns-address actions ipv6 loopback hosts=unknown answer=only\n"
                        f"{policy.UNAVAILABLE}\n",
                    )
        self.kernel.assert_not_called()

    def test_unavailable_hosts_never_allows_loopback_or_changes_enforcement(self):
        self.resolve.return_value = [(("::1", 443),)]
        with patch.object(Path, "open", side_effect=OSError(OTHER)) as hosts:
            self.assertEqual(policy.start(JOB, ENV, UID), "unavailable")
            self.assertEqual(
                self.output.getvalue(),
                "Egress setup unavailable dns-address actions ipv6 loopback hosts=unknown answer=only\n"
                f"{policy.UNAVAILABLE}\n",
            )
            self.enforce.return_value = True
            with self.assertRaises(policy.InvalidAddress):
                policy.start(JOB, ENV, UID)
            hosts.assert_called_once_with("rb")
        self.kernel.assert_not_called()

    def test_setup_input_failures_do_not_query_the_resolver(self):
        for config, env, reason in (
            ("nameserver invalid", ENV, "resolver-config"),
            (
                "nameserver 192.0.2.53",
                dict(ENV, ACTIONS_RUNTIME_URL=f"https://{OTHER}"),
                "endpoint",
            ),
        ):
            with (
                self.subTest(reason=reason),
                patch.object(Path, "read_text", return_value=config),
                redirect_stdout(io.StringIO()) as output,
            ):
                self.assertEqual(policy.start(JOB, env, UID), "unavailable")
                self.assertEqual(
                    output.getvalue(), f"Egress setup unavailable {reason}\n{policy.UNAVAILABLE}\n"
                )
        self.resolve.assert_not_called()
        self.kernel.assert_not_called()

    def test_rule_timeout_is_not_reported_as_a_dns_timeout(self):
        self.resolve.return_value = self.valid
        self.kernel.side_effect = subprocess.TimeoutExpired(OTHER, 15)
        self.assertEqual(policy.start(JOB, ENV, UID), "unavailable")
        self.assertEqual(self.resolve.call_count, len(self.hosts))
        self.assertEqual(
            self.output.getvalue(), f"Egress setup unavailable rules\n{policy.UNAVAILABLE}\n"
        )

    def test_setup_retries_only_the_temporarily_failed_host(self):
        self.resolve.side_effect = [self.valid, self.temporary] + [self.valid] * (
            len(self.hosts) - 1
        )
        self.assertEqual(policy.start(JOB, ENV, UID), "report")
        expected = [self.hosts[0], self.hosts[1], *self.hosts[1:]]
        self.assertEqual(
            self.resolve.call_args_list,
            [call(host, 443, type=policy.socket.SOCK_STREAM) for host in expected],
        )
        self.assertEqual(self.kernel.call_count, 2)
        self.assertEqual(self.output.getvalue(), "Egress setup retry resolver\n")

    def test_two_temporary_errors_exhaust_the_job_budget(self):
        for between in ([], [self.valid]):
            with self.subTest(between=between):
                self.resolve.reset_mock()
                self.resolve.side_effect = [self.temporary, *between, self.temporary]
                self.assertEqual(policy.start(JOB, ENV, UID), "unavailable")
                self.assertEqual(self.resolve.call_count, 2 + len(between))
                self.kernel.assert_not_called()
        self.assertNotIn(OTHER, self.output.getvalue())

    def test_invalid_or_permanent_results_never_broaden_grants(self):
        for failure in (
            policy.socket.gaierror(policy.socket.EAI_NONAME, OTHER),
            [],
            [(("2001:db8::1", 443),)],
        ):
            for prior in ([], [self.temporary]):
                with self.subTest(failure=failure, prior=prior):
                    self.resolve.reset_mock()
                    self.resolve.side_effect = [*prior, failure]
                    self.assertEqual(policy.start(JOB, ENV, UID), "unavailable")
                    self.assertEqual(self.resolve.call_count, 1 + len(prior))
                    self.kernel.assert_not_called()
        self.assertNotIn(OTHER, self.output.getvalue())

    def test_multicast_retry_answer_is_rejected(self):
        self.resolve.side_effect = [self.temporary, self.valid]
        with patch.object(ipaddress.IPv4Address, "is_multicast", True):
            self.assertEqual(policy.start(JOB, ENV, UID), "unavailable")
        self.assertEqual(self.resolve.call_count, 2)
        self.kernel.assert_not_called()
        self.assertEqual(
            self.output.getvalue(),
            "Egress setup retry resolver\n"
            f"Egress setup unavailable dns-address actions ipv4 multicast\n{policy.UNAVAILABLE}\n",
        )

    def test_timeout_cannot_delay_setup_or_install_partial_rules(self):
        self.resolve.side_effect = self.temporary
        with (
            patch.object(policy.threading, "Thread") as thread,
            patch.object(policy.queue, "SimpleQueue") as queue,
        ):
            queue.return_value.get.side_effect = policy.queue.Empty
            self.assertEqual(policy.start(JOB, ENV, UID), "unavailable")
            self.assertTrue(thread.call_args.kwargs["daemon"])
            thread.return_value.start.assert_called_once_with()
            timeout = queue.return_value.get.call_args.kwargs["timeout"]
            self.assertGreater(timeout, 0)
            self.assertLessEqual(timeout, 3)
        self.kernel.assert_not_called()
        self.assertNotIn(OTHER, self.output.getvalue())

    def test_late_answer_is_not_installed(self):
        self.resolve.side_effect = [self.temporary, self.valid]
        with patch.object(policy.time, "monotonic", side_effect=[0, 0, 4]):
            self.assertEqual(policy.start(JOB, ENV, UID), "unavailable")
        self.assertEqual(self.resolve.call_count, 2)
        self.kernel.assert_not_called()

    def test_no_retry_during_enforcement_or_boundary_comparison(self):
        self.enforce.return_value = True
        self.resolve.side_effect = self.temporary
        with self.assertRaises(policy.socket.gaierror):
            policy.start(JOB, ENV, UID)
        with patch.object(policy, "installed_services", return_value={}):
            self.assertEqual(policy.dns_changes(JOB, ENV), "unavailable resolver")
        self.assertEqual(self.resolve.call_count, 2)
        self.kernel.assert_not_called()
        self.assertEqual(self.output.getvalue(), "")


class DnsTests(unittest.TestCase):
    """Use synthetic resolver answers and both private chain listings."""

    def setUp(self):
        self.key = "release-images/publish"
        self.hosts = policy.endpoints(self.key, ENV)
        self.answers = {host: [((f"192.0.2.{i}", 443),)] for i, host in enumerate(self.hosts, 1)}
        self.answers["ghcr.io"].append((("2001:db8::1", 443),))
        self.enterContext(patch.object(ipaddress.IPv4Address, "is_global", True))
        self.enterContext(patch.object(ipaddress.IPv6Address, "is_global", True))
        self.resolve = self.enterContext(
            patch.object(
                policy.socket,
                "getaddrinfo",
                side_effect=lambda host, *_a, **_kw: self.answers[host],
            )
        )
        targets = policy.destinations(self.key, ENV, "nameserver 192.0.2.53")
        self.resolve.reset_mock()
        self.listings = [
            "\n".join(policy.rules(version, targets, False, UID)[2:]) for version in (4, 6)
        ]
        self.kernel = self.enterContext(patch.object(policy, "kernel", side_effect=self.listings))

    def test_only_enrolled_services_are_compared_with_both_installed_families(self):
        self.listings[1] = (
            self.listings[1]
            .replace("::1 ", "::1/128 ")
            .replace("--comment dst-registry", '--comment "dst-registry"')
        )
        self.assertEqual(policy.dns_changes(self.key, ENV), "unchanged")
        self.assertEqual(
            self.kernel.call_args_list,
            [call(tool, "--wait", "5", "-S", policy.CHAIN) for tool in policy.TOOLS],
        )
        self.assertEqual([c.args[0] for c in self.resolve.call_args_list], list(self.hosts))

    def test_changes_count_distinct_addresses_by_service_without_identifiers(self):
        self.answers["ghcr.io"] = [((OTHER, 443),)] * 2
        self.assertEqual(
            policy.dns_changes(self.key, ENV),
            "registry ipv4 added=1, registry ipv4 removed=1, registry ipv6 removed=1",
        )

    def test_reassignment_is_distinct_from_an_address_outside_the_snapshot(self):
        self.answers["ghcr.io"] += self.answers["api.github.com"] * 2
        self.assertEqual(policy.dns_changes(self.key, ENV), "github ipv4 to-registry=1")
        self.assertEqual([call.args[0] for call in self.resolve.call_args_list], list(self.hosts))
        self.assertEqual(self.kernel.call_count, 2)

    def test_boundary_loopback_is_redacted_and_disqualifies_observation(self):
        self.answers["api.github.com"].append((("::1", 443),))
        with (
            patch.object(ipaddress.IPv6Address, "is_global", False),
            patch.object(Path, "open", mock_open(read_data=b"::1 api.github.com\n")),
        ):
            result = policy.dns_changes(self.key, ENV)
        self.assertEqual(
            result, "unavailable dns-address github ipv6 loopback hosts=match answer=mixed"
        )
        with (
            patch.object(
                policy.subprocess,
                "run",
                return_value=subprocess.CompletedProcess([], 0, stdout=result),
            ),
            redirect_stdout(io.StringIO()) as output,
        ):
            self.assertFalse(policy.observe_dns())
            self.assertEqual(output.getvalue(), f"Egress DNS · {result}\n")

    def test_incomplete_dns_or_policy_cannot_look_stable(self):
        self.answers["ghcr.io"] = []
        self.assertEqual(policy.dns_changes(self.key, ENV), "unavailable resolver")
        self.kernel.side_effect = OSError(OTHER)
        self.assertEqual(policy.dns_changes(self.key, ENV), "unavailable rules")

    def test_malformed_rule_or_resolver_failure_cannot_disclose_values(self):
        self.listings[0] = self.listings[0].replace("192.0.2.1 ", "192.0.2.1/24 ")
        self.assertEqual(policy.dns_changes(self.key, ENV), "unavailable rules")
        with patch.object(policy, "installed_services", return_value={}) as installed:
            self.resolve.side_effect = OSError(OTHER)
            self.assertEqual(policy.dns_changes(self.key, ENV), "unavailable resolver")
            installed.assert_called_once_with()

    def test_each_family_needs_a_complete_listing_even_without_service_grants(self):
        for partial in ("", self.listings[1].rsplit("\n", 1)[0]):
            self.kernel.side_effect = [self.listings[0], partial]
            self.assertEqual(policy.dns_changes(self.key, ENV), "unavailable rules")
        self.kernel.side_effect = [self.listings[0], "\n".join(policy.rules(6, {}, False, UID)[2:])]
        self.assertEqual(policy.dns_changes(self.key, ENV), "registry ipv6 added=1")

    def test_partial_report_invalidates_the_trial_but_keeps_counts_and_cleanup(self):
        success = subprocess.CompletedProcess([], 0, stdout="unchanged\n")
        with (
            patch.object(policy, "counters", return_value={"registry": 1}),
            patch.object(policy, "remove") as cleanup,
            patch.object(
                policy.subprocess,
                "run",
                side_effect=[subprocess.TimeoutExpired(OTHER, 15), success, success],
            ),
            patch.dict(os.environ, GITHUB_STEP_SUMMARY="summary", GITHUB_ENV="env"),
            patch.object(Path, "open", mock_open()) as files,
            redirect_stdout(io.StringIO()) as output,
        ):
            os.environ.pop("CI_EGRESS_SNAPSHOT", None)
            for index in (1, 2):
                files().write.reset_mock()
                policy.sample(self.key, "report", UID)
                state = files().write.call_args_list[0].args[0]
                self.assertTrue(state.startswith("CI_EGRESS_SNAPSHOT="))
                self.assertNotIn(OTHER, state)
                os.environ["CI_EGRESS_SNAPSHOT"] = state.split("=", 1)[1]
                self.assertIn(f"Egress interval {index}", output.getvalue())
            self.assertFalse(policy.finish(self.key, "report", UID))
            cleanup.assert_called_once_with(policy.TOOLS, UID)
            self.assertIn("Egress interval 3", output.getvalue())
            self.assertIn("unavailable timeout", output.getvalue())
            self.assertNotIn(OTHER, output.getvalue())

    def test_unexpected_reader_output_is_discarded_and_cannot_qualify(self):
        for result, eligible in (
            ("registry ipv4 to-github=1, release ipv6 removed=2", True),
            (f"registry ipv4 to-{OTHER}=1", False),
            (f"unavailable dns-address github ipv4 loopback hosts={OTHER} answer=only", False),
            ("registry ipv4 added=0", False),
            ("unavailable resolver", False),
            (f"unchanged\n{OTHER}", False),
            ("", False),
        ):
            with (
                self.subTest(result=result),
                patch.object(
                    policy.subprocess,
                    "run",
                    return_value=subprocess.CompletedProcess([], 0, stdout=result),
                ),
                redirect_stdout(io.StringIO()) as output,
            ):
                self.assertEqual(policy.observe_dns(), eligible)
                self.assertNotIn(OTHER, output.getvalue())

    def test_enforcement_never_requeries_dns(self):
        with (
            patch.object(policy, "counters", return_value={"registry": 1}),
            patch.object(policy, "remove"),
            patch.object(policy.subprocess, "run") as child,
            patch.dict(
                os.environ,
                GITHUB_STEP_SUMMARY="summary",
                CI_EGRESS_SNAPSHOT=NetworkTests.prior(self.key),
            ),
            patch.object(Path, "open", mock_open()),
            redirect_stdout(io.StringIO()),
        ):
            self.assertFalse(policy.finish(self.key, "enforce", UID))
            child.assert_not_called()
            self.resolve.assert_not_called()


class NetworkTests(unittest.TestCase):
    """Replace every network and netfilter interaction with a local fixture."""

    def setUp(self):
        self.enterContext(patch.object(policy, "observe_dns", return_value=True))
        self.enterContext(patch.object(policy, "report_resolver"))
        self.enterContext(patch.object(policy, "observed_github_lookup", policy.lookup))

    def test_fixed_service_groups_and_control_hosts_only(self):
        host = "example.actions.githubusercontent.com"
        env = {"ACTIONS_ID_TOKEN_REQUEST_URL": f"https://{host}/sensitive?value=hidden"}
        selected = policy.endpoints(JOB, env)
        self.assertEqual(selected[host], "actions")
        self.assertNotIn("sensitive", str(selected))
        self.assertNotIn("registry", policy.endpoints("release-publish/tag", {}).values())
        self.assertNotIn("sigstore", policy.endpoints("release-images/publish", {}).values())
        with self.assertRaises(ValueError):
            policy.endpoints(JOB, {"ACTIONS_RUNTIME_URL": f"https://{host}.example.org/"})

    def test_verifiers_can_refresh_trust_metadata_without_signing_access(self):
        tuf = "tuf-repo-cdn.sigstore.dev"
        self.assertIn(tuf, policy.endpoints(JOB, {}))
        for key in ("promote/promote", "promote-testing/promote", "base-images/propose"):
            hosts = policy.endpoints(key, {})
            self.assertIn(tuf, hosts)
            self.assertNotIn("fulcio.sigstore.dev", hosts)
            self.assertNotIn("rekor.sigstore.dev", hosts)
        for key in ("promote/sync-testing", "release-images/publish"):
            self.assertNotIn(tuf, policy.endpoints(key, {}))

    def test_dns_snapshot_is_dual_stack_isolated_and_fresh(self):
        resolvers = "nameserver 192.0.2.53\n"
        with (
            patch.object(policy.socket, "getaddrinfo", return_value=[(("127.0.0.1", 443),)]),
            self.assertRaises(ValueError),
        ):
            policy.destinations(JOB, ENV, resolvers)
        with (
            patch.object(ipaddress.IPv4Address, "is_global", True),
            patch.object(ipaddress.IPv6Address, "is_global", True),
        ):
            for address in ("192.0.2.10", "192.0.2.11"):
                answers = [((address, 443),), (("2001:db8::1", 443),)]
                with patch.object(policy.socket, "getaddrinfo", return_value=answers):
                    targets = policy.destinations(JOB, ENV, resolvers)
                for version, ip in ((4, address), (6, "2001:db8::1")):
                    for block, verdict in ((False, "RETURN"), (True, "REJECT")):
                        rules = policy.rules(version, targets, block, UID)
                        self.assertIn(f"--uid-owner {UID}", rules[1])
                        self.assertIn("ESTABLISHED,RELATED", rules[3])
                        self.assertIn(f"-d {ip} -p tcp --dport 443", "\n".join(rules))
                        self.assertNotIn(OTHER, "\n".join(rules))
                        self.assertTrue(rules[-1].endswith(f"dst-other -j {verdict}"))
                        self.assertEqual(
                            any("-p udp --dport 53" in r and "dst-dns" in r for r in rules),
                            version == 4,
                        )

    @staticmethod
    def prior(key):
        return json.dumps([policy.OPERATIONS[key] - 1, [0] * (len(policy.GROUPS) * 2), True])

    @staticmethod
    def report(key, counts):
        """Check report eligibility using only synthetic destination counts."""
        with (
            patch.object(policy, "counters", return_value=counts),
            patch.object(policy, "remove"),
            patch.object(Path, "open", mock_open()),
            patch.dict(
                os.environ,
                GITHUB_STEP_SUMMARY="summary",
                CI_EGRESS_SNAPSHOT=NetworkTests.prior(key),
            ),
            redirect_stdout(io.StringIO()),
        ):
            return policy.finish(key, "report", UID)

    def test_cached_trust_metadata_is_optional_and_cannot_replace_the_registry(self):
        self.assertTrue(self.report("promote/promote", {"registry": 1}))
        self.assertFalse(self.report("promote/promote", {"tuf": 1}))

    def test_base_proposal_can_qualify_without_signing_traffic(self):
        counts = {"registry": 1, "github": 1}
        self.assertTrue(self.report("base-images/propose", counts))
        self.assertFalse(self.report("base-images/sign", counts))
        self.assertTrue(self.report("base-images/sign", {**counts, "sigstore": 1}))

    def test_invalid_resolver_configuration_cannot_start_a_trial(self):
        for text in ("", "# no resolver", "search example.org", "nameserver", "nameserver bad"):
            with (
                self.subTest(text=text),
                patch.object(policy, "enforce", side_effect=[False, True]),
                patch.object(Path, "read_text", return_value=text),
                patch.object(policy.socket, "getaddrinfo", return_value=[]),
                patch.object(policy, "kernel") as kernel,
                redirect_stdout(io.StringIO()) as output,
            ):
                self.assertEqual(policy.start(JOB, ENV, UID), "unavailable")
                self.assertIn("::warning::", output.getvalue())
                with self.assertRaises(ValueError):
                    policy.start(JOB, ENV, UID)
                kernel.assert_not_called()

    def test_failed_or_malformed_counters_disqualify_the_trial_and_stop_enforcement(self):
        for result, error in (
            (OSError, OSError),
            (subprocess.TimeoutExpired("read", 15), subprocess.SubprocessError),
            ("1 0 /* dst-registry */", ValueError),
            ("invalid 0 /* dst-other */", ValueError),
        ):
            for mode in ("report", "enforce"):
                with (
                    self.subTest(result=result, mode=mode),
                    patch.object(policy, "kernel", side_effect=[None, result]),
                    patch.object(policy, "remove") as remove,
                    redirect_stdout(io.StringIO()) as output,
                ):
                    if mode == "report":
                        self.assertFalse(policy.finish(JOB, mode, UID))
                        self.assertIn("::warning::", output.getvalue())
                    else:
                        with self.assertRaises(error):
                            policy.finish(JOB, mode, UID)
                    remove.assert_called_once_with(policy.TOOLS, UID)

    def test_cleanup_errors_are_fatal_even_after_a_counter_failure(self):
        for mode in ("report", "enforce"):
            with (
                self.subTest(mode=mode),
                patch.object(policy, "counters", side_effect=ValueError),
                patch.object(policy, "kernel", side_effect=[OSError, None]) as kernel,
                redirect_stdout(io.StringIO()),
                self.assertRaisesRegex(RuntimeError, "cleanup failed"),
            ):
                policy.finish(JOB, mode, UID)
            self.assertEqual(
                [c.args[0] for c in kernel.call_args_list], [f"{t}-restore" for t in policy.TOOLS]
            )

    def test_family_failure_removes_only_the_guard_and_never_grants_enforcement(self):
        for block in (False, True):
            with (
                patch.object(policy, "enforce", return_value=block),
                patch.object(policy, "destinations", return_value={}),
                patch.object(Path, "read_text", return_value=""),
                patch.object(policy, "kernel", side_effect=[None, OSError, None]) as kernel,
            ):
                if block:
                    with self.assertRaises(OSError):
                        policy.start(JOB, ENV, UID)
                else:
                    with redirect_stdout(io.StringIO()):
                        self.assertEqual(policy.start(JOB, ENV, UID), "unavailable")
                self.assertEqual(kernel.call_count, 3)
                for operation in kernel.call_args_list:
                    self.assertIn("--noflush", operation.args)
                    self.assertNotIn("-F OUTPUT", operation.kwargs["changes"])
                self.assertIn(f"-X {policy.CHAIN}", kernel.call_args.kwargs["changes"])

    def test_transient_failure_does_not_combine_operation_windows(self):
        job = "ansible-controller/sign"
        with (
            patch.object(policy, "counters", side_effect=[OSError, {}, {}, {}, {}]),
            patch.dict(os.environ, GITHUB_ENV="env"),
            patch.object(Path, "open", mock_open()) as files,
            patch.object(policy, "remove") as cleanup,
            redirect_stdout(io.StringIO()) as output,
        ):
            os.environ.pop("CI_EGRESS_SNAPSHOT", None)
            for _ in range(2):
                policy.sample(job, "report", UID)
                for entry in files().write.call_args_list:
                    if entry.args[0].startswith("CI_EGRESS_SNAPSHOT="):
                        os.environ["CI_EGRESS_SNAPSHOT"] = entry.args[0].split("=", 1)[1]
            self.assertFalse(policy.finish(job, "report", UID))
            cleanup.assert_called_once_with(policy.TOOLS, UID)
            self.assertNotIn("Egress interval", output.getvalue())

    def test_both_unclassified_dns_counters_are_required(self):
        partial = (
            "1 0 /* dst-unclassifiedhttps */\n2 0 /* dst-unclassifieddns */\n7 0 /* dst-other */\n"
        )
        complete = partial + "3 0 /* dst-unclassifieddns */\n"
        with patch.object(policy, "kernel", side_effect=[None, partial, None, complete]):
            with self.assertRaises(ValueError):
                policy.counters(policy.TOOLS[0], UID)
            totals = policy.counters(policy.TOOLS[0], UID)
            self.assertEqual(totals, {"unclassifieddns": 5, "unclassifiedhttps": 1, "other": 1})

    def test_interval_deltas_keep_earlier_unknown_traffic_and_redact_input(self):
        job = "base-images/sign"
        snapshot = (
            f"2 0 {OTHER} /* dst-registry */\n"
            "1 0 /* dst-unclassifiedhttps */\n"
            "0 0 /* dst-unclassifieddns */\n"
            "0 0 /* dst-unclassifieddns */\n"
            "1 0 /* dst-other */\n"
        )
        later = snapshot.replace("2 0", "5 0")
        with (
            patch.object(
                policy,
                "kernel",
                side_effect=[None, snapshot, None, snapshot, None, later, None, snapshot],
            ),
            patch.dict(os.environ, GITHUB_ENV="env", GITHUB_STEP_SUMMARY="summary"),
            patch.object(Path, "open", mock_open()) as files,
            patch.object(policy, "remove") as cleanup,
            redirect_stdout(io.StringIO()) as output,
        ):
            os.environ.pop("CI_EGRESS_SNAPSHOT", None)
            policy.sample(job, "report", UID)
            state = files().write.call_args_list[0].args[0]
            self.assertNotIn(OTHER, state)
            self.assertIn("ipv6/unclassifiedhttps/https=1", output.getvalue())
            os.environ["CI_EGRESS_SNAPSHOT"] = state.split("=", 1)[1]
            self.assertFalse(policy.finish(job, "report", UID))
            cleanup.assert_called_once_with(policy.TOOLS, UID)
            self.assertNotIn(OTHER, output.getvalue())
            self.assertIn("Egress interval 2 · ipv4/registry/https=3\n", output.getvalue())
            self.assertIn("Unexpected egress observed", output.getvalue())

    def test_missing_or_decreasing_intervals_prevent_a_clean_trial(self):
        for state in (
            "null",
            "[]",
            json.dumps([0, [0] * len(policy.GROUPS) * 2, True]),
            self.prior(JOB).replace("true", "1"),
            self.prior(JOB).replace("0", "9"),
        ):
            with (
                self.subTest(state=state),
                patch.dict(os.environ, CI_EGRESS_SNAPSHOT=state),
                patch.object(policy, "counters", return_value={"registry": 1, "sigstore": 1}),
                patch.object(policy, "remove") as cleanup,
                redirect_stdout(io.StringIO()) as output,
            ):
                self.assertFalse(policy.finish(JOB, "report", UID))
                self.assertIn(policy.UNAVAILABLE, output.getvalue())
                with self.assertRaises(ValueError):
                    policy.finish(JOB, "enforce", UID)
                self.assertEqual(cleanup.call_count, 2)

    def test_unclassified_port_counters_cannot_change_the_verdict(self):
        for version in (4, 6):
            for block in (False, True):
                rules = policy.rules(version, {}, block, UID)
                for protocol, port, kind in (
                    ("tcp", 443, "https"),
                    ("tcp", 53, "dns"),
                    ("udp", 53, "dns"),
                ):
                    self.assertIn(
                        f"-A {policy.CHAIN} -p {protocol} --dport {port} -m comment --comment dst-unclassified{kind}",
                        rules[:-1],
                    )
                self.assertTrue(rules[-1].endswith("-j REJECT" if block else "-j RETURN"))

    def test_unknown_traffic_is_reported_or_blocked_without_publishing_addresses(self):
        for other, mode in ((0, "report"), (3, "report"), (0, "enforce"), (3, "enforce")):
            output = io.StringIO()
            snapshot = f"1 0 {OTHER} /* dst-sigstore */\n2 0 /* dst-registry */\n0 0 /* dst-unclassifiedhttps */\n0 0 /* dst-unclassifieddns */\n0 0 /* dst-unclassifieddns */\n{other} 0 /* dst-other */\n"
            with (
                patch.object(policy, "kernel", return_value=snapshot) as kernel,
                patch.object(Path, "open", mock_open()) as summary,
                patch.dict(
                    os.environ, GITHUB_STEP_SUMMARY="summary", CI_EGRESS_SNAPSHOT=self.prior(JOB)
                ),
                redirect_stdout(output),
            ):
                if other and mode == "enforce":
                    with self.assertRaises(ValueError):
                        policy.finish(JOB, mode, UID)
                else:
                    self.assertEqual(policy.finish(JOB, mode, UID), not other and mode == "report")
                status = "".join(entry.args[0] for entry in summary().write.call_args_list)
                self.assertNotIn(OTHER, output.getvalue() + status)
                self.assertIn(f"other={2 * other}", status)
                self.assertEqual(
                    [x.args[0] for x in kernel.call_args_list[-2:]],
                    [f"{tool}-restore" for tool in policy.TOOLS],
                )


class WiringTests(unittest.TestCase):
    """Keep the policy checksummed and active across every privileged operation."""

    def test_retag_does_not_install_tools_inside_the_guard(self):
        path = GITHUB / "actions/retag-verified-digest/action.yml"
        nested = yaml.safe_load(path.read_text(encoding="utf-8"))["runs"]["steps"]
        self.assertTrue(any("cosign verify" in step.get("run", "") for step in nested))
        self.assertFalse(any("uses" in step for step in nested))

    def test_all_retag_callers_install_pinned_cosign_before_verification_or_guard(self):
        release = workflow("release-images")["env"]["COSIGN_RELEASE"]
        for source in ("promote", "promote-testing"):
            jobs = workflow(source)["jobs"]
            for job in ("verify", "promote"):
                with self.subTest(source=source, job=job):
                    steps = jobs[job]["steps"]
                    retag = [
                        i
                        for i, step in enumerate(steps)
                        if step.get("uses") == "./.github/actions/retag-verified-digest"
                    ]
                    self.assertTrue(retag)
                    installers = [
                        i
                        for i, step in enumerate(steps)
                        if step.get("uses", "").startswith("sigstore/cosign-installer@")
                    ]
                    self.assertEqual(len(installers), 1)
                    install = steps[installers[0]]
                    self.assertNotIn("if", install)
                    self.assertRegex(install["uses"], r"@[a-f0-9]{40}$")
                    self.assertEqual(install["with"]["cosign-release"], release)
                    self.assertLess(installers[0], min(retag))
                    if job == "promote":
                        start = next(
                            i for i, step in enumerate(steps) if step.get("id") == "egress"
                        )
                        self.assertLess(installers[0], start)
                    else:
                        self.assertEqual(steps[retag[0]]["with"]["verify-only"], "true")

    def test_sync_trial_requires_the_conditional_write_to_succeed(self):
        steps = workflow("promote")["jobs"]["sync-testing"]["steps"]
        write = next(step for step in steps if "retag.sh" in step.get("run", ""))
        self.assertEqual(write["if"], "steps.decide.outputs.move == 'true'")
        self.assertEqual(write.get("id"), "move_testing")
        self.assertEqual(
            steps[-1]["if"],
            "${{ success() && steps.egress_result.outputs.clean == 'true' && steps.move_testing.outcome == 'success' }}",
        )

    def test_each_operation_has_an_interval_with_the_same_pinned_reader(self):
        reader = None
        for key in policy.JOBS:
            source, job = key.split("/")
            steps = workflow(source)["jobs"][job]["steps"]
            indices = {step.get("id"): i for i, step in enumerate(steps)}
            interval = steps[indices["egress"] + 1 : indices["egress_result"]]
            interval = [
                step
                for step in interval
                if step.get("name") != "Require a valid runtime base deadline"
            ]
            samples = interval[1::2]
            self.assertTrue(samples, key)
            self.assertEqual(len(interval), 2 * policy.OPERATIONS[key] - 1)
            reader = reader or samples[0]
            self.assertTrue(all(step == reader for step in samples), key)
            self.assertNotIn(reader, interval[::2])
            self.assertEqual(reader["env"]["POLICY_HASH"], DIGEST)
            self.assertIn('python3 -I "$policy" sample', reader["run"])
            self.assertLess(
                reader["run"].index("sha256sum --check"), reader["run"].index("python3 -I")
            )

    def test_pinned_policy_order_and_cleanup(self):
        bootstrap = None
        cleanup = None
        for key in policy.JOBS:
            source, name = key.split("/")
            steps = workflow(source)["jobs"][name]["steps"]
            by_id = {s["id"]: i for i, s in enumerate(steps) if "id" in s}
            start = by_id["egress"]
            finish = by_id["egress_result"]
            self.assertGreater(finish, start + 1)
            bootstrap = bootstrap or steps[start]
            cleanup = cleanup or steps[finish]
            self.assertEqual(steps[start], bootstrap)
            self.assertEqual(steps[finish], cleanup)
            for step in (bootstrap, cleanup):
                self.assertEqual(step["env"]["POLICY_HASH"], DIGEST)
                self.assertLess(
                    step["run"].index("sha256sum --check"), step["run"].index("python3 -I")
                )
            self.assertIn("always()", cleanup["if"])
            self.assertIn("$GITHUB_WORKFLOW_SHA", bootstrap["run"])
            self.assertEqual(steps[-1]["name"], f"Clean egress trial {name} {DIGEST}")
            self.assertIn(
                "success() && steps.egress_result.outputs.clean == 'true'", steps[-1]["if"]
            )
            for index, step in enumerate(steps):
                action = step.get("uses", "")
                if action.startswith(
                    (
                        "actions/checkout@",
                        "sigstore/cosign-installer@",
                        "actions/download-artifact@",
                    )
                ):
                    self.assertLess(index, start)
                if action.startswith("actions/upload-artifact@"):
                    self.assertGreater(index, finish)
                if action.startswith(
                    (
                        "docker/login-action@",
                        "actions/create-github-app-token@",
                        "actions/attest-",
                        "./.github/actions/",
                    )
                ):
                    self.assertTrue(start < index < finish)
            if key in {"base-images/sign", "release-images/sign"}:
                actions = [step.get("uses", "").split("@")[0] for step in steps]
                login = actions.index("docker/login-action")
                upload = actions.index("actions/upload-artifact")
                self.assertTrue(start < login < finish < upload < len(steps) - 1)
                if source == "base-images":
                    self.assertLess(actions.index("actions/download-artifact"), start)
                else:
                    self.assertTrue(login < by_id["provenance"] < by_id["verified_index"] < finish)
                    self.assertTrue(finish < by_id["stage_index"] < upload)
            if name in {"sign", "tag"} and source != "base-images":
                self.assertFalse(
                    any(s.get("uses", "").startswith("actions/checkout@") for s in steps)
                )


if __name__ == "__main__":
    unittest.main()
