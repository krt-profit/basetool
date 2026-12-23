#!/bin/bash

set -euo pipefail

STORE_SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source-path=SCRIPTDIR
# shellcheck source=lib/common.sh
# shellcheck disable=SC1091
. "${STORE_SCRIPT_DIR}/lib/common.sh"
# shellcheck source=lib/backup-months.sh
# shellcheck disable=SC1091
. "${STORE_SCRIPT_DIR}/lib/backup-months.sh"

readonly FRESH_BACKUP_HOURS=48
readonly ANY_MONTH='[0-9][0-9][0-9][0-9]-[0-9][0-9]'

usage() {
  cat <<'USAGE'
Usage: backup-store-expire.sh [--dry-run] <directory> <name>

Runs on the backup store, never on the application host. Deletes the monthly restic
repositories <directory>/<name>-YYYY-MM and <directory>/<name>-metrics-YYYY-MM once their newest
snapshot is older than the retention in lib/backup-months.sh, and likewise a month set aside for
a new password as <month>-old. It reads only file times, so it needs no repository password.
Without a database snapshot from the last 48 hours it deletes nothing and exits 1. See
docs/backup.md.
USAGE
}

DRY_RUN=false
if [[ "${1:-}" == "--dry-run" ]]; then
  DRY_RUN=true
  shift
fi
if [[ "${1:-}" == "-h" || "${1:-}" == "--help" ]]; then
  usage
  exit 0
fi
[[ $# -eq 2 ]] || {
  usage >&2
  exit 2
}
DIRECTORY="${1%/}"
NAME="$2"
[[ "${DIRECTORY}" == /* && -d "${DIRECTORY}" ]] || fail "'${DIRECTORY}' is not an absolute path of a directory"
[[ "${NAME}" =~ ^[A-Za-z0-9_-]+$ ]] || fail "'${NAME}' is not a repository name"

months_of() {
  local month
  month="$(backup_repository "${DIRECTORY}/${NAME}" "$1" "${ANY_MONTH}")"
  compgen -G "${month}" || true
  compgen -G "${month}-old*" || true
}

newest_snapshot() {
  [[ -d "$1/snapshots" ]] || return 0
  find "$1/snapshots" -type f -printf '%T@\n' | sort -n | tail -n 1 | cut -d. -f1
}

last_write() {
  local newest
  newest="$(newest_snapshot "$1")"
  if [[ -z "${newest}" && -f "$1/config" ]]; then
    newest="$(stat -c %Y "$1/config")"
  fi
  printf '%s\n' "${newest}"
}

newest_core_snapshot() {
  local repository
  while IFS= read -r repository; do
    newest_snapshot "${repository}"
  done < <(months_of core) | sort -n | tail -n 1
}

# The rename takes the repository out of the store in one step, so an interrupted delete never
# leaves half a repository under its own name.
delete_repository() {
  local parked="${DIRECTORY}/.expired-${1##*/}"
  mv -T -- "$1" "${parked}"
  rm -rf --one-file-system -- "${parked}"
}

now="$(date +%s)"
newest="$(newest_core_snapshot)"
if [[ -z "${newest}" ]] || ((now - newest > FRESH_BACKUP_HOURS * 3600)); then
  fail "no database snapshot from the last ${FRESH_BACKUP_HOURS} hours under ${DIRECTORY} — deleting nothing"
fi

if [[ "${DRY_RUN}" == false ]]; then
  while IFS= read -r parked; do
    log "finishing an interrupted delete: ${parked##*/}"
    rm -rf --one-file-system -- "${parked}"
  done < <(compgen -G "${DIRECTORY}/.expired-${NAME}-*" || true)
fi

for kind in $(backup_kinds); do
  keep_days="$(backup_keep_days "${kind}")"
  while IFS= read -r repository; do
    written="$(last_write "${repository}")"
    if [[ -z "${written}" ]]; then
      log "WARN: ${repository##*/} holds neither a snapshot nor a config — left alone"
      continue
    fi
    age_days=$(((now - written) / 86400))
    if ((now - written <= keep_days * 86400)); then
      log "keep ${repository##*/}: last written ${age_days} days ago, limit ${keep_days}"
    elif [[ "${DRY_RUN}" == true ]]; then
      log "would delete ${repository##*/}: last written ${age_days} days ago, limit ${keep_days}"
    else
      delete_repository "${repository}"
      log "deleted ${repository##*/}: last written ${age_days} days ago, limit ${keep_days}"
    fi
  done < <(months_of "${kind}")
done
