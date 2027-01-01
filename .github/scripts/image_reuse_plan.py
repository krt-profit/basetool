#!/usr/bin/env python3
"""Decide, per release image, whether a main-branch push must rebuild it or may re-tag the previous one.

This is the git half of the decision (REQ-OPS-021, ADR-0210, ADR-0443); the registry checks stay in
the workflow. The application images' inputs are derived from ``docker/app/Dockerfile``'s context
``COPY`` sources:

* ``${MODULE}`` sources, the paths in ``MODULE_OWN`` and the ``src/main`` tree of a library module
  named ``<app>-<name>`` (``backend-exchange``) rebuild only their application;
* every other COPY source, plus ``STATIC_SHARED``, rebuilds all three applications.

The Keycloak image's ``runtime`` target copies nothing from the build context, so its inputs are
``KEYCLOAK_INPUTS``: its Dockerfile and the pipeline that builds every image.

A release commit (new dated CHANGELOG section) and anything unclear (unknown or non-ancestor base,
unreadable Dockerfile, git error) rebuild every image. ``--skip-check`` decides whether a superseded
main-push run skips (:func:`skip_decision`); ``--candidates`` lists reuse bases (:func:`base_candidates`).

Usage:
    image_reuse_plan.py --base <sha> --head <sha>     # one decision, JSON on stdout
    image_reuse_plan.py --skip-check --event push --pushed-ref refs/heads/main \\
        --head <sha> --before <sha> --tip <sha>       # {"skip": bool, "reason": ...}
    image_reuse_plan.py --candidates --before <sha> --head <sha> [--limit 20]
    image_reuse_plan.py --dry-run 30 [--ref origin/main]
    image_reuse_plan.py --selftest

Output of a decision: ``{"rebuild": [...], "reuse": [...], "reason": "...", "modules": {m: {"rebuild":
bool, "reason": "...", "inputs_changed": [...]}}, "base": ..., "head": ...}``. ``rebuild`` and
``reuse`` partition backend, frontend, ingest and keycloak.

Exit codes: 0 -> a decision was printed, or the selftest passed.
            1 -> the selftest failed.
"""

from __future__ import annotations

import argparse
import json
import re
import subprocess
import sys
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(Path(__file__).resolve().parent))
from app_version import newest_changelog_version

APP_DOCKERFILE = "docker/app/Dockerfile"
KEYCLOAK_DOCKERFILE = "docker/keycloak-server/Dockerfile"
MODULES = ("backend", "frontend", "ingest")
KEYCLOAK = "keycloak"
IMAGES = (*MODULES, KEYCLOAK)

PIPELINE = (
    ".github/workflows/release-images.yml",
    ".github/scripts/release_index.py",
    ".github/actions/setup-buildx",
)

STATIC_SHARED = (
    APP_DOCKERFILE,
    ".dockerignore",
    *PIPELINE,
    ".github/scripts/app_version.py",
)

KEYCLOAK_INPUTS = (KEYCLOAK_DOCKERFILE, *PIPELINE)

MODULE_OWN = {
    "frontend/oss-bundled-components.json": "frontend",
    "backend/src/main/resources/api/openapi.json": "frontend",
}

LEGACY_OWN = {m: [f"{m}/Dockerfile"] for m in MODULES}
LEGACY_SHARED = ["test-support/src/main", "versions.properties"]

ZERO_SHA = "0" * 40


def copy_sources(dockerfile: str) -> list[str]:
    """Return every build-context COPY source, ``${MODULE}`` left unexpanded.

    Line continuations are joined; ``COPY --from=...`` is skipped and other ``--flag`` options
    dropped.

    :param dockerfile: the Dockerfile's full text.
    :return: the source paths without trailing slashes, de-duplicated, in first-seen order.
    """
    joined = re.sub(r"\\\r?\n", " ", dockerfile)
    sources: list[str] = []
    for line in joined.splitlines():
        stripped = line.strip()
        if not re.match(r"(?i)^COPY\s", stripped):
            continue
        tokens = stripped.split()[1:]
        if any(t.startswith("--from=") for t in tokens):
            continue
        operands = [t for t in tokens if not t.startswith("--")]
        for src in operands[:-1]:
            src = src.rstrip("/")
            src = src.removeprefix("./")
            if src and src not in sources:
                sources.append(src)
    return sources


