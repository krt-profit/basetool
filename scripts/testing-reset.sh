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

COMPOSE_DIR="${BASETOOL_COMPOSE_DIR:-/opt/basetool}"
LOCKFILE="${BASETOOL_LOCKFILE:-/run/lock/basetool-deploy.lock}"
LOCK_WAIT="${BASETOOL_RESET_LOCK_WAIT:-300}"
CONFIRM_FLAG="--wipe-testing-database"
WRITER_SERVICES=(frontend ingest backend)

usage() {
  printf 'usage: %s %s\n' "$(basename "$0")" "${CONFIRM_FLAG}" >&2
  printf 'Empties the Basetool database of the testing host (ADR-0279, REQ-OPS-050).\n' >&2
  printf 'Keycloak, Redis and every other volume stay as they are.\n' >&2
}

if [[ "${1:-}" != "${CONFIRM_FLAG}" || $# -ne 1 ]]; then
  usage
  exit 2
fi

[[ -f "${ENV_FILE}" ]] || fail "missing ${ENV_FILE}"
[[ "$(read_env APP_INSTANCE_TEST_SYSTEM)" == "true" ]] \
  || fail "refusing: ${ENV_FILE} does not set APP_INSTANCE_TEST_SYSTEM=true, so this is not the testing host"
[[ -n "$(read_env POSTGRES_DB)" ]] || fail "POSTGRES_DB is not set in ${ENV_FILE}"

rt_detect
log "container runtime: ${RT_BACKEND}"

exec 200>"${LOCKFILE}"
flock -w "${LOCK_WAIT}" 200 || fail "could not acquire the deploy lock within ${LOCK_WAIT}s"

STOPPED=false
# shellcheck disable=SC2317,SC2329
restart_writers() {
  if [[ "${STOPPED}" == "true" ]]; then
    log "starting ${WRITER_SERVICES[*]} again"
    rt_service_start backend frontend ingest || log "WARN: a writer did not start; check the units"
    STOPPED=false
  fi
}
trap restart_writers EXIT

log "stopping ${WRITER_SERVICES[*]}"
STOPPED=true
rt_service_stop "${WRITER_SERVICES[@]}" || fail "could not stop the writers"

log "dropping and recreating the Basetool database"
# shellcheck disable=SC2016
${RT_CLI} exec -i db-backend sh -c \
  'PGPASSWORD="$POSTGRES_PASSWORD" dropdb -U "$POSTGRES_USER" -h 127.0.0.1 -p 15432 --if-exists --force "$POSTGRES_DB"' \
  || fail "dropdb failed; the writers are started again on the old database"
# shellcheck disable=SC2016
${RT_CLI} exec -i db-backend sh -c \
  'PGPASSWORD="$POSTGRES_PASSWORD" createdb -U "$POSTGRES_USER" -h 127.0.0.1 -p 15432 "$POSTGRES_DB"' \
  || {
    STOPPED=false
    fail "createdb failed; the writers stay stopped until the database exists again"
  }

log "handing the new database to the backend's owner role and its runtime role (REQ-DATA-050, REQ-DATA-051)"
# shellcheck disable=SC2016
${RT_CLI} exec -i db-backend sh -c \
  'set -- /docker-entrypoint-initdb.d/*.sql; [ -f "$1" ] || { echo "no init script is mounted" >&2; exit 1; }
   for f in "$@"; do
     PGPASSWORD="$POSTGRES_PASSWORD" psql -X -q -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -h 127.0.0.1 -p 15432 -d "$POSTGRES_DB" -f "$f" || exit 1
   done' \
  || {
    STOPPED=false
    fail "the init scripts failed; the writers stay stopped until the owner role owns the database"
  }

restart_writers
trap - EXIT
log "done: the backend-migrate step rebuilds the schema before the backend starts; re-seed with scripts/seed-briefing.py"
