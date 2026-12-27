#!/usr/bin/env python3
"""Check or regenerate the Playwright index from the scenario documents and Java sources."""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path
from tempfile import TemporaryDirectory

ROOT = Path(__file__).resolve().parents[2]
DOCS = Path("docs/e2e-test")
JAVA = Path("frontend/src/e2e/java")
START = "<!-- BEGIN generated E2E index -->"
END = "<!-- END generated E2E index -->"
GROUPS = (
    "Grund-Flows",
    "Rollen, Mandanten & staffel-/SK-übergreifend",
    "Weitere Bereiche",
    "Ad-hoc-Prüfharnische (kein Use Case)",
    "Messharnisch (kein Use Case)",
    "Werkzeuge der Suite (kein Use Case)",
)
CLASS_LINK = re.compile(r"\[`(\w+)`\]\(([^)]+\.java)\)")
TAG = re.compile(r'^\s*@Tag\("([^"]+)"\)', re.MULTILINE)


def suite_classes(root: Path) -> dict[Path, tuple[str, ...]]:
    """Find test classes in the E2E source set and their JUnit tags."""
    classes = {}
    seen = set()
    for path in sorted((root / JAVA).rglob("*.java")):
        java = path.read_text(encoding="utf-8")
        tags = tuple(sorted(set(TAG.findall(java))))
        if not (
            tags
            or path.stem.endswith("Test")
            or re.search(r"^\s*@(?:Parameterized)?Test\b", java, re.MULTILINE)
        ):
            continue
        if not tags:
            raise ValueError(f"{path.name}: test class has no @Tag")
        if path.stem in seen:
            raise ValueError(f"ambiguous E2E class name: {path.stem}")
        seen.add(path.stem)
        classes[path.resolve()] = tags
    if not classes:
        raise ValueError(f"no E2E test classes under {JAVA}")
    return classes


def assigned_links(line: str, class_table: bool, source: Path) -> list[tuple[str, str]]:
    """Read linked classes from a metadata cell or a scenario table’s first column."""
    if not line.startswith("|"):
        return []
    cells = [cell.strip() for cell in line.strip("|").split("|")]
    if cells[0] in {"**Testklasse**", "**Testklassen**"} and len(cells) >= 2:
        cell = cells[1]
    elif class_table and not re.fullmatch(r"[:\s-]+", cells[0]):
        cell = cells[0]
    else:
        return []
    links = CLASS_LINK.findall(cell)
    remainder = CLASS_LINK.sub("", cell)
    if not links or re.search(r"\b\w+Test\b|\.java\b", remainder):
        raise ValueError(f"{source.name}: a declared test class needs a Java source link: {cell}")
    return links


def source_assignments(source: Path) -> list[tuple[str, str, Path]]:
    """Read each assigned class together with its index group and document link."""
    lines = source.read_text(encoding="utf-8").splitlines()
    if not lines or not lines[0].startswith("# "):
        raise ValueError(f"{source.name}: missing document title")
    title = lines[0][2:]
    if source.name.startswith("UC-"):
        match = re.fullmatch(r"(UC-\d+) — (.+)", title)
        if not match or not source.name.startswith(match[1] + "-"):
            raise ValueError(f"{source.name}: title must start with its UC identifier")
    label = f"[{title}]({source.name})"
    group = ""
    class_table = False
    assignments = []
    for line in lines:
        if not line.startswith("|"):
            class_table = False
        if re.match(r"^\|\s*(Test class|Klasse)\s*\|", line):
            class_table = True
            continue
        if source.name == "harnesses.md" and line.startswith("## "):
            section = line[3:]
            anchor = re.sub(r"[^\w -]", "", section.lower()).replace(" ", "-")
            label = f"[{section}]({source.name}#{anchor})"
            group = ""
        if line.startswith("| **Indexgruppe**"):
            if group:
                raise ValueError(f"{source.name}: duplicate index group")
            group = line.split("|")[2].strip()
            if group not in GROUPS:
                raise ValueError(f"{source.name}: unknown index group {group!r}")
        for name, target in assigned_links(line, class_table, source):
            if not group:
                raise ValueError(f"{source.name}: missing Indexgruppe before class assignment")
            path = (source.parent / target).resolve()
            if name != path.stem:
                raise ValueError(f"{source.name}: incorrect class link {name}: {target}")
            assignments.append((group, label, path))
    if not assignments:
        raise ValueError(f"{source.name}: no assigned classes")
    return assignments


