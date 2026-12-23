#!/usr/bin/env bash
set -uo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
EXPIRE="${HERE}/backup-store-expire.sh"
MONTHS="${HERE}/lib/backup-months.sh"
for file in "${EXPIRE}" "${MONTHS}"; do
  [[ -f "${file}" ]] || {
    echo "FATAL: ${file} not found" >&2
    exit 1
  }
done

PASSED=0
FAILED=0
ok() {
  PASSED=$((PASSED + 1))
  printf '  ok    %s\n' "$*"
}
bad() {
  FAILED=$((FAILED + 1))
  printf '  FAIL  %s\n' "$*"
}
expect() {
  if [[ "$2" == "$3" ]]; then ok "$1"; else bad "$1: expected '$3', got '$2'"; fi
}

WORK="$(mktemp -d "${TMPDIR:-/tmp}/backup-store-expire-test.XXXXXX")"
trap 'rm -rf "${WORK}"' EXIT

months() {
  bash -c 'set -euo pipefail; . "$1"; shift; "$@"' _ "${MONTHS}" "$@"
}
epoch() { date -u -d "$1" +%s; }

echo "== one repository per kind and month =="
expect "the databases go to <prefix>-<month>" \
  "$(months backup_repository rest:https://store:8000/u/basetool core 2027-01)" "rest:https://store:8000/u/basetool-2027-01"
expect "the metrics go to <prefix>-metrics-<month>" \
  "$(months backup_repository rest:https://store:8000/u/basetool metrics 2027-01)" "rest:https://store:8000/u/basetool-metrics-2027-01"
if months backup_repository p other 2027-01 >/dev/null 2>&1; then bad "an unknown kind got a repository"; else ok "an unknown kind is refused"; fi
expect "the month is the UTC month" "$(months backup_month "$(epoch '2027-01-01 00:30:00 UTC')")" "2027-01"
expect "the month before January is December" "$(months backup_month_before 2027-01)" "2026-12"
expect "the month before a 31-day month's end is its predecessor" "$(months backup_month_before 2027-03)" "2027-02"

echo "== what the store must have deleted by now =="
overdue() { months backup_overdue_repositories p "$1" "$(epoch "$2")" | head -n 1; }
expect "January's databases are not overdue 124 days after its end" "$(overdue core '2027-06-05 00:00:00 UTC')" "p-2026-12"
expect "...and are overdue one second later" "$(overdue core '2027-06-05 00:00:01 UTC')" "p-2027-01"
expect "January's metrics are not overdue 39 days after its end" "$(overdue metrics '2027-03-12 00:00:00 UTC')" "p-metrics-2026-12"
expect "...and are overdue one second later" "$(overdue metrics '2027-03-12 00:00:01 UTC')" "p-metrics-2027-01"
expect "a year of overdue months is asked for" \
  "$(months backup_overdue_repositories p core "$(epoch 2027-06-15)" | wc -l | tr -d ' ')" 12

STORE="${WORK}/store with space"
repository() {
  local path="${STORE}/$1" age="$2"
  mkdir -p "${path}/snapshots" "${path}/data"
  : >"${path}/config"
  : >"${path}/data/blob"
  : >"${path}/snapshots/old"
  : >"${path}/snapshots/new"
  touch -d "$((age + 20)) days ago" "${path}/snapshots/old" "${path}/config"
  touch -d "${age} days ago" "${path}/snapshots/new"
}
fresh_store() {
  rm -rf "${STORE}"
  mkdir -p "${STORE}"
  repository basetool-2027-06 0
  repository basetool-2027-02 119
  repository basetool-2027-01 121
  repository basetool-metrics-2027-05 34
  repository basetool-metrics-2027-04 36
}
expire() {
  bash "${EXPIRE}" "$@" >"${WORK}/out" 2>&1
}
listing() { find "${STORE}" -mindepth 1 -maxdepth 1 -printf '%f\n' | sort | tr '\n' ' '; }
ALL="basetool-2027-01 basetool-2027-02 basetool-2027-06 basetool-metrics-2027-04 basetool-metrics-2027-05 "

echo "== expired months go, everything else stays =="
fresh_store
if expire --dry-run "${STORE}" basetool && grep -q 'would delete basetool-2027-01' "${WORK}/out"; then
  ok "a dry run names what it would delete"