def target_copy_sources(dockerfile: str, target: str) -> list[str]:
    """Return the build-context COPY sources of ``target`` and of every stage it builds on.

    A stage builds on the stage its ``FROM`` names and on every stage a ``--from=`` names; a name
    that is no stage of this Dockerfile is an image and contributes nothing.

    :param dockerfile: the Dockerfile's full text.
    :param target: the stage name, e.g. ``runtime``.
    :return: the source paths, as :func:`copy_sources` returns them.
    """
    joined = re.sub(r"\\\r?\n", " ", dockerfile)
    stages: dict[str, tuple[str, list[str]]] = {}
    current = None
    for line in joined.splitlines():
        start = re.match(r"(?i)^\s*FROM\s+(?:--\S+\s+)*(\S+)(?:\s+AS\s+(\S+))?", line)
        if start:
            current = start.group(2) or f"#{len(stages)}"
            stages[current] = (start.group(1), [])
        elif current is not None:
            stages[current][1].append(line)
    sources: list[str] = []
    seen: set[str] = set()
    pending = [target]
    while pending:
        stage = pending.pop()
        if stage in seen or stage not in stages:
            continue
        seen.add(stage)
        base, lines = stages[stage]
        body = "\n".join(lines)
        pending.append(base)
        pending.extend(re.findall(r"--from=(\S+)", body))
        sources.extend(s for s in copy_sources(body) if s not in sources)
    return sources


def library_owner(src: str) -> str | None:
    """Return the application that ships the library module whose sources ``src`` names.

    A library module is named ``<app>-<name>`` and is compiled into that application's boot jar
    only, so its ``src/main`` tree is an input of that application alone. Its build script and
    settings stay shared, like every module's.

    :param src: a build-context COPY source without a trailing slash.
    :return: the application, or ``None`` when ``src`` is not such a source tree.
    """
    first, _, rest = src.partition("/")
    if rest != "src/main" and not rest.startswith("src/main/"):
        return None
    for m in MODULES:
        if first.startswith(m + "-") and len(first) > len(m) + 1:
            return m
    return None


def input_sets(dockerfile: str) -> tuple[dict[str, list[str]], list[str]]:
    """Split the image inputs into each module's own inputs and the shared ones.

    :param dockerfile: the text of ``docker/app/Dockerfile`` at the commit being planned.
    :return: ``(own, shared)`` -- ``own`` maps each module to its path prefixes, ``shared`` lists
        the prefixes that feed all three.
    """
    own: dict[str, list[str]] = {m: [] for m in MODULES}
    shared = list(STATIC_SHARED)
    for src in copy_sources(dockerfile):
        if re.search(r"\$\{MODULE\}|\$MODULE\b", src):
            for m in MODULES:
                own[m].append(re.sub(r"\$\{MODULE\}|\$MODULE\b", m, src))
        elif src in MODULE_OWN:
            own[MODULE_OWN[src]].append(src)
        elif (owner := library_owner(src)) is not None:
            own[owner].append(src)
        elif src not in shared:
            shared.append(src)
    return own, shared


def touched_inputs(changed: list[str], inputs: list[str]) -> list[str]:
    """Select the changed files that are inputs.

    :param changed: repository-relative paths changed between base and head.
    :param inputs: path prefixes; a file matches when it equals one or lies below one.
    :return: the changed paths that match.
    """
    hits = []
    for path in changed:
        for prefix in inputs:
            if path == prefix or path.startswith(prefix + "/"):
                hits.append(path)
                break
    return hits


def is_release_commit(changelog_head: str, changelog_base: str) -> bool:
    """Whether the range introduces a new dated CHANGELOG section, i.e. contains a release commit.

    :param changelog_head: CHANGELOG.md at the head commit.
    :param changelog_base: CHANGELOG.md at the base commit.
    :return: ``True`` when the newest dated version differs between the two.
    """
    return newest_changelog_version(changelog_head) != newest_changelog_version(changelog_base)


def _shown(hits: list[str]) -> str:
    """Abbreviate a list of paths for a reason string.

    :param hits: the paths.
    :return: at most three paths, with a count of the rest.
    """
    return ", ".join(hits[:3]) + (f" and {len(hits) - 3} more" if len(hits) > 3 else "")


