#!/usr/bin/env bash
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
CHECKER="${SCRIPT_DIR}/check-promtool-test-cost.py"

PYTHON="${PYTHON:-python3}"
command -v "$PYTHON" >/dev/null 2>&1 || PYTHON=python

if [[ ! -f "$CHECKER" ]]; then
  echo "FATAL: checker not found at ${CHECKER}" >&2
  exit 1
fi

tests_run=0
tests_failed=0
LAST_OUTPUT=""
LAST_STATUS=0

# alerts/three.yml holds three rules in two groups, alerts/two.yml two more.
# tests/cost_test.yml runs (10m/1m + 1) + (1h/1m + 1) = 72 steps against three rules: 216.
new_fixture() {
  local dir
  dir="$(mktemp -d "${TMPDIR:-/tmp}/promtool-test-cost.XXXXXX")"
  mkdir -p "${dir}/alerts" "${dir}/tests"
  cat >"${dir}/alerts/three.yml" <<'EOF'
groups:
  - name: first
    rules:
      - alert: First
        expr: vector(1)
      - record: probe:second
        expr: vector(1)
  - name: second
    rules:
      - alert: Third
        expr: vector(1)
EOF
  cat >"${dir}/alerts/two.yml" <<'EOF'
groups:
  - name: other
    rules:
      - alert: Fourth
        expr: vector(1)
      - alert: Fifth
        expr: vector(1)
EOF
  cat >"${dir}/tests/cost_test.yml" <<'EOF'
rule_files:
  - ../alerts/three.yml

tests:
  - interval: 1m
    input_series: []
    alert_rule_test:
      - eval_time: 10m
        alertname: First
        exp_alerts: []
  - interval: 1m
    input_series: []
    alert_rule_test:
      - eval_time: 30m
        alertname: First
        exp_alerts: []
    promql_expr_test:
      - expr: vector(1)
        eval_time: 1h
        exp_samples: []
EOF
  echo "$dir"
}

rewrite_or_die() {
  local file="$1" expr="$2" what="$3"
  local before after
  before="$(cksum <"$file")"
  sed "$expr" "$file" >"${file}.new"
  mv "${file}.new" "$file"
  after="$(cksum <"$file")"
  if [[ "$before" == "$after" ]]; then
    echo "FATAL: fixture mutation '${what}' matched nothing in ${file} -- these tests would pass" \
      "vacuously" >&2
    exit 1
  fi
}

run_checker() {
  set +e
  LAST_OUTPUT="$("$PYTHON" "$CHECKER" "$@" 2>&1)"
  LAST_STATUS=$?
  set -e
}

expect_status() {
  local name="$1" status="$2" needle="$3"
  tests_run=$((tests_run + 1))
  if [[ $LAST_STATUS -ne $status ]]; then
    tests_failed=$((tests_failed + 1))
    printf 'FAIL  %s\n      expected exit %d, got %d. Output:\n%s\n' \
      "$name" "$status" "$LAST_STATUS" "$LAST_OUTPUT"
    return
  fi
  if [[ "$LAST_OUTPUT" != *"$needle"* ]]; then
    tests_failed=$((tests_failed + 1))
    printf 'FAIL  %s\n      output did not mention %q. Output:\n%s\n' "$name" "$needle" "$LAST_OUTPUT"
    return
  fi
  printf 'ok    %s\n' "$name"
}

echo "Running scripts/check-promtool-test-cost.py regression suite..."
echo

run_checker
expect_status "the repository's alert rule tests stay inside the budget" 0 "(inside)"

FIXTURE="$(new_fixture)"
run_checker --tests-dir "${FIXTURE}/tests"
expect_status "steps run from each group's start to its latest eval_time, promql cases included" 0 \
  "1 files cost 216 rule evaluations"
rm -rf "$FIXTURE"

FIXTURE="$(new_fixture)"
rewrite_or_die "${FIXTURE}/tests/cost_test.yml" '1i\
evaluation_interval: 5m' "a coarser evaluation interval"
run_checker --tests-dir "${FIXTURE}/tests"
expect_status "a coarser evaluation_interval divides the steps" 0 "1 files cost 48 rule evaluations"
rm -rf "$FIXTURE"

FIXTURE="$(new_fixture)"
rewrite_or_die "${FIXTURE}/tests/cost_test.yml" 's|^  - interval: 1m$|&\n    start_timestamp: 777600|' \
  "a late start"
run_checker --tests-dir "${FIXTURE}/tests"
expect_status "a start_timestamp is never counted as elapsed time" 0 "1 files cost 216 rule evaluations"
rm -rf "$FIXTURE"

FIXTURE="$(new_fixture)"
rewrite_or_die "${FIXTURE}/tests/cost_test.yml" 's|eval_time: 1h$|eval_time: 1h30m|' \
  "a compound duration"
run_checker --tests-dir "${FIXTURE}/tests"
expect_status "a compound duration is read in full" 0 "1 files cost 306 rule evaluations"
rm -rf "$FIXTURE"

FIXTURE="$(new_fixture)"
rewrite_or_die "${FIXTURE}/tests/cost_test.yml" 's|  - ../alerts/three.yml|  - ../alerts/*.yml|' \
  "a rule-file glob"
run_checker --tests-dir "${FIXTURE}/tests"
expect_status "every rule file a glob matches counts its rules" 0 "1 files cost 360 rule evaluations"
rm -rf "$FIXTURE"

