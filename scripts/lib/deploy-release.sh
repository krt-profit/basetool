# shellcheck shell=bash

cosign_verify_once() {
  local ref="$1" err rc=0
  shift
  err="$(cosign verify "${ref}" \
    --certificate-identity-regexp "${COSIGN_IDENTITY_REGEXP}" \
    --certificate-oidc-issuer "${COSIGN_OIDC_ISSUER}" "$@" 2>&1 >/dev/null)" || rc=$?
  if ((rc != 0)); then
    VERIFY_LAST_ERROR="${err//$'\n'/ }"
  fi
  return "${rc}"
}

verify_signature() {
  local ref="$1"
  if [[ "${COSIGN_VERIFY}" != "true" ]]; then
    log "WARNING: signature verification DISABLED (BASETOOL_COSIGN_VERIFY=false) — NOT verifying ${ref}"
    return 0
  fi
  local attempt delay rc
  delay="${COSIGN_VERIFY_DELAY}"
  VERIFY_LAST_ERROR=""
  for ((attempt = 1; attempt <= COSIGN_VERIFY_ATTEMPTS; attempt++)); do
    rc=0
    cosign_verify_once "${ref}" || rc=$?
    if ((rc == 0)); then
      return 0
    fi
    if ((attempt < COSIGN_VERIFY_ATTEMPTS)); then
      log "  ${ref}: verify attempt ${attempt}/${COSIGN_VERIFY_ATTEMPTS} failed (rc=${rc}), retrying in ${delay}s — ${VERIFY_LAST_ERROR}"
      sleep "${delay}"
      delay=$((delay * 2))
    fi
  done
  return 1
}

verify_digest_or_die() {
  local label="$1" ref="$2"
  if verify_signature "${ref}"; then
    log "  ${label}: signature OK"
    return 0
  fi
  write_deploy_metric failure
  fail "SECURITY: cosign signature verification failed for ${label} (${ref}) after ${COSIGN_VERIFY_ATTEMPTS} attempts — refusing to deploy an unverified/untrusted image (expected identity: ${COSIGN_IDENTITY_REGEXP}); last cosign error: ${VERIFY_LAST_ERROR:-<none>}"
}

# One attempt only: the caller ran after verify_signature accepted the same digest this tick, and a
# transient failure reads as "not one release yet", which the next tick retries.
published_by_run() {
  local ref="$1" revision="$2"
  cosign_verify_once "${ref}" --certificate-github-workflow-sha "${revision}"
}

# A set is one release of C when every artifact is built from C (its revision label) or carries a
# release-images signature whose GitHub Workflow SHA is C: run C signs every digest it tags,
# re-tagged ones included (REQ-OPS-036, ADR-0440). Candidates are the set's own labels, config first,
# because every run builds config and keycloak-spi itself.
release_revision_problem() {
  local -a labels=() refs=() revisions=()
  if [[ -n "${CONFIG_DIGEST}" ]]; then
    labels+=(config)
    refs+=("${CONFIG_IMAGE}@${CONFIG_DIGEST}")
  fi
  if [[ -n "${KEYCLOAK_SPI_DIGEST}" ]]; then
    labels+=(keycloak-spi)
    refs+=("${KEYCLOAK_SPI_IMAGE}@${KEYCLOAK_SPI_DIGEST}")
  fi
  labels+=(backend frontend ingest)
  refs+=("${BACKEND_IMAGE}@${BACKEND_DIGEST}" "${FRONTEND_IMAGE}@${FRONTEND_DIGEST}" "${INGEST_IMAGE}@${INGEST_DIGEST}")
  if [[ -n "${KEYCLOAK_DIGEST}" ]]; then
    labels+=(keycloak)
    refs+=("${KEYCLOAK_IMAGE}@${KEYCLOAK_DIGEST}")
  fi

  local i revision
  for i in "${!refs[@]}"; do
    revision="$(rt_image_revision "${refs[i]}")" || revision=""
    if [[ -z "${revision}" ]]; then
      echo "${labels[i]} (${refs[i]}) carries no readable org.opencontainers.image.revision label"
      return 2
    fi
    log "  ${labels[i]}: built from ${revision}" >&2
    revisions+=("${revision}")
  done

  local candidate gap first_gap="" tried=" " reused
  for candidate in "${revisions[@]}"; do
    [[ "${tried}" == *" ${candidate} "* ]] && continue
    tried+="${candidate} "
    gap=""
    reused=""
    for i in "${!refs[@]}"; do
      [[ "${revisions[i]}" == "${candidate}" ]] && continue
      if [[ "${COSIGN_VERIFY}" != "true" ]]; then
        gap="${labels[i]} is built from ${revisions[i]}, and with signature verification off it cannot be shown to be published by the release-images run of ${candidate}"
        break
      fi
      if ! published_by_run "${refs[i]}" "${candidate}"; then
        gap="${labels[i]} is built from ${revisions[i]} and was not published by the release-images run of ${candidate}"
        break
      fi
      reused+="${reused:+, }${labels[i]}"
    done
    if [[ -z "${gap}" ]]; then
      if [[ -n "${reused}" ]]; then
        log "release revision: one release of ${candidate} — ${reused} re-tagged by its release-images run from an earlier build" >&2
      else
        log "release revision: one release of ${candidate} — every artifact built from it" >&2
      fi
      return 0
    fi
    [[ -n "${first_gap}" ]] || first_gap="${gap}"
  done
  echo "${first_gap}"
  return 1
}