else bad "dry run: $(cat "${WORK}/out")"; fi
expect "...and deletes nothing" "$(listing)" "${ALL}"
if expire "${STORE}" basetool; then ok "the run succeeds"; else bad "the run failed: $(cat "${WORK}/out")"; fi
expect "databases go after 120 days, metrics after 35, counted from the newest snapshot" \
  "$(listing)" "basetool-2027-02 basetool-2027-06 basetool-metrics-2027-05 "
if expire "${STORE}" basetool && ! grep -q 'deleted' "${WORK}/out"; then ok "a second run deletes nothing more"; else bad "second run: $(cat "${WORK}/out")"; fi

echo "== without a fresh backup nothing is deleted =="
fresh_store
touch -d '49 hours ago' "${STORE}"/basetool-2027-06/snapshots/*
if expire "${STORE}" basetool; then bad "a stale store was cleaned up"; else ok "a newest snapshot older than 48 hours fails the run"; fi
expect "...and every repository stays" "$(listing)" "${ALL}"
fresh_store
rm -rf "${STORE}/basetool-2027-06"
repository basetool-metrics-2027-06 0
if expire "${STORE}" basetool; then bad "a metrics snapshot counted as a fresh backup"; else ok "only a database snapshot counts as fresh"; fi
if [[ -d "${STORE}/basetool-2027-01" ]]; then ok "...so the old databases stay"; else bad "the old databases were deleted"; fi

echo "== only monthly repositories of this name are touched =="
fresh_store
for other in basetool other-2020-01 basetool-test-2020-01 basetool-2020; do repository "${other}" 2000; done
mkdir -p "${STORE}/basetool-2020-02/data" "${STORE}/basetool-2020-03/snapshots"
: >"${STORE}/basetool-2020-03/config"
touch -d '2000 days ago' "${STORE}/basetool-2020-03/config"
if expire "${STORE}" basetool; then ok "the run succeeds beside foreign directories"; else bad "the run failed: $(cat "${WORK}/out")"; fi
kept=""
for other in basetool other-2020-01 basetool-test-2020-01 basetool-2020; do [[ -d "${STORE}/${other}" ]] && kept="${kept} ${other}"; done
expect "foreign directories stay" "${kept}" " basetool other-2020-01 basetool-test-2020-01 basetool-2020"
if [[ -d "${STORE}/basetool-2020-02" ]] && grep -q 'WARN: basetool-2020-02' "${WORK}/out"; then
  ok "a directory that is no repository is left alone and named"
else bad "basetool-2020-02: $(cat "${WORK}/out")"; fi
if [[ ! -e "${STORE}/basetool-2020-03" ]]; then ok "a repository that never got a snapshot expires by its config"; else bad "an empty old repository stayed"; fi

echo "== a month set aside for a new password expires as well =="
fresh_store
repository basetool-2027-01-old 121
repository basetool-2027-02-old 119
repository basetool-metrics-2027-04-old2 36
if expire "${STORE}" basetool; then ok "the run succeeds"; else bad "the run failed: $(cat "${WORK}/out")"; fi
expect "it goes by the limit of its kind" \
  "$(listing)" "basetool-2027-02 basetool-2027-02-old basetool-2027-06 basetool-metrics-2027-05 "

echo "== an interrupted delete is finished =="
fresh_store
mkdir -p "${STORE}/.expired-basetool-2026-12/data" "${STORE}/.expired-other-2026-12"
if expire "${STORE}" basetool && [[ ! -e "${STORE}/.expired-basetool-2026-12" ]]; then ok "a parked repository is removed"; else bad "a parked repository stayed: $(cat "${WORK}/out")"; fi
if [[ -d "${STORE}/.expired-other-2026-12" ]]; then ok "...and another name's is not"; else bad "another name's parked repository was removed"; fi

echo "== wrong calls are refused =="
for call in "" "relative basetool" "/nonexistent-store basetool" "${WORK} ../evil" "${WORK} a.b"; do
  read -ra args <<<"${call}"
  if expire "${args[@]}"; then bad "'${call}' was accepted"; else ok "'${call}' is refused"; fi
done

printf '%d passed, %d failed\n' "${PASSED}" "${FAILED}"
[[ ${FAILED} -eq 0 ]]
