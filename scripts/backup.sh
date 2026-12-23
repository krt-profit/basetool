#!/bin/bash

set -euo pipefail

BASETOOL_SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source-path=SCRIPTDIR
# shellcheck source=lib/common.sh
# shellcheck disable=SC1091
. "${BASETOOL_SCRIPT_DIR}/lib/common.sh"
# shellcheck source=lib/container-runtime.sh
# shellcheck disable=SC1091
. "${BASETOOL_SCRIPT_DIR}/lib/container-runtime.sh"
# shellcheck source=lib/restic-repo.sh
# shellcheck disable=SC1091
. "${BASETOOL_SCRIPT_DIR}/lib/restic-repo.sh"
# shellcheck source=lib/backup-months.sh
# shellcheck disable=SC1091
. "${BASETOOL_SCRIPT_DIR}/lib/backup-months.sh"

COMPOSE_DIR="${BASETOOL_COMPOSE_DIR:-/opt/basetool}"
BACKUP_DIR="${BASETOOL_BACKUP_DIR:-/var/lib/basetool/backup}"
STAGING_BASE="${BACKUP_DIR}/staging"
LOCKFILE="${BASETOOL_LOCKFILE:-/run/lock/basetool-deploy.lock}"
BACKUP_ENV="${BASETOOL_BACKUP_ENV:-/etc/basetool/deploy/backup.env}"
REDIS_SESSION_ACL_PATH="${BASETOOL_REDIS_SESSION_ACL_HOST_PATH:-/etc/basetool/redis/session-users.acl}"
REDIS_SHARED_ACL_PATH="${BASETOOL_REDIS_SHARED_ACL_HOST_PATH:-/etc/basetool/redis/shared-users.acl}"

WRITER_SERVICES=(frontend backend ingest)
LOCK_WAIT="${BASETOOL_BACKUP_LOCK_WAIT:-300}"

HELPER_IMAGE="${BASETOOL_BACKUP_HELPER_IMAGE:-}"
BACKUP_TAG="basetool"

MON_DATA="${BASETOOL_MONITORING_DATA_DIR:-/var/lib/basetool/monitoring}"
MON_CONFIG="${BASETOOL_MONITORING_CONFIG_DIR:-${CONFIG_DIR}/monitoring}"
START_EPOCH="$(date +%s)"
MONTH="$(backup_month "${START_EPOCH}")"

QUIESCE=false
SKIP_UPLOAD=false
DRY_RUN=false

while [[ $# -gt 0 ]]; do
  case "$1" in
    --quiesce)
      QUIESCE=true
      shift
      ;;
    --skip-upload)
      SKIP_UPLOAD=true
      shift
      ;;
    --dry-run)
      DRY_RUN=true
      shift
      ;;
    -h | --help)
      cat <<'USAGE'
Usage: backup.sh [--quiesce] [--skip-upload] [--dry-run]

Captures a consistent full-restore backup set and pushes it client-side
encrypted to the append-only backup store via restic, into one repository per
month. Each database is dumped from one pg_dump snapshot while the stack keeps
serving; the deploy lock keeps a release and its migrations out of the dump.
The store deletes expired months itself. See docs/backup.md for the operator
runbook.

Options:
  --quiesce      Stop the writer services (frontend, backend, ingest) for the
                 dump and restart them before the upload, so the backend
                 database does not move while Keycloak's is dumped. Costs
                 about two minutes of maintenance page.
  --skip-upload  Capture the dumps to staging but do not run restic (debugging).
  --dry-run      Resolve config and print the plan + this month's snapshots;
                 stop, dump and upload nothing.
  -h, --help     Show this help.

Configuration (in /etc/basetool/deploy/backup.env, sourced at start):
  RESTIC_REPOSITORY   prefix of the monthly repositories, e.g.
                      rest:https://store:8000/user/basetool    (required)
                      -> ...-YYYY-MM and ...-metrics-YYYY-MM
  RESTIC_PASSWORD     repository encryption password            (or RESTIC_PASSWORD_FILE)
  RESTIC_REST_USERNAME / RESTIC_REST_PASSWORD   login at the store
  RESTIC_CACERT       certificate the store is verified against
