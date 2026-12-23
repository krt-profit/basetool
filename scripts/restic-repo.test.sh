#!/usr/bin/env bash
set -uo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
LIB="${HERE}/lib/restic-repo.sh"
[[ -f "${LIB}" ]] || {
  echo "FATAL: ${LIB} not found" >&2
  exit 1
}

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

WORK="$(mktemp -d "${TMPDIR:-/tmp}/restic-repo-test.XXXXXX")"
trap 'rm -rf "${WORK}"' EXIT
mkdir -p "${WORK}/bin"
CALLS="${WORK}/calls"

cat >"${WORK}/bin/restic" <<'STUB'
#!/usr/bin/env bash
printf '%s\n' "$*" >> "${STUB_CALLS}"
case "$1" in
  cat)
    case "${RESTIC_REPOSITORY}" in
      *gone*) exit 10 ;;
      *rekeyed*) exit 12 ;;
      *refused*) exit 1 ;;
    esac
    [[ -n "${STUB_CAT_ERR:-}" ]] && printf '%s\n' "${STUB_CAT_ERR}" >&2
    exit "${STUB_CAT_RC:-0}" ;;
  init) exit "${STUB_INIT_RC:-0}" ;;
  unlock)
    printf '%s\n' "${STUB_UNLOCK_OUT:-}"
    exit "${STUB_UNLOCK_RC:-0}" ;;
  *) exit 0 ;;
esac
STUB
chmod +x "${WORK}/bin/restic"

run() {
  local -a call
  read -ra call <<<"$1"
  shift
  : >"${CALLS}"
  # shellcheck disable=SC2016
  env -i PATH="${WORK}/bin:/usr/bin:/bin" STUB_CALLS="${CALLS}" HOME="${WORK}" \
    RESTIC_REPOSITORY="rest:https://store:8000/u/test" BACKUP_ENV="/etc/basetool/deploy/backup.env" "$@" \
    bash -c 'set -euo pipefail
      log() { printf "[t] %s\n" "$*"; }
      fail() { log "FATAL: $*"; exit 1; }
      . "$1"; shift; "$@"' _ "${LIB}" "${call[@]}" >"${WORK}/out" 2>&1
}

called() { grep -q -- "$1" "${CALLS}"; }

echo "== a reachable repository is opened and never initialised =="
run restic_open_repo STUB_CAT_RC=0
rc=$?
if [[ ${rc} -eq 0 ]]; then ok "a readable config opens the repository"; else bad "exit ${rc}: $(cat "${WORK}/out")"; fi
if ! called '^init'; then ok "no init against an existing repository"; else bad "init was called"; fi
if called '^cat config --no-lock'; then ok "the probe reads one file and takes no lock"; else bad "probe was: $(cat "${CALLS}")"; fi

echo "== only a repository that does not exist is initialised =="
run restic_open_repo STUB_CAT_RC=10
rc=$?
if [[ ${rc} -eq 0 ]] && called '^init'; then ok "exit 10 (repository does not exist) initialises it"; else bad "exit ${rc}, calls: $(cat "${CALLS}")"; fi
run restic_open_repo STUB_CAT_RC=10 STUB_INIT_RC=1
rc=$?
if [[ ${rc} -ne 0 ]] && grep -q 'FATAL: restic init failed' "${WORK}/out"; then ok "a failed init is fatal"; else bad "a failed init passed: $(cat "${WORK}/out")"; fi

echo "== a store that refuses is a failure, never an init =="
run restic_open_repo STUB_CAT_RC=1 STUB_CAT_ERR='Fatal: unexpected HTTP response (403): 403 Forbidden'
rc=$?
if [[ ${rc} -ne 0 ]]; then ok "a 403 fails the run"; else bad "a 403 opened the repository"; fi
if ! called '^init'; then ok "a 403 does not initialise over the repository"; else bad "init was called on a 403"; fi
if grep -q '403 Forbidden' "${WORK}/out"; then ok "restic's own error reaches the log"; else bad "the error was swallowed: $(cat "${WORK}/out")"; fi
run restic_open_repo STUB_CAT_RC=12 STUB_CAT_ERR='Fatal: wrong password or no key found'
rc=$?
if [[ ${rc} -ne 0 ]] && ! called '^init'; then ok "a wrong password is not mistaken for a missing repository"; else bad "wrong password handled as missing"; fi