def decide(
    base: str,
    head: str,
    dockerfile: str | None,
    changed: list[str] | None,
    changelog_head: str,
    changelog_base: str,
    base_is_ancestor: bool,
    extra_own: dict[str, list[str]] | None = None,
    extra_shared: list[str] | None = None,
) -> dict:
    """Return the git-side decision for one push, per module.

    :param base: the previous main tip (``github.event.before``).
    :param head: the pushed commit.
    :param dockerfile: ``docker/app/Dockerfile`` at head, or ``None`` when it could not be read; it
        decides the application images' inputs, and an unreadable one rebuilds every image.
    :param changed: the files changed between base and head, or ``None`` on a git error.
    :param changelog_head: CHANGELOG.md at head.
    :param changelog_base: CHANGELOG.md at base.
    :param base_is_ancestor: whether base is an ancestor of head.
    :param extra_own: additional per-module inputs (the dry run's legacy Dockerfiles).
    :param extra_shared: additional shared inputs (the dry run's legacy copies).
    :return: the decision described in the module docstring.
    """

    def everything(reason: str) -> dict:
        return {
            "rebuild": list(IMAGES),
            "reuse": [],
            "reason": reason,
            "modules": {
                m: {"rebuild": True, "reason": reason, "inputs_changed": []} for m in IMAGES
            },
        }

    def verdict(hits: list[str], kind: str) -> dict:
        if hits:
            return {
                "rebuild": True,
                "reason": f"{len(hits)} {kind} input(s) changed: {_shown(hits)}",
                "inputs_changed": hits,
            }
        return {"rebuild": False, "reason": f"no {kind} input changed", "inputs_changed": []}

    if not re.fullmatch(r"[0-9a-f]{40}", base or "") or base == ZERO_SHA:
        return everything(f"no previous main tip to compare against (base={base!r})")
    if not base_is_ancestor:
        return everything(f"base {base[:12]} is not an ancestor of {head[:12]} (force push?)")
    if dockerfile is None:
        return everything(f"{APP_DOCKERFILE} unreadable at {head[:12]}")
    if changed is None:
        return everything("git diff failed")
    if is_release_commit(changelog_head, changelog_base):
        return everything("the range contains a release commit (new dated CHANGELOG section)")

    own, shared = input_sets(dockerfile)
    for m, extra in (extra_own or {}).items():
        own[m] = own[m] + extra
    shared = shared + list(extra_shared or [])

    shared_hits = touched_inputs(changed, shared)
    modules = {}
    for m in MODULES:
        if shared_hits:
            modules[m] = verdict(shared_hits, "shared")
        else:
            modules[m] = verdict(touched_inputs(changed, own[m]), "own")
    modules[KEYCLOAK] = verdict(touched_inputs(changed, list(KEYCLOAK_INPUTS)), "Keycloak image")
    rebuild = [m for m in IMAGES if modules[m]["rebuild"]]
    reuse = [m for m in IMAGES if not modules[m]["rebuild"]]
    detail = (
        f"{len(shared_hits)} shared application input(s) changed: {_shown(shared_hits)}"
        if shared_hits
        else "no shared application input among them"
    )
    reason = (
        f"rebuild {', '.join(rebuild) or 'nothing'}, re-tag {', '.join(reuse) or 'nothing'} "
        f"({len(changed)} changed file(s), {detail})"
    )
    return {"rebuild": rebuild, "reuse": reuse, "reason": reason, "modules": modules}


def git(*args: str) -> subprocess.CompletedProcess:
    """Run git in the repository and capture its output.

    :param args: the git arguments.
    :return: the completed process; callers check ``returncode``.
    """
    return subprocess.run(["git", *args], cwd=REPO, capture_output=True, text=True, check=False)


def show(rev: str, path: str) -> str | None:
    """Return ``path`` at ``rev``, or ``None`` when it does not exist there.

    :param rev: a commit.
    :param path: a repository-relative path.
    :return: the file content or ``None``.
    """
    proc = git("show", f"{rev}:{path}")
    return proc.stdout if proc.returncode == 0 else None


