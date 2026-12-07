#!/usr/bin/env bash
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
HOOK="${SCRIPT_DIR}/../.githooks/pre-push"
WORK="$(mktemp -d)"
trap 'rm -rf "${WORK}"' EXIT
SH="$(command -v sh)"

ZERO_SHA1='0000000000000000000000000000000000000000'
ZERO_SHA256='0000000000000000000000000000000000000000000000000000000000000000'
COMMIT='1111111111111111111111111111111111111111'
REMOTE_TIP='2222222222222222222222222222222222222222'
OTHER_COMMIT='3333333333333333333333333333333333333333'
CHECK_CALL='spotlessCheck --quiet'
DENYLIST="${WORK}/common/info/gitleaks-denylist.toml"
NEW_BRANCH_RANGE="${COMMIT} --not --remotes=origin"
NEW_BRANCH_PUSH="refs/heads/topic ${COMMIT} refs/heads/topic ${ZERO_SHA1}"$'\n'

# Prints the gitleaks call the hook makes for a configuration and a log range.
scan_call() {
  printf 'gitleaks git --config %s --no-banner --redact --verbose --log-opts=%s' "$1" "$2"
}

REPO_SCAN="$(scan_call .gitleaks.toml "${NEW_BRANCH_RANGE}")"
DENYLIST_SCAN="$(scan_call "${DENYLIST}" "${NEW_BRANCH_RANGE}")"

mkdir -p "${WORK}/checkout" "${WORK}/common/info" "${WORK}/bin" "${WORK}/bin-without-gitleaks"
cat >"${WORK}/checkout/gradlew" <<'STUB'
#!/bin/sh
printf '%s\n' "$*" >>"${STUB_LOG}"
exit "${STUB_EXIT}"
STUB
cat >"${WORK}/bin/gitleaks" <<'STUB'
#!/bin/sh
printf 'gitleaks %s\n' "$*" >>"${STUB_LOG}"
case "$3" in
  .gitleaks.toml) exit "${REPO_SCAN_EXIT}" ;;
  *) exit "${DENYLIST_SCAN_EXIT}" ;;
esac
STUB
cat >"${WORK}/bin/git" <<'STUB'
#!/bin/sh
case "$1" in
  rev-parse) printf '%s\n' "${GIT_COMMON_DIR}" ;;
  *) exit "${GIT_EXIT}" ;;
esac
STUB
cp "${WORK}/bin/git" "${WORK}/bin-without-gitleaks/git"
chmod +x "${WORK}/checkout/gradlew" "${WORK}/bin/gitleaks" "${WORK}/bin/git" "${WORK}/bin-without-gitleaks/git"

tests_run=0
tests_failed=0

# Runs the hook as git does, from the checkout root with the pushed refs on stdin. The sixth
# argument is the clone's setup: gitleaks, denylist, no-gitleaks or denylist-no-gitleaks; the next
# two are the exit codes of the scan with .gitleaks.toml and with the denylist.
expect() {
  local label="$1" stub_exit="$2" want_rc="$3" want_calls="$4" refs="$5"
  local setup="${6:-gitleaks}" repo_exit="${7:-0}" denylist_exit="${8:-0}" git_exit="${9:-0}"
  local rc=0 calls path="${WORK}/bin"
  tests_run=$((tests_run + 1))
  : >"${WORK}/calls"
  rm -f "${DENYLIST}"
  case "${setup}" in
    gitleaks) ;;
    denylist) : >"${DENYLIST}" ;;
    no-gitleaks) path="${WORK}/bin-without-gitleaks" ;;
    denylist-no-gitleaks)
      : >"${DENYLIST}"
      path="${WORK}/bin-without-gitleaks"
      ;;
  esac
  (
    cd "${WORK}/checkout"
    printf '%s' "${refs}" \
      | PATH="${path}" STUB_LOG="${WORK}/calls" STUB_EXIT="${stub_exit}" \
        REPO_SCAN_EXIT="${repo_exit}" DENYLIST_SCAN_EXIT="${denylist_exit}" GIT_EXIT="${git_exit}" \
        GIT_COMMON_DIR="${WORK}/common" "${SH}" "${HOOK}" origin https://example.invalid/r.git
  ) >"${WORK}/output" 2>&1 || rc=$?
  calls="$(cat "${WORK}/calls")"
  if [[ ${rc} -eq ${want_rc} && ${calls} == "${want_calls}" ]]; then
    printf '  ok    %s\n' "${label}"
  else
    tests_failed=$((tests_failed + 1))
    printf '  FAIL  %s: rc=%s (want %s), calls [%s] (want [%s]); output: %s\n' \
      "${label}" "${rc}" "${want_rc}" "${calls}" "${want_calls}" "$(cat "${WORK}/output")"
  fi
}