FIXTURE="$(new_fixture)"
cp "${FIXTURE}/tests/cost_test.yml" "${FIXTURE}/tests/second_test.yml"
run_checker --tests-dir "${FIXTURE}/tests"
expect_status "the cost is summed over every test file" 0 "2 files cost 432 rule evaluations"
rm -rf "$FIXTURE"

FIXTURE="$(new_fixture)"
rewrite_or_die "${FIXTURE}/tests/cost_test.yml" 's|eval_time: 1h$|eval_time: 100000000h|' \
  "a test group spanning far beyond the budget"
run_checker --tests-dir "${FIXTURE}/tests"
expect_status "a total over the budget fails and names the file" 1 "cost_test.yml"
expect_status "the failure says how to bring the cost down" 1 "Raise evaluation_interval"
rm -rf "$FIXTURE"

FIXTURE="$(new_fixture)"
rewrite_or_die "${FIXTURE}/tests/cost_test.yml" '1i\
evaluation_interval: 5m' "a five-minute grid"
rewrite_or_die "${FIXTURE}/alerts/three.yml" 's|- alert: First$|&\n        for: 12m|' \
  "a hold the grid does not divide"
run_checker --tests-dir "${FIXTURE}/tests"
expect_status "a grid that does not divide the for: of a tested alert fails" 1 \
  "cost_test.yml: evaluation_interval 5m does not divide for: 12m of First"
rm -rf "$FIXTURE"

FIXTURE="$(new_fixture)"
rewrite_or_die "${FIXTURE}/tests/cost_test.yml" '1i\
evaluation_interval: 5m' "a five-minute grid"
rewrite_or_die "${FIXTURE}/alerts/three.yml" 's|- alert: First$|&\n        keep_firing_for: 12m|' \
  "a keep_firing_for the grid does not divide"
run_checker --tests-dir "${FIXTURE}/tests"
expect_status "a grid that does not divide the keep_firing_for: of a tested alert fails" 1 \
  "evaluation_interval 5m does not divide keep_firing_for: 12m of First"
rm -rf "$FIXTURE"

FIXTURE="$(new_fixture)"
rewrite_or_die "${FIXTURE}/tests/cost_test.yml" '1i\
evaluation_interval: 5m' "a five-minute grid"
rewrite_or_die "${FIXTURE}/tests/cost_test.yml" 's|eval_time: 30m$|eval_time: 32m|' \
  "an eval_time the grid does not divide"
run_checker --tests-dir "${FIXTURE}/tests"
expect_status "a grid that does not divide an eval_time fails" 1 \
  "evaluation_interval 5m does not divide eval_time: 32m"
rm -rf "$FIXTURE"

FIXTURE="$(new_fixture)"
rewrite_or_die "${FIXTURE}/tests/cost_test.yml" '1i\
evaluation_interval: 5m' "a five-minute grid"
rewrite_or_die "${FIXTURE}/alerts/three.yml" 's|- alert: Third$|&\n        for: 12m|' \
  "a hold of an alert the file does not test"
run_checker --tests-dir "${FIXTURE}/tests"
expect_status "the for: of an alert the file does not test is left alone" 0 "(inside)"
rm -rf "$FIXTURE"

FIXTURE="$(new_fixture)"
rewrite_or_die "${FIXTURE}/tests/cost_test.yml" '1i\
evaluation_interval: 5m' "a five-minute grid"
rewrite_or_die "${FIXTURE}/alerts/three.yml" 's|- alert: First$|&\n        for: 10m|' "a hold that fits"
rewrite_or_die "${FIXTURE}/alerts/three.yml" 's|- alert: Third$|- alert: First\n        for: 12m|' \
  "a second rule of the same name with a hold that does not"
run_checker --tests-dir "${FIXTURE}/tests"
expect_status "every rule of a tested name is checked, not only the first" 1 \
  "evaluation_interval 5m does not divide for: 12m of First"
rm -rf "$FIXTURE"

FIXTURE="$(new_fixture)"
rewrite_or_die "${FIXTURE}/alerts/three.yml" 's|- alert: First$|- alert: Renamed|' "a renamed alert"
run_checker --tests-dir "${FIXTURE}/tests"
expect_status "a tested alert no rule file defines fails instead of being skipped" 2 \
  "rule_files define no alert 'First'"
rm -rf "$FIXTURE"

FIXTURE="$(new_fixture)"
rewrite_or_die "${FIXTURE}/tests/cost_test.yml" 's|eval_time: 10m$|eval_time: ten minutes|' \
  "an unreadable duration"
run_checker --tests-dir "${FIXTURE}/tests"
expect_status "a duration promtool would not read fails instead of counting zero" 2 \
  "cannot parse duration 'ten minutes'"
rm -rf "$FIXTURE"

FIXTURE="$(new_fixture)"
rm "${FIXTURE}/alerts/three.yml"
run_checker --tests-dir "${FIXTURE}/tests"
expect_status "a rule file that is not there fails instead of counting zero rules" 2 \
  "matches no file"
rm -rf "$FIXTURE"

FIXTURE="$(new_fixture)"
rm "${FIXTURE}/tests/cost_test.yml"
run_checker --tests-dir "${FIXTURE}/tests"
expect_status "a directory without test files fails instead of passing" 2 "checked nothing"
rm -rf "$FIXTURE"

echo
if [[ $tests_failed -gt 0 ]]; then
  echo "check-promtool-test-cost.test.sh: ${tests_failed} of ${tests_run} FAILED"
  exit 1
fi
echo "check-promtool-test-cost.test.sh: all ${tests_run} tests passed"