def decide_from_git(
    base: str, head: str, dockerfile_override: str | None = None, legacy: bool = False
) -> dict:
    """Gather the git facts for one push and decide.

    :param base: the previous main tip.
    :param head: the pushed commit.
    :param dockerfile_override: a Dockerfile text to use instead of the one at ``head`` (dry run).
    :param legacy: add the legacy per-module Dockerfile inputs (dry run).
    :return: the decision from :func:`decide`, plus ``base`` and ``head``.
    """
    valid = re.fullmatch(r"[0-9a-f]{40}", base or "") and base != ZERO_SHA
    ancestor = bool(valid) and git("merge-base", "--is-ancestor", base, head).returncode == 0
    changed = None
    if valid and ancestor:
        diff = git("diff", "--name-only", "--no-renames", base, head)
        changed = [p for p in diff.stdout.splitlines() if p] if diff.returncode == 0 else None
    decision = decide(
        base,
        head,
        dockerfile_override if dockerfile_override is not None else show(head, APP_DOCKERFILE),
        changed,
        show(head, "CHANGELOG.md") or "",
        (show(base, "CHANGELOG.md") or "") if valid else "",
        ancestor,
        LEGACY_OWN if legacy else None,
        LEGACY_SHARED if legacy else None,
    )
    decision.update({"base": base, "head": head})
    return decision


def dry_run(count: int, ref: str) -> int:
    """Replay the decision over the last ``count`` first-parent commits of ``ref``.

    Each commit is planned against its first parent with today's Dockerfile plus the legacy
    per-module Dockerfiles as inputs.

    :param count: how many commits to replay.
    :param ref: the branch to replay, e.g. ``origin/main``.
    :return: 0.
    """
    revs = git("rev-list", "--first-parent", f"--max-count={count}", ref).stdout.split()
    current = (REPO / APP_DOCKERFILE).read_text(encoding="utf-8")
    jobs = {m: 0 for m in IMAGES}
    whole = 0
    for head in reversed(revs):
        parent = git("rev-parse", f"{head}^1").stdout.strip()
        subject = git("log", "-1", "--format=%s", head).stdout.strip()
        decision = decide_from_git(parent, head, current, legacy=True)
        for m in decision["reuse"]:
            jobs[m] += 1
        whole += len(decision["reuse"]) == len(IMAGES)
        marks = "".join(m[0].upper() if m in decision["reuse"] else "." for m in IMAGES)
        print(f"re-tag[{marks}] {head[:9]} {subject[:55]:<55} | {decision['reason'][:80]}")
    saved = sum(jobs.values())
    print(
        f"\n{len(revs)} commits, {len(revs) * len(IMAGES)} image builds "
        f"({len(revs) * len(IMAGES) * 2} build jobs, two platforms each)."
    )
    print(
        f"per-image reuse: {saved} image builds re-tagged ({saved * 2} build jobs) -- "
        + ", ".join(f"{m} {n}" for m, n in jobs.items())
    )
    print(
        f"all-images reuse (for comparison): {whole} commits ({whole * len(IMAGES) * 2} build jobs)."
    )
    return 0


SHA_RE = re.compile(r"[0-9a-f]{40}")

BASE_SEARCH_LIMIT = 20


def skip_decision(
    event: str, pushed_ref: str, head: str, tip: str, head_behind_tip: bool, release_in_range: bool
) -> dict:
    """Decide whether a main-push run is superseded and may skip everything (ADR-0137).

    Skips only a ``push`` to ``refs/heads/main`` whose commit is a strict ancestor of the current
    tip and whose range contains no release commit.

    :param event: ``github.event_name``.
    :param pushed_ref: ``github.ref``.
    :param head: the pushed commit.
    :param tip: ``origin/main`` as fetched at plan time, or empty when it could not be read.
    :param head_behind_tip: whether ``head`` is an ancestor of ``tip`` (and not equal to it).
    :param release_in_range: whether ``github.event.before..head`` introduces a dated CHANGELOG
        section.
    :return: ``{"skip": bool, "reason": str}``.
    """

    def result(skip: bool, reason: str) -> dict:
        return {"skip": skip, "reason": reason}

    if event != "push" or pushed_ref != "refs/heads/main":
        return result(False, f"not a main push (event={event}, ref={pushed_ref})")
    if not SHA_RE.fullmatch(tip or ""):
        return result(False, "the current tip of main could not be read")
    if tip == head:
        return result(False, "this commit is the tip of main")
    if not head_behind_tip:
        return result(
            False, f"this commit is not an ancestor of main's tip {tip[:12]} (force push?)"
        )
    if release_in_range:
        return result(
            False,
            f"superseded by {tip[:12]}, but the range contains a release commit, "
            "whose images the tag run re-tags",
        )
    return result(
        True,
        f"superseded: main's tip is already {tip[:12]}, whose own run publishes the "
        f"newer state; building {head[:12]} would only move :edge back",
    )


