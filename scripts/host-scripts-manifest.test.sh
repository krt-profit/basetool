#!/usr/bin/env bash
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
MANIFEST_TOOL="${SCRIPT_DIR}/host-scripts-manifest.sh"
LIST="${SCRIPT_DIR}/host-scripts.list"
ROLE_TASKS="${REPO_ROOT}/ansible/roles/basetool_host/tasks"

tests_run=0
tests_failed=0
WORK="$(mktemp -d "${TMPDIR:-/tmp}/host-scripts-manifest-test.XXXXXX")"
trap 'rm -rf "${WORK}"' EXIT

record() {
  local ok="$1" desc="$2"
  tests_run=$((tests_run + 1))
  if [[ "${ok}" -eq 1 ]]; then
    echo "  ok   - ${desc}"
  else
    tests_failed=$((tests_failed + 1))
    echo "  FAIL - ${desc}"
  fi
}

check() {
  local desc="$1"
  shift
  if "$@" >/dev/null 2>&1; then
    record 1 "${desc}"
  else
    record 0 "${desc}"
  fi
}

list_entries() {
  grep -v '^$' "${LIST}"
}

is_listed() {
  grep -qxF -- "$1" "${LIST}"
}

role_mentions() {
  grep -qE "(^|[[:space:]\"/:])$(printf '%s' "$1" | sed 's/\./\\./g')([[:space:]\"]|$)" "${ROLE_TASKS}"/*.yml
}

looped_script_destinations() {
  # Prints the loop items of each task whose dest is .../scripts/{{ item }}; a task starts at "- name:".
  awk '
    function flush(i) { if (to_scripts) for (i = 0; i < n; i++) print items[i]; to_scripts = 0; in_loop = 0; n = 0 }
    /^[[:space:]]*- name:/ { flush(); next }
    /^[[:space:]]*dest:.*\/scripts\/[{][{] item [}][}]"/ { to_scripts = 1; next }
    /^[[:space:]]*loop:[[:space:]]*$/ { in_loop = 1; next }
    in_loop && /^[[:space:]]*- [A-Za-z0-9._\/-]+[[:space:]]*$/ { sub(/^[[:space:]]*- /, ""); sub(/[[:space:]]*$/, ""); items[n++] = $0; next }
    { in_loop = 0 }
    END { flush() }
  ' "$1"
}

role_destinations() {
  local file
  for file in "${ROLE_TASKS}"/*.yml; do
    looped_script_destinations "${file}"
  done
  grep -h '^[[:space:]]*dest:.*/scripts/' "${ROLE_TASKS}"/*.yml | grep -o '/scripts/[A-Za-z0-9._/-]*"' | sed 's#^/scripts/##; s#"$##'
}

apply_path_entries() {
  sed -n 's/^APPLY_PATH_SCRIPTS=(\(.*\))$/\1/p' "${SCRIPT_DIR}/deploy.sh" | tr ' ' '\n'
}

is_on_apply_path() {
  grep -qxF -- "$1" <<<"$(apply_path_entries)"
}

sourced_libs() {
  # shellcheck disable=SC2016
  sed -n 's#^\. "\${BASETOOL_SCRIPT_DIR}/\(lib/[A-Za-z0-9._-]*\)"$#\1#p' "${SCRIPT_DIR}/deploy.sh"
}

scenario_list_names_real_unique_files() {
  echo "Scenario: the list names real, unique, safe paths"
  local rel dupes unsafe=0 absent=0
  for rel in $(list_entries); do
    [[ -f "${SCRIPT_DIR}/${rel}" ]] || absent=1
    [[ "${rel}" =~ ^[A-Za-z0-9._][A-Za-z0-9._/-]*$ && "${rel}" != *..* ]] || unsafe=1
  done
  check "every entry exists under scripts/" test "${absent}" -eq 0
  dupes="$(list_entries | sort | uniq -d)"
  check "no entry is listed twice" test -z "${dupes}"
  check "no entry is an unsafe path" test "${unsafe}" -eq 0
  if grep -q $'\r' "${LIST}"; then record 0 "the list has LF line endings"; else record 1 "the list has LF line endings"; fi
}

