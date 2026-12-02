#!/usr/bin/env python3
"""Generate or check the alert catalogue shipped with the monitoring runbook."""

# Copyright (C) 2026 Lucas Greuloch
# SPDX-License-Identifier: GPL-3.0-only

import argparse
import html
import re
import sys
from pathlib import Path

import yaml


def cell(value):
    """Render a plain-text annotation inside a Markdown table cell."""
    value = html.escape(" ".join(value.split()), quote=False)
    for char in ("\\", "|", "*", "_", "`", "[", "]"):
        value = value.replace(char, "\\" + char)
    return value


class RuleLoader(yaml.SafeLoader):
    """Attach the rule's source line to its safe YAML mapping."""

    def construct_mapping(self, node, deep=False):
        mapping = super().construct_mapping(node, deep)
        if "alert" in mapping:
            mapping["_source_line"] = node.start_mark.line + 1
        return mapping


def response_notes(root):
    """Index optional, named recovery notes by the alerts sharing each note."""
    notes = {}
    for heading in (root / "incident-response.md").read_text(encoding="utf-8").splitlines():
        if heading.startswith("### "):
            names = heading[4:].split(" / ")
            if not all(re.fullmatch(r"[a-zA-Z_][a-zA-Z0-9_]*", name) for name in names):
                raise ValueError(f"invalid alert heading in incident-response.md: {heading}")
            anchor = "--".join(names).lower()
            for name in names:
                if name in notes:
                    raise ValueError(f"duplicate recovery note for {name}")
                notes[name] = anchor
    return notes


def prometheus_files(root):
    """Match the rule_files mounted at /etc/prometheus, rejecting unreferenced definitions."""
    folder = root / "prometheus"
    config = yaml.safe_load((folder / "prometheus.yml").read_text(encoding="utf-8"))
    active = set()
    for pattern in config["rule_files"]:
        pattern = pattern.removeprefix("/etc/prometheus/")
        active.update(path for path in folder.glob(pattern) if path.is_file())
    discovered = {
        path for path in (folder / "alerts").rglob("*") if path.suffix in {".yaml", ".yml"}
    }
    missing = sorted(path.relative_to(root).as_posix() for path in discovered - active)
    if missing:
        raise ValueError("rules not loaded by prometheus.yml: " + ", ".join(missing))
    return sorted(active)


def catalogue(root):
    """Render every alert in source order by file, sorted by name within each file."""
    sections = []
    origins = {}
    notes = response_notes(root)
    alert_names = set()
    loki = sorted(p for p in (root / "loki/rules").glob("*/*") if p.suffix in {".yaml", ".yml"})
    for folder, files in (("prometheus/alerts", prometheus_files(root)), ("loki/rules", loki)):
        if not files:
            raise ValueError(f"{folder}: no rule files found")
        for path in files:
            source = path.relative_to(root).as_posix()
            rules = yaml.load(path.read_text(encoding="utf-8"), Loader=RuleLoader)
            rows = []
            for group in rules["groups"]:
                for rule in group["rules"]:
                    if "record" in rule and "alert" not in rule:
                        continue
                    name = rule["alert"]
                    alert_names.add(name)
                    identity = name
                    if name == "LogStreamSilent":
                        stream = rule["labels"]["stream"]
                        if not isinstance(stream, str) or not stream.strip():
                            raise ValueError(f"{source}: {name} has no stream label")
                        identity = f"{name} (stream={stream})"
                    if identity in origins:
                        raise ValueError(
                            f"duplicate alert {identity}: {source} and {origins[identity]}"
                        )
                    origins[identity] = source
                    summary = rule.get("annotations", {}).get("summary")
                    if not isinstance(summary, str) or not summary.strip():
                        raise ValueError(f"{source}: {name} has no summary")
                    rows.append((identity, name, rule["_source_line"], summary))
            if rows:
                sections += [
                    f"## [{source}]({source})",
                    "",
                    "| Alert | Summary | Recovery |",
                    "| --- | --- | --- |",
                ]
                for identity, name, line, summary in sorted(rows):
                    note = f"[Notes](incident-response.md#{notes[name]})" if name in notes else "—"
                    sections.append(
                        f"| [`{identity}`]({source}#L{line}) | {cell(summary)} | {note} |"
                    )
                sections.append("")
    obsolete = sorted(notes.keys() - alert_names)
    if obsolete:
        raise ValueError("recovery notes without an alert: " + ", ".join(obsolete))
    return "\n".join(
        [
            "# Alert catalogue",
            "",
            "Generated by `python scripts/monitoring-alert-catalog.py --write`.",
            "The linked rule files also contain the full descriptions delivered by Alertmanager.",
            "See the [incident response notes](incident-response.md) for additional diagnostics and recovery.",
            "",
            *sections,
        ]
    )


def main():
    """Compare the committed catalogue with the rules, or regenerate it."""
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--write", action="store_true", help="regenerate monitoring/alerts.md")
    mode.add_argument(
        "--check", action="store_true", help="check the committed catalogue (default)"
    )
    parser.add_argument(
        "--monitoring-dir", type=Path, default=Path(__file__).resolve().parents[1] / "monitoring"
    )
    args = parser.parse_args()
    target = args.monitoring_dir / "alerts.md"
    try:
        expected = catalogue(args.monitoring_dir)
        if args.write:
            with target.open("w", encoding="utf-8", newline="\n") as out:
                out.write(expected)
        elif not target.is_file() or target.read_text(encoding="utf-8") != expected:
            raise ValueError(f"{target} differs from its rules. Run {Path(__file__).name} --write.")
    except (OSError, ValueError, KeyError, TypeError, yaml.YAMLError) as exc:
        print(exc, file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