def case_rows(root: Path) -> str:
    """Check both directions of class ownership and render the overview."""
    docs = root / DOCS
    classes = suite_classes(root)
    cases = sorted(docs.glob("UC-*.md"))
    numbers = [source.stem.split("-", 2)[1] for source in cases]
    if len(numbers) != len(set(numbers)):
        raise ValueError("duplicate use-case number")
    owners = {}
    groups = {name: {} for name in GROUPS}
    for source in [docs / "rollen-und-scope.md", *cases, docs / "harnesses.md"]:
        for group, label, path in source_assignments(source):
            if path not in classes:
                raise ValueError(f"{source.name}: obsolete class link {path.name}")
            if path in owners:
                raise ValueError(f"{path.stem} assigned twice: {owners[path]} and {source.name}")
            owners[path] = source.name
            groups[group].setdefault(label, []).append(path)
    missing = sorted(path.stem for path in classes.keys() - owners.keys())
    if missing:
        raise ValueError("unassigned E2E classes: " + ", ".join(missing))
    output = []
    for group, rows in groups.items():
        output.extend(
            [f"### {group}", "", "| Dokument | JUnit-Tags | Testklassen |", "| --- | --- | --- |"]
        )
        for label, paths in rows.items():
            tags = {tag for path in paths for tag in classes[path]}
            tag_text = ", ".join(f"`{tag}`" for tag in sorted(tags))
            class_text = ", ".join(f"`{path.stem}`" for path in paths)
            output.append(f"| {label} | {tag_text} | {class_text} |")
        output.append("")
    return "\n".join(output).rstrip()


def updated_index(root: Path) -> str:
    """Replace only the delimited generated block in the existing overview."""
    readme = (root / DOCS / "README.md").read_text(encoding="utf-8")
    if (
        readme.count(START) != 1
        or readme.count(END) != 1
        or readme.index(END) <= readme.index(START)
    ):
        raise ValueError("README.md: expected one ordered pair of E2E index markers")
    before, _, after = readme.partition(START)
    return before + START + "\n\n" + case_rows(root) + "\n\n" + END + after.partition(END)[2]


def selftest() -> None:
    """Exercise exact coverage, membership changes and generated-block boundaries."""
    with TemporaryDirectory() as work:
        root = Path(work)
        docs, java = root / DOCS, root / JAVA
        docs.mkdir(parents=True)
        java.mkdir(parents=True)
        header = f"| **Indexgruppe** | {GROUPS[0]} |\n"
        for name in ("MemberTest", "RoleTest", "OptInTest"):
            (java / f"{name}.java").write_text(f'@Tag("e2e")\nclass {name} {{}}', encoding="utf-8")

        def linked(name: str) -> str:
            return f"[`{name}`](../../{JAVA.as_posix()}/{name}.java)"

        role = docs / "rollen-und-scope.md"
        role.write_text(
            "# Rollen\n" + header + "| **Testklasse** | " + linked("RoleTest") + " |",
            encoding="utf-8",
        )
        (docs / "harnesses.md").write_text(
            "# Harnesses\n## Probe\n"
            + header
            + "\n| Klasse | Zweck |\n| --- | --- |\n| "
            + linked("OptInTest")
            + " | Probe |",
            encoding="utf-8",
        )
        uc = docs / "UC-01-test.md"
        case = "# UC-01 — Test\n" + header + "| **Testklasse** | " + linked("MemberTest") + " |"
        uc.write_text(case, encoding="utf-8")
        index = docs / "README.md"
        index.write_text(f"before\n{START}\nstale\n{END}\nafter\n", encoding="utf-8")
        expected = updated_index(root)
        assert expected.startswith("before\n") and expected.endswith("\nafter\n")
        assert "stale" not in expected and all(
            name in expected for name in ("MemberTest", "RoleTest", "OptInTest")
        )
        index.write_text(expected, encoding="utf-8")
        assert updated_index(root) == expected
        for wrong, message in (
            (case.replace(linked("MemberTest"), linked("ObsoleteTest")), "obsolete"),
            (
                case.replace(linked("MemberTest"), linked("MemberTest") + " · ObsoleteTest"),
                "source link",
            ),
            (case + "\n| **Testklasse** | " + linked("MemberTest") + " |", "assigned twice"),
            (case + "\n| **Testklasse** | " + linked("RoleTest") + " |", "assigned twice"),
        ):
            uc.write_text(wrong, encoding="utf-8")
            try:
                updated_index(root)
            except ValueError as error:
                assert message in str(error), error
            else:
                raise AssertionError(f"did not reject {message}")
        uc.write_text(case, encoding="utf-8")
        (java / "NewTest.java").write_text('@Tag("e2e")\nclass NewTest {}', encoding="utf-8")
        try:
            updated_index(root)
        except ValueError as error:
            assert "unassigned E2E classes: NewTest" in str(error), error
        else:
            raise AssertionError("did not reject unassigned class")


def main() -> int:
    """Check drift by default, regenerate on request, or run the fixture tests."""
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--write", action="store_true")
    mode.add_argument("--selftest", action="store_true")
    args = parser.parse_args()
    if args.selftest:
        selftest()
        print("E2E documentation self-test passed")
        return 0
    readme = ROOT / DOCS / "README.md"
    try:
        expected = updated_index(ROOT).encode("utf-8")
        if readme.read_bytes() == expected:
            return 0
        if args.write:
            readme.write_bytes(expected)
            return 0
        print(
            "E2E index is stale: run python3 .github/scripts/check_e2e_docs.py --write",
            file=sys.stderr,
        )
    except (OSError, ValueError) as error:
        print(error, file=sys.stderr)
    return 1


if __name__ == "__main__":
    sys.exit(main())
