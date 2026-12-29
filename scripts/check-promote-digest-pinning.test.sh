#!/usr/bin/env bash
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
CHECKER="${SCRIPT_DIR}/check-promote-digest-pinning.py"

PYTHON="${PYTHON:-python3}"
command -v "$PYTHON" >/dev/null 2>&1 || PYTHON=python

tests_run=0
tests_failed=0
LAST_OUTPUT=""
LAST_STATUS=0
WORK="$(mktemp -d)"
trap 'rm -rf "${WORK}"' EXIT

RESOLVE_JOB="$(
  cat <<'EOF'
  resolve:
    runs-on: ubuntu-latest
    outputs:
      digests: ${{ steps.resolve.outputs.digests }}
    steps:
      - id: resolve
        run: docker buildx imagetools inspect "${image}:${VERSION}"
EOF
)"

PINNED_SCAN="$(
  cat <<'EOF'
  scan:
    needs: resolve
    runs-on: ubuntu-latest
    steps:
      - uses: aquasecurity/trivy-action@0000000000000000000000000000000000000000
        with:
          image-ref: ghcr.io/o/basetool-backend@${{ fromJSON(needs.resolve.outputs.digests).backend }}
EOF
)"

PINNED_PROMOTE="$(
  cat <<'EOF'
  promote:
    needs: [scan, resolve]
    runs-on: ubuntu-latest
    steps:
      - uses: ./.github/actions/retag-verified-digest
        with:
          module: backend
          source-tag: ${{ inputs.version }}
          source-digest: ${{ fromJSON(needs.resolve.outputs.digests).backend }}
          target-tag: stable
EOF
)"

workflow() {
  local path="${WORK}/promote.yml"
  {
    echo "jobs:"
    printf '%s\n' "$@"
  } >"${path}"
  printf '%s' "${path}"
}

run_checker() {
  set +e
  LAST_OUTPUT="$("$PYTHON" "$CHECKER" --workflow "$1" 2>&1)"
  LAST_STATUS=$?
  set -e
}

record() {
  local ok="$1" desc="$2"
  tests_run=$((tests_run + 1))
  if [[ "$ok" -eq 1 ]]; then
    echo "  ok   - ${desc}"
  else
    tests_failed=$((tests_failed + 1))
    echo "  FAIL - ${desc}"
    while IFS= read -r line; do echo "      ${line}"; done <<<"${LAST_OUTPUT}"
  fi
}

expect_status() {
  local want="$1" needle="$2" desc="$3"
  if [[ "$LAST_STATUS" -eq "$want" && "$LAST_OUTPUT" == *"$needle"* ]]; then
    record 1 "$desc"
  else
    record 0 "$desc (expected exit ${want} mentioning '${needle}', got exit ${LAST_STATUS})"
  fi
}

echo "check-promote-digest-pinning self-tests"

run_checker "$(workflow "$RESOLVE_JOB" "$PINNED_SCAN" "$PINNED_PROMOTE")"
expect_status 0 "resolves the version once" "a workflow pinned to the resolve job passes"

run_checker "$(workflow "$PINNED_SCAN" "$PINNED_PROMOTE")"
expect_status 1 "no 'resolve' job" "a workflow without the resolve job fails"

run_checker "$(workflow "${RESOLVE_JOB/outputs:/outputs_gone:}" "$PINNED_SCAN" "$PINNED_PROMOTE")"
expect_status 1 "declares no 'digests' output" "a resolve job without the digests output fails"

run_checker "$(workflow "$RESOLVE_JOB" "${PINNED_SCAN/@\$\{\{ fromJSON(needs.resolve.outputs.digests).backend \}\}/:\$\{\{ inputs.version \}\}}" "$PINNED_PROMOTE")"
expect_status 1 "scans an image-ref" "a scan of the version tag fails"

run_checker "$(workflow "$RESOLVE_JOB" "$PINNED_SCAN" "${PINNED_PROMOTE/source-digest:/unused-digest:}")"
expect_status 1 "without a source-digest" "a re-tag that resolves the tag again fails"

run_checker "$(workflow "$RESOLVE_JOB" "$PINNED_SCAN" "${PINNED_PROMOTE/needs: \[scan, resolve\]/needs: scan}")"
expect_status 1 "does not list 'resolve' in needs" "reading the digests without needing resolve fails"

LOOKUP_JOB="$(
  cat <<'EOF'
  same-revision:
    needs: [promote, resolve]
    runs-on: ubuntu-latest
    steps:
      - run: |
          for module in backend; do
            docker buildx imagetools inspect "${image}:${VERSION}" --format '{{json .Image}}'
          done
EOF
)"
run_checker "$(workflow "$RESOLVE_JOB" "$PINNED_SCAN" "$PINNED_PROMOTE" "$LOOKUP_JOB")"
expect_status 1 "resolves the version tag itself" "a later job that inspects the version tag fails"

run_checker "$(workflow "$RESOLVE_JOB" "$PINNED_SCAN" "$PINNED_PROMOTE" "${LOOKUP_JOB/imagetools inspect/imagetools create}")"
expect_status 1 "skips the verified tag publisher" "a direct registry tag write fails"

run_checker "${WORK}/missing.yml"
expect_status 2 "does not exist" "a missing workflow fails loudly"

good="$(workflow "$RESOLVE_JOB" "$PINNED_SCAN" "$PINNED_PROMOTE")"
mv "${good}" "${WORK}/good.yml"
bad="$(workflow "$PINNED_SCAN" "$PINNED_PROMOTE")"
set +e
LAST_OUTPUT="$("$PYTHON" "$CHECKER" --workflow "${WORK}/good.yml" --workflow "${bad}" 2>&1)"
LAST_STATUS=$?
set -e
expect_status 1 "no 'resolve' job" "one failing workflow among several fails the check"

set +e
LAST_OUTPUT="$(cd "$REPO_ROOT" && "$PYTHON" "$CHECKER" 2>&1)"
LAST_STATUS=$?
set -e
expect_status 0 "promote.yml resolves the version once" "the repository's own promote.yml passes"
expect_status 0 "promote-testing.yml resolves the version once" "the repository's own promote-testing.yml passes"

echo
if [[ "$tests_failed" -gt 0 ]]; then
  echo "${tests_failed} of ${tests_run} tests FAILED"
  exit 1
fi
echo "all ${tests_run} tests passed"
