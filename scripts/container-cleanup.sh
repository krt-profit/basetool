#!/usr/bin/env bash
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
set -euo pipefail

cd /

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source-path=SCRIPTDIR
# shellcheck source=lib/common.sh
# shellcheck disable=SC1091
. "${SCRIPT_DIR}/lib/common.sh"
# shellcheck source=lib/container-runtime.sh
# shellcheck disable=SC1091
. "${SCRIPT_DIR}/lib/container-runtime.sh"
# shellcheck source=lib/deploy-install-only.sh
# shellcheck disable=SC1091
. "${SCRIPT_DIR}/lib/deploy-install-only.sh"

IMAGE_UNTIL="${BASETOOL_CLEANUP_IMAGE_UNTIL:-336h}"
CONTAINER_UNTIL="${BASETOOL_CLEANUP_CONTAINER_UNTIL:-24h}"
NETWORK_UNTIL="${BASETOOL_CLEANUP_NETWORK_UNTIL:-24h}"
LOCKFILE="${BASETOOL_CLEANUP_LOCKFILE:-/run/lock/basetool-container-cleanup.lock}"

START_EPOCH="$(date +%s)"

DRY_RUN=false
CLEANUP_FAILED=false

while [[ $# -gt 0 ]]; do
  case "$1" in
    --dry-run)
      DRY_RUN=true
      shift
      ;;
    -h | --help)
      cat <<'USAGE'
Usage: container-cleanup.sh [--dry-run]

Removes unused container resources: stopped containers, unused images and unused networks, and
every digest name an image carries beyond one per repository (REQ-OPS-064). Volumes are never
pruned (ADR-0194). Resources still in use, and anything inside its step's until= window, are left
untouched. Removes nothing between deploy.sh --install-only and the --reapply that starts the release
(REQ-OPS-075), whose images and networks no container uses yet.

Options:
  --dry-run    Remove nothing; print the current disk usage and the steps that would run.
  -h, --help   Show this help.

Environment (defaults in brackets):
  BASETOOL_CLEANUP_IMAGE_UNTIL=336h       minimum age of an unused image
  BASETOOL_CLEANUP_CONTAINER_UNTIL=24h    minimum age of a stopped container
  BASETOOL_CLEANUP_NETWORK_UNTIL=24h      minimum age of an unused network
  BASETOOL_CLEANUP_LOCKFILE=/run/lock/basetool-container-cleanup.lock
  BASETOOL_MONITORING_TEXTFILE_DIR=/var/lib/basetool/textfile
  BASETOOL_STATE_DIR=/var/lib/basetool/deploy   holds deploy.sh's install-only.hold
USAGE
      exit 0
      ;;
    *)
      echo "FATAL: unknown argument: $1 (see --help)" >&2
      exit 1
      ;;
  esac
done

RUN_LABEL=""
[[ "${DRY_RUN}" == "true" ]] && RUN_LABEL=" (dry run)"

run_prune() {
  local label="$1"
  shift
  if [[ "${DRY_RUN}" == "true" ]]; then
    log "[dry-run] ${label}: $*"
    return 0
  fi
  log "${label} ..."
  if "$@"; then
    log "${label}: OK"
  else
    local status=$?
    CLEANUP_FAILED=true
    log "[WARN] ${label}: failed (exit ${status}), continuing with the next step"
  fi
}

to_bytes() {
  awk -v s="$1" 'BEGIN{
    if (s=="") { print 0; exit }
    u="B"; v=s
    if (match(s,/[A-Za-z]+$/)) { u=substr(s,RSTART,RLENGTH); v=substr(s,1,RSTART-1) }
    m=1
    if (u=="B") m=1;
    else if (u=="kB"||u=="KB") m=1000;
    else if (u=="MB") m=1000000;
    else if (u=="GB") m=1000000000;
    else if (u=="TB") m=1000000000000;
    else if (u=="KiB") m=1024;
    else if (u=="MiB") m=1048576;
    else if (u=="GiB") m=1073741824;
    else if (u=="TiB") m=1099511627776;
    printf "%d", (v*m)
  }'
}