USAGE
      exit 0
      ;;
    *)
      echo "FATAL: unknown argument: $1 (try --help)" >&2
      exit 1
      ;;
  esac
done

count_overdue_repositories() {
  local kind
  for kind in $(backup_kinds); do
    backup_overdue_repositories "${REPOSITORY_PREFIX}" "${kind}" "${START_EPOCH}"
  done | restic_count_existing
}

write_backup_metrics() {
  local overdue="$1" now dur
  now="$(date +%s)"
  dur=$((now - START_EPOCH))
  {
    echo "# HELP basetool_backup_last_success_timestamp Unix time of the last successful off-site backup."
    echo "# TYPE basetool_backup_last_success_timestamp gauge"
    echo "basetool_backup_last_success_timestamp ${now}"
    echo "# HELP basetool_backup_duration_seconds Runtime of the last successful backup in seconds."
    echo "# TYPE basetool_backup_duration_seconds gauge"
    echo "basetool_backup_duration_seconds ${dur}"
    if [[ -n "${overdue}" ]]; then
      echo "# HELP basetool_backup_overdue_repositories Monthly repositories the store still holds past their retention."
      echo "# TYPE basetool_backup_overdue_repositories gauge"
      echo "basetool_backup_overdue_repositories ${overdue}"
    fi
  } | write_textfile backup.prom || true
}

[[ -f "${ENV_FILE}" ]] || fail "missing ${ENV_FILE}"
[[ -f "${BACKUP_ENV}" ]] || fail "missing ${BACKUP_ENV} (repository, store login, password; see docs/backup.md)"
rt_detect
rt_wait_for_startup
rt_use_installed_stack
log "container runtime: ${RT_BACKEND}"
rt_require_pinned_image "backup" "${HELPER_IMAGE}" db-backend "${COMPOSE_DIR}/quadlet/systemd"
HELPER_IMAGE="${RT_PINNED_IMAGE}"
log "helper image: ${HELPER_IMAGE}"
command -v restic >/dev/null 2>&1 || fail "restic not found (dnf install restic; ansible role: 10-packages.yml)"

export RESTIC_CACHE_DIR="${RESTIC_CACHE_DIR:-${CACHE_DIR}/restic}"
mkdir -p "${RESTIC_CACHE_DIR}" "${STAGING_BASE}"

set -a
# shellcheck source=/dev/null
. "${BACKUP_ENV}"
set +a
[[ -n "${RESTIC_REPOSITORY:-}" ]] || fail "RESTIC_REPOSITORY not set in ${BACKUP_ENV}"
[[ -n "${RESTIC_PASSWORD:-}${RESTIC_PASSWORD_FILE:-}" ]] || fail "RESTIC_PASSWORD or RESTIC_PASSWORD_FILE not set in ${BACKUP_ENV}"
REPOSITORY_PREFIX="${RESTIC_REPOSITORY}"

use_repository() {
  RESTIC_REPOSITORY="$(backup_repository "${REPOSITORY_PREFIX}" "$1" "${MONTH}")"
  export RESTIC_REPOSITORY
}
use_repository core

KEYSTORE_PATH="$(read_env BASETOOL_KEYSTORE_HOST_PATH)"
KEYSTORE_PATH="${KEYSTORE_PATH:-/etc/basetool/secrets/keystore.p12}"
INTERNAL_TLS_DIR="${BASETOOL_INTERNAL_TLS_DIR:-/etc/basetool/secrets/tls}"

cd "${COMPOSE_DIR}"

