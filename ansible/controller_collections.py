"""Install the locked runtime subset of an Ansible wheel without importing the wheel."""

import argparse
import hashlib
import json
import re
from pathlib import Path, PurePosixPath
from zipfile import ZipFile

LOCK = Path(__file__).with_name("collections.lock.json")
ROOTS = {"ansible.posix", "community.general"}


def requirement(wheel: dict) -> str:
    """Render a single hash-locked pip input."""
    if not re.fullmatch(r"\d+\.\d+\.\d+", wheel["version"]) or not re.fullmatch(
        "[0-9a-f]{64}", wheel["sha256"]
    ):
        raise ValueError("Invalid Ansible wheel pin")
    return f"ansible=={wheel['version']} --hash=sha256:{wheel['sha256']}"


def checked(data: bytes, digest: str, name: str) -> bytes:
    """Reject bytes that differ from their pinned SHA-256."""
    if hashlib.sha256(data).hexdigest() != digest:
        raise ValueError(f"SHA-256 mismatch for {name}")
    return data


def runtime_files(archive: ZipFile, name: str, pins: dict) -> tuple[dict, dict]:
    """Resolve the manifest, file list and runtime bytes from one collection."""
    namespace, collection = name.split(".")
    if not re.fullmatch(r"[a-z][a-z0-9_]*\.[a-z][a-z0-9_]*", name):
        raise ValueError(f"Invalid collection name {name}")
    prefix = f"ansible_collections/{namespace}/{collection}/"

    def read(path: str, digest: str) -> bytes:
        return checked(archive.read(prefix + path), digest, prefix + path)

    manifest = read("MANIFEST.json", pins["manifest_sha256"])
    metadata = json.loads(manifest)
    info = metadata["collection_info"]
    if (info["namespace"], info["name"], info["version"]) != (
        namespace,
        collection,
        pins["version"],
    ):
        raise ValueError(f"Unexpected collection identity for {name}")
    index = read("FILES.json", metadata["file_manifest_file"]["chksum_sha256"])
    files = {"MANIFEST.json": manifest, "FILES.json": index}
    for entry in json.loads(index)["files"]:
        path = entry["name"]
        if entry["ftype"] != "file" or not (
            path.startswith(("plugins/", "meta/", "LICENSES/"))
            or path in {"COPYING", "PSF-license.txt"}
        ):
            continue
        if ".." in PurePosixPath(path).parts or "\\" in path:
            raise ValueError(f"Unsafe collection path {path}")
        files[path] = read(path, entry["chksum_sha256"])
    return info["dependencies"], files


def install(wheel: Path, lock: dict, destination: Path) -> None:
    """Verify the complete dependency closure before writing any collection."""
    from packaging.specifiers import SpecifierSet

    pins = lock["collections"]
    checked(wheel.read_bytes(), lock["wheel"]["sha256"], wheel.name)
    pending = ROOTS.copy()
    resolved = {}
    with ZipFile(wheel) as archive:
        while pending:
            name = pending.pop()
            deps, files = runtime_files(archive, name, pins[name])
            resolved[name] = files
            for dependency, spec in deps.items():
                if dependency not in pins or pins[dependency]["version"] not in SpecifierSet(spec):
                    raise ValueError(f"Missing or incompatible pin for {dependency}")
                if dependency not in resolved:
                    pending.add(dependency)
    if pins.keys() != resolved.keys():
        raise ValueError("Collection lock includes unreachable entries")
    root = destination / "ansible_collections"
    root.mkdir(parents=True)
    for name, files in resolved.items():
        print(f"{name} {pins[name]['version']} {pins[name]['manifest_sha256']}")
        for path, data in files.items():
            output = root.joinpath(*name.split("."), path)
            output.parent.mkdir(parents=True, exist_ok=True)
            output.write_bytes(data)


def main() -> None:
    """Print the pip input or install from the specified local wheel directory."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--install", type=Path, nargs=2, metavar=("WHEELS", "DESTINATION"))
    args = parser.parse_args()
    lock = json.loads(LOCK.read_bytes())
    if args.install:
        directory, destination = args.install
        install(
            directory / f"ansible-{lock['wheel']['version']}-py3-none-any.whl", lock, destination
        )
    else:
        print(requirement(lock["wheel"]))


if __name__ == "__main__":
    main()