echo "== stale locks are cleared, and a failed unlock does not stop the run =="
run restic_clear_stale_locks STUB_UNLOCK_OUT='successfully removed 1 locks'
rc=$?
if [[ ${rc} -eq 0 ]] && grep -q 'restic unlock: successfully removed 1 locks' "${WORK}/out"; then ok "a removed stale lock is logged"; else bad "$(cat "${WORK}/out")"; fi
if grep -qx 'unlock' "${CALLS}"; then ok "plain unlock, which removes stale locks only"; else bad "unlock was called as: $(cat "${CALLS}")"; fi
run restic_clear_stale_locks STUB_UNLOCK_RC=1 STUB_UNLOCK_OUT='403 Forbidden'
rc=$?
if [[ ${rc} -eq 0 ]] && grep -q 'WARN: restic unlock failed' "${WORK}/out"; then ok "a failed unlock is a WARN"; else bad "$(cat "${WORK}/out")"; fi

echo "== a missing repository is told apart from one that does not answer =="
if run restic_repository_missing STUB_CAT_RC=10; then ok "exit 10 means missing"; else bad "exit 10 was not read as missing"; fi
if run restic_repository_missing STUB_CAT_RC=0; then bad "an existing repository read as missing"; else ok "an existing repository is not missing"; fi
if run restic_repository_missing STUB_CAT_RC=1; then bad "a refusing store read as missing"; else ok "a refusing store is not a missing repository"; fi

echo "== existing repositories are counted, or the count fails =="
printf 'a-gone\na-there\na-rekeyed\n' >"${WORK}/in"
run restic_count_existing <"${WORK}/in"
if [[ "$(cat "${WORK}/out")" == 2 ]]; then ok "a repository under an earlier password counts, a missing one does not"; else bad "counted '$(cat "${WORK}/out")'"; fi
printf 'a-gone\nb-gone\n' >"${WORK}/in"
run restic_count_existing <"${WORK}/in"
if [[ "$(cat "${WORK}/out")" == 0 ]]; then ok "only missing repositories count as 0"; else bad "counted '$(cat "${WORK}/out")'"; fi
printf 'a-there\na-refused\n' >"${WORK}/in"
run restic_count_existing <"${WORK}/in"
rc=$?
if [[ ${rc} -ne 0 && ! -s "${WORK}/out" ]]; then ok "a store that refuses fails the count instead of reading low"; else bad "a refusing store passed as '$(cat "${WORK}/out")'"; fi

echo "== the role installs every lib an installed script sources =="
ROLE_TASKS="${BASETOOL_ROLE_SCRIPTS_TASKS:-${HERE}/../ansible/roles/basetool_host/tasks/25-scripts.yml}"
mapfile -t installed < <(awk '/name: Install the operational scripts/ { f = 1 } f && /^    - / { print $2 } f && /^$/ { exit }' "${ROLE_TASKS}")
if [[ ${#installed[@]} -gt 0 ]]; then ok "the role's install list has ${#installed[@]} entries"; else bad "no install list found in ${ROLE_TASKS}"; fi
for script in "${installed[@]}"; do
  [[ "${script}" == *.sh && "${script}" != lib/* ]] || continue
  while IFS= read -r lib; do
    if printf '%s\n' "${installed[@]}" | grep -qx "${lib}"; then
      ok "${script} sources ${lib}, and the role installs it"
    else
      bad "${script} sources ${lib}, which the role does not install -- the script dies on the host"
    fi
  done < <(grep -oE '^\. "\$\{[A-Z_]+\}/lib/[A-Za-z0-9_-]+\.sh"' "${HERE}/${script}" | grep -oE 'lib/[A-Za-z0-9_-]+\.sh')
done

printf '%d passed, %d failed\n' "${PASSED}" "${FAILED}"
[[ ${FAILED} -eq 0 ]]
