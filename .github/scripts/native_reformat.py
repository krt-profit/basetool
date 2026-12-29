#!/usr/bin/env python3
"""Transfer verified formatting changes as data between native-tool jobs."""

from __future__ import annotations

import argparse
import ast
import hashlib
import io
import json
import re
import subprocess
import sys
import tokenize
import xml.etree.ElementTree as ET
from pathlib import Path

import native_tool_updates as updates

PINS = {updates.CATALOG.as_posix(), updates.METADATA.as_posix()}
MAX_BYTES = 16 * 1024 * 1024


def git(*args: str) -> str:
    """Return UTF-8 output from a local Git command."""
    return subprocess.check_output(["git", *args]).decode("utf-8")


def pack(target: Path) -> None:
    """Serialize only changed, tracked files from the formatter's worktree."""
    if git("ls-files", "--others", "--exclude-standard") or git("diff", "--cached", "--name-only"):
        raise ValueError("the formatter added or staged files")
    paths = set(git("diff", "--name-only", "-z", "HEAD").split("\0")) - {"", *PINS}
    tracked = set(git("ls-files", "-z").split("\0"))
    if any(not allowed(path, tracked) for path in paths) or any(
        Path(path).is_symlink() for path in paths | PINS
    ):
        raise ValueError("unexpected formatter output")
    files = {path: Path(path).read_text(encoding="utf-8") for path in sorted(paths)}
    pins = {name: hashlib.sha256(Path(name).read_bytes()).hexdigest() for name in PINS}
    proposal = {"base": git("rev-parse", "HEAD").strip(), "pins": pins, "files": files}
    target.write_text(json.dumps(proposal), encoding="utf-8")


def python_structure(source: str) -> tuple[str, list[str]]:
    """Compare syntax and comments without loading or importing the candidate."""
    tokens = tokenize.generate_tokens(io.StringIO(source).readline)
    comments = [t.string for t in tokens if t.type == tokenize.COMMENT]
    return ast.dump(ast.parse(source)), comments


def trusted_shfmt(directory: Path) -> Path:
    """Obtain the shell parser pinned by the protected commit, independent of the update."""
    tool = next(item for item in updates.TOOLS if item.key == "shfmt")
    version = updates.catalog_version(git("show", f"HEAD:{updates.CATALOG.as_posix()}"), tool.key)
    metadata = ET.fromstring(git("show", f"HEAD:{updates.METADATA.as_posix()}"))
    artifact, asset = next(
        pair for pair in tool.artifact_names(version).items() if pair[0].endswith("linux_amd64")
    )
    checksum = metadata.find(f".//{{*}}artifact[@name='{artifact}']/{{*}}sha256")
    binary = updates.http_fetch(
        f"https://github.com/{tool.source.repo}/releases/download/v{version}/{asset}", None
    )
    if checksum is None or hashlib.sha256(binary).hexdigest() != checksum.get("value"):
        raise ValueError("the protected shfmt pin does not match the parser")
    executable = directory / "trusted-shfmt"
    executable.write_bytes(binary)
    executable.chmod(0o700)
    return executable


def shell_structure(parser: Path, source: str) -> bytes:
    """Canonicalize shell syntax with the trusted parser without running the script."""
    return subprocess.check_output(
        [str(parser), "-ln", "bash"], input=source.encode("utf-8"), timeout=15
    )


def allowed(name: str, tracked: set[str]) -> bool:
    """Limit output to existing formatter sources with unambiguous relative names."""
    return (
        name in tracked
        and not name.startswith(("-", "docs/archive/"))
        and re.fullmatch(r"[a-zA-Z0-9_./ -]+", name) is not None
        and (name.endswith((".py", ".sh")) or Path(name).parent == Path(".githooks"))
    )


def validate(artifact: Path, directory: Path) -> None:
    """Bind the untrusted reformat to the approved base and independently reproduced pins."""
    if artifact.stat().st_size > MAX_BYTES:
        raise ValueError("reformat exceeds the review limit")
    data = json.loads(artifact.read_bytes())
    if data["base"] != git("rev-parse", "HEAD").strip():
        raise ValueError("the proposed base commit changed")
    if data["pins"] != {name: hashlib.sha256(Path(name).read_bytes()).hexdigest() for name in PINS}:
        raise ValueError("the version or checksum proposal changed")
    tracked = set(git("ls-files", "-z").split("\0"))
    parser = None
    staging = directory / "staging"
    staging.mkdir()
    for name, source in data["files"].items():
        if not allowed(name, tracked) or Path(name).is_symlink() or not isinstance(source, str):
            raise ValueError("unexpected formatter output path or type")
        original = Path(name).read_text(encoding="utf-8")
        if name.endswith(".py"):
            equal = python_structure(original) == python_structure(source)
        else:
            parser = parser or trusted_shfmt(directory)
            equal = shell_structure(parser, original) == shell_structure(parser, source)
        if not equal or source == original:
            raise ValueError(f"{name} is not a formatting-only change")
        path = staging / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(source, encoding="utf-8", newline="\n")
    (directory / "files").write_text("".join(f"{p}\n" for p in data["files"]), encoding="utf-8")


def selftest() -> None:
    """Reject changed syntax, new files, workflows and paths outside the source set."""
    before = "print( 'tool' ) # marker"
    assert python_structure(before) == python_structure('print("tool")  # marker')
    assert python_structure(before) != python_structure('print("different")  # marker')
    assert python_structure(before) != python_structure('print("tool")')
    names = {".github/scripts/check.py", "tools/test.sh", ".githooks/pre-push"}
    assert all(allowed(name, names) for name in names)
    assert not allowed("tools/new.py", names)
    for name in ("docs/archive/example.py", ".github/workflows/test.yml", "-option.py", "a\nb.sh"):
        assert not allowed(name, {name})


def main() -> None:
    """Pack in the read-only job or validate in the trusted writer."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=["pack", "validate"])
    parser.add_argument("artifact", type=Path)
    args = parser.parse_args()
    if args.command == "pack":
        pack(args.artifact)
    else:
        validate(args.artifact, args.artifact.parent.parent)


if __name__ == "__main__":
    if sys.argv[1:] == ["--selftest"]:
        selftest()
    else:
        main()