def skip_from_git(event: str, pushed_ref: str, head: str, before: str, tip: str) -> dict:
    """Gather the git facts for :func:`skip_decision`.

    :param event: ``github.event_name``.
    :param pushed_ref: ``github.ref``.
    :param head: the pushed commit.
    :param before: ``github.event.before``.
    :param tip: ``origin/main`` as fetched at plan time.
    :return: the decision, plus ``head`` and ``tip``.
    """
    behind = (
        bool(SHA_RE.fullmatch(tip or ""))
        and tip != head
        and git("merge-base", "--is-ancestor", head, tip).returncode == 0
    )
    release = True
    if SHA_RE.fullmatch(before or "") and before != ZERO_SHA:
        release = is_release_commit(
            show(head, "CHANGELOG.md") or "", show(before, "CHANGELOG.md") or ""
        )
    decision = skip_decision(event, pushed_ref, head, tip, behind, release)
    decision.update({"head": head, "tip": tip})
    return decision


def base_candidates(
    chain: list[str], before_is_ancestor: bool, limit: int = BASE_SEARCH_LIMIT
) -> list[str]:
    """Order the commits the main path may take its reuse base from.

    The workflow takes the first candidate whose three images exist and decides against it.

    :param chain: ``git rev-list --first-parent before``, newest first.
    :param before_is_ancestor: whether ``before`` is an ancestor of the pushed commit.
    :param limit: how many commits to offer at most.
    :return: the candidates, newest first; empty when ``before`` is unusable.
    """
    if not before_is_ancestor or not chain:
        return []
    return [c for c in chain if SHA_RE.fullmatch(c)][:limit]


def candidates_from_git(before: str, head: str, limit: int = BASE_SEARCH_LIMIT) -> list[str]:
    """Gather :func:`base_candidates` from git.

    :param before: ``github.event.before``.
    :param head: the pushed commit.
    :param limit: how many commits to offer at most.
    :return: candidate commits, newest first.
    """
    if not SHA_RE.fullmatch(before or "") or before == ZERO_SHA:
        return []
    ancestor = git("merge-base", "--is-ancestor", before, head).returncode == 0
    chain = git("rev-list", "--first-parent", f"--max-count={limit}", before).stdout.split()
    return base_candidates(chain, ancestor, limit)