if [[ "${DRY_RUN}" == "true" ]]; then
  log "DRY RUN — would back up: krt_basetool + keycloak dumps, the edge-certs/edge-acme-state/edge-acme-webroot volumes, basetool.env, ${KEYSTORE_PATH}, ${INTERNAL_TLS_DIR} (if present), ${REDIS_SESSION_ACL_PATH}, ${REDIS_SHARED_ACL_PATH}, realm-export.json, keycloak/providers"
  log "DRY RUN — quiesce=${QUIESCE} (--quiesce stops: ${WRITER_SERVICES[*]}); repo=${RESTIC_REPOSITORY}"
  log "snapshots of ${MONTH}:"
  restic snapshots --compact 2>&1 | sed 's/^/  /' || log "  (repo not reachable / not initialized yet)"
  exit 0
fi

exec 200>"${LOCKFILE}"
if ! flock -w "${LOCK_WAIT}" 200; then
  fail "could not acquire deploy lock within ${LOCK_WAIT}s (a deploy may be running) — skipping this backup"
fi

TS="$(date -u +%Y%m%dT%H%M%SZ)"
STAGING="${STAGING_BASE}/${TS}"
STAGING_METRICS="${STAGING}-metrics"
mkdir -p "${STAGING}/config"
chmod 700 "${STAGING}"

QUIESCED=false
# shellcheck disable=SC2317
cleanup() {
  local rc=$?
  if [[ "${QUIESCED}" == "true" ]]; then
    log "cleanup: writers still stopped — restarting ${WRITER_SERVICES[*]}"
    rt_service_start "${WRITER_SERVICES[@]}" >/dev/null 2>&1 || log "WARN: failed to restart writers during cleanup"
    QUIESCED=false
  fi
  rm -rf "${STAGING:?}" "${STAGING_METRICS:?}"
  exit "${rc}"
}
trap cleanup EXIT

if [[ "${QUIESCE}" == "true" ]]; then
  log "quiescing writers for the dump: stop ${WRITER_SERVICES[*]} (the edge serves the maintenance page)"
  rt_service_stop "${WRITER_SERVICES[@]}"
  QUIESCED=true
else
  log "dumping online: each pg_dump reads one MVCC snapshot, and the deploy lock keeps migrations out"
fi

# krt_basetool is dumped before keycloak: a Keycloak user newer than the backend dump gets its
# backend row on its next login, while a backend row without its Keycloak user would come back as a
# second, pending account once the member signs up again (ADR-0142).
log "dumping backend database (krt_basetool)"
# shellcheck disable=SC2016
rt_exec db-backend sh -c \
  'PGPASSWORD="$POSTGRES_PASSWORD" pg_dump -U "$POSTGRES_USER" -h 127.0.0.1 -p 15432 -Fc "$POSTGRES_DB"' \
  >"${STAGING}/krt_basetool.dump"

log "dumping Keycloak database (keycloak, without the event store and the sessions)"
# shellcheck disable=SC2016
rt_exec db-keycloak sh -c \
  'PGPASSWORD="$POSTGRES_PASSWORD" pg_dump -U "$POSTGRES_USER" -h 127.0.0.1 -p 15433 -Fc --exclude-table-data=event_entity --exclude-table-data=admin_event_entity --exclude-table-data=offline_user_session --exclude-table-data=offline_client_session "$POSTGRES_DB"' \
  >"${STAGING}/keycloak.dump"

for _vol in edge-certs edge-acme-state edge-acme-webroot; do
  if ! rt_volume_exists "${_vol}"; then
    log "  ${_vol}: not present on this host — skipped"
    continue
  fi
  if rt_read_mount "${_vol}" "${HELPER_IMAGE}" tar -C /src -cz . \
    >"${STAGING}/${_vol}.tar.gz" 2>/dev/null \
    && [[ -s "${STAGING}/${_vol}.tar.gz" ]]; then
    log "  ${_vol}: captured"
  else
    rm -f "${STAGING}/${_vol}.tar.gz"
    log "  WARN: could not capture ${_vol} — the certificates are NOT in this snapshot"
  fi
done