scenario_role_installs_exactly_the_listed_files() {
  echo "Scenario: the Ansible role installs exactly the files the list names"
  local rel dest n_list n_dest
  for rel in $(list_entries); do
    if role_mentions "${rel}"; then
      record 1 "the role installs ${rel}"
    else
      record 0 "the role installs ${rel}"
    fi
  done
  n_list="$(list_entries | wc -l | tr -d '[:space:]')"
  n_dest="$(role_destinations | sort -u | wc -l | tr -d '[:space:]')"
  check "the role's script destinations are read, one per listed file (${n_dest} of ${n_list})" test "${n_dest}" = "${n_list}"
  for dest in $(role_destinations | sort -u); do
    if is_listed "${dest}"; then
      record 1 "the role's ${dest} is in the list"
    else
      record 0 "the role installs ${dest} but the list omits it"
    fi
  done
}

retired_entries() {
  sed -n '/^- name: Remove the scripts the role no longer installs$/,/^$/{s/^    - \([A-Za-z0-9._/-]*\)$/\1/p}' "${ROLE_TASKS}/25-scripts.yml"
}

scenario_role_removes_the_retired_files() {
  echo "Scenario: the role removes the files it retired, and none of them is still listed"
  local rel
  if grep -qxF -- "redis-users.acl.tmpl" <<<"$(retired_entries)"; then
    record 1 "the role removes redis-users.acl.tmpl"
  else
    record 0 "the role removes redis-users.acl.tmpl"
  fi
  for rel in $(retired_entries); do
    if grep -qxF -- "${rel}" "${LIST}"; then
      record 0 "the retired ${rel} is still in the list"
    else
      record 1 "the retired ${rel} is not in the list"
    fi
    if [[ -e "${SCRIPT_DIR}/${rel}" ]]; then
      record 0 "the retired ${rel} is still under scripts/"
    else
      record 1 "the retired ${rel} is gone from scripts/"
    fi
  done
}

scenario_apply_path_is_listed_and_complete() {
  echo "Scenario: deploy.sh's apply path is a subset of the list and covers what it sources"
  local rel
  for rel in $(apply_path_entries); do
    if is_listed "${rel}"; then
      record 1 "${rel} (apply path) is in the list"
    else
      record 0 "${rel} (apply path) is in the list"
    fi
  done
  for rel in $(sourced_libs); do
    if is_on_apply_path "${rel}"; then
      record 1 "deploy.sh sources ${rel} and gates on it"
    else
      record 0 "deploy.sh sources ${rel} but APPLY_PATH_SCRIPTS omits it"
    fi
  done
  if is_on_apply_path "deploy.sh" && is_on_apply_path "render-env-d.py"; then
    record 1 "deploy.sh and the env renderer it runs are gated"
  else
    record 0 "deploy.sh and the env renderer it runs are gated"
  fi
}

scenario_generate_matches_sha256sum_and_verifies() {
  echo "Scenario: generate prints one sha256sum line per listed file, and sha256sum -c accepts it on the scripts directory"
  local out="${WORK}/manifest" n_list n_out rel want got
  "${MANIFEST_TOOL}" generate >"${out}"
  n_list="$(list_entries | wc -l | tr -d '[:space:]')"
  n_out="$(grep -vc '  host/etc/' "${out}")"
  check "one line per listed file" test "${n_list}" = "${n_out}"
  rel="deploy.sh"
  want="$(sha256sum <"${SCRIPT_DIR}/${rel}")"
  got="$(grep -F "  ${rel}" "${out}" | cut -d' ' -f1)"
  check "deploy.sh carries its own sha256" test "${want%% *}" = "${got}"
  grep -v '  host/etc/' "${out}" >"${out}.scripts"
  check "sha256sum -c accepts the script entries" bash -c "cd '${SCRIPT_DIR}' && sha256sum -c --quiet '${out}.scripts'"
  printf 'x\n' >>"${WORK}/probe"
  cp "${SCRIPT_DIR}/deploy.sh" "${WORK}/deploy.sh"
  echo "changed" >>"${WORK}/deploy.sh"
  if (cd "${WORK}" && sha256sum -c --quiet "${out}" >/dev/null 2>&1); then
    record 0 "sha256sum -c rejects a changed copy"
  else
    record 1 "sha256sum -c rejects a changed copy"
  fi
}

