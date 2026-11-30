#!/usr/bin/env bash
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
readonly MANIFEST_LINE='^([0-9a-f]{64})  ([A-Za-z0-9._][A-Za-z0-9._/-]*)$'

usage() {
  cat <<'USAGE'
Usage: host-scripts-manifest.sh generate [--rev <git-rev>]
       host-scripts-manifest.sh compare <from-manifest> <to-manifest>

generate prints the sha256 manifest of the host scripts named in
scripts/host-scripts.list, one "<sha256>  <path>" line per file, in list order.
The format is what `sha256sum -c` reads, run from /opt/basetool/scripts on the host.

  --rev <git-rev>   Read the list and every script from that revision with
                    `git show` (byte-exact, independent of the checkout's line
                    endings). Default: the files next to this script.

compare prints what moving a host from the release of <from-manifest> to the
release of <to-manifest> changes, one "changed|added|removed <path>" line per
path, sorted by path. Exit status: 0 when no path changed or was added, 1 when
the role has to install the scripts of <to-manifest> first, 2 when a manifest
is missing, empty or malformed.
USAGE
}

die() {
  echo "host-scripts-manifest: $*" >&2
  exit 2
}

read_script() {
  local rev="$1" rel="$2"
  if [[ -n "${rev}" ]]; then
    git show "${rev}:scripts/${rel}"
  else
    cat "${SCRIPT_DIR}/${rel}"
  fi
}

generate() {
  local rev="" list rel digest
  while [[ $# -gt 0 ]]; do
    case "$1" in
      --rev)
        [[ -n "${2:-}" ]] || die "--rev requires a value"
        rev="$2"
        shift 2
        ;;
      *)
        die "unknown argument: $1"
        ;;
    esac
  done
  list="$(read_script "${rev}" host-scripts.list)" || die "cannot read scripts/host-scripts.list${rev:+ at ${rev}}"
  [[ -n "${list}" ]] || die "scripts/host-scripts.list is empty"
  while IFS= read -r rel; do
    rel="${rel%$'\r'}"
    [[ -n "${rel}" ]] || continue
    [[ "${rel}" =~ ^[A-Za-z0-9._][A-Za-z0-9._/-]*$ && "${rel}" != *..* ]] || die "unsafe path in host-scripts.list: ${rel}"
    digest="$(read_script "${rev}" "${rel}" | sha256sum)" || die "cannot read scripts/${rel}${rev:+ at ${rev}}"
    printf '%s  %s\n' "${digest%% *}" "${rel}"
  done <<<"${list}"
  if [[ -f "${SCRIPT_DIR}/host_companions.py" ]]; then
    if [[ -n "${rev}" ]]; then
      python3 "${SCRIPT_DIR}/host_companions.py" --rev "${rev}"
    else
      python3 "${SCRIPT_DIR}/host_companions.py"
    fi
  fi
}

# Prints "<path> <sha256>" per entry of a manifest; dies on a missing, empty or malformed one.
read_manifest() {
  local file="$1" line entries=0
  [[ -s "${file}" ]] || die "manifest is missing or empty: ${file}"
  while IFS= read -r line || [[ -n "${line}" ]]; do
    line="${line%$'\r'}"
    [[ -n "${line}" ]] || continue
    [[ "${line}" =~ ${MANIFEST_LINE} && "${line}" != *..* ]] || die "malformed line in ${file}: ${line}"
    printf '%s %s\n' "${BASH_REMATCH[2]}" "${BASH_REMATCH[1]}"
    entries=$((entries + 1))
  done <"${file}"
  ((entries > 0)) || die "manifest has no entries: ${file}"
}

compare() {
  [[ $# -eq 2 ]] || die "compare takes <from-manifest> <to-manifest>"
  local from to rel digest role_needed=0
  local -A from_entries=() to_entries=()
  from="$(read_manifest "$1")" || exit 2
  to="$(read_manifest "$2")" || exit 2
  while read -r rel digest; do
    from_entries["${rel}"]="${digest}"
  done <<<"${from}"
  while read -r rel digest; do
    to_entries["${rel}"]="${digest}"
  done <<<"${to}"
  while IFS= read -r rel; do
    if [[ -z "${from_entries[${rel}]+set}" ]]; then
      echo "added ${rel}"
      role_needed=1
    elif [[ -z "${to_entries[${rel}]+set}" ]]; then
      echo "removed ${rel}"
    elif [[ "${from_entries[${rel}]}" != "${to_entries[${rel}]}" ]]; then
      echo "changed ${rel}"
      role_needed=1
    fi
  done < <(printf '%s\n' "${!from_entries[@]}" "${!to_entries[@]}" | LC_ALL=C sort -u)
  return "${role_needed}"
}

case "${1:-}" in
  generate)
    shift
    generate "$@"
    ;;
  compare)
    shift
    compare "$@"
    ;;
  -h | --help)
    usage
    ;;
  *)
    usage >&2
    exit 2
    ;;
esac