capture_redis_acl() {
  local instance="$1" path="$2" artifact="$3"
  if [[ -f "${path}" ]]; then
    if rt_read_mount "$(dirname "${path}")" "${HELPER_IMAGE}" \
      cat "/src/$(basename "${path}")" >"${STAGING}/config/${artifact}" 2>/dev/null \
      && [[ -s "${STAGING}/config/${artifact}" ]]; then
      log "capturing the ${instance} ACL (${path})"
    else
      rm -f "${STAGING}/config/${artifact}"
      log "WARN: could not read ${path} — ${instance} will NOT start from this snapshot"
    fi
  else
    log "WARN: no ${instance} ACL at ${path} — ${instance} will NOT start from this snapshot"
  fi
}
capture_redis_acl redis-session "${REDIS_SESSION_ACL_PATH}" session-users.acl
capture_redis_acl redis-shared "${REDIS_SHARED_ACL_PATH}" shared-users.acl

log "capturing host config (basetool.env, keystore, realm-export, providers)"
cp -p "${ENV_FILE}" "${STAGING}/config/dotenv"
if [[ -f "${KEYSTORE_PATH}" ]]; then
  if rt_read_mount "$(dirname "${KEYSTORE_PATH}")" "${HELPER_IMAGE}" \
    cat "/src/$(basename "${KEYSTORE_PATH}")" >"${STAGING}/config/keystore.p12" 2>/dev/null \
    && [[ -s "${STAGING}/config/keystore.p12" ]]; then
    :
  else
    rm -f "${STAGING}/config/keystore.p12"
    log "WARN: could not read keystore at ${KEYSTORE_PATH} via ${HELPER_IMAGE} — skipped"
  fi
else
  log "WARN: keystore not found at ${KEYSTORE_PATH} — skipped"
fi
if [[ -d "${INTERNAL_TLS_DIR}" ]]; then
  if rt_read_mount "${INTERNAL_TLS_DIR}" "${HELPER_IMAGE}" tar -C /src -cf - . \
    >"${STAGING}/config/internal-tls.tar" 2>/dev/null \
    && [[ -s "${STAGING}/config/internal-tls.tar" ]]; then
    :
  else
    rm -f "${STAGING}/config/internal-tls.tar"
    log "WARN: could not read the internal TLS material at ${INTERNAL_TLS_DIR} via ${HELPER_IMAGE} — skipped"
  fi
fi
if [[ -f "${CONFIG_DIR}/realm-export.json" ]]; then
  if rt_read_mount "${CONFIG_DIR}" "${HELPER_IMAGE}" cat /src/realm-export.json >"${STAGING}/config/realm-export.json" 2>/dev/null && [[ -s "${STAGING}/config/realm-export.json" ]]; then
    :
  else
    rm -f "${STAGING}/config/realm-export.json"
    log "WARN: could not read ${CONFIG_DIR}/realm-export.json — skipped"
  fi
fi
if [[ -d "${COMPOSE_DIR}/keycloak/providers" ]]; then
  tar -C "${COMPOSE_DIR}/keycloak" -czf "${STAGING}/config/providers.tar.gz" providers 2>/dev/null \
    || log "WARN: could not archive keycloak/providers — skipped"
fi

if [[ "${QUIESCED}" == "true" ]]; then
  log "dumps captured — restarting writers (${WRITER_SERVICES[*]})"
  if ! rt_service_start "${WRITER_SERVICES[@]}"; then
    log "WARN: one or more writers did not return to health — continuing, so the dumps still reach the repository"
  fi
  QUIESCED=false
fi