scenario_rev_reads_bytes_exactly() {
  echo "Scenario: --rev hashes the committed bytes, whatever the checkout does to line endings"
  local repo="${WORK}/repo" digest
  mkdir -p "${repo}/scripts"
  git -C "${repo}" init -q
  git -C "${repo}" config user.email t@example.invalid
  git -C "${repo}" config user.name t
  git -C "${repo}" config core.autocrlf false
  printf 'one.sh\n' >"${repo}/scripts/host-scripts.list"
  printf 'echo crlf\r\n' >"${repo}/scripts/one.sh"
  git -C "${repo}" add scripts
  git -C "${repo}" commit -q -m seed
  digest="$(printf 'echo crlf\r\n' | sha256sum)"
  if [[ "$(cd "${repo}" && "${MANIFEST_TOOL}" generate --rev HEAD)" == "${digest%% *}  one.sh" ]]; then
    record 1 "the CRLF bytes of the commit are hashed"
  else
    record 0 "the CRLF bytes of the commit are hashed"
  fi
  if (cd "${repo}" && "${MANIFEST_TOOL}" generate --rev no-such-rev >/dev/null 2>&1); then
    record 0 "an unknown revision fails"
  else
    record 1 "an unknown revision fails"
  fi
}

scenario_generate_refuses_bad_lists() {
  echo "Scenario: generate refuses an unsafe path, a missing file and an empty list"
  local dir="${WORK}/tool" bad
  mkdir -p "${dir}"
  cp "${MANIFEST_TOOL}" "${dir}/host-scripts-manifest.sh"
  for bad in '../etc/passwd' '/etc/passwd' 'a b.sh' 'a/../b.sh' 'missing.sh'; do
    printf '%s\n' "${bad}" >"${dir}/host-scripts.list"
    if bash "${dir}/host-scripts-manifest.sh" generate >/dev/null 2>&1; then
      record 0 "'${bad}' is refused"
    else
      record 1 "'${bad}' is refused"
    fi
  done
  : >"${dir}/host-scripts.list"
  if bash "${dir}/host-scripts-manifest.sh" generate >/dev/null 2>&1; then
    record 0 "an empty list is refused"
  else
    record 1 "an empty list is refused"
  fi
}

scenario_the_release_ships_the_manifest() {
  echo "Scenario: the config image and the release workflow carry the manifest"
  check "the config Dockerfile copies host-scripts.sha256 into /config" grep -q 'host-scripts\.sha256 /config/host-scripts\.sha256' "${REPO_ROOT}/docker/config/Dockerfile"
  check "release-images.yml generates it before the config build" grep -q 'host-scripts-manifest.sh generate' "${REPO_ROOT}/.github/workflows/release-images.yml"
  check "release-images.yml asserts it is in the built bundle" grep -q 'host-scripts.sha256' "${REPO_ROOT}/.github/workflows/release-images.yml"
}

hash_of() {
  printf '%s' "$1" | sha256sum | cut -d' ' -f1
}

# Runs compare on two manifests and records whether its exit status and output are the expected ones.
expect_compare() {
  local desc="$1" from="$2" to="$3" want_rc="$4" want_out="$5" out rc=0
  out="$("${MANIFEST_TOOL}" compare "${from}" "${to}" 2>/dev/null)" || rc=$?
  if [[ "${rc}" -eq "${want_rc}" && "${out}" == "${want_out}" ]]; then
    record 1 "${desc}"
  else
    record 0 "${desc} (exit ${rc}, output '${out}')"
  fi
}

