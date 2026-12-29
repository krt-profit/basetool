#!/usr/bin/env bash
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SUBJECT="${SCRIPT_DIR}/verify-one-release.sh"

tests_run=0
tests_failed=0
LAST_OUTPUT=""
LAST_STATUS=0
WORK="$(mktemp -d)"
trap 'rm -rf "${WORK}"' EXIT

FAKE_BIN="${WORK}/bin"
mkdir -p "${FAKE_BIN}"

# The fakes key everything off the module in "<prefix>-<module>@<digest>": a digest is signed by the
# run named by its revision label and by every run listed in FAKE_SIGNED_BY_<MODULE>.
cat >"${FAKE_BIN}/docker" <<'FAKE'
#!/usr/bin/env bash
set -euo pipefail
ref=""
for arg in "$@"; do
  case "${arg}" in *@sha256:*) ref="${arg}" ;; esac
done
module="${ref##*basetool-}"
module="${module%%@*}"
var="FAKE_REV_${module//-/_}"
rev="${!var:-rev-one}"
if [[ "${rev}" == "missing-platform" ]]; then
  printf '{"linux/amd64":{"config":{"Labels":{"org.opencontainers.image.revision":"rev-one"}}}}\n'
elif [[ "${rev}" == "mixed-platforms" ]]; then
  printf '{"linux/amd64":{"config":{"Labels":{"org.opencontainers.image.revision":"rev-one"}}},"linux/arm64":{"config":{"Labels":{"org.opencontainers.image.revision":"rev-two"}}}}\n'
elif [[ "${rev}" == "none" ]]; then
  printf '{"linux/amd64":{"config":{"Labels":{}}},"linux/arm64":{"config":{"Labels":{}}}}\n'
else
  printf '{"linux/amd64":{"config":{"Labels":{"org.opencontainers.image.revision":"%s"}}},"linux/arm64":{"config":{"Labels":{"org.opencontainers.image.revision":"%s"}}}}\n' "${rev}" "${rev}"
fi
FAKE
chmod +x "${FAKE_BIN}/docker"

cat >"${FAKE_BIN}/cosign" <<'FAKE'
#!/usr/bin/env bash
set -euo pipefail
printf 'cosign %s\n' "$*" >>"${FAKE_COSIGN_LOG}"
ref="$2"
if [[ -n "${FAKE_COSIGN_FAIL_TIMES:-}" ]]; then
  counter="${FAKE_COSIGN_LOG}.$(printf '%s' "${ref}" | tr -c 'A-Za-z0-9' '_')"
  n=0
  [[ -f "${counter}" ]] && n="$(cat "${counter}")"
  n=$((n + 1))
  printf '%s' "${n}" >"${counter}"
  if ((n <= FAKE_COSIGN_FAIL_TIMES)); then
    echo "Error: fetching signatures: TRANSIENT registry error" >&2
    exit 1
  fi
fi
identity_re="" sha="" prev=""
for arg in "$@"; do
  case "${prev}" in
    --certificate-identity-regexp) identity_re="${arg}" ;;
    --certificate-github-workflow-sha) sha="${arg}" ;;
  esac
  prev="${arg}"
done
release_subject="https://github.com/krt-profit/basetool/.github/workflows/release-images.yml@refs/heads/main"
promote_subject="https://github.com/krt-profit/basetool/.github/workflows/promote.yml@refs/heads/main"
if ! [[ "${release_subject}" =~ ${identity_re} ]] || [[ "${promote_subject}" =~ ${identity_re} ]]; then
  echo "Error: none of the expected identities matched what was in the certificate" >&2
  exit 1
fi
module="${ref##*basetool-}"
module="${module%%@*}"
rev_var="FAKE_REV_${module//-/_}"
signed_var="FAKE_SIGNED_BY_${module//-/_}"
signers=" ${!rev_var:-rev-one} ${!signed_var:-} "
if [[ -z "${sha}" || "${signers}" != *" ${sha} "* ]]; then
  echo "Error: no matching signatures: expected GitHub Workflow SHA not found in certificate" >&2
  exit 1
fi
FAKE
chmod +x "${FAKE_BIN}/cosign"

digest() { printf 'sha256:%064d' "$1"; }

DIGESTS="$(printf '{"backend":"%s","frontend":"%s","ingest":"%s","config":"%s","keycloak-spi":"%s","keycloak":"%s"}' \
  "$(digest 1)" "$(digest 2)" "$(digest 3)" "$(digest 4)" "$(digest 5)" "$(digest 6)")"

run_subject() {
  rm -f "${WORK}/output" "${WORK}/summary" "${WORK}"/cosign.log*
  touch "${WORK}/output" "${WORK}/summary" "${WORK}/cosign.log"
  set +e
  LAST_OUTPUT="$(env PATH="${FAKE_BIN}:${PATH}" \
    DIGESTS="${DIGESTS}" \
    IMAGE_PREFIX="ghcr.io/krt-profit/basetool" \
    REPO="krt-profit/basetool" \
    GITHUB_OUTPUT="${WORK}/output" \
    GITHUB_STEP_SUMMARY="${WORK}/summary" \
    FAKE_COSIGN_LOG="${WORK}/cosign.log" \
    ONE_RELEASE_DELAY_SECONDS=0 \
    "$@" bash "${SUBJECT}" 2>&1)"
  LAST_STATUS=$?
  set -e
}

record() {
  local ok="$1" desc="$2"
  tests_run=$((tests_run + 1))
  if [[ "${ok}" -eq 1 ]]; then
    echo "  ok   - ${desc}"
  else
    tests_failed=$((tests_failed + 1))
    echo "  FAIL - ${desc}"
    echo "----- output -----"
    echo "${LAST_OUTPUT}"
    echo "----- cosign calls -----"
    cat "${WORK}/cosign.log"
    echo "------------------"
  fi
}