# Prints how long this exact target set has been waited out in record $1: the record is
# "<epoch> <EXPECTED_MARKER>", and one taken for any other set restarts the clock. Fails when the
# record cannot be written.
target_waited_seconds() {
  local file="$1" now since="" seen_set=""
  now="$(date +%s)"
  if [[ -f "${file}" ]]; then
    read -r since seen_set _ <"${file}" || true
  fi
  if [[ "${seen_set}" != "${EXPECTED_MARKER}" ]] \
    || ! [[ "${since}" =~ ^[0-9]+$ ]] || ((10#${since} > now)); then
    since="${now}"
    printf '%d %s\n' "${since}" "${EXPECTED_MARKER}" >"${file}" || return 1
  fi
  echo $((now - 10#${since}))
}

# Ends the run when wait record $1 cannot be written: without it the wait would start anew every tick.
refuse_unrecorded_wait() {
  refuse "$1 cannot be written by $(id -un), so the wait for the ${TARGET_TAG} set would never end; nothing was changed. Make it writable or remove it, then: $(repeat_command)"
}

assert_one_release_or_die() {
  if [[ "${REQUIRE_ONE_RELEASE}" != "true" ]]; then
    log "WARNING: release-revision gate DISABLED (BASETOOL_REQUIRE_ONE_RELEASE=false) — NOT checking that one release-images run published the target set"
    return 0
  fi
  local problem rc=0 waited
  problem="$(release_revision_problem)" || rc=$?
  if [[ "${rc}" -eq 0 ]]; then
    rm -f "${MIXED_RELEASE_FILE}"
    return 0
  fi
  if [[ "${INSTALL_ONLY}" == "true" ]]; then
    refuse "--install-only: the ${TARGET_TAG} set is not shown to be one release: ${problem} — nothing was installed. If a promotion is in progress, wait for its end, then: $(repeat_command) (BASETOOL_REQUIRE_ONE_RELEASE=false is the break-glass)"
  fi
  if [[ "${rc}" -ne 1 ]]; then
    refuse "the ${TARGET_TAG} set cannot be shown to be one release: ${problem} — refusing to deploy, the next tick retries (BASETOOL_REQUIRE_ONE_RELEASE=false is the break-glass)"
  fi
  waited="$(target_waited_seconds "${MIXED_RELEASE_FILE}")" || refuse_unrecorded_wait "${MIXED_RELEASE_FILE}"
  if ((waited < MIXED_RELEASE_GRACE)); then
    log "the ${TARGET_TAG} set is not one release yet: ${problem} — a promotion is probably in progress; waiting for it to finish (${waited}s/${MIXED_RELEASE_GRACE}s), nothing applied, the next tick retries"
    exit 0
  fi
  refuse "the ${TARGET_TAG} set has not been one release for ${waited}s: ${problem} — a promotion was probably interrupted; refusing to deploy a mixed release, re-run promote.yml for one version to finish it (BASETOOL_REQUIRE_ONE_RELEASE=false is the break-glass)"
}

check_only_verify_one() {
  local label="$1" ref="$2"
  if verify_signature "${ref}"; then
    log "  ${label}: signature OK"
    return 0
  fi
  log "  ${label}: SIGNATURE VERIFICATION FAILED (${ref}) — last cosign error: ${VERIFY_LAST_ERROR:-<none>}"
  return 1
}