if rt_monitoring_configured && rt_is_running grafana; then
  mkdir -p "${STAGING}/monitoring"
  log "capturing Grafana SQLite (brief grafana stop for a consistent copy)"
  grafana_stopped=false
  if rt_service_stop grafana >/dev/null 2>&1; then
    grafana_stopped=true
  else
    log "WARN: could not stop grafana; copying its SQLite live (may be inconsistent)"
  fi
  if [[ -f "${MON_DATA}/grafana/grafana.db" ]]; then
    rt_read_mount "${MON_DATA}/grafana" "${HELPER_IMAGE}" \
      cat /src/grafana.db >"${STAGING}/monitoring/grafana.db" 2>/dev/null \
      || log "WARN: could not capture grafana.db"
  else
    log "WARN: grafana.db not found under ${MON_DATA}/grafana"
  fi
  [[ "${grafana_stopped}" == "true" ]] && { rt_monitoring_up grafana >/dev/null 2>&1 || log "WARN: failed to restart grafana"; }
  log "capturing monitoring secrets"
  rt_read_mount "${MON_CONFIG}" "${HELPER_IMAGE}" \
    sh -c 'tar -C /src -cz secrets 2>/dev/null || true' >"${STAGING}/monitoring/secrets.tar.gz" 2>/dev/null \
    || log "WARN: could not archive monitoring secrets"
  log "capturing Alertmanager state (silences + notification log)"
  rt_read_mount "${MON_DATA}/alertmanager" "${HELPER_IMAGE}" \
    sh -c 'tar -C /src -cz . 2>/dev/null || true' >"${STAGING}/monitoring/alertmanager.tar.gz" 2>/dev/null \
    || log "WARN: could not archive alertmanager state"
else
  log "monitoring stack not present/running — skipping monitoring artifact capture"
fi

flock -u 200 || true
log "deploy lock released; the rest runs while fully live"

if [[ "$(date -u +%u)" == "7" ]] && rt_monitoring_configured && rt_is_running prometheus; then
  mkdir -m 0700 "${STAGING_METRICS}"
  log "weekly Prometheus TSDB snapshot via admin API"
  snap_json="$(rt_prometheus_snapshot "${INTERNAL_TLS_DIR}" "${MON_CONFIG}/secrets/prometheus_web_password" 2>/dev/null || true)"
  snap_name="$(printf '%s' "${snap_json}" | sed -n 's/.*"name":"\([^"]*\)".*/\1/p')"
  if [[ "${snap_name}" =~ ^[0-9A-Za-z-]+$ ]]; then
    if rt_read_mount "${MON_DATA}/prometheus/snapshots/${snap_name}" "${HELPER_IMAGE}" \
      sh -c 'tar -C /src -cz .' >"${STAGING_METRICS}/prometheus-tsdb-snapshot.tar.gz" 2>/dev/null \
      && [[ -s "${STAGING_METRICS}/prometheus-tsdb-snapshot.tar.gz" ]]; then
      log "captured Prometheus TSDB snapshot ${snap_name}"
    else
      rm -f "${STAGING_METRICS}/prometheus-tsdb-snapshot.tar.gz"
      log "WARN: could not archive the Prometheus TSDB snapshot ${snap_name}"
    fi
    rt_prometheus_snapshot_remove "${snap_name}" >/dev/null 2>&1 \
      || log "WARN: could not remove snapshot ${snap_name} from the Prometheus volume"
  else
    log "WARN: Prometheus TSDB snapshot failed (answer did not name a snapshot)"
  fi
fi

if [[ "${SKIP_UPLOAD}" == "true" ]]; then
  log "--skip-upload: dumps staged at ${STAGING} (will be removed on exit); not pushing to restic"
  exit 0
fi

upload_snapshot() {
  use_repository "$1"
  restic_open_repo
  restic_clear_stale_locks
  log "uploading encrypted snapshot to ${RESTIC_REPOSITORY}"
  restic backup --cleanup-cache --tag "${BACKUP_TAG}" --host basetool-prod "$2"
  log "verifying repository integrity (restic check)"
  restic check
}

upload_snapshot core "${STAGING}"

if OVERDUE="$(count_overdue_repositories)"; then
  log "repositories past their retention still at the store: ${OVERDUE}"
else
  OVERDUE=""
  log "WARN: could not ask the store for repositories past their retention"
fi
# The databases are safe from here on: a failing metrics upload fails the unit, not this timestamp.
write_backup_metrics "${OVERDUE}"

if [[ -s "${STAGING_METRICS}/prometheus-tsdb-snapshot.tar.gz" ]]; then
  upload_snapshot metrics "${STAGING_METRICS}"
fi

log "backup complete"