def selftest() -> int:
    """Assert the input split and every decision branch on synthetic data.

    :return: 0 when every case holds, 1 otherwise.
    """
    failures = 0

    def check(name: str, cond: bool) -> None:
        nonlocal failures
        print(f"  [{'ok ' if cond else 'FAIL'}] {name}")
        failures += not cond

    dockerfile = (
        "FROM x AS build\n"
        "COPY --chmod=755 gradlew .\n"
        "COPY gradle/ gradle/\n"
        "COPY backend/build.gradle.kts backend/\n"
        "COPY frontend/build.gradle.kts frontend/\n"
        "COPY ${MODULE}/src/main/ ${MODULE}/src/main/\n"
        "COPY logging-support/src/main/ \\\n    logging-support/src/main/\n"
        "COPY technical-support/src/main/ technical-support/src/main/\n"
        "COPY frontend/oss-bundled-components.json frontend/oss-bundled-components.json\n"
        "FROM y AS runtime\n"
        "COPY --from=build --chown=1:1 /app/extracted/application/ ./\n"
    )
    own, shared = input_sets(dockerfile)
    check("COPY flags are dropped, the wrapper is shared", "gradlew" in shared)
    check(
        "a continued COPY line is joined, logging-support is shared",
        "logging-support/src/main" in shared,
    )
    check("technical-support is a shared source input", "technical-support/src/main" in shared)
    check(
        "${MODULE} sources become each module's own input",
        all(
            own[m]
            == [f"{m}/src/main"]
            + (["frontend/oss-bundled-components.json"] if m == "frontend" else [])
            for m in MODULES
        ),
    )
    check(
        "module build scripts are shared (Licensee reports, project configuration)",
        "backend/build.gradle.kts" in shared and "frontend/build.gradle.kts" in shared,
    )
    check("COPY --from reads no context path", not any("extracted" in s for s in shared))
    check(
        "the Dockerfile, .dockerignore and the workflow are shared",
        all(
            p in shared
            for p in (APP_DOCKERFILE, ".dockerignore", ".github/workflows/release-images.yml")
        ),
    )
    check(
        "a prefix match needs a path boundary",
        touched_inputs(["gradle.properties.bak", "gradlew.bat"], shared) == [],
    )

    library_dockerfile = (
        dockerfile
        + "COPY backend-exchange/build.gradle.kts backend-exchange/build-settings.properties backend-exchange/\n"
        + "COPY backend-exchange/src/main/ backend-exchange/src/main/\n"
        + "COPY backend-bank/src/main backend-bank/src/main\n"
        + "COPY backendx/src/main/ backendx/src/main/\n"
        + "COPY test-support/src/main/ test-support/src/main/\n"
    )
    lib_own, lib_shared = input_sets(library_dockerfile)
    check(
        "a <app>-<name> src/main tree is the application's own input",
        {"backend-exchange/src/main", "backend-bank/src/main"} <= set(lib_own["backend"])
        and not any(p.startswith("backend-") for p in lib_own["frontend"] + lib_own["ingest"]),
    )
    check(
        "a library module's build script and settings stay shared",
        "backend-exchange/build.gradle.kts" in lib_shared
        and "backend-exchange/build-settings.properties" in lib_shared,
    )
    check(
        "a name without the hyphen boundary, and test-support, stay shared",
        "backendx/src/main" in lib_shared and "test-support/src/main" in lib_shared,
    )
    check(
        "library_owner reads only <app>-<name>/src/main",
        library_owner("backend-exchange/src/main/java") == "backend"
        and library_owner("ingest-relay/src/main") == "ingest"
        and library_owner("backend-exchange/src/test") is None
        and library_owner("backend-/src/main") is None
        and library_owner("backend/src/main") is None,
    )
    lib_decision = decide(
        "a" * 40,
        "b" * 40,
        library_dockerfile,
        ["backend-exchange/src/main/java/A.java", "docs/a.md"],
        "## [v1.8.4](https://x/v1.8.4) - 2026-09-15\n",
        "## [v1.8.4](https://x/v1.8.4) - 2026-09-15\n",
        True,
    )
    check(
        "a library module's source rebuilds its application only",
        lib_decision["rebuild"] == ["backend"]
        and lib_decision["reuse"] == ["frontend", "ingest", KEYCLOAK],
    )
    lib_shared_decision = decide(
        "a" * 40,
        "b" * 40,
        library_dockerfile,
        ["backend-exchange/build.gradle.kts"],
        "## [v1.8.4](https://x/v1.8.4) - 2026-09-15\n",
        "## [v1.8.4](https://x/v1.8.4) - 2026-09-15\n",
        True,
    )
    check(
        "a library module's build script rebuilds all three",
        lib_shared_decision["rebuild"] == list(MODULES),
    )

    base, head = "a" * 40, "b" * 40
    cut = "## [v1.8.5](https://x/v1.8.5) - 2026-09-20\n"
    old = "## [v1.8.4](https://x/v1.8.4) - 2026-09-15\n"

    def d(changed, head_log=old, **kw):
        return decide(
            base, head, kw.get("df", dockerfile), changed, head_log, old, kw.get("anc", True)
        )

    r = d(["docs/a.md", "frontend/src/test/java/ATest.java"])
    check(
        "docs and tests only: every image re-tags",
        r["reuse"] == list(IMAGES) and r["rebuild"] == [],
    )
    r = d(["frontend/src/main/resources/static/css/app.css"])
    check(
        "a frontend source rebuilds the frontend only",
        r["rebuild"] == ["frontend"] and r["reuse"] == ["backend", "ingest", KEYCLOAK],
    )
    r = d(["frontend/oss-bundled-components.json"])
    check("the OSS component list rebuilds the frontend only", r["rebuild"] == ["frontend"])
    r = d(["backend/src/main/A.java", "ingest/src/main/B.java"])
    check(
        "backend and ingest sources rebuild those two",
        r["rebuild"] == ["backend", "ingest"] and r["reuse"] == ["frontend", KEYCLOAK],
    )
    for path in (
        "logging-support/src/main/L.java",
        "technical-support/src/main/T.java",
        "gradle/verification-metadata.xml",
        "gradle/libs.versions.toml",
        "backend/build.gradle.kts",
        APP_DOCKERFILE,
        ".dockerignore",
        ".github/scripts/app_version.py",
    ):
        r = d([path, "frontend/src/main/C.java"])
        check(
            f"shared application input {path} rebuilds the three applications, not Keycloak",
            r["rebuild"] == list(MODULES) and r["reuse"] == [KEYCLOAK],
        )
    for path in (
        ".github/workflows/release-images.yml",
        ".github/scripts/release_index.py",
        ".github/actions/setup-buildx/Dockerfile",
    ):
        check(f"pipeline input {path} rebuilds every image", d([path])["rebuild"] == list(IMAGES))
    r = d([KEYCLOAK_DOCKERFILE])
    check(
        "the Keycloak Dockerfile rebuilds the Keycloak image only",
        r["rebuild"] == [KEYCLOAK] and r["reuse"] == list(MODULES),
    )
    r = d(["keycloak-spi/src/main/java/P.java", "keycloak-theme/krt-theme/login/theme.properties"])
    check(
        "the provider and the theme, which ship apart from the image, rebuild nothing",
        r["rebuild"] == [],
    )
    check(
        "a release commit rebuilds every image, even docs-only",
        d(["CHANGELOG.md"], head_log=cut + old)["rebuild"] == list(IMAGES),
    )
    check(
        "the all-zero base of a new branch rebuilds every image",
        decide(ZERO_SHA, head, dockerfile, [], old, old, True)["rebuild"] == list(IMAGES),
    )
    check("a non-ancestor base rebuilds every image", d([], anc=False)["rebuild"] == list(IMAGES))
    check(
        "an unreadable application Dockerfile rebuilds every image",
        d([], df=None)["rebuild"] == list(IMAGES),
    )
    check(
        "a failed diff rebuilds every image",
        decide(base, head, dockerfile, None, old, old, True)["rebuild"] == list(IMAGES),
    )
    r = d(["ingest/src/main/X.java"])
    check(
        "rebuild and reuse partition the four images",
        sorted(r["rebuild"] + r["reuse"]) == sorted(IMAGES)
        and not set(r["rebuild"]) & set(r["reuse"]),
    )
    r = decide(
        base, head, dockerfile, ["backend/Dockerfile"], old, old, True, LEGACY_OWN, LEGACY_SHARED
    )
    check(
        "dry run: a legacy per-module Dockerfile rebuilds its module", r["rebuild"] == ["backend"]
    )

    tip, h = "c" * 40, "b" * 40
    main = ("push", "refs/heads/main")
    check("skip: a superseded main push skips", skip_decision(*main, h, tip, True, False)["skip"])
    check("skip: the tip of main builds", not skip_decision(*main, h, h, False, False)["skip"])
    check(
        "skip: a superseded release commit builds",
        not skip_decision(*main, h, tip, True, True)["skip"],
    )
    check(
        "skip: workflow_dispatch never skips",
        not skip_decision("workflow_dispatch", "refs/heads/main", h, tip, True, False)["skip"],
    )
    check(
        "skip: a tag push never skips",
        not skip_decision("push", "refs/tags/v1.9.0", h, tip, True, False)["skip"],
    )
    check("skip: an unreadable tip builds", not skip_decision(*main, h, "", True, False)["skip"])
    check(
        "skip: a commit that is not behind the tip (force push) builds",
        not skip_decision(*main, h, tip, False, False)["skip"],
    )

    chain = [c * 40 for c in "abcdef"]
    check(
        "base: candidates are the before chain, newest first",
        base_candidates(chain, True, 20) == chain,
    )
    check("base: the search is bounded", base_candidates(chain, True, 3) == chain[:3])
    check(
        "base: a before that is not an ancestor offers nothing",
        base_candidates(chain, False, 20) == [],
    )
    check("base: an empty chain offers nothing", base_candidates([], True, 20) == [])
    check(
        "base: a non-sha line is dropped", base_candidates(["x", chain[0]], True, 20) == [chain[0]]
    )

    real = (REPO / APP_DOCKERFILE).read_text(encoding="utf-8")
    real_own, real_shared = input_sets(real)
    for m in MODULES:
        check(
            f"the real Dockerfile yields {m}/src/main as {m}'s own input",
            f"{m}/src/main" in real_own[m],
        )
    for must in (
        "gradle",
        "build-logic",
        "logging-support/src/main",
        "technical-support/src/main",
        "tls-support/src/main",
        "docker/app/healthcheck.sh",
        "healthcheck/Cargo.toml",
        "healthcheck/Cargo.lock",
        "healthcheck/src",
        "healthcheck/oss-components.json",
        "scripts/healthcheck-notices.py",
        "build.gradle.kts",
        "backend/build.gradle.kts",
        "lombok.config",
    ):
        check(f"the real Dockerfile yields shared input {must}", must in real_shared)
    real_sources = copy_sources(real)
    check(
        "the real Dockerfile copies the shared Lombok configuration",
        "lombok.config" in real_sources,
    )
    configuration_change = decide(base, head, real, ["lombok.config"], old, old, True)
    check(
        "a Lombok configuration change rebuilds every application image",
        configuration_change["rebuild"] == list(MODULES)
        and configuration_change["reuse"] == [KEYCLOAK],
    )
    generated_change = decide(
        base, head, real, ["backend/src/main/resources/api/openapi.json"], old, old, True
    )
    check(
        "the wire record OpenAPI input rebuilds the frontend",
        "frontend" in generated_change["rebuild"],
    )
    generator_change = decide(
        base,
        head,
        real,
        [
            "build-logic/src/main/kotlin/de/greluc/krt/profit/basetool/conventions/GenerateWireRecords.kt"
        ],
        old,
        old,
        True,
    )
    check(
        "the wire record JVM task rebuilds application images through shared build-logic",
        generator_change["rebuild"] == list(MODULES) and generator_change["reuse"] == [KEYCLOAK],
    )
    for path in MODULE_OWN:
        check(f"MODULE_OWN entry {path} is still a COPY source", path in real_sources)

    staged = (
        "FROM img AS base\nCOPY a/ a/\n"
        "FROM base AS mid\nCOPY --from=other /x /x\n"
        "FROM img2 AS other\nCOPY b \\\n  /b\n"
        "FROM img3 AS unrelated\nCOPY c/ c/\n"
        "FROM mid AS final\nCOPY --from=registry/image:1 /y /y\n"
    )
    check(
        "a target's context sources follow FROM and --from, not unrelated stages",
        sorted(target_copy_sources(staged, "final")) == ["a", "b"],
    )
    keycloak_real = (REPO / KEYCLOAK_DOCKERFILE).read_text(encoding="utf-8")
    check(
        "the real Keycloak runtime target copies nothing from the build context",
        target_copy_sources(keycloak_real, "runtime") == [],
    )
    check(
        "the real Keycloak sandbox target copies the provider sources, which runtime leaves out",
        "keycloak-spi/src/main" in target_copy_sources(keycloak_real, "sandbox"),
    )

    print("selftest: FAILED" if failures else "selftest: passed")
    return 1 if failures else 0


