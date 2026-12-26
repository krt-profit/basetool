# shellcheck shell=bash

# deploy.sh --install-only (REQ-OPS-075): a release is installed under stopped applications and
# nothing of it is started. INSTALL_ONLY_HOLD_FILE exists from the first change of such a run until
# --reapply has passed the health gate; while it exists, no other deploy.sh run starts
# anything; a reboot does start the units. It lists, one per line, the units that kept running while
# their definition changed.

INSTALL_ONLY_HOLD_FILE="${STATE_DIR}/install-only.hold"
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

no_automatic_run_repeats_this() {
  [[ "${INSTALL_ONLY}" == "true" ]] || install_only_hold_active
}

another_release_command() {
  if install_only_hold_active; then
    printf 'deploy.sh --tag <ref> --install-only'
  else
    printf 'deploy.sh (or deploy.sh --tag <ref>)'
  fi
}

# A run without options is the timer's and ends quietly; one with options is an operator's and fails.
refuse_start_while_held() {
  local why
  install_only_hold_active || return 0
  why="${INSTALL_ONLY_PENDING} — this run starts, repairs and updates nothing (a reboot does start the services: docs/deployment.md, Troubleshooting). Start the installed release with deploy.sh --reapply, or install another one first with $(another_release_command)"
  [[ "${AUTOMATIC_RUN}" == "true" ]] || fail "${why}"
  log "${why}"
  exit 0
}

# Takes the units the hold lists into this run, and lists each further one as it is re-defined, so a
# run that fails halfway loses none. A stopped unit gets its definition when it is started.
follow_hold() {
  local svc
  local -a units=()
  install_only_hold_active || return 0
  [[ -r "${INSTALL_ONLY_HOLD_FILE}" && -w "${INSTALL_ONLY_HOLD_FILE}" ]] \
    || refuse "${INSTALL_ONLY_HOLD_FILE} cannot be read and written by $(id -un), so the units it lists are unknown; nothing was changed. Give it back with chown and chmod 0644, keep its content, then: $(repeat_command)"
  mapfile -t units <"${INSTALL_ONLY_HOLD_FILE}"
  for svc in "${units[@]}"; do
    rt_unit_down "${svc}" || rt_note_changed "${svc}"
  done
  RT_CHANGED_HOOK=list_unit_in_hold
}

# shellcheck disable=SC2317,SC2329
list_unit_in_hold() {
  rt_unit_down "$1" || printf '%s\n' "$1" >>"${INSTALL_ONLY_HOLD_FILE}"
}

hold_automatic_runs() {
  install_only_hold_active || : >"${INSTALL_ONLY_HOLD_FILE}"
  follow_hold
}

release_automatic_runs() {
  # shellcheck disable=SC2034
  RT_CHANGED_HOOK=""
  rm -f "${INSTALL_ONLY_HOLD_FILE}"
}

finish_install_only() {
  local -a units=()
  DEPLOY_STEP="load the installed units"
  rt_load_definitions \
    || fail "--install-only: the installed units could not be loaded${RT_RETIRE_FAILED:+: [${RT_RETIRE_FAILED}] could not be stopped}"
  # shellcheck disable=SC2034
  DEPLOY_STEP="record the installed release"
  mapfile -t units <"${INSTALL_ONLY_HOLD_FILE}"
  if ((${#units[@]} > 0)); then
    log "[${units[*]}] still run on their old definition; the run that applies the release restarts them"
  fi
  echo "${EXPECTED_MARKER}" >"${LAST_DEPLOYED_FILE}"
  log "the release is installed and recorded, nothing was started — restore the databases, then deploy.sh --reapply; until it has passed, no other deploy.sh run starts anything, but a reboot does"
}
