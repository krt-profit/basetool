#!/usr/bin/env python3
"""Verify alert catalogue generation and its read-only CI check."""

# Copyright (C) 2026 Lucas Greuloch
# SPDX-License-Identifier: GPL-3.0-only

import io
import runpy
import sys
import tempfile
import unittest
from contextlib import redirect_stderr
from pathlib import Path
from unittest.mock import patch

MAIN = runpy.run_path(str(Path(__file__).with_name("monitoring-alert-catalog.py")))["main"]


class AlertCatalogueTest(unittest.TestCase):
    """Check completeness, uniqueness and drift for both rule sources."""

    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.prom = self.root / "prometheus/alerts/app.yml"
        self.loki = self.root / "loki/rules/tenant/logs.yaml"
        for path, name in ((self.prom, "AppDown"), (self.loki, "LogError")):
            path.parent.mkdir(parents=True)
            path.write_text(
                f"groups:\n- name: test\n  rules:\n  - alert: {name}\n"
                "    annotations: {summary: 'check | status'}\n  - record: live_total\n",
                encoding="utf-8",
            )
        (self.root / "prometheus/prometheus.yml").write_text(
            "rule_files: ['/etc/prometheus/alerts/*.yml']\n", encoding="utf-8"
        )
        self.notes = self.root / "incident-response.md"
        self.notes.write_text("### LogError / AppDown\n", encoding="utf-8")
        self.output = self.root / "alerts.md"

    def run_catalogue(self, *args):
        argv = ["catalog", "--monitoring-dir", str(self.root), *args]
        with patch.object(sys, "argv", argv), redirect_stderr(io.StringIO()):
            return MAIN()

    def test_round_trip_links_rules_and_optional_notes(self):
        self.assertEqual(self.run_catalogue("--write"), 0)
        self.assertEqual(self.run_catalogue(), 0)
        result = self.output.read_text(encoding="utf-8")
        self.assertIn("app.yml#L4", result)
        self.assertIn("logs.yaml#L4", result)
        self.assertIn(r"check \| status", result)
        self.assertEqual(result.count("incident-response.md#logerror--appdown"), 2)
        self.assertNotIn("live_total", result)

    def test_changed_summary_extra_missing_or_duplicate_row_fails_without_writing(self):
        self.assertEqual(self.run_catalogue("--write"), 0)
        expected = self.output.read_text(encoding="utf-8")
        row = next(line for line in expected.splitlines() if "[`AppDown`]" in line)
        for changed in (
            expected.replace("check", "inspect"),
            expected + "| Extra | Wrong | — |\n",
            expected.replace(row + "\n", ""),
            expected + row + "\n",
        ):
            with self.subTest(changed=changed):
                self.output.write_text(changed, encoding="utf-8")
                self.assertEqual(self.run_catalogue("--check"), 1)
                self.assertEqual(self.output.read_text(encoding="utf-8"), changed)
        self.assertEqual(self.run_catalogue("--write"), 0)
        self.prom.write_text(
            self.prom.read_text(encoding="utf-8").replace("check", "inspect"), encoding="utf-8"
        )
        self.assertEqual(self.run_catalogue("--check"), 1)

    def test_duplicate_rule_across_engines_or_missing_summary_is_refused(self):
        source = self.loki.read_text(encoding="utf-8")
        for changed in (
            source.replace("LogError", "AppDown"),
            source.replace("check | status", ""),
        ):
            with self.subTest(changed=changed):
                self.loki.write_text(changed, encoding="utf-8")
                self.assertEqual(self.run_catalogue("--write"), 1)
                self.assertFalse(self.output.exists())

    def test_prometheus_rule_must_be_loaded_by_its_config(self):
        self.prom.rename(self.prom.with_suffix(".yaml"))
        self.assertEqual(self.run_catalogue("--write"), 1)
        self.assertFalse(self.output.exists())

    def test_log_stream_variants_require_a_distinct_stream(self):
        shape = (
            "  - alert: LogStreamSilent\n    labels: {stream: %s}\n    annotations: {summary: %s}\n"
        )
        self.prom.write_text(
            "groups:\n- name: tails\n  rules:\n"
            + shape % ("first", "First")
            + shape % ("second", "Second"),
            encoding="utf-8",
        )
        self.notes.write_text("", encoding="utf-8")
        self.assertEqual(self.run_catalogue("--write"), 0)
        result = self.output.read_text(encoding="utf-8")
        self.assertIn("LogStreamSilent (stream=first)", result)
        self.assertIn("LogStreamSilent (stream=second)", result)
        self.prom.write_text(
            self.prom.read_text(encoding="utf-8").replace("stream: second", "stream: first"),
            encoding="utf-8",
        )
        self.assertEqual(self.run_catalogue("--write"), 1)

    def test_notes_are_optional_but_must_resolve_once(self):
        for headings in ("### Retired\n", "### AppDown\n### AppDown\n"):
            with self.subTest(headings=headings):
                self.notes.write_text(headings, encoding="utf-8")
                self.assertEqual(self.run_catalogue("--write"), 1)
        self.notes.write_text("", encoding="utf-8")
        self.assertEqual(self.run_catalogue("--write"), 0)


if __name__ == "__main__":
    unittest.main()
