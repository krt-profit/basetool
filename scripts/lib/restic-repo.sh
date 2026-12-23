# shellcheck shell=bash

: "${RESTIC_REPO_MISSING_RC:=10}"
: "${RESTIC_WRONG_PASSWORD_RC:=12}"

restic_log_lines() {
  local prefix="$1" text="$2" line
  while IFS= read -r line; do
    [[ -n "${line}" ]] && log "${prefix}${line}"
  done <<<"${text}"
  return 0
}

restic_open_repo() {
  local out rc
  out="$(restic cat config --no-lock 2>&1 >/dev/null)" && return 0
  rc=$?
  if [[ "${rc}" -eq "${RESTIC_REPO_MISSING_RC}" ]]; then
    log "restic repository does not exist yet — initialising it once"
    restic init || fail "restic init failed — check ${BACKUP_ENV:-the backup env} (repository URL, store login, certificate, password)"
    return 0
  fi
  restic_log_lines "  restic: " "${out}"
  fail "restic repository ${RESTIC_REPOSITORY:-} is unreachable (restic exit ${rc}) — refusing to initialise over it; the store answered, so read the lines above"
}

restic_clear_stale_locks() {
  local out
  if out="$(restic unlock 2>&1)"; then
    restic_log_lines "restic unlock: " "${out}"
  else
    restic_log_lines "  restic: " "${out}"
    log "WARN: restic unlock failed — a stale lock may block this run"
  fi
  return 0
}

restic_repository_missing() {
  local rc=0
  restic cat config --no-lock >/dev/null 2>&1 || rc=$?
  [[ "${rc}" -eq "${RESTIC_REPO_MISSING_RC}" ]]
}

# Reads repository URLs from stdin and prints how many exist. A repository under an earlier password
# exists; any other answer decides nothing, so the count fails instead of reading low.
restic_count_existing() {
  local repository rc count=0
  while IFS= read -r repository; do
    rc=0
    RESTIC_REPOSITORY="${repository}" restic cat config --no-lock </dev/null >/dev/null 2>&1 || rc=$?
    case "${rc}" in
      0 | "${RESTIC_WRONG_PASSWORD_RC}") count=$((count + 1)) ;;
      "${RESTIC_REPO_MISSING_RC}") ;;
      *) return 1 ;;
    esac
  done
  printf '%s\n' "${count}"
}