scenario_compare_reports_what_a_host_must_install() {
  echo "Scenario: compare names what moving a host between two releases changes, and exits 1 only when the role must run"
  local dir="${WORK}/compare" a b c
  mkdir -p "${dir}"
  a="$(hash_of a)"
  b="$(hash_of b)"
  c="$(hash_of c)"
  printf '%s  deploy.sh\n%s  lib/common.sh\n%s  host/etc/systemd/system/basetool-deploy.service\n' "${a}" "${b}" "${c}" >"${dir}/from"
  cp "${dir}/from" "${dir}/same"
  expect_compare "identical manifests need no role run" "${dir}/from" "${dir}/same" 0 ""
  printf '%s  deploy.sh\r\n%s  lib/common.sh\r\n%s  host/etc/systemd/system/basetool-deploy.service\r\n' "${a}" "${b}" "${c}" >"${dir}/crlf"
  expect_compare "carriage returns do not count as a change" "${dir}/from" "${dir}/crlf" 0 ""
  printf '%s  deploy.sh\n%s  lib/common.sh\n%s  host/etc/systemd/system/basetool-deploy.service\n' "${a}" "${c}" "${c}" >"${dir}/changed"
  expect_compare "a changed script needs the role" "${dir}/from" "${dir}/changed" 1 "changed lib/common.sh"
  printf '%s  deploy.sh\n%s  lib/common.sh\n%s  host/etc/systemd/system/basetool-deploy.service\n' "${a}" "${b}" "${a}" >"${dir}/companion"
  expect_compare "a changed companion needs the role" "${dir}/from" "${dir}/companion" 1 "changed host/etc/systemd/system/basetool-deploy.service"
  cp "${dir}/from" "${dir}/added"
  printf '%s  lib/new.sh\n' "${c}" >>"${dir}/added"
  expect_compare "an added script needs the role" "${dir}/from" "${dir}/added" 1 "added lib/new.sh"
  printf '%s  deploy.sh\n%s  host/etc/systemd/system/basetool-deploy.service\n' "${a}" "${c}" >"${dir}/removed"
  expect_compare "a removed script is named but needs no role run" "${dir}/from" "${dir}/removed" 0 "removed lib/common.sh"
  printf '%s  deploy.sh\n%s  host/etc/systemd/system/basetool-deploy.service\n%s  lib/new.sh\n' "${b}" "${c}" "${a}" >"${dir}/mixed"
  expect_compare "every kind is named once, sorted by path" "${dir}/from" "${dir}/mixed" 1 "$(printf 'changed deploy.sh\nremoved lib/common.sh\nadded lib/new.sh')"
  printf 'not a manifest\n' >"${dir}/malformed"
  expect_compare "a malformed manifest exits 2" "${dir}/from" "${dir}/malformed" 2 ""
  printf '%s  ../etc/passwd\n' "${a}" >"${dir}/unsafe"
  expect_compare "an unsafe path exits 2" "${dir}/from" "${dir}/unsafe" 2 ""
  : >"${dir}/empty"
  expect_compare "an empty manifest exits 2" "${dir}/empty" "${dir}/from" 2 ""
  printf '\n\r\n\n' >"${dir}/blank"
  expect_compare "a manifest of blank lines exits 2" "${dir}/from" "${dir}/blank" 2 ""
  expect_compare "a missing manifest exits 2" "${dir}/no-such-file" "${dir}/from" 2 ""
  if "${MANIFEST_TOOL}" compare "${dir}/from" >/dev/null 2>&1; then
    record 0 "compare refuses a single argument"
  else
    record 1 "compare refuses a single argument"
  fi
}

scenario_compare_accepts_a_generated_manifest() {
  echo "Scenario: compare reads what generate writes"
  local out="${WORK}/generated"
  "${MANIFEST_TOOL}" generate >"${out}"
  expect_compare "a generated manifest compares equal to itself" "${out}" "${out}" 0 ""
}

scenario_the_promotion_compares_the_manifests() {
  echo "Scenario: promote.yml compares stable's manifest with the promoted one before the approval"
  local wf="${REPO_ROOT}/.github/workflows/promote.yml"
  check "promote.yml runs host-scripts-manifest.sh compare" grep -q 'scripts/host-scripts-manifest.sh compare' "${wf}"
  check "promote.yml reads both manifests from the config image" grep -q '/config/host-scripts.sha256' "${wf}"
  check "promote.yml offers the host_scripts_installed confirmation" grep -q '^      host_scripts_installed:$' "${wf}"
  check "the production approval waits for the host-scripts job" python3 -c '
import sys
import yaml

needs = yaml.safe_load(sys.stdin)["jobs"]["approve"]["needs"]
sys.exit(not isinstance(needs, list) or "host-scripts" not in needs)
' <"${wf}"
}

scenario_list_names_real_unique_files
scenario_role_installs_exactly_the_listed_files
scenario_role_removes_the_retired_files
scenario_apply_path_is_listed_and_complete
scenario_generate_matches_sha256sum_and_verifies
scenario_rev_reads_bytes_exactly
scenario_generate_refuses_bad_lists
scenario_the_release_ships_the_manifest
scenario_compare_reports_what_a_host_must_install
scenario_compare_accepts_a_generated_manifest
scenario_the_promotion_compares_the_manifests

echo
if [[ "${tests_failed}" -eq 0 ]]; then
  echo "All ${tests_run} host-scripts manifest tests passed."
  exit 0
fi
echo "${tests_failed}/${tests_run} host-scripts manifest test(s) failed."
exit 1