df_total_bytes() {
  local total=0 line b
  while IFS= read -r line; do
    b="$(to_bytes "${line}")"
    total=$((total + b))
  done < <(${RT_CLI} system df --format '{{.Size}}' 2>/dev/null || true)
  printf '%d' "${total}"
}

write_cleanup_metrics() {
  local reclaimed="$1" now dur previous=0
  if [[ -r "${TEXTFILE_DIR}/container_cleanup.prom" ]]; then
    previous="$(awk '/^basetool_container_cleanup_last_success_timestamp /{print $2}' "${TEXTFILE_DIR}/container_cleanup.prom")"
    [[ "${previous}" =~ ^[0-9]+$ ]] || previous=0
  fi
  now="$(date +%s)"
  dur=$((now - START_EPOCH))
  {
    echo "# HELP basetool_container_cleanup_last_success_timestamp Unix time of the last successful container cleanup."
    echo "# TYPE basetool_container_cleanup_last_success_timestamp gauge"
    if [[ "${CLEANUP_FAILED}" == "true" ]]; then
      echo "basetool_container_cleanup_last_success_timestamp ${previous}"
    else
      echo "basetool_container_cleanup_last_success_timestamp ${now}"
    fi
    echo "# HELP basetool_container_cleanup_duration_seconds Runtime of the last container cleanup in seconds."
    echo "# TYPE basetool_container_cleanup_duration_seconds gauge"
    echo "basetool_container_cleanup_duration_seconds ${dur}"
    echo "# HELP basetool_container_cleanup_reclaimed_bytes Bytes reclaimed by the last container cleanup."
    echo "# TYPE basetool_container_cleanup_reclaimed_bytes gauge"
    echo "basetool_container_cleanup_reclaimed_bytes ${reclaimed}"
  } | write_textfile container_cleanup.prom || true
}

exec 200>"${LOCKFILE}"
flock -n 200 || {
  log "[ERROR] a cleanup run is already in progress (lock: ${LOCKFILE}). Aborting."
  exit 1
}

rt_detect
rt_wait_for_startup
log "runtime: ${RT_BACKEND} (${RT_CLI})"

read -r -a RT_CLI_ARGV <<<"${RT_CLI}"

echo "================================================================"
log "starting container cleanup${RUN_LABEL}"
log "windows: images>${IMAGE_UNTIL}, containers>${CONTAINER_UNTIL}, networks>${NETWORK_UNTIL}; volumes are never pruned (ADR-0194)"
echo "================================================================"

log "disk usage BEFORE:"
${RT_CLI} system df || true
BEFORE_BYTES="$(df_total_bytes)"

# Directly before the first removal: a restore can begin while the run waits for the user manager.
if [[ "${DRY_RUN}" != "true" ]] && install_only_hold_active; then
  log "${INSTALL_ONLY_PENDING} — nothing is removed, because no container uses the installed release's images and networks yet"
  exit 0
fi

run_prune "stopped containers" \
  "${RT_CLI_ARGV[@]}" container prune --force --filter "until=${CONTAINER_UNTIL}"

run_prune "superseded image names" rt_drop_superseded_digest_names

run_prune "unused images" \
  "${RT_CLI_ARGV[@]}" image prune --all --force --filter "until=${IMAGE_UNTIL}"

run_prune "unused networks" \
  "${RT_CLI_ARGV[@]}" network prune --force --filter "until=${NETWORK_UNTIL}"

echo "----------------------------------------------------------------"
log "disk usage AFTER:"
${RT_CLI} system df || true

if [[ "${DRY_RUN}" != "true" ]]; then
  AFTER_BYTES="$(df_total_bytes)"
  RECLAIMED=$((BEFORE_BYTES - AFTER_BYTES))
  ((RECLAIMED < 0)) && RECLAIMED=0
  write_cleanup_metrics "${RECLAIMED}"
  log "textfile metric written: basetool_container_cleanup_* (reclaimed=${RECLAIMED} bytes)"
fi

echo "================================================================"
if [[ "${CLEANUP_FAILED}" == "true" ]]; then
  log "container cleanup failed; independent steps were attempted"
else
  log "container cleanup finished${RUN_LABEL}"
fi
echo "================================================================"

[[ "${CLEANUP_FAILED}" == "false" ]]
