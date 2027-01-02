"""Install one hash-locked CI tool set into a new CPython environment."""

from __future__ import annotations

import argparse
import importlib.metadata
import importlib.util
import os
import subprocess
import sys
import tempfile
import venv
from pathlib import Path

REQUIREMENTS = Path(__file__).resolve().parents[2] / "requirements"
TOOL_SETS = {"pyyaml": ("pyyaml",), "zizmor": ("zizmor",), "edge": ("pyyaml", "jinja2")}
PYTHON_MINOR = (3, 15)


def require_runtime() -> None:
    """Match the interpreter used to compile the tool locks."""
    if sys.implementation.name != "cpython" or sys.version_info[:2] != PYTHON_MINOR:
        raise SystemExit("CI tool locks require CPython 3.15")


def verify_environment(destination: Path, packages: tuple[str, ...]) -> None:
    """Reject system packages, shadowed modules and versions differing from the inputs."""
    if sys.prefix == sys.base_prefix or Path(sys.prefix).resolve() != destination:
        raise SystemExit("expected an isolated CI tool environment")
    for name in packages:
        distribution = importlib.metadata.distribution(name)
        pin = (REQUIREMENTS / f"{name}.in").read_text(encoding="utf-8").strip()
        if pin != f"{name}=={distribution.version}":
            raise SystemExit(f"{name} differs from its reviewed input")
        if not distribution.locate_file("").resolve().is_relative_to(destination):
            raise SystemExit(f"{name} installed outside the CI tool environment")
        if name == "zizmor":
            executable = Path(sys.executable).parent / ("zizmor.exe" if os.name == "nt" else name)
            subprocess.run([executable, "--version"], check=True)
        else:
            module = importlib.util.find_spec("yaml" if name == "pyyaml" else name)
            if (
                not module
                or not module.origin
                or not Path(module.origin).resolve().is_relative_to(destination)
            ):
                raise SystemExit(f"{name} imported from outside the CI tool environment")
        print(pin)


def install(destination: Path, profile: str) -> None:
    """Require a fresh destination and accept only wheels whose hashes appear in the lock."""
    destination.mkdir()
    venv.create(destination, with_pip=True)
    python = destination / ("Scripts/python.exe" if os.name == "nt" else "bin/python")
    pip = [
        python,
        "-I",
        "-m",
        "pip",
        "--isolated",
        "--disable-pip-version-check",
        "--no-input",
        "--no-cache-dir",
    ]
    locks = [arg for name in TOOL_SETS[profile] for arg in ("-r", REQUIREMENTS / f"{name}.txt")]
    subprocess.run(
        [*pip, "install", "--require-hashes", "--only-binary=:all:", *locks],
        env={**os.environ, "PIP_CONFIG_FILE": os.devnull},
        check=True,
    )
    subprocess.run([*pip, "check"], check=True)
    subprocess.run([python, "-I", __file__, profile, destination, "--verify"], check=True)


def install_for_job(profile: str) -> None:
    """Expose the verified environment through single-line GitHub runner file commands."""
    root = Path(os.environ["RUNNER_TEMP"]).resolve()
    if any(char in str(root) for char in ("\r", "\n", os.pathsep)):
        raise SystemExit("invalid runner temporary directory")
    destination = Path(tempfile.mkdtemp(prefix="ci-tools-", dir=root), "venv")
    install(destination, profile)
    with Path(os.environ["GITHUB_ENV"]).open("a", encoding="utf-8") as handle:
        handle.write("PYTHONPATH=\nPYTHONHOME=\nPYTHONNOUSERSITE=1\n")
        handle.write(f"VIRTUAL_ENV={destination}\nPYTHON={destination}/bin/python3\n")
    with Path(os.environ["GITHUB_PATH"]).open("a", encoding="utf-8") as handle:
        handle.write(f"{destination}/bin\n")


def main() -> None:
    """Create the environment or check it under its own interpreter."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("profile", choices=TOOL_SETS)
    parser.add_argument("destination", type=Path, nargs="?")
    parser.add_argument("--verify", action="store_true")
    args = parser.parse_args()
    require_runtime()
    if args.destination is None:
        if args.verify:
            parser.error("--verify needs the new environment path")
        install_for_job(args.profile)
    elif args.verify:
        verify_environment(args.destination.resolve(), TOOL_SETS[args.profile])
    else:
        install(args.destination.resolve(), args.profile)


if __name__ == "__main__":
    main()