assert_status() {
  if [[ "${LAST_STATUS}" -eq "$1" ]]; then record 1 "$2 (exit $1)"; else record 0 "$2 (expected exit $1, got ${LAST_STATUS})"; fi
}

assert_output() {
  if [[ "${LAST_OUTPUT}" == *"$1"* ]]; then record 1 "$2"; else record 0 "$2 (output missing: '$1')"; fi
}

assert_file() {
  if grep -qF -- "$2" "${WORK}/$1"; then record 1 "$3"; else record 0 "$3 (${1} missing: '$2')"; fi
}

assert_not_file() {
  if ! grep -qF -- "$2" "${WORK}/$1"; then record 1 "$3"; else record 0 "$3 (${1} unexpectedly holds: '$2')"; fi
}

echo "Case: six artifacts built from one revision"
run_subject
assert_status 0 "one build of one commit is one release"
assert_file output "revision=rev-one" "the release commit is the step output"
assert_not_file cosign.log "cosign" "artifacts built from the release's revision need no run-signature lookup"

for condition in missing-platform mixed-platforms; do
  run_subject FAKE_REV_backend="$condition" FAKE_SIGNED_BY_backend=rev-one
  assert_status 1 "reject $condition"
  assert_not_file output "origins=" "no origins for $condition"
  assert_not_file output "revision=" "no release for $condition"
done

echo "Case: a release whose run re-tagged two earlier builds"
run_subject FAKE_REV_frontend=rev-zero FAKE_SIGNED_BY_frontend=rev-one \
  FAKE_REV_ingest=rev-zero FAKE_SIGNED_BY_ingest=rev-one
assert_status 0 "the partially rebuilt release is one release"
assert_file output "revision=rev-one" "the release is the run that built config"
assert_file output '"frontend":"rev-zero"' "carry the original build revision for reused images"
assert_file output '"config":"rev-one"' "carry the bundle revision for a fresh build"
assert_file cosign.log "basetool-frontend@$(digest 2) --certificate-identity-regexp" \
  "the re-tagged frontend is checked against the release-images identity"
assert_file cosign.log "--certificate-github-workflow-sha rev-one" "membership is the signature of the release's run"
assert_not_file cosign.log "basetool-backend@" "the rebuilt backend needs no run-signature lookup"
assert_file summary "re-tagged by its run from rev-zero" "the summary names how each artifact belongs"

echo "Case: a release whose run re-tagged an earlier Keycloak image"
run_subject FAKE_REV_keycloak=rev-zero FAKE_SIGNED_BY_keycloak=rev-one
assert_status 0 "a re-tagged Keycloak image belongs to the release"
assert_file cosign.log "basetool-keycloak@$(digest 6) --certificate-identity-regexp" \
  "the re-tagged Keycloak image is checked against the release-images identity"

echo "Case: a Keycloak image another run published"
run_subject FAKE_REV_keycloak=rev-zero
assert_status 1 "a Keycloak image the release's run did not publish is refused"
assert_output "basetool-keycloak is built from rev-zero and was not published by the release-images run of rev-one" \
  "the refusal names the Keycloak image"

echo "Case: the resolved set lacks the Keycloak image"
run_subject DIGESTS="$(jq -c 'del(.keycloak)' <<<"${DIGESTS}")"
assert_status 1 "a set without the Keycloak image is refused"
assert_output "holds no manifest digest for basetool-keycloak" "the refusal names the Keycloak image"

echo "Case: an interrupted promotion left an earlier release's image behind"
run_subject FAKE_REV_config=rev-two FAKE_REV_keycloak_spi=rev-two FAKE_REV_backend=rev-two \
  FAKE_REV_frontend=rev-zero FAKE_SIGNED_BY_frontend=rev-one \
  FAKE_REV_ingest=rev-zero FAKE_SIGNED_BY_ingest="rev-one rev-two"
assert_status 1 "a set no single run published is refused"
assert_output "basetool-frontend is built from rev-zero and was not published by the release-images run of rev-two" \
  "the refusal names the artifact the release's run did not publish"
assert_not_file output "revision=" "no release commit is reported"

echo "Case: two full builds mixed by an interrupted promotion"
run_subject FAKE_REV_frontend=rev-two
assert_status 1 "a set built from two commits is refused"
assert_output "basetool-frontend is built from rev-two and was not published by the release-images run of rev-one" \
  "the refusal is relative to config's revision"

echo "Case: an artifact without a revision label"
run_subject FAKE_REV_ingest=none
assert_status 1 "an unlabelled artifact is refused"
assert_output "basetool-ingest@$(digest 3) carries no org.opencontainers.image.revision label" \
  "the refusal names the unlabelled artifact"

echo "Case: the resolved set lacks an artifact"
run_subject DIGESTS='{"backend":"sha256:1"}'
assert_status 1 "an incomplete set is refused"
assert_output "holds no manifest digest for basetool-config" "the refusal names the missing artifact"

echo "Case: a transient cosign failure"
run_subject FAKE_REV_frontend=rev-zero FAKE_SIGNED_BY_frontend=rev-one FAKE_COSIGN_FAIL_TIMES=1
assert_status 0 "a registry blip is retried, not read as a mixed release"
assert_output "TRANSIENT registry error" "the failed attempt is logged with cosign's reason"

echo ""
echo "${tests_run} assertion(s), ${tests_failed} failure(s)"
[[ "${tests_failed}" -eq 0 ]]