def main() -> int:
    """Parse the command line and run the requested mode.

    :return: the process exit code.
    """
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--base")
    parser.add_argument("--head")
    parser.add_argument("--dry-run", type=int, metavar="N")
    parser.add_argument("--ref", default="origin/main")
    parser.add_argument("--selftest", action="store_true")
    parser.add_argument(
        "--skip-check",
        action="store_true",
        help="decide whether a superseded main-push run skips (needs --event, --pushed-ref, "
        "--head, --before, --tip)",
    )
    parser.add_argument("--event", default="")
    parser.add_argument("--pushed-ref", default="")
    parser.add_argument("--before", default="")
    parser.add_argument("--tip", default="")
    parser.add_argument(
        "--candidates",
        action="store_true",
        help="print the reuse-base candidates for --before/--head, newest first",
    )
    parser.add_argument("--limit", type=int, default=BASE_SEARCH_LIMIT)
    args = parser.parse_args()
    if args.selftest:
        return selftest()
    if args.dry_run:
        return dry_run(args.dry_run, args.ref)
    if not args.head:
        parser.error("--head is required")
    if args.skip_check:
        print(
            json.dumps(skip_from_git(args.event, args.pushed_ref, args.head, args.before, args.tip))
        )
        return 0
    if args.candidates:
        print("\n".join(candidates_from_git(args.before, args.head, args.limit)))
        return 0
    print(json.dumps(decide_from_git(args.base or "", args.head)))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
