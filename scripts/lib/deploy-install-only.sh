# shellcheck shell=bash

# deploy.sh --install-only (REQ-OPS-075): a release is installed under stopped applications and
# nothing of it is started. INSTALL_ONLY_HOLD_FILE exists from the first change of such a run until a
# run has passed the health gate; while it exists, a run without options does nothing. It lists the
# units that kept running while their definition changed.

INSTALL_ONLY_PENDING="--install-only has run on this host and no release has been applied since"
APPLICATION_SERVICES=(frontend ingest backend backend-migrate keycloak)

assert_applications_stopped() {
  local svc running=""
  for svc in "${APPLICATION_SERVICES[@]}"; do
    rt_unit_down "${svc}" || running="${running}${running:+ }${svc}"
  done
  [[ -z "${running}" ]] \
    || fail "--install-only: [${running}] not stopped — a release is installed only while the applications are stopped; nothing was changed. Stop them with systemctl --user stop, then run it again"
}

assert_install_target_complete() {
  [[ -n "${CONFIG_DIGEST}" ]] \
    || fail "--install-only: cannot resolve ${CONFIG_IMAGE}:${TARGET_TAG} — half a release is not installed; nothing was changed"
  [[ -n "${KEYCLOAK_SPI_DIGEST}" ]] \
    || fail "--install-only: cannot resolve ${KEYCLOAK_SPI_IMAGE}:${TARGET_TAG} — half a release is not installed; nothing was changed"
}

install_only_hold_active() {
  [[ -e "${INSTALL_ONLY_HOLD_FILE}" ]]
}

skip_run_while_held() {
  install_only_hold_active || return 0
  log "${INSTALL_ONLY_PENDING} — nothing is started, repaired or updated. Go on with deploy.sh --reapply (the installed release) or deploy.sh --tag <ref>"
  exit 0
}

hold_automatic_runs() {
  install_only_hold_active || : >"${INSTALL_ONLY_HOLD_FILE}"
}

release_automatic_runs() {
  rm -f "${INSTALL_ONLY_HOLD_FILE}"
}

# A unit that ran on while its definition changed is re-defined for the run that applies the release.
note_units_on_old_definitions() {
  local svc
  local -a units=()
  install_only_hold_active || return 0
  read -ra units <"${INSTALL_ONLY_HOLD_FILE}" || true
  for svc in "${units[@]}"; do
    rt_note_changed "${svc}"
  done
}

record_units_on_old_definitions() {
  local svc running=""
  for svc in ${RT_CHANGED_SERVICES}; do
    rt_unit_down "${svc}" || running="${running}${running:+ }${svc}"
  done
  printf '%s\n' "${running}" >"${INSTALL_ONLY_HOLD_FILE}"
  [[ -z "${running}" ]] \
    || log "[${running}] still run on their old definition; the run that applies the release restarts them"
}

finish_install_only() {
  DEPLOY_STEP="load the installed units"
  rt_load_definitions \
    || fail "--install-only: the installed units could not be loaded${RT_RETIRE_FAILED:+: [${RT_RETIRE_FAILED}] could not be stopped}"
  # shellcheck disable=SC2034
  DEPLOY_STEP="record the installed release"
  record_units_on_old_definitions
  echo "${EXPECTED_MARKER}" >"${LAST_DEPLOYED_FILE}"
  log "the release is installed and recorded, nothing was started — the timer does nothing until deploy.sh --reapply has applied it"
}