printf 'pre-push hook self-test\n'

expect 'a push of commits passes while gitleaks and spotlessCheck pass' \
  0 0 "${REPO_SCAN}"$'\n'"${CHECK_CALL}" \
  "${NEW_BRANCH_PUSH}"

expect 'a push of commits is refused while spotlessCheck fails' \
  1 1 "${REPO_SCAN}"$'\n'"${CHECK_CALL}" \
  "${NEW_BRANCH_PUSH}"

expect 'a branch deletion needs neither gitleaks nor the check' \
  1 0 '' \
  "(delete) ${ZERO_SHA1} refs/heads/topic ${COMMIT}"$'\n' no-gitleaks

expect 'a branch deletion in a SHA-256 repository skips the check' \
  1 0 '' \
  "(delete) ${ZERO_SHA256} refs/heads/topic ${COMMIT}"$'\n'

expect 'a deletion pushed with commits still runs the scan and the check' \
  1 1 "${REPO_SCAN}"$'\n'"${CHECK_CALL}" \
  "(delete) ${ZERO_SHA1} refs/heads/old ${COMMIT}"$'\n'"${NEW_BRANCH_PUSH}"

expect 'a push with no refs skips the check' \
  1 0 '' \
  ''

expect 'a push of commits without gitleaks on PATH is refused' \
  0 1 '' \
  "${NEW_BRANCH_PUSH}" no-gitleaks

expect 'a finding of the repository rules refuses the push before spotlessCheck' \
  0 1 "${REPO_SCAN}" \
  "${NEW_BRANCH_PUSH}" gitleaks 1

expect 'every pushed branch is scanned' \
  0 0 "${REPO_SCAN}"$'\n'"$(scan_call .gitleaks.toml "${OTHER_COMMIT} --not --remotes=origin")"$'\n'"${CHECK_CALL}" \
  "${NEW_BRANCH_PUSH}refs/heads/other ${OTHER_COMMIT} refs/heads/other ${ZERO_SHA1}"$'\n'

expect 'a new branch is scanned with the repository rules, then with the denylist' \
  0 0 "${REPO_SCAN}"$'\n'"${DENYLIST_SCAN}"$'\n'"${CHECK_CALL}" \
  "${NEW_BRANCH_PUSH}" denylist

expect 'an updated branch is scanned from its remote tip' \
  0 0 "$(scan_call .gitleaks.toml "${REMOTE_TIP}..${COMMIT}")"$'\n'"$(scan_call "${DENYLIST}" "${REMOTE_TIP}..${COMMIT}")"$'\n'"${CHECK_CALL}" \
  "refs/heads/topic ${COMMIT} refs/heads/topic ${REMOTE_TIP}"$'\n' denylist

expect 'a remote tip this clone does not hold is scanned like a new branch' \
  0 0 "${REPO_SCAN}"$'\n'"${DENYLIST_SCAN}"$'\n'"${CHECK_CALL}" \
  "refs/heads/topic ${COMMIT} refs/heads/topic ${REMOTE_TIP}"$'\n' denylist 0 0 1

expect 'a denylist match refuses the push before spotlessCheck' \
  0 1 "${REPO_SCAN}"$'\n'"${DENYLIST_SCAN}" \
  "${NEW_BRANCH_PUSH}" denylist 0 1

expect 'a finding of the repository rules still runs the denylist scan' \
  0 1 "${REPO_SCAN}"$'\n'"${DENYLIST_SCAN}" \
  "${NEW_BRANCH_PUSH}" denylist 1 0

expect 'a denylist without gitleaks on PATH refuses the push' \
  0 1 '' \
  "${NEW_BRANCH_PUSH}" denylist-no-gitleaks

expect 'a branch deletion with a denylist scans nothing' \
  1 0 '' \
  "(delete) ${ZERO_SHA1} refs/heads/topic ${COMMIT}"$'\n' denylist

printf '%d run, %d failed\n' "${tests_run}" "${tests_failed}"
[[ ${tests_failed} -eq 0 ]]
