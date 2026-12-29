#!/usr/bin/env bash

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DEPLOY="${SCRIPT_DIR}/deploy.sh"

if [[ ! -f "${DEPLOY}" ]]; then
  echo "FATAL: script under test not found at ${DEPLOY}" >&2
  exit 1
fi

tests_run=0
tests_failed=0

hexdig() {
  local tag="$1" pad=""
  while ((${#tag} + ${#pad} < 64)); do pad="${pad}0"; done
  printf 'sha256:%s%s' "${tag}" "${pad}"
}

DIG_BACKEND="$(hexdig beef)"
DIG_FRONTEND="$(hexdig face)"
DIG_INGEST="$(hexdig 1ce)"
DIG_CONFIG="$(hexdig c0ffee)"
DIG_KCSPI="$(hexdig 5b1)"
DIG_CONFIG_NEXT="$(hexdig c0ff1e)"
MARKER="${DIG_BACKEND}|${DIG_FRONTEND}|${DIG_INGEST}|${DIG_CONFIG}|${DIG_KCSPI}"

REPO_BACKEND="ghcr.io/krt-profit/basetool-backend@${DIG_BACKEND}"
REPO_FRONTEND="ghcr.io/krt-profit/basetool-frontend@${DIG_FRONTEND}"
REPO_INGEST="ghcr.io/krt-profit/basetool-ingest@${DIG_INGEST}"
KC_IMAGE="ghcr.io/krt-profit/basetool-keycloak"

mktmp() {
  mktemp -d "${TMPDIR:-/tmp}/deploy-sh-test.XXXXXX"
}

T_MINIMAL="$(mktemp -d "${TMPDIR:-/tmp}/deploy-sh-minimal.XXXXXX")"
T_MINIMAL_OK=false
if ln -s /dev/null "${T_MINIMAL}/.symprobe" 2>/dev/null && [[ -L "${T_MINIMAL}/.symprobe" ]]; then
  rm -f "${T_MINIMAL}/.symprobe"
  IFS=':' read -ra t_path_dirs <<<"${PATH}"
  for t_dir in "${t_path_dirs[@]}"; do
    [[ -d "${t_dir}" ]] || continue
    for t_cmd in "${t_dir}"/*; do
      [[ -f "${t_cmd}" && -x "${t_cmd}" ]] || continue
      t_name="${t_cmd##*/}"
      [[ "${t_name}" == "skopeo" ]] && continue
      [[ -e "${T_MINIMAL}/${t_name}" ]] && continue
      ln -s "${t_cmd}" "${T_MINIMAL}/${t_name}" 2>/dev/null || true
    done
  done
  if PATH="${T_MINIMAL}" env bash -c 'exit 0' >/dev/null 2>&1; then
    T_MINIMAL_OK=true
  fi
fi
rm -f "${T_MINIMAL}/.symprobe"
trap 'rm -rf "${T_MINIMAL}"' EXIT

setup_host() {
  local tmp="$1"
  T_COMPOSE_DIR="${tmp}/code"
  T_CONFIG_DIR="${tmp}/config"
  T_STATE_DIR="${tmp}/state"
  T_FAKE_BIN="${tmp}/bin"
  T_DOCKER_LOG="${tmp}/docker-invocations.log"
  T_TOKEN="${tmp}/ghcr-token"
  T_LOCK="${tmp}/deploy.lock"

  mkdir -p "${T_COMPOSE_DIR}" "${T_CONFIG_DIR}" "${T_STATE_DIR}" "${T_FAKE_BIN}"
  echo "# dummy compose file — never parsed; the units are the deployment" \
    >"${T_COMPOSE_DIR}/docker-compose.yml"
  seed_units "${tmp}"
  printf 'BASETOOL_KEYSTORE_HOST_PATH=%s/keystore.p12\n' "${tmp}" >"${T_CONFIG_DIR}/basetool.env"
  : >"${tmp}/keystore.p12"
  echo "fake-token" >"${T_TOKEN}"
  : >"${T_DOCKER_LOG}"

  printf '#!/usr/bin/env bash\nexit 0\n' >"${T_FAKE_BIN}/flock"
  chmod +x "${T_FAKE_BIN}/flock"

  cat >"${T_FAKE_BIN}/podman" <<'FAKE'
#!/usr/bin/env bash
set -euo pipefail
printf 'podman %s\n' "$*" >> "${FAKE_DOCKER_LOG}"
printf 'podman-cwd %s\n' "${PWD}" >> "${FAKE_DOCKER_LOG}"

lookup() { local var="$1_$2"; printf '%s' "${!var:-}"; }

case "${1:-}" in
  login) cat > /dev/null; exit 0 ;;
  ps)
    svc=""
    for a in "$@"; do
      case "$a" in
        label=PODMAN_SYSTEMD_UNIT=*) svc="${a#label=PODMAN_SYSTEMD_UNIT=}"; svc="${svc%.service}" ;;
      esac
    done
    if [[ -n "${svc}" ]]; then
      val="$(lookup FAKE_PS "${svc}")"
      if [[ -n "${val}" ]]; then printf '%s\n' "${val}"; fi
    else
      if [[ -n "${FAKE_EDGE_PS:-}" ]]; then printf '%s\n' "${FAKE_EDGE_PS}"; fi
      if [[ -n "${FAKE_MON_PS:-}" ]]; then printf '%s\n' "${FAKE_MON_PS}"; fi
    fi
    exit 0
    ;;
  exec)
    if [[ "$*" == *reload.sh* ]]; then
      if [[ "${FAKE_EDGE_RELOAD_RC:-0}" != 0 ]]; then echo "nginx: [emerg] fake refusal" >&2; fi
      exit "${FAKE_EDGE_RELOAD_RC:-0}"
    fi
    if [[ -n "${FAKE_EDGE_CERT_LINES:-}" ]]; then printf '%s\n' "${FAKE_EDGE_CERT_LINES}"; fi
    exit "${FAKE_EDGE_EXEC_RC:-0}"
    ;;
  inspect)
    cid="${!#}"
    case "$*" in
      *RepoDigests*) printf '%s\n' "$(lookup FAKE_REPODIGESTS "${cid#img-cid-}")" ;;
      *.Image*)      printf 'img-%s\n' "${cid}" ;;
      *)             val="$(lookup FAKE_STATE "${cid#cid-}")"; printf '%s\n' "${val:-running/healthy}" ;;
    esac
    exit 0
    ;;
  image)
    case "${2:-}" in
      list) [[ -z "${FAKE_IMAGE_LIST:-}" ]] || printf '%s\n' "${FAKE_IMAGE_LIST}"; exit 0 ;;
      untag) exit 0 ;;
    esac
    img="${!#}"
    printf '%s\n' "$(lookup FAKE_REPODIGESTS "${img#img-cid-}")"
    exit 0
    ;;
  create) echo "created-cid"; exit 0 ;;
  cp)
    if [[ -n "${FAKE_KCSPI_JAR:-}" && "${2:-}" == *:/providers/keycloak-spi.jar && "${3:-}" == "-" ]]; then
      jar_dir="$(mktemp -d)"
      printf '%s\n' "${FAKE_KCSPI_JAR}" > "${jar_dir}/keycloak-spi.jar"
      tar -cf - -C "${jar_dir}" keycloak-spi.jar 2>/dev/null
      rm -rf "${jar_dir}"
      exit 0
    fi
    if [[ -n "${FAKE_CONFIG_BUNDLE:-}" && "${3:-}" == "-" ]]; then
      tar -cf - -C "${FAKE_CONFIG_BUNDLE}" . 2>/dev/null
    fi
    exit 0
    ;;
  rm) exit 0 ;;
  pull)
    ref=""
    for a in "$@"; do
      case "$a" in
        pull | --quiet | -q) ;;
        *) ref="$a" ;;
      esac
    done
    case "${ref}" in
      */*@sha256:*) ;;
      *)
        echo "Error: invalid reference \"${ref}\": a bare name is not a pullable image reference" >&2
        exit 125
        ;;
    esac
    exit "${FAKE_PULL_RC:-0}"
    ;;
  *)      exit 0 ;;
esac
FAKE
  chmod +x "${T_FAKE_BIN}/podman"

  cat >"${T_FAKE_BIN}/skopeo" <<'FAKE'
#!/usr/bin/env bash
set -euo pipefail
printf 'skopeo %s\n' "$*" >> "${FAKE_DOCKER_LOG}"
[[ "${1:-}" == "login" ]] && exit 0
if [[ "$*" == *--config* ]]; then
  case "$*" in
    *basetool-backend@*)      r="${FAKE_REV_BACKEND:-rev-one}" ;;
    *basetool-frontend@*)     r="${FAKE_REV_FRONTEND:-rev-one}" ;;
    *basetool-ingest@*)       r="${FAKE_REV_INGEST:-rev-one}" ;;
    *basetool-config@*)       r="${FAKE_REV_CONFIG:-rev-one}" ;;
    *basetool-keycloak-spi@*) r="${FAKE_REV_KCSPI:-rev-one}" ;;
    *basetool-keycloak@*)     r="${FAKE_REV_KEYCLOAK:-rev-one}" ;;
    *) exit 1 ;;
  esac
  line=""
  if [[ "$*" == *basetool-keycloak@* ]]; then
    for pair in ${FAKE_KC_LINES:-}; do
      [[ "$*" == *"@${pair%%=*}"* ]] && line="${pair#*=}"
    done
  fi
  labels=""
  [[ "${r}" == "none" ]] || labels="\"org.opencontainers.image.revision\":\"${r}\""
  [[ -z "${line}" ]] || labels="${labels}${labels:+,}\"de.greluc.krt.profit.basetool.keycloak.line\":\"${line}\""
  printf '{"config":{"Labels":{%s}}}\n' "${labels}"
  exit 0
fi
case "$*" in
  *basetool-backend:*)      d="${FAKE_REMOTE_BACKEND}" ;;
  *basetool-frontend:*)     d="${FAKE_REMOTE_FRONTEND}" ;;
  *basetool-ingest:*)       d="${FAKE_REMOTE_INGEST}" ;;
  *basetool-config:*)       d="${FAKE_REMOTE_CONFIG}" ;;
  *basetool-keycloak-spi:*) d="${FAKE_REMOTE_KCSPI}" ;;
  *basetool-keycloak:*)     d="${FAKE_REMOTE_KEYCLOAK:-}"; [[ -n "${d}" ]] || exit 1 ;;
  *) exit 1 ;;
esac
printf '{"Digest":"%s"}\n' "$d"
FAKE
  chmod +x "${T_FAKE_BIN}/skopeo"

  cat >"${T_FAKE_BIN}/systemctl" <<'FAKE'
#!/usr/bin/env bash
set -euo pipefail
printf 'systemctl %s\n' "$*" >> "${FAKE_DOCKER_LOG}"
listed() { [[ " ${1} " == *" ${2} "* ]]; }
case "$*" in
  *daemon-reload*) exit 0 ;;
  *is-active*)
    for a in "$@"; do
      case "$a" in
        *.service)
          if listed "${FAKE_STOP_FAIL_UNITS:-}" "${a%.service}"; then echo active; exit 0; fi
          if listed "${FAKE_NOT_LOADED_UNITS:-}" "${a%.service}"; then echo inactive; exit 3; fi
          ;;
      esac
    done
    exit 0
    ;;
  *is-failed*)
    for a in "$@"; do
      case "$a" in
        *.service) if listed "${FAKE_FAILED_UNITS:-}" "${a%.service}"; then exit 0; fi ;;
      esac
    done
    exit 1
    ;;
  *start*|*restart*|*stop*)
    fake_verb=""
    for a in "$@"; do
      case "$a" in
        start | restart | stop) fake_verb="$a" ;;
        *.service)
          u="${a%.service}"
          if [[ "${fake_verb}" == "stop" ]] && listed "${FAKE_STOP_FAIL_UNITS:-}" "${u}"; then
            echo "Job for ${u}.service canceled." >&2
            exit 1
          fi
          if [[ "${fake_verb}" == "stop" ]] && listed "${FAKE_NOT_LOADED_UNITS:-}" "${u}"; then
            echo "Failed to stop ${u}.service: Unit ${u}.service not loaded." >&2
            exit 5
          fi
          if [[ "${fake_verb}" != "stop" && "${FAKE_REQUIRE_UNIT_FILES:-}" == "true" && ! -f "${RT_UNIT_DIR:-}/${u}.container" ]]; then
            echo "Failed to start ${u}.service: Unit ${u}.service not found." >&2
            exit 5
          fi
          if [[ "${fake_verb}" != "stop" ]] && listed "${FAKE_START_FAIL_UNITS:-}" "${u}"; then
            echo "Job for ${u}.service failed because the control process exited with error code." >&2
            exit 1
          fi
          ;;
      esac
    done
    if [[ -n "${FAKE_UNIT_DOWN_FILE:-}" ]]; then
      down="${FAKE_UNIT_DOWN_FILE}" pending="${FAKE_UNIT_DOWN_FILE}.pending" starts="${FAKE_UNIT_DOWN_FILE}.starts"
      live_jar="${BASETOOL_COMPOSE_DIR:-}/keycloak/providers/keycloak-spi.jar"
      touch "${down}" "${pending}" "${starts}"
      verb="" units=()
      for a in "$@"; do
        case "$a" in
          start | restart | stop) verb="$a" ;;
          *.service) units+=("${a%.service}") ;;
        esac
      done
      is_down() { grep -qx "$1" "${down}"; }
      mark_down() { is_down "$1" || echo "$1" >> "${down}"; }
      mark_up() { grep -vx "$1" "${down}" > "${down}.next" || true; mv "${down}.next" "${down}"; }
      is_stuck_itself() {
        [[ " ${FAKE_STUCK_UNITS:-} " == *" $1 "* ]] || return 1
        if [[ -n "${FAKE_STUCK_WITH_JAR:-}" && "$(head -n 1 "${live_jar}" 2>/dev/null)" == "${FAKE_STUCK_WITH_JAR}" ]]; then
          return 0
        fi
        [[ "${FAKE_STUCK_AFTER_KEYCLOAK_RESTART:-}" == "true" && -f "${down}.keycloak-restarted" ]]
      }
      is_stuck() {
        is_stuck_itself "$1" && return 0
        local req req_var
        for req in db-keycloak db-backend redis-session redis-shared keycloak backend; do
          req_var="FAKE_REQUIRED_BY_${req//-/_}"
          if [[ " ${!req_var:-} " == *" $1 "* ]] && is_stuck_itself "${req}"; then
            return 0
          fi
        done
        return 1
      }
      container_start() {
        echo "$1" >> "${starts}"
        if [[ "$1" == "keycloak" ]]; then
          printf 'keycloak-jar-at-start %s\n' "$(head -n 1 "${live_jar}" 2>/dev/null || echo '<none>')" >> "${FAKE_DOCKER_LOG}"
        fi
        mark_up "$1"
      }
      while IFS= read -r queued; do
        [[ -n "${queued}" ]] || continue
        is_stuck "${queued}" || container_start "${queued}"
      done < "${pending}"
      : > "${pending}"
      case "${verb}" in
        stop)
          for unit in "${units[@]}"; do
            [[ "${unit}" == "keycloak" ]] && touch "${down}.keycloak-restarted"
            deps_var="FAKE_REQUIRED_BY_${unit//-/_}"
            for dep in "${unit}" ${!deps_var:-}; do mark_down "${dep}"; done
          done
          exit 0
          ;;
        restart)
          unit="${units[0]}"
          [[ "${unit}" == "keycloak" ]] && touch "${down}.keycloak-restarted"
          deps_var="FAKE_REQUIRED_BY_${unit//-/_}"
          for dep in ${!deps_var:-}; do
            if ! is_down "${dep}"; then mark_down "${dep}"; echo "${dep}" >> "${pending}"; fi
          done
          if is_stuck "${unit}"; then
            mark_down "${unit}"
            echo "Job for ${unit}.service failed because the control process exited with error code." >&2
            exit 1
          fi
          container_start "${unit}"
          ;;
        start)
          unit="${units[0]}"
          if is_stuck "${unit}"; then
            mark_down "${unit}"
            echo "Job for ${unit}.service failed because the control process exited with error code." >&2
            exit 1
          fi
          if is_down "${unit}"; then container_start "${unit}"; fi
          ;;
      esac
    fi
    [[ "$*" == *stop* ]] && exit 0
    if [[ -n "${FAKE_UNHEALTHY_DIGEST:-}" && -n "${RT_UNIT_DIR:-}" ]]; then
      unit=""
      for a in "$@"; do
        case "$a" in *.service) unit="${a%.service}" ;; esac
      done
      pin="${RT_UNIT_DIR}/${unit}.container.d/10-digest-pin.conf"
      if [[ -n "${unit}" && -f "${pin}" ]] && grep -q "${FAKE_UNHEALTHY_DIGEST}" "${pin}"; then
        echo "Job for ${unit}.service failed: start operation timed out" >&2
        exit 1
      fi
    fi
    exit "${FAKE_UP_RC:-0}"
    ;;
esac
exit 0
FAKE
  chmod +x "${T_FAKE_BIN}/systemctl"

  printf '#!/usr/bin/env bash\nexit 0\n' >"${T_FAKE_BIN}/quadlet"
  chmod +x "${T_FAKE_BIN}/quadlet"

  cat >"${T_FAKE_BIN}/cosign" <<'FAKE'
#!/usr/bin/env bash
set -euo pipefail
printf 'cosign %s\n' "$*" >> "${FAKE_DOCKER_LOG}"
if [[ -n "${FAKE_COSIGN_FAIL_TIMES:-}" ]]; then
  counter="${FAKE_DOCKER_LOG}.attempts.$(printf '%s' "${2:-ref}" | tr -c 'A-Za-z0-9' '_')"
  n=0
  [[ -f "${counter}" ]] && n="$(cat "${counter}")"
  n=$(( n + 1 ))
  printf '%s' "${n}" > "${counter}"
  if (( n <= FAKE_COSIGN_FAIL_TIMES )); then
    echo "Error: fetching signature: TRANSIENT registry error (attempt ${n})" >&2
    exit 1
  fi
fi
if [[ "${FAKE_COSIGN_RC:-0}" != "0" ]]; then
  echo "Error: no matching signatures" >&2
fi
if [[ -n "${FAKE_COSIGN_SUBJECT:-}" ]]; then
  identity_re=""
  prev=""
  for arg in "$@"; do
    if [[ "${prev}" == "--certificate-identity-regexp" ]]; then
      identity_re="${arg}"
    fi
    prev="${arg}"
  done
  if [[ -z "${identity_re}" ]] || ! [[ "${FAKE_COSIGN_SUBJECT}" =~ ${identity_re} ]]; then
    echo "Error: none of the expected identities matched what was in the certificate, got subjects [${FAKE_COSIGN_SUBJECT}]" >&2
    exit 1
  fi
fi
want_sha=""
prev=""
for arg in "$@"; do
  if [[ "${prev}" == "--certificate-github-workflow-sha" ]]; then
    want_sha="${arg}"
  fi
  prev="${arg}"
done
if [[ -n "${want_sha}" ]]; then
  case "${2:-}" in
    *basetool-backend@*)      signers="${FAKE_REV_BACKEND:-rev-one} ${FAKE_SIGNED_BY_BACKEND:-}" ;;
    *basetool-frontend@*)     signers="${FAKE_REV_FRONTEND:-rev-one} ${FAKE_SIGNED_BY_FRONTEND:-}" ;;
    *basetool-ingest@*)       signers="${FAKE_REV_INGEST:-rev-one} ${FAKE_SIGNED_BY_INGEST:-}" ;;
    *basetool-config@*)       signers="${FAKE_REV_CONFIG:-rev-one} ${FAKE_SIGNED_BY_CONFIG:-}" ;;
    *basetool-keycloak-spi@*) signers="${FAKE_REV_KCSPI:-rev-one} ${FAKE_SIGNED_BY_KCSPI:-}" ;;
    *basetool-keycloak@*)     signers="${FAKE_REV_KEYCLOAK:-rev-one} ${FAKE_SIGNED_BY_KEYCLOAK:-}" ;;
    *)                        signers="" ;;
  esac
  if [[ " ${signers} " != *" ${want_sha} "* ]]; then
    echo "Error: no matching signatures: expected GitHub Workflow SHA not found in certificate" >&2
    exit 1
  fi
fi
exit "${FAKE_COSIGN_RC:-0}"
FAKE
  chmod +x "${T_FAKE_BIN}/cosign"

  if ! install -d -m 0700 "${tmp}/.permprobe" 2>/dev/null; then
    cat >"${T_FAKE_BIN}/install" <<'SHIM'
#!/usr/bin/env bash
set -euo pipefail
args=()
skip=false
for a in "$@"; do
  if [[ "${skip}" == "true" ]]; then
    skip=false
    continue
  fi
  case "$a" in
    -m) skip=true ;;
    *) args+=("$a") ;;
  esac
done
exec /usr/bin/install "${args[@]}"
SHIM
    chmod +x "${T_FAKE_BIN}/install"
  fi
  rm -rf "${tmp}/.permprobe"
}

STACK_UNITS=(db-backend db-keycloak redis keycloak edge backend ingest frontend acme)

write_stack_units() {
  local dir="$1" keystore_dir="${2:-}" svc
  for svc in "${STACK_UNITS[@]}"; do
    printf '[Container]\nContainerName=%s\nImage=placeholder\n' "${svc}" >"${dir}/${svc}.container"
  done
  if [[ -n "${keystore_dir}" ]]; then
    printf 'Volume=%s/keystore.p12:/run/secrets/keystore.p12:ro\n' "${keystore_dir}" >>"${dir}/backend.container"
  fi
}

seed_units() {
  T_UNIT_DIR="${1}/units"
  mkdir -p "${T_UNIT_DIR}"
  write_stack_units "${T_UNIT_DIR}" "$1"
}

seed_monitoring_units() {
  local svc
  for svc in prometheus loki blackbox-exporter; do
    printf '[Container]\nContainerName=%s\nImage=placeholder\n' "${svc}" >"${T_UNIT_DIR}/${svc}.container"
  done
}

APPLIED="systemctl --user start db-backend.service"

assert_no_apply() {
  local desc="$1"
  if ! grep -qE 'systemctl (--user )?(start|restart) ' "${T_DOCKER_LOG}"; then
    record 1 "$desc"
  else
    record 0 "$desc (a unit was started or restarted)"
  fi
}

assert_before() {
  local first="$1" second="$2" desc="$3" a b
  a="$(grep -nF -- "${first}" "${T_DOCKER_LOG}" | tail -n 1 | cut -d: -f1 || true)"
  b="$(grep -nF -- "${second}" "${T_DOCKER_LOG}" | head -n 1 | cut -d: -f1 || true)"
  if [[ -n "${a}" && -n "${b}" ]] && ((a < b)); then
    record 1 "${desc}"
  else
    record 0 "${desc} (last '${first}' at line ${a:-none}, first '${second}' at line ${b:-none})"
  fi
}

assert_restart_window_metric() {
  local want="$1" desc="$2" got=no f="${T_STATE_DIR}/textfile/deploy-restart-window.prom"
  if grep -qE '^basetool_deploy_last_restart_window_seconds [0-9]+$' "${f}" 2>/dev/null \
    && grep -qE '^basetool_deploy_last_restart_window_timestamp [1-9][0-9]*$' "${f}" 2>/dev/null; then
    got=yes
  fi
  if [[ "${got}" == "${want}" ]]; then
    record 1 "${desc}"
  else
    record 0 "${desc} (restart-window metric written: ${got}, expected ${want})"
  fi
}

assert_no_monitoring_recreate() {
  local desc="$1"
  if ! grep -qE 'restart (prometheus|blackbox-exporter|alloy)\.service' "${T_DOCKER_LOG}"; then
    record 1 "$desc"
  else
    record 0 "$desc (a monitoring component was recreated)"
  fi
}

write_marker() {
  echo "$1" >"${T_STATE_DIR}/last-deployed.digests"
}

run_deploy() {
  local -a script_args=() extra_env=()
  local seen_sep=false arg rc=0
  for arg in "$@"; do
    if [[ "${arg}" == "--" ]]; then
      seen_sep=true
      continue
    fi
    if [[ "${seen_sep}" == "true" ]]; then
      extra_env+=("${arg}")
    else
      script_args+=("${arg}")
    fi
  done
  local run_path="${T_FAKE_BIN}:${PATH}"
  if [[ "${RUN_DEPLOY_MINIMAL_PATH:-0}" == "1" ]]; then
    run_path="${T_FAKE_BIN}:${T_MINIMAL}"
  fi
  LAST_OUTPUT="$(
    env \
      PATH="${run_path}" \
      BASETOOL_COMPOSE_DIR="${T_COMPOSE_DIR}" \
      BASETOOL_CONFIG_DIR="${T_CONFIG_DIR}" \
      BASETOOL_STATE_DIR="${T_STATE_DIR}" \
      BASETOOL_MONITORING_TEXTFILE_DIR="${T_STATE_DIR}/textfile" \
      BASETOOL_LOCKFILE="${T_LOCK}" \
      BASETOOL_GHCR_TOKEN_FILE="${T_TOKEN}" \
      FAKE_DOCKER_LOG="${T_DOCKER_LOG}" \
      FAKE_REMOTE_BACKEND="${DIG_BACKEND}" \
      FAKE_REMOTE_FRONTEND="${DIG_FRONTEND}" \
      FAKE_REMOTE_INGEST="${DIG_INGEST}" \
      FAKE_REMOTE_CONFIG="${DIG_CONFIG}" \
      FAKE_REMOTE_KCSPI="${DIG_KCSPI}" \
      RT_BACKEND=podman \
      BASETOOL_QUADLET_BIN="${T_FAKE_BIN}/quadlet" \
      RT_UNIT_DIR="${T_UNIT_DIR}" \
      "${extra_env[@]}" \
      bash "${DEPLOY}" "${script_args[@]}" 2>&1
  )" || rc=$?
  return "${rc}"
}

converged_env() {
  printf '%s\n' \
    "FAKE_PS_backend=cid-backend" \
    "FAKE_PS_frontend=cid-frontend" \
    "FAKE_PS_ingest=cid-ingest" \
    "FAKE_REPODIGESTS_backend=${REPO_BACKEND}" \
    "FAKE_REPODIGESTS_frontend=${REPO_FRONTEND}" \
    "FAKE_REPODIGESTS_ingest=${REPO_INGEST}"
}

record() {
  local ok="$1" desc="$2"
  tests_run=$((tests_run + 1))
  if [[ "$ok" -eq 1 ]]; then
    echo "  ok   - ${desc}"
  else
    tests_failed=$((tests_failed + 1))
    echo "  FAIL - ${desc}"
    echo "----- deploy.sh output -----"
    echo "${LAST_OUTPUT}"
    echo "----- recorded invocations -----"
    cat "${T_DOCKER_LOG}" 2>/dev/null || true
    echo "-------------------------------"
  fi
}

assert_exit() {
  local expected="$1" actual="$2" desc="$3"
  if [[ "$actual" -eq "$expected" ]]; then
    record 1 "${desc} (exit ${expected})"
  else
    record 0 "${desc} (expected exit ${expected}, got ${actual})"
  fi
}

assert_contains() {
  local needle="$1" desc="$2"
  if [[ "$LAST_OUTPUT" == *"$needle"* ]]; then
    record 1 "$desc"
  else
    record 0 "$desc (output missing: '${needle}')"
  fi
}

assert_excludes() {
  local needle="$1" desc="$2"
  if [[ "$LAST_OUTPUT" != *"$needle"* ]]; then
    record 1 "$desc"
  else
    record 0 "$desc (output unexpectedly contained: '${needle}')"
  fi
}

assert_docker() {
  local needle="$1" desc="$2"
  if grep -qF -- "$needle" "${T_DOCKER_LOG}"; then
    record 1 "$desc"
  else
    record 0 "$desc (no docker invocation matching: '${needle}')"
  fi
}

assert_no_docker() {
  local needle="$1" desc="$2"
  if ! grep -qF -- "$needle" "${T_DOCKER_LOG}"; then
    record 1 "$desc"
  else
    record 0 "$desc (unexpected docker invocation matching: '${needle}')"
  fi
}

scenario_converged_noop() {
  echo "Scenario: marker matches, stack converged (must fast-exit)"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" || rc=$?
  assert_exit 0 "$rc" "converged stack exits 0"
  assert_contains "no change" "the no-op is reported"
  assert_contains "(running stack verified)" "the fast exit states the stack was verified"
  assert_no_docker "podman pull" "nothing is pulled"
  assert_no_apply "nothing is restarted"
  assert_no_docker "cosign verify" "no signature verification on the steady-state no-op"
  assert_restart_window_metric no "the no-op opens no restart window, so none is exported"
  rm -rf "${tmp}"
}

scenario_stale_image_drift() {
  echo "Scenario: marker matches, backend runs an outdated image (must re-apply)"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" \
    "FAKE_REPODIGESTS_backend=ghcr.io/krt-profit/basetool-backend@sha256:backend-stale" || rc=$?
  assert_exit 0 "$rc" "drift re-apply succeeds"
  assert_contains "drift: backend: running image" "the stale backend image is reported as drift"
  assert_contains "re-applying" "the run falls through to a re-apply"
  assert_contains "deploy successful" "the re-apply completes"
  assert_docker "${APPLIED}" "the stack is re-applied through its units"
  if [[ ! -f "${T_STATE_DIR}/failed.digests" ]]; then
    record 1 "no failure is recorded for a successful re-apply"
  else
    record 0 "no failure is recorded for a successful re-apply (failed.digests exists)"
  fi
  rm -rf "${tmp}"
}

scenario_unhealthy_drift() {
  echo "Scenario: marker matches, backend unhealthy at target image (targeted restart, no rollback)"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "FAKE_STATE_backend=restarting/unhealthy" || rc=$?
  assert_exit 0 "$rc" "a resolved targeted restart exits 0"
  assert_contains "drift: backend: container state restarting/unhealthy" \
    "the unhealthy state is reported as drift"
  assert_contains "targeted restart (not a release rollback)" \
    "the run takes the runtime-health path, not a release rollback"
  assert_docker "systemctl --user stop backend.service" "only the affected service is recreated (stopped...)"
  assert_docker "systemctl --user start backend.service" "...and started again"
  assert_no_docker "systemctl --user restart" "...and nothing is restarted"
  assert_contains "health drift resolved" "the targeted restart is reported resolved"
  assert_excludes "re-applying" "the full re-apply path is NOT taken for a health-only drift"
  assert_excludes "rolling back" "no release rollback happens"
  assert_no_docker "cosign verify" "a targeted restart does not re-verify signatures"
  assert_no_docker "podman pull" "a targeted restart does not re-pull images"
  if [[ ! -f "${T_STATE_DIR}/textfile/deploy.prom" ]] \
    || ! grep -q 'basetool_deploy_last_rollback_timestamp [1-9]' \
      "${T_STATE_DIR}/textfile/deploy.prom" 2>/dev/null; then
    record 1 "no false DeployRolledBack metric is written for a runtime-health blip"
  else
    record 0 "no false DeployRolledBack metric is written for a runtime-health blip"
  fi
  rm -rf "${tmp}"
}

scenario_health_drift_restart_fails() {
  echo "Scenario: unhealthy at-target backend whose targeted restart fails (health-restart signal, not a rollback)"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "FAKE_STATE_backend=restarting/unhealthy" "FAKE_UP_RC=1" || rc=$?
  assert_exit 1 "$rc" "a failed targeted restart exits non-zero"
  assert_contains "did NOT restore health (attempt #1)" "the failed restart is recorded"
  assert_excludes "rolling back" "a runtime-health fault is never a release rollback"
  assert_excludes "deploy successful" "it is not reported as a successful deploy"
  if grep -q 'basetool_deploy_last_health_restart_failed_timestamp [1-9]' \
    "${T_STATE_DIR}/textfile/deploy-health.prom" 2>/dev/null; then
    record 1 "the health-restart-failed gauge is written"
  else
    record 0 "the health-restart-failed gauge is written"
  fi
  if [[ ! -f "${T_STATE_DIR}/textfile/deploy.prom" ]] \
    || ! grep -q 'basetool_deploy_last_rollback_timestamp [1-9]' \
      "${T_STATE_DIR}/textfile/deploy.prom" 2>/dev/null; then
    record 1 "no DeployRolledBack metric is written for a runtime-health fault"
  else
    record 0 "no DeployRolledBack metric is written for a runtime-health fault"
  fi
  if grep -qF "${MARKER} 1 " "${T_STATE_DIR}/health-restart.digests" 2>/dev/null; then
    record 1 "health-restart.digests records the target with count 1"
  else
    record 0 "health-restart.digests records the target with count 1"
  fi
  rm -rf "${tmp}"
}

scenario_health_drift_respects_backoff() {
  echo "Scenario: unhealthy at-target backend, targeted restart in backoff window (must skip)"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "${MARKER}"
  printf '%s 1 %d\n' "${MARKER}" "$(date +%s)" >"${T_STATE_DIR}/health-restart.digests"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "FAKE_STATE_backend=restarting/unhealthy" || rc=$?
  assert_exit 1 "$rc" "a backed-off health-drift tick exits non-zero"
  assert_contains "in backoff" "the targeted restart is throttled by its backoff"
  assert_no_apply "nothing is restarted during the health-restart backoff window"
  rm -rf "${tmp}"
}

scenario_mixed_drift_is_structural() {
  echo "Scenario: health drift on one service + structural drift on another → full re-apply"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" \
    "FAKE_STATE_backend=restarting/unhealthy" \
    "FAKE_REPODIGESTS_ingest=ghcr.io/krt-profit/basetool-ingest@sha256:ingest-stale" || rc=$?
  assert_exit 0 "$rc" "the mixed-drift re-apply succeeds"
  assert_contains "re-applying" "a structural divergence forces the full re-apply path"
  assert_contains "deploy successful" "the re-apply completes"
  assert_docker "cosign verify" "the full re-apply verifies signatures"
  assert_excludes "targeted restart (not a release rollback)" \
    "the targeted-restart path is not taken when any drift is structural"
  rm -rf "${tmp}"
}

scenario_missing_container_drift() {
  echo "Scenario: marker matches, ingest container missing (must re-apply)"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "FAKE_PS_ingest=" || rc=$?
  assert_exit 0 "$rc" "half-down-stack re-apply succeeds"
  assert_contains "drift: ingest: no container" "the missing container is reported as drift"
  assert_excludes "drift: backend" "the healthy backend is not flagged"
  assert_docker "${APPLIED}" "the stack is re-applied"
  rm -rf "${tmp}"
}

scenario_new_promotion() {
  echo "Scenario: marker differs — normal promotion deploy (no drift lines)"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "sha256:backend-old|${DIG_FRONTEND}|${DIG_INGEST}|${DIG_CONFIG}|${DIG_KCSPI}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" || rc=$?
  assert_exit 0 "$rc" "promotion deploy succeeds"
  assert_excludes "drift:" "no drift lines on the normal promotion path"
  assert_contains "deploy successful" "the promotion is applied"
  assert_docker "${APPLIED}" "the stack is applied"
  rm -rf "${tmp}"
}

scenario_check_only_drift() {
  echo "Scenario: --check-only over a drifted stack (must not apply)"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)
  run_deploy --check-only -- "${fake[@]}" "FAKE_PS_backend=" || rc=$?
  assert_exit 0 "$rc" "check-only exits 0"
  assert_contains "check-only: would re-apply" "check-only reports the pending drift re-apply"
  assert_docker "cosign verify" "check-only runs the signature preflight"
  assert_contains "all signatures verified OK" "check-only reports the signatures verified"
  assert_no_docker "podman pull" "check-only pulls nothing"
  assert_no_apply "check-only restarts nothing"
  rm -rf "${tmp}"
}

scenario_drift_respects_backoff() {
  echo "Scenario: drifted stack, target in backoff window (must skip)"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "${MARKER}"
  printf '%s 1 %d\n' "${MARKER}" "$(date +%s)" >"${T_STATE_DIR}/reapply-failed.digests"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "FAKE_PS_backend=" || rc=$?
  assert_exit 0 "$rc" "backed-off drift tick exits 0"
  assert_contains "drift: backend: no container" "the drift is still reported"
  assert_contains "in backoff window" "the re-apply is throttled by the backoff"
  assert_no_apply "nothing is restarted during the backoff window"
  rm -rf "${tmp}"
}

scenario_drift_reapply_fails() {
  echo "Scenario: drift re-apply fails health gate (must record failure)"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "${MARKER}"
  echo "services: {}" >"${T_STATE_DIR}/current-digest-pin.yml"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "FAKE_PS_backend=" "FAKE_UP_RC=1" || rc=$?
  assert_exit 1 "$rc" "a failed drift re-apply exits non-zero"
  assert_contains "health check failed" "the health-gate failure is reported"
  assert_contains "recorded re-apply failure #1" "the failure feeds the backoff"
  if grep -qF "${MARKER} 1 " "${T_STATE_DIR}/reapply-failed.digests" 2>/dev/null; then
    record 1 "reapply-failed.digests records the target marker with count 1"
  else
    record 0 "reapply-failed.digests records the target marker with count 1"
  fi
  if [[ ! -f "${T_STATE_DIR}/failed.digests" ]]; then
    record 1 "failed.digests, the release backoff, is not written by a re-apply"
  else
    record 0 "failed.digests, the release backoff, is not written by a re-apply ($(cat "${T_STATE_DIR}/failed.digests"))"
  fi
  rm -rf "${tmp}"
}

scenario_starting_grace() {
  echo "Scenario: container inside healthcheck start period (fast-exit; stale image still drifts)"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "FAKE_STATE_backend=running/starting" || rc=$?
  assert_exit 0 "$rc" "start-period container counts as converged"
  assert_contains "(running stack verified)" "the tick fast-exits during the start window"
  assert_no_apply "no re-apply races the start-up"
  rm -rf "${tmp}"

  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "${MARKER}"
  rc=0
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "FAKE_STATE_backend=running/starting" \
    "FAKE_REPODIGESTS_backend=ghcr.io/krt-profit/basetool-backend@sha256:backend-stale" || rc=$?
  assert_exit 0 "$rc" "stale image in start period still re-applies"
  assert_contains "drift: backend: running image" "the stale image is reported despite the start period"
  assert_docker "${APPLIED}" "the stack is re-applied"
  rm -rf "${tmp}"
}

scenario_monitoring_config_reload() {
  echo "Scenario: config change touches only prometheus/ → recreate prometheus, not alloy/blackbox"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  seed_monitoring_units
  mkdir -p "${T_COMPOSE_DIR}/monitoring/prometheus" \
    "${T_COMPOSE_DIR}/monitoring/alloy" "${T_COMPOSE_DIR}/monitoring/blackbox"
  echo "scrape_interval: 30s" >"${T_COMPOSE_DIR}/monitoring/prometheus/prometheus.yml"
  echo "same" >"${T_COMPOSE_DIR}/monitoring/alloy/config.alloy"
  echo "same" >"${T_COMPOSE_DIR}/monitoring/blackbox/blackbox.yml"
  local bundle="${tmp}/bundle"
  mkdir -p "${bundle}/monitoring/prometheus" \
    "${bundle}/monitoring/alloy" "${bundle}/monitoring/blackbox"
  echo "# dummy compose file" >"${bundle}/docker-compose.yml"
  echo "# dummy monitoring compose" >"${bundle}/docker-compose.monitoring.yml"
  echo "scrape_interval: 15s  # bumped" >"${bundle}/monitoring/prometheus/prometheus.yml"
  echo "same" >"${bundle}/monitoring/alloy/config.alloy"
  echo "same" >"${bundle}/monitoring/blackbox/blackbox.yml"
  mkdir -p "${T_STATE_DIR}/monitoring-reload"
  cp -R "${T_COMPOSE_DIR}/monitoring/prometheus" "${T_STATE_DIR}/monitoring-reload/prometheus"
  cp -R "${T_COMPOSE_DIR}/monitoring/alloy" "${T_STATE_DIR}/monitoring-reload/alloy"
  cp -R "${T_COMPOSE_DIR}/monitoring/blackbox" "${T_STATE_DIR}/monitoring-reload/blackbox-exporter"
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" \
    "BASETOOL_MONITORING_ENABLED=true" \
    "FAKE_CONFIG_BUNDLE=${bundle}" \
    "FAKE_REMOTE_CONFIG=${DIG_CONFIG_NEXT}" || rc=$?
  assert_exit 0 "$rc" "config-change deploy with a monitoring recreate succeeds"
  assert_docker "systemctl --user start loki.service" "the monitoring stack is reconciled"
  assert_docker "systemctl --user restart prometheus.service" "prometheus is recreated (its slice changed)"
  assert_no_docker "restart alloy.service" "alloy is left alone (its slice is unchanged)"
  assert_no_docker "restart blackbox-exporter.service" "blackbox is left alone (its slice is unchanged)"
  rm -rf "${tmp}"
}

scenario_monitoring_reload_no_drift() {
  echo "Scenario: monitoring enabled, config already converged → reconcile but no recreate"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  seed_monitoring_units
  mkdir -p "${T_COMPOSE_DIR}/monitoring/prometheus" \
    "${T_COMPOSE_DIR}/monitoring/alloy" "${T_COMPOSE_DIR}/monitoring/blackbox"
  echo "scrape_interval: 30s" >"${T_COMPOSE_DIR}/monitoring/prometheus/prometheus.yml"
  echo "same" >"${T_COMPOSE_DIR}/monitoring/alloy/config.alloy"
  echo "same" >"${T_COMPOSE_DIR}/monitoring/blackbox/blackbox.yml"
  mkdir -p "${T_STATE_DIR}/monitoring-reload"
  cp -R "${T_COMPOSE_DIR}/monitoring/prometheus" "${T_STATE_DIR}/monitoring-reload/prometheus"
  cp -R "${T_COMPOSE_DIR}/monitoring/alloy" "${T_STATE_DIR}/monitoring-reload/alloy"
  cp -R "${T_COMPOSE_DIR}/monitoring/blackbox" "${T_STATE_DIR}/monitoring-reload/blackbox-exporter"
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" \
    "BASETOOL_MONITORING_ENABLED=true" \
    "FAKE_REPODIGESTS_backend=ghcr.io/krt-profit/basetool-backend@sha256:backend-stale" || rc=$?
  assert_exit 0 "$rc" "monitoring-enabled deploy over a converged config succeeds"
  assert_docker "systemctl --user start loki.service" "the monitoring stack is still reconciled"
  assert_no_monitoring_recreate "no service is recreated when on-disk matches the applied snapshot"
  if grep -q '^basetool_monitoring_reconcile_disabled{component="deploy"} 0' \
    "${T_STATE_DIR}/textfile/monitoring-reconcile.prom" 2>/dev/null; then
    record 1 "the reconcile-disabled gauge is 0 when the reconcile is enabled and runs"
  else
    record 0 "the reconcile-disabled gauge is 0 when the reconcile is enabled and runs"
  fi
  rm -rf "${tmp}"
}

scenario_monitoring_stamps_the_alertmanager_template() {
  echo "Scenario: monitoring enabled → the deployed Alertmanager template's sha256 is exported for AlertmanagerConfigNotRendered"
  local tmp rc=0 want metric="" prom
  tmp="$(mktmp)"
  setup_host "${tmp}"
  seed_monitoring_units
  mkdir -p "${T_COMPOSE_DIR}/monitoring/alertmanager"
  printf 'route:\n  group_by: [alertname]\n' >"${T_COMPOSE_DIR}/monitoring/alertmanager/alertmanager.yml.tmpl"
  want="$(sha256sum <"${T_COMPOSE_DIR}/monitoring/alertmanager/alertmanager.yml.tmpl" | cut -d' ' -f1)"
  prom="${T_STATE_DIR}/textfile/alertmanager-template.prom"
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "BASETOOL_MONITORING_ENABLED=true" || rc=$?
  assert_exit 0 "$rc" "the converged tick with a template on disk exits 0"
  metric="$(grep '^basetool_alertmanager_template_info{' "${prom}" 2>/dev/null || true)"
  if [[ "${metric}" == "basetool_alertmanager_template_info{template_sha256=\"${want}\"} 1" ]]; then
    record 1 "the template's sha256 is exported as basetool_alertmanager_template_info"
  else
    record 0 "the template's sha256 is exported as basetool_alertmanager_template_info (got: ${metric:-nothing})"
  fi
  rm -f "${prom}" "${T_COMPOSE_DIR}/monitoring/alertmanager/alertmanager.yml.tmpl"
  rc=0
  run_deploy -- "${fake[@]}" "BASETOOL_MONITORING_ENABLED=true" || rc=$?
  assert_exit 0 "$rc" "the converged tick without a template exits 0"
  if [[ -e "${prom}" ]]; then
    record 0 "no template on disk exports no hash"
  else
    record 1 "no template on disk exports no hash"
  fi
  rm -rf "${tmp}"
}

scenario_monitoring_reload_self_heals_on_noop() {
  echo "Scenario: converged no-op but Prometheus config drifted → self-healing recreate on the fast exit"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  seed_monitoring_units
  mkdir -p "${T_COMPOSE_DIR}/monitoring/prometheus" \
    "${T_COMPOSE_DIR}/monitoring/alloy" "${T_COMPOSE_DIR}/monitoring/blackbox"
  echo "  - targets: [ingest:11272]" >"${T_COMPOSE_DIR}/monitoring/prometheus/prometheus.yml"
  echo "same" >"${T_COMPOSE_DIR}/monitoring/alloy/config.alloy"
  echo "same" >"${T_COMPOSE_DIR}/monitoring/blackbox/blackbox.yml"
  mkdir -p "${T_STATE_DIR}/monitoring-reload/prometheus"
  echo "  - targets: [ingest:11262]" \
    >"${T_STATE_DIR}/monitoring-reload/prometheus/prometheus.yml"
  cp -R "${T_COMPOSE_DIR}/monitoring/alloy" "${T_STATE_DIR}/monitoring-reload/alloy"
  cp -R "${T_COMPOSE_DIR}/monitoring/blackbox" "${T_STATE_DIR}/monitoring-reload/blackbox-exporter"
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "BASETOOL_MONITORING_ENABLED=true" || rc=$?
  assert_exit 0 "$rc" "the self-healing no-op tick exits 0"
  assert_contains "no change" "it is still the idempotence no-op for the app stack"
  assert_no_docker "podman pull" "the app stack is not pulled on the fast exit"
  assert_no_docker "${APPLIED}" "the app stack is not re-applied on the fast exit"
  assert_docker "systemctl --user start loki.service" "the monitoring unit reconcile also runs on the fast exit"
  assert_docker "systemctl --user restart prometheus.service" "the stale Prometheus config is self-healed (recreated)"
  assert_no_docker "restart alloy.service" "alloy is already converged — left alone"
  assert_no_docker "restart blackbox-exporter.service" "blackbox is already converged — left alone"
  if grep -q '^basetool_monitoring_config_applied_timestamp{component="prometheus"} [1-9]' \
    "${T_STATE_DIR}/textfile/monitoring-config.prom" 2>/dev/null; then
    record 1 "the config-applied timestamp metric is emitted for PrometheusConfigStale"
  else
    record 0 "the config-applied timestamp metric is emitted for PrometheusConfigStale"
  fi
  rm -rf "${tmp}"
}

scenario_monitoring_tls_web_config_reload() {
  echo "Scenario: a changed monitoring/tls or alertmanager tree restarts exactly the units that mount it"
  local tmp rc=0 svc
  tmp="$(mktmp)"
  setup_host "${tmp}"
  seed_monitoring_units
  for svc in blackbox-exporter redis-session-exporter; do
    printf '[Container]\nContainerName=%s\nImage=placeholder\nVolume=/opt/basetool/monitoring/tls/web-scraped.yml:/etc/tls/web.yml:ro\n' \
      "${svc}" >"${T_UNIT_DIR}/${svc}.container"
  done
  printf '[Container]\nContainerName=alertmanager\nImage=placeholder\n' >"${T_UNIT_DIR}/alertmanager.container"
  mkdir -p "${T_COMPOSE_DIR}/monitoring/blackbox" "${T_COMPOSE_DIR}/monitoring/tls" \
    "${T_COMPOSE_DIR}/monitoring/alertmanager"
  echo "same" >"${T_COMPOSE_DIR}/monitoring/blackbox/blackbox.yml"
  echo "  client_allowed_sans: [prometheus]" >"${T_COMPOSE_DIR}/monitoring/tls/web-scraped.yml"
  echo "  client_allowed_sans: [prometheus]" >"${T_COMPOSE_DIR}/monitoring/alertmanager/web.yml"
  mkdir -p "${T_STATE_DIR}/monitoring-reload/blackbox-exporter-tls" \
    "${T_STATE_DIR}/monitoring-reload/redis-session-exporter-tls" \
    "${T_STATE_DIR}/monitoring-reload/alertmanager"
  cp -R "${T_COMPOSE_DIR}/monitoring/blackbox" "${T_STATE_DIR}/monitoring-reload/blackbox-exporter"
  for svc in blackbox-exporter redis-session-exporter; do
    echo "  client_allowed_sans: [prometheus, grafana]" \
      >"${T_STATE_DIR}/monitoring-reload/${svc}-tls/web-scraped.yml"
  done
  echo "  client_allowed_sans: [prometheus, grafana]" \
    >"${T_STATE_DIR}/monitoring-reload/alertmanager/web.yml"
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "BASETOOL_MONITORING_ENABLED=true" || rc=$?
  assert_exit 0 "$rc" "the tick with a narrowed web configuration exits 0"
  assert_docker "systemctl --user restart blackbox-exporter.service" \
    "blackbox restarts for its changed TLS web configuration"
  assert_docker "systemctl --user restart redis-session-exporter.service" \
    "the Redis exporter restarts for its changed TLS web configuration"
  assert_docker "systemctl --user restart alertmanager.service" \
    "Alertmanager restarts for its changed web configuration"
  assert_no_docker "restart loki.service" "loki mounts no monitoring/tls file and is left alone"
  assert_contains "monitoring: tls config differs from the last applied snapshot → recreating redis-session-exporter" \
    "the log names the tree and the unit"
  rc=0
  : >"${T_DOCKER_LOG}"
  run_deploy -- "${fake[@]}" "BASETOOL_MONITORING_ENABLED=true" || rc=$?
  assert_exit 0 "$rc" "the next tick exits 0"
  assert_no_docker "restart redis-session-exporter.service" "the next tick finds the snapshot current"
  assert_no_docker "restart alertmanager.service" "the next tick leaves Alertmanager alone"
  rm -rf "${tmp}"
}

scenario_monitoring_compose_def_applied_on_noop() {
  echo "Scenario: converged no-op, monitoring enabled, config converged → plain up -d still reconciles compose-def drift"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  seed_monitoring_units
  mkdir -p "${T_COMPOSE_DIR}/monitoring/prometheus" \
    "${T_COMPOSE_DIR}/monitoring/alloy" "${T_COMPOSE_DIR}/monitoring/blackbox"
  echo "scrape_interval: 30s" >"${T_COMPOSE_DIR}/monitoring/prometheus/prometheus.yml"
  echo "same" >"${T_COMPOSE_DIR}/monitoring/alloy/config.alloy"
  echo "same" >"${T_COMPOSE_DIR}/monitoring/blackbox/blackbox.yml"
  mkdir -p "${T_STATE_DIR}/monitoring-reload"
  cp -R "${T_COMPOSE_DIR}/monitoring/prometheus" "${T_STATE_DIR}/monitoring-reload/prometheus"
  cp -R "${T_COMPOSE_DIR}/monitoring/alloy" "${T_STATE_DIR}/monitoring-reload/alloy"
  cp -R "${T_COMPOSE_DIR}/monitoring/blackbox" "${T_STATE_DIR}/monitoring-reload/blackbox-exporter"
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "BASETOOL_MONITORING_ENABLED=true" || rc=$?
  assert_exit 0 "$rc" "the converged no-op tick exits 0"
  assert_contains "no change" "it is still the idempotence no-op for the app stack"
  assert_no_docker "podman pull" "the app stack is not pulled on the fast exit"
  assert_no_docker "${APPLIED}" "the app stack is not re-applied on the fast exit"
  assert_docker "systemctl --user start loki.service" "the monitoring unit reconcile runs on the converged no-op"
  assert_no_monitoring_recreate "no service is recreated when the config subtree is converged"
  rm -rf "${tmp}"
}

scenario_monitoring_reconcile_disabled_when_running() {
  echo "Scenario: monitoring stack running but BASETOOL_MONITORING_ENABLED unset → WARN + reconcile-disabled gauge=1"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  seed_monitoring_units
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "FAKE_MON_PS=prometheus" || rc=$?
  assert_exit 0 "$rc" "the gated-but-running no-op tick still exits 0"
  assert_contains "no change" "it is still the idempotence no-op"
  assert_contains "basetool-monitoring is RUNNING but BASETOOL_MONITORING_ENABLED != 'true'" \
    "the gated-off-but-running condition is logged as a loud WARN"
  assert_no_monitoring_recreate "nothing is recreated while the reconcile is gated off"
  if grep -q '^basetool_monitoring_reconcile_disabled{component="deploy"} 1' \
    "${T_STATE_DIR}/textfile/monitoring-reconcile.prom" 2>/dev/null; then
    record 1 "the reconcile-disabled gauge is 1 (MonitoringReconcileDisabled can fire)"
  else
    record 0 "the reconcile-disabled gauge is 1 (MonitoringReconcileDisabled can fire)"
  fi
  rm -rf "${tmp}"
}

scenario_monitoring_flag_read_from_env_file() {
  echo "Scenario: BASETOOL_MONITORING_ENABLED in the compose .env enables the reconcile"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "${MARKER}"
  printf 'SOME_SECRET=must-not-leak\nBASETOOL_MONITORING_ENABLED="true"\n' >>"${T_CONFIG_DIR}/basetool.env"
  seed_monitoring_units
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "FAKE_MON_PS=prometheus" || rc=$?
  assert_exit 0 "$rc" "the tick still exits 0"
  assert_excludes "basetool-monitoring is RUNNING but BASETOOL_MONITORING_ENABLED != 'true'" \
    "the gated-off WARN is gone once the flag is read from .env"
  if grep -q '^basetool_monitoring_reconcile_disabled{component="deploy"} 0' \
    "${T_STATE_DIR}/textfile/monitoring-reconcile.prom" 2>/dev/null; then
    record 1 "the reconcile-disabled gauge is 0 (reconcile is armed)"
  else
    record 0 "the reconcile-disabled gauge is 0 (reconcile is armed)"
  fi
  assert_excludes "must-not-leak" "no other .env value is pulled into the deploy environment"
  rm -rf "${tmp}"
}

scenario_signature_verified_on_apply() {
  echo "Scenario: promotion verifies signatures before applying"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "sha256:backend-old|${DIG_FRONTEND}|${DIG_INGEST}|${DIG_CONFIG}|${DIG_KCSPI}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" || rc=$?
  assert_exit 0 "$rc" "verified promotion succeeds"
  assert_contains "verifying image signatures" "the verification step runs"
  assert_docker "cosign verify" "cosign verify is invoked for the resolved digests"
  assert_contains "backend: signature OK" "the backend signature is reported OK"
  assert_docker "${APPLIED}" "the stack is applied after verification"
  rm -rf "${tmp}"
}

scenario_mixed_release_is_waited_out() {
  echo "Scenario: a target set built from different commits is waited out as a promotion in progress"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "sha256:backend-old|${DIG_FRONTEND}|${DIG_INGEST}|${DIG_CONFIG}|${DIG_KCSPI}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "FAKE_REV_FRONTEND=rev-two" || rc=$?
  assert_exit 0 "$rc" "a mixed release inside the grace does not fail the tick"
  assert_contains "is not one release yet" "the wait names the mixed set"
  assert_contains "frontend is built from rev-two and was not published by the release-images run of rev-one" \
    "the wait names the image the config's run did not publish"
  assert_no_docker "podman pull" "nothing is pulled for a mixed release"
  assert_no_apply "the stack is not recreated for a mixed release"
  if grep -q 'basetool_deploy_last_failure_timestamp [1-9]' "${T_STATE_DIR}/textfile/deploy.prom" 2>/dev/null; then
    record 0 "a promotion in progress does not stamp a deploy failure"
  else
    record 1 "a promotion in progress does not stamp a deploy failure"
  fi
  if [[ -s "${T_STATE_DIR}/mixed-release.since" ]]; then
    record 1 "the first sighting of the mixed set is recorded"
  else
    record 0 "the first sighting of the mixed set is recorded"
  fi
  if [[ -e "${T_STATE_DIR}/failed.digests" ]]; then
    record 0 "a mixed release is not recorded as a bad target, so the next tick retries without backoff"
  else
    record 1 "a mixed release is not recorded as a bad target, so the next tick retries without backoff"
  fi
  rm -rf "${tmp}"
}

scenario_mixed_release_past_grace_is_refused() {
  echo "Scenario: a mixed target set that outlasts the grace fails the deploy"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "sha256:backend-old|${DIG_FRONTEND}|${DIG_INGEST}|${DIG_CONFIG}|${DIG_KCSPI}"
  printf '%d %s\n' "$(($(date +%s) - 1000))" "${MARKER}" >"${T_STATE_DIR}/mixed-release.since"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "FAKE_REV_FRONTEND=rev-two" || rc=$?
  assert_exit 1 "$rc" "a mixed release past the grace fails the deploy"
  assert_contains "has not been one release for" "the refusal names how long the set has been mixed"
  assert_contains "frontend is built from rev-two and was not published by the release-images run of rev-one" \
    "the refusal names the image the config's run did not publish"
  assert_no_apply "the stack is not recreated for a mixed release"
  if grep -q 'basetool_deploy_last_failure_timestamp [1-9]' "${T_STATE_DIR}/textfile/deploy.prom" 2>/dev/null; then
    record 1 "an interrupted promotion stamps a deploy failure"
  else
    record 0 "an interrupted promotion stamps a deploy failure"
  fi
  if [[ -e "${T_STATE_DIR}/failed.digests" ]]; then
    record 0 "a mixed release is not recorded as a bad target, so the next tick retries without backoff"
  else
    record 1 "a mixed release is not recorded as a bad target, so the next tick retries without backoff"
  fi
  rm -rf "${tmp}"
}

check_stale_mixed_sighting_restarts_the_grace() {
  local label="$1" sighting="$2" tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "sha256:backend-old|${DIG_FRONTEND}|${DIG_INGEST}|${DIG_CONFIG}|${DIG_KCSPI}"
  printf '%s\n' "${sighting}" >"${T_STATE_DIR}/mixed-release.since"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "FAKE_REV_FRONTEND=rev-two" || rc=$?
  assert_exit 0 "$rc" "${label}: the mixed set is waited out, not refused"
  assert_contains "waiting for it to finish (0s/" "${label}: the grace starts at this sighting"
  assert_no_apply "${label}: the stack is not recreated for a mixed release"
  if grep -q 'basetool_deploy_last_failure_timestamp [1-9]' "${T_STATE_DIR}/textfile/deploy.prom" 2>/dev/null; then
    record 0 "${label}: no deploy failure is stamped"
  else
    record 1 "${label}: no deploy failure is stamped"
  fi
  if grep -qF " ${MARKER}" "${T_STATE_DIR}/mixed-release.since"; then
    record 1 "${label}: the record now names the current target set"
  else
    record 0 "${label}: the record now names the current target set"
  fi
  rm -rf "${tmp}"
}

scenario_mixed_sighting_of_another_set_restarts_the_grace() {
  echo "Scenario: a mixed sighting recorded for another target set does not count toward the grace"
  local hours_ago
  hours_ago="$(($(date +%s) - 9 * 3600))"
  check_stale_mixed_sighting_restarts_the_grace "another mixed set" \
    "${hours_ago} sha256:backend-old|${DIG_FRONTEND}|${DIG_INGEST}|sha256:config-old|${DIG_KCSPI}"
  check_stale_mixed_sighting_restarts_the_grace "a record that names no set" "${hours_ago}"
}

scenario_one_release_clears_the_mixed_sighting() {
  echo "Scenario: a target set that became one release forgets the earlier mixed sighting"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "sha256:backend-old|${DIG_FRONTEND}|${DIG_INGEST}|${DIG_CONFIG}|${DIG_KCSPI}"
  printf '%d\n' "$(($(date +%s) - 120))" >"${T_STATE_DIR}/mixed-release.since"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" || rc=$?
  assert_exit 0 "$rc" "one release deploys"
  assert_docker "${APPLIED}" "the stack is applied"
  if [[ -e "${T_STATE_DIR}/mixed-release.since" ]]; then
    record 0 "the mixed sighting is removed once the set is one release"
  else
    record 1 "the mixed sighting is removed once the set is one release"
  fi
  rm -rf "${tmp}"
}

scenario_missing_revision_label_is_refused() {
  echo "Scenario: an image without a readable revision label is refused"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "sha256:backend-old|${DIG_FRONTEND}|${DIG_INGEST}|${DIG_CONFIG}|${DIG_KCSPI}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "FAKE_REV_INGEST=none" || rc=$?
  assert_exit 1 "$rc" "an unlabelled image fails the deploy"
  assert_contains "ingest (" "the refusal names the unlabelled image"
  assert_no_apply "the stack is not recreated"
  rm -rf "${tmp}"
}

scenario_one_release_deploys() {
  echo "Scenario: images that share one revision deploy"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "sha256:backend-old|${DIG_FRONTEND}|${DIG_INGEST}|${DIG_CONFIG}|${DIG_KCSPI}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" || rc=$?
  assert_exit 0 "$rc" "one release deploys"
  assert_contains "one release of rev-one — every artifact built from it" "the gate reports one release"
  assert_no_docker "--certificate-github-workflow-sha" "images that share one revision need no run-signature lookup"
  assert_docker "${APPLIED}" "the stack is applied"
  rm -rf "${tmp}"
}

scenario_partially_rebuilt_release_deploys() {
  echo "Scenario: a release whose run re-tagged earlier builds deploys as one release"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "sha256:backend-old|${DIG_FRONTEND}|${DIG_INGEST}|${DIG_CONFIG}|${DIG_KCSPI}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" \
    "FAKE_REV_FRONTEND=rev-zero" "FAKE_SIGNED_BY_FRONTEND=rev-one" \
    "FAKE_REV_INGEST=rev-zero" "FAKE_SIGNED_BY_INGEST=rev-one" || rc=$?
  assert_exit 0 "$rc" "the partially rebuilt release deploys"
  assert_contains "one release of rev-one — frontend, ingest re-tagged by its release-images run" \
    "the gate names the re-tagged images and the release they belong to"
  if grep -F -- "--certificate-github-workflow-sha rev-one" "${T_DOCKER_LOG}" \
    | grep -F "basetool-frontend@${DIG_FRONTEND}" | grep -qF -- "--certificate-identity-regexp"; then
    record 1 "the re-tagged frontend's membership is a release-images signature of the release's run"
  else
    record 0 "the re-tagged frontend's membership is a release-images signature of the release's run"
  fi
  if grep -F -- "--certificate-github-workflow-sha" "${T_DOCKER_LOG}" | grep -qF "basetool-backend@"; then
    record 0 "an image built from the release's revision needs no run-signature lookup"
  else
    record 1 "an image built from the release's revision needs no run-signature lookup"
  fi
  assert_docker "${APPLIED}" "the stack is applied"
  if [[ -e "${T_STATE_DIR}/mixed-release.since" ]]; then
    record 0 "no mixed sighting is recorded for one release"
  else
    record 1 "no mixed sighting is recorded for one release"
  fi
  rm -rf "${tmp}"
}

scenario_stale_reused_image_is_waited_out() {
  echo "Scenario: an image the new release's run did not publish is a mixed release, even when re-tagged before"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "sha256:backend-old|${DIG_FRONTEND}|${DIG_INGEST}|${DIG_CONFIG}|${DIG_KCSPI}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" \
    "FAKE_REV_CONFIG=rev-two" "FAKE_REV_KCSPI=rev-two" "FAKE_REV_BACKEND=rev-two" \
    "FAKE_REV_FRONTEND=rev-zero" "FAKE_SIGNED_BY_FRONTEND=rev-one" \
    "FAKE_REV_INGEST=rev-zero" "FAKE_SIGNED_BY_INGEST=rev-one rev-two" || rc=$?
  assert_exit 0 "$rc" "the mixed set is waited out inside the grace"
  assert_contains "frontend is built from rev-zero and was not published by the release-images run of rev-two" \
    "the wait names the image left over from the earlier release"
  assert_no_apply "the stack is not recreated for a mixed release"
  rm -rf "${tmp}"
}

scenario_one_release_found_without_the_config_anchor() {
  echo "Scenario: with config and keycloak-spi unresolvable, the release is looked for among the app images' revisions"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "sha256:backend-old|${DIG_FRONTEND}|${DIG_INGEST}|${DIG_CONFIG}|${DIG_KCSPI}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "FAKE_REMOTE_CONFIG=" "FAKE_REMOTE_KCSPI=" \
    "FAKE_REV_BACKEND=rev-zero" "FAKE_SIGNED_BY_BACKEND=rev-one" || rc=$?
  assert_exit 0 "$rc" "the release of the frontend's and ingest's revision deploys"
  assert_docker "--certificate-github-workflow-sha rev-zero" "the backend's own revision is tried first"
  assert_contains "one release of rev-one — backend re-tagged by its release-images run" \
    "the next candidate revision is the release"
  rm -rf "${tmp}"
}

scenario_partial_release_without_signature_verification() {
  echo "Scenario: with signature verification off, only a set built from one revision is one release"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "sha256:backend-old|${DIG_FRONTEND}|${DIG_INGEST}|${DIG_CONFIG}|${DIG_KCSPI}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "BASETOOL_COSIGN_VERIFY=false" \
    "FAKE_REV_FRONTEND=rev-zero" "FAKE_SIGNED_BY_FRONTEND=rev-one" || rc=$?
  assert_exit 0 "$rc" "the partially rebuilt set is waited out, not applied"
  assert_contains "with signature verification off it cannot be shown to be published by the release-images run of rev-one" \
    "the wait says why the re-tagged image cannot be shown to belong"
  assert_no_docker "cosign verify" "cosign is not invoked when verification is off"
  assert_no_apply "the stack is not recreated"
  rm -rf "${tmp}"
}

scenario_partially_rebuilt_release_check_only_passes() {
  echo "Scenario: --check-only accepts a partially rebuilt release"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "sha256:backend-old|${DIG_FRONTEND}|${DIG_INGEST}|${DIG_CONFIG}|${DIG_KCSPI}"
  mapfile -t fake < <(converged_env)
  run_deploy --check-only -- "${fake[@]}" \
    "FAKE_REV_BACKEND=rev-zero" "FAKE_SIGNED_BY_BACKEND=rev-one" || rc=$?
  assert_exit 0 "$rc" "check-only passes the partially rebuilt release"
  assert_excludes "is not one release" "check-only reports no mixed set"
  rm -rf "${tmp}"
}

scenario_mixed_release_break_glass() {
  echo "Scenario: BASETOOL_REQUIRE_ONE_RELEASE=false deploys a mixed set and says so"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "sha256:backend-old|${DIG_FRONTEND}|${DIG_INGEST}|${DIG_CONFIG}|${DIG_KCSPI}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "FAKE_REV_FRONTEND=rev-two" "BASETOOL_REQUIRE_ONE_RELEASE=false" || rc=$?
  assert_exit 0 "$rc" "the break-glass deploys"
  assert_contains "release-revision gate DISABLED" "the bypass is announced"
  assert_no_docker "skopeo inspect --config" "no label is read when the gate is off"
  rm -rf "${tmp}"
}

scenario_mixed_release_check_only_fails() {
  echo "Scenario: --check-only reports a mixed release"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)
  run_deploy --check-only -- "${fake[@]}" "FAKE_REV_BACKEND=rev-two" || rc=$?
  assert_exit 1 "$rc" "check-only exits non-zero for a mixed release"
  assert_contains "is not one release" "check-only names the mixed set"
  rm -rf "${tmp}"
}

scenario_signature_failure_aborts() {
  echo "Scenario: a failed signature verification aborts before pull/apply"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "sha256:backend-old|${DIG_FRONTEND}|${DIG_INGEST}|${DIG_CONFIG}|${DIG_KCSPI}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "FAKE_COSIGN_RC=1" || rc=$?
  assert_exit 1 "$rc" "an untrusted digest fails the deploy"
  assert_contains "cosign signature verification failed" "the security abort is reported"
  assert_contains "last cosign error: Error: no matching signatures" \
    "the abort quotes cosign's own reason instead of only that it failed"
  assert_no_docker "podman pull" "nothing is pulled from an untrusted target"
  assert_no_apply "the stack is not recreated on an untrusted target"
  if grep -q 'basetool_deploy_last_failure_timestamp [1-9]' \
    "${T_STATE_DIR}/textfile/deploy.prom" 2>/dev/null; then
    record 1 "a deploy-failure metric is written for the verification failure"
  else
    record 0 "a deploy-failure metric is written for the verification failure"
  fi
  rm -rf "${tmp}"
}

scenario_transient_verify_failure_retries() {
  echo "Scenario: a transient cosign failure is retried, not escalated"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "sha256:backend-old|${DIG_FRONTEND}|${DIG_INGEST}|${DIG_CONFIG}|${DIG_KCSPI}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "FAKE_COSIGN_FAIL_TIMES=1" "BASETOOL_COSIGN_VERIFY_DELAY=0" || rc=$?
  assert_exit 0 "$rc" "a single transient verify failure does not fail the deploy"
  assert_contains "verify attempt 1/3 failed" "the failed attempt is logged"
  assert_contains "TRANSIENT registry error" "cosign's stderr reaches the operator log"
  assert_contains "backend: signature OK" "the retry succeeds and the gate passes"
  assert_docker "${APPLIED}" "the stack is applied after the retry"
  rm -rf "${tmp}"
}

scenario_signature_identity_is_anchored() {
  echo "Scenario: the signer identity regexp accepts main and release tags only"
  local tmp rc ref subject
  local prefix="https://github.com/krt-profit/basetool/.github/workflows/release-images.yml@refs/"
  for ref in heads/main tags/v1.9.2; do
    tmp="$(mktmp)"
    setup_host "${tmp}"
    write_marker "sha256:backend-old|${DIG_FRONTEND}|${DIG_INGEST}|${DIG_CONFIG}|${DIG_KCSPI}"
    mapfile -t fake < <(converged_env)
    rc=0
    run_deploy -- "${fake[@]}" "FAKE_COSIGN_SUBJECT=${prefix}${ref}" "BASETOOL_COSIGN_VERIFY_DELAY=0" || rc=$?
    assert_exit 0 "$rc" "a signature minted on refs/${ref} is trusted"
    assert_contains "backend: signature OK" "refs/${ref}: the gate reports the signature OK"
    rm -rf "${tmp}"
  done
  for subject in \
    "${prefix}heads/main-x" \
    "${prefix}heads/maintenance" \
    "${prefix}tags/vfoo" \
    "${prefix}tags/v1.9.2-rc1" \
    "https://github.com/krt-profit/basetool/.github/workflows/promote.yml@refs/heads/main"; do
    tmp="$(mktmp)"
    setup_host "${tmp}"
    write_marker "sha256:backend-old|${DIG_FRONTEND}|${DIG_INGEST}|${DIG_CONFIG}|${DIG_KCSPI}"
    mapfile -t fake < <(converged_env)
    rc=0
    run_deploy -- "${fake[@]}" "FAKE_COSIGN_SUBJECT=${subject}" "BASETOOL_COSIGN_VERIFY_DELAY=0" || rc=$?
    assert_exit 1 "$rc" "a signature minted as ${subject##*/workflows/} is refused"
    assert_contains "none of the expected identities matched" \
      "${subject##*/workflows/}: the abort quotes cosign's identity mismatch"
    assert_no_apply "${subject##*/workflows/}: nothing is applied"
    rm -rf "${tmp}"
  done
}

scenario_break_glass_skips_verify() {
  echo "Scenario: BASETOOL_COSIGN_VERIFY=false skips verification (loudly) and still applies"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "sha256:backend-old|${DIG_FRONTEND}|${DIG_INGEST}|${DIG_CONFIG}|${DIG_KCSPI}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "BASETOOL_COSIGN_VERIFY=false" || rc=$?
  assert_exit 0 "$rc" "break-glass deploy succeeds"
  assert_contains "signature verification DISABLED" "the disabled gate is logged loudly"
  assert_no_docker "cosign verify" "cosign is not invoked when the gate is disabled"
  assert_docker "${APPLIED}" "the stack is still applied under break-glass"
  rm -rf "${tmp}"
}

scenario_cosign_off_path() {
  echo "Scenario: cosign is installed but not on PATH (sudo secure_path)"
  local tmp rc=0 alt
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "sha256:backend-old|${DIG_FRONTEND}|${DIG_INGEST}|${DIG_CONFIG}|${DIG_KCSPI}"

  alt="${tmp}/not-on-path"
  mkdir -p "${alt}"
  mv "${T_FAKE_BIN}/cosign" "${alt}/cosign"

  mapfile -t fake < <(converged_env)
  RUN_DEPLOY_MINIMAL_PATH=1 run_deploy -- "${fake[@]}" \
    "BASETOOL_COSIGN_SEARCH_PATH=${alt}" || rc=$?
  assert_exit 0 "$rc" "the deploy succeeds with cosign off PATH but findable"
  assert_contains "but not on PATH" "it says where it found cosign, rather than aborting"
  assert_docker "cosign verify" "and it still verifies every signature"

  : >"${T_DOCKER_LOG}"
  rc=0
  write_marker "sha256:backend-old|${DIG_FRONTEND}|${DIG_INGEST}|${DIG_CONFIG}|${DIG_KCSPI}"
  RUN_DEPLOY_MINIMAL_PATH=1 run_deploy -- "${fake[@]}" \
    "BASETOOL_COSIGN_SEARCH_PATH=${tmp}/nowhere" || rc=$?
  assert_exit 1 "$rc" "a genuinely missing cosign still fails closed"
  assert_contains "cosign not found on PATH or under" "the abort names where it looked"
  assert_no_docker "cosign verify" "nothing is verified when cosign is absent"

  mv "${alt}/cosign" "${T_FAKE_BIN}/cosign"
  rm -rf "${tmp}"
}

scenario_token_expiry_metric() {
  echo "Scenario: GHCR token-expiry gauge is written even on the no-op tick"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "${MARKER}"
  printf '2026-10-01\n' >"${T_TOKEN}.expiry"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" || rc=$?
  assert_exit 0 "$rc" "no-op tick with a token expiry file exits 0"
  assert_contains "no change" "the tick is still the idempotence no-op"
  if grep -q '^basetool_ghcr_token_expiry_timestamp [1-9]' \
    "${T_STATE_DIR}/textfile/ghcr-token.prom" 2>/dev/null; then
    record 1 "the token-expiry gauge is written on the no-op tick"
  else
    record 0 "the token-expiry gauge is written on the no-op tick"
  fi
  rm -rf "${tmp}"
}

scenario_token_expiry_removed_clears_the_gauge() {
  echo "Scenario: removing the expiry file removes the gauge"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "${MARKER}"

  printf '2026-10-01\n' >"${T_TOKEN}.expiry"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" || rc=$?
  assert_exit 0 "$rc" "the tick that records an expiry exits 0"
  if grep -q '^basetool_ghcr_token_expiry_timestamp [1-9]' \
    "${T_STATE_DIR}/textfile/ghcr-token.prom" 2>/dev/null; then
    record 1 "the gauge exists before the expiry file is removed"
  else
    record 0 "the gauge exists before the expiry file is removed"
  fi

  rm -f "${T_TOKEN}.expiry"
  rc=0
  run_deploy -- "${fake[@]}" || rc=$?
  assert_exit 0 "$rc" "the tick after removing the expiry file exits 0"
  if [[ -e "${T_STATE_DIR}/textfile/ghcr-token.prom" ]]; then
    record 0 "the gauge file is gone once no expiry is recorded"
  else
    record 1 "the gauge file is gone once no expiry is recorded"
  fi

  : >"${T_TOKEN}.expiry"
  rc=0
  run_deploy -- "${fake[@]}" || rc=$?
  assert_exit 0 "$rc" "the tick with an empty expiry file exits 0"
  if [[ -e "${T_STATE_DIR}/textfile/ghcr-token.prom" ]]; then
    record 0 "an empty expiry file leaves no gauge behind either"
  else
    record 1 "an empty expiry file leaves no gauge behind either"
  fi

  rm -rf "${tmp}"
}

scenario_forced_gated_rollback_keeps_marker() {
  echo "Scenario: a rolled-back --force stateful-infra apply keeps the block marker"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  mkdir -p "${T_COMPOSE_DIR}/quadlet/systemd"
  printf '[Container]\nImage=docker.io/postgres:18-alpine\n' >"${T_COMPOSE_DIR}/quadlet/systemd/db-backend.container"
  local bundle="${tmp}/bundle"
  mkdir -p "${bundle}/quadlet/systemd"
  echo "# promoted compose" >"${bundle}/docker-compose.yml"
  printf '[Container]\nImage=docker.io/postgres:19-alpine\n' >"${bundle}/quadlet/systemd/db-backend.container"
  write_marker "${MARKER}"
  echo "${DIG_BACKEND}|${DIG_FRONTEND}|${DIG_INGEST}|${DIG_CONFIG_NEXT}|${DIG_KCSPI}" \
    >"${T_STATE_DIR}/config-blocked.marker"
  echo "services: {}" >"${T_STATE_DIR}/current-digest-pin.yml"
  mapfile -t fake < <(converged_env)
  run_deploy --force -- "${fake[@]}" \
    "FAKE_CONFIG_BUNDLE=${bundle}" "FAKE_REMOTE_CONFIG=${DIG_CONFIG_NEXT}" "FAKE_UP_RC=1" || rc=$?
  assert_exit 1 "$rc" "the failed forced apply exits non-zero"
  assert_contains "stateful-infra upgrade forced" "the --force path through the gate is taken"
  assert_contains "health check failed" "the apply fails its health gate and rolls back"
  if [[ -f "${T_STATE_DIR}/config-blocked.marker" ]]; then
    record 1 "the block marker survives a rolled-back forced apply"
  else
    record 0 "the block marker survives a rolled-back forced apply"
  fi
  rm -rf "${tmp}"
}

scenario_config_bundle_secret_rejected() {
  echo "Scenario: a config bundle carrying a *.pem is rejected before apply"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  local bundle="${tmp}/bundle"
  mkdir -p "${bundle}"
  echo "# dummy compose" >"${bundle}/docker-compose.yml"
  echo "-----BEGIN PRIVATE KEY-----" >"${bundle}/leaked.pem"
  write_marker "${MARKER}"
  echo "services: {}" >"${T_STATE_DIR}/current-digest-pin.yml"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" \
    "FAKE_CONFIG_BUNDLE=${bundle}" "FAKE_REMOTE_CONFIG=${DIG_CONFIG_NEXT}" || rc=$?
  assert_exit 1 "$rc" "a secret-carrying bundle aborts the deploy"
  assert_contains "forbidden secret-shaped file" "the widened secret gate rejects the .pem"
  assert_no_docker "${APPLIED}" "nothing is applied when the bundle carries a secret"
  rm -rf "${tmp}"
}

scenario_converged_noop
scenario_stale_image_drift
scenario_unhealthy_drift
scenario_health_drift_restart_fails
scenario_health_drift_respects_backoff
scenario_mixed_drift_is_structural
scenario_missing_container_drift
scenario_new_promotion
scenario_check_only_drift
scenario_drift_respects_backoff
scenario_drift_reapply_fails
scenario_starting_grace
scenario_monitoring_config_reload
scenario_monitoring_reload_no_drift
scenario_monitoring_stamps_the_alertmanager_template
scenario_monitoring_reload_self_heals_on_noop
scenario_monitoring_tls_web_config_reload
scenario_monitoring_compose_def_applied_on_noop
scenario_monitoring_reconcile_disabled_when_running
scenario_monitoring_flag_read_from_env_file
scenario_signature_verified_on_apply
scenario_signature_failure_aborts
scenario_mixed_release_is_waited_out
scenario_mixed_release_past_grace_is_refused
scenario_mixed_sighting_of_another_set_restarts_the_grace
scenario_one_release_clears_the_mixed_sighting
scenario_missing_revision_label_is_refused
scenario_one_release_deploys
scenario_partially_rebuilt_release_deploys
scenario_stale_reused_image_is_waited_out
scenario_one_release_found_without_the_config_anchor
scenario_partial_release_without_signature_verification
scenario_partially_rebuilt_release_check_only_passes
scenario_mixed_release_break_glass
scenario_mixed_release_check_only_fails
scenario_transient_verify_failure_retries
scenario_signature_identity_is_anchored
scenario_break_glass_skips_verify
scenario_cosign_off_path
scenario_check_only_noop_verifies() {
  echo "Scenario: --check-only over a converged stack still verifies signatures"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)
  run_deploy --check-only -- "${fake[@]}" || rc=$?
  assert_exit 0 "$rc" "check-only over a converged stack exits 0"
  assert_contains "check-only: no change" "it reports the no-op"
  assert_docker "cosign verify" "it still runs the signature preflight"
  assert_contains "all signatures verified OK" "the signatures verify"
  assert_no_apply "nothing is applied"
  rm -rf "${tmp}"
}

scenario_config_mirrors_edge() {
  echo "Scenario: every docker/ subtree in the promoted bundle is mirrored onto the host"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  local bundle="${tmp}/bundle"
  mkdir -p "${bundle}/docker/edge/conf.d" "${bundle}/docker/edge/include" "${bundle}/docker/acme" "${bundle}/docker/maintenance/static" "${bundle}/docker/postgres/initdb"
  echo "# dummy compose file" >"${bundle}/docker-compose.yml"
  echo "worker_processes auto;" >"${bundle}/docker/edge/nginx.conf"
  echo "# vhost" >"${bundle}/docker/edge/conf.d/10-frontend.conf"
  echo "# include" >"${bundle}/docker/edge/include/proxy.conf"
  echo "#!/bin/sh" >"${bundle}/docker/acme/publish-loop.sh"
  echo "<html></html>" >"${bundle}/docker/maintenance/static/index.html"
  echo "SELECT 1;" >"${bundle}/docker/postgres/initdb/10-service-owner.sql"
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "FAKE_CONFIG_BUNDLE=${bundle}" "FAKE_REMOTE_CONFIG=${DIG_CONFIG_NEXT}" || rc=$?
  assert_exit 0 "$rc" "a config-only change applies"
  if [[ -f "${T_COMPOSE_DIR}/docker/edge/nginx.conf" ]]; then
    record 1 "docker/edge/nginx.conf reached the host as a FILE"
  else
    record 0 "docker/edge/nginx.conf did not reach the host (mirror_dir list not extended?)"
  fi
  if [[ -f "${T_COMPOSE_DIR}/docker/edge/conf.d/10-frontend.conf" && -f "${T_COMPOSE_DIR}/docker/edge/include/proxy.conf" ]]; then
    record 1 "the conf.d and include trees came with it"
  else
    record 0 "conf.d / include were not mirrored"
  fi
  if [[ -f "${T_COMPOSE_DIR}/docker/acme/publish-loop.sh" ]]; then
    record 1 "docker/acme/publish-loop.sh reached the host"
  else
    record 0 "docker/acme was not mirrored (the ACME loop has nothing to run)"
  fi
  if [[ -f "${T_COMPOSE_DIR}/docker/maintenance/static/index.html" ]]; then
    record 1 "docker/maintenance came with it too"
  else
    record 0 "docker/maintenance was not mirrored"
  fi
  if [[ -f "${T_COMPOSE_DIR}/docker/postgres/initdb/10-service-owner.sql" ]]; then
    record 1 "docker/postgres/initdb, which the database units mount, came with it"
  else
    record 0 "docker/postgres was not mirrored (the database units mount a missing init script)"
  fi
}

scenario_config_mirror_ignores_caller_umask() {
  echo "Scenario: the mirrored config tree does not depend on the caller's umask"
  local tmp rc=0 saved mode_lax mode_strict
  for saved in 022 027; do
    tmp="$(mktmp)"
    setup_host "${tmp}"
    local bundle="${tmp}/bundle"
    mkdir -p "${bundle}/docker/edge/conf.d"
    echo "# dummy compose file" >"${bundle}/docker-compose.yml"
    echo "worker_processes auto;" >"${bundle}/docker/edge/nginx.conf"
    echo "# vhost" >"${bundle}/docker/edge/conf.d/10-frontend.conf"
    write_marker "${MARKER}"
    mapfile -t fake < <(converged_env)

    local before
    before="$(umask)"
    umask "${saved}"
    rc=0
    run_deploy -- "${fake[@]}" "FAKE_CONFIG_BUNDLE=${bundle}" \
      "FAKE_REMOTE_CONFIG=${DIG_CONFIG_NEXT}" || rc=$?
    umask "${before}"

    assert_exit 0 "$rc" "a config-only change applies with the caller's umask ${saved}"
    if [[ "${saved}" == "022" ]]; then
      mode_lax="$(stat -c '%a' "${T_COMPOSE_DIR}/docker/edge" 2>/dev/null || echo unknown)"
    else
      mode_strict="$(stat -c '%a' "${T_COMPOSE_DIR}/docker/edge" 2>/dev/null || echo unknown)"
    fi
    rm -rf "${tmp}"
  done

  if [[ "${mode_lax}" == "unknown" || "${mode_strict}" == "unknown" ]]; then
    record 0 "could not read the mirrored directory's mode"
  elif [[ "${mode_lax}" == "${mode_strict}" ]]; then
    record 1 "umask 022 and 027 both produce ${mode_strict} on docker/edge"
  else
    record 0 "the caller's umask leaked into the tree: 022 -> ${mode_lax}, 027 -> ${mode_strict}"
  fi
}

write_infra_units() {
  mkdir -p "$1/quadlet/systemd"
  echo "# dummy compose file" >"$1/docker-compose.yml"
  printf '[Container]\nImage=docker.io/postgres:18-alpine@sha256:%s\n' \
    1111111111111111111111111111111111111111111111111111111111111111 >"$1/quadlet/systemd/db-backend.container"
  printf '[Container]\nImage=quay.io/keycloak/keycloak:%s@sha256:%s\n' "$2" "$3" >"$1/quadlet/systemd/keycloak.container"
}

scenario_infra_digest_refresh_is_not_gated() {
  echo "Scenario: a same-tag digest refresh applies; a tag change is still gated"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  local bundle="${tmp}/bundle"
  mkdir -p "${bundle}"

  write_infra_units "${T_COMPOSE_DIR}" 26.7 \
    aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa
  write_infra_units "${bundle}" 26.7 \
    bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "FAKE_CONFIG_BUNDLE=${bundle}" \
    "FAKE_REMOTE_CONFIG=${DIG_CONFIG_NEXT}" || rc=$?
  assert_exit 0 "$rc" "a digest-only infra refresh completes"
  assert_excludes "CARVE-OUT" "it is not treated as a stateful upgrade"
  assert_excludes "operator-gated" "and it is not skipped"

  rc=0
  setup_host "${tmp}/two"
  mkdir -p "${tmp}/bundle2"
  write_infra_units "${T_COMPOSE_DIR}" 26.7 \
    aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa
  write_infra_units "${tmp}/bundle2" 26.8 \
    cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "FAKE_CONFIG_BUNDLE=${tmp}/bundle2" \
    "FAKE_REMOTE_CONFIG=${DIG_CONFIG_NEXT}" || rc=$?
  assert_contains "CARVE-OUT" "a tag change is still refused"
  assert_no_docker "${APPLIED}" "and nothing is applied"

  rc=0
  setup_host "${tmp}/three"
  write_infra_units "${T_COMPOSE_DIR}" 26.7 \
    aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa
  write_infra_units "${tmp}/bundle3" 26.7 \
    aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa
  sed -i 's#postgres:18-alpine#postgres:19-alpine#' "${tmp}/bundle3/quadlet/systemd/db-backend.container"
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "FAKE_CONFIG_BUNDLE=${tmp}/bundle3" \
    "FAKE_REMOTE_CONFIG=${DIG_CONFIG_NEXT}" || rc=$?
  assert_contains "CARVE-OUT" "a qualified postgres major change in the units is refused"
  assert_contains "new: postgres:19-alpine" "...and names the pin without the registry prefix"

  rm -rf "${tmp}"
}

scenario_edge_reloads_a_renewed_certificate() {
  echo "Scenario: a renewed certificate reloads the edge in place, an unchanged one does not"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  mkdir -p "${T_COMPOSE_DIR}/docker/edge/conf.d"
  echo "worker_processes auto;" >"${T_COMPOSE_DIR}/docker/edge/nginx.conf"
  echo "# vhost" >"${T_COMPOSE_DIR}/docker/edge/conf.d/10-frontend.conf"
  mkdir -p "${T_STATE_DIR}/edge"
  cp -R "${T_COMPOSE_DIR}/docker/edge" "${T_STATE_DIR}/edge/config"
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)
  local seeded="aaaa1111  /etc/nginx/certs/profit-base.online/fullchain.pem"
  local renewed="bbbb2222  /etc/nginx/certs/profit-base.online/fullchain.pem"

  : >"${T_DOCKER_LOG}"
  run_deploy -- "${fake[@]}" "FAKE_EDGE_PS=edge" "FAKE_EDGE_CERT_LINES=${seeded}" || rc=$?
  assert_exit 0 "$rc" "a converged tick with unseen certificates succeeds"
  assert_contains "certificates differs" "the certificate drift is named in the log"
  assert_docker "podman exec edge sh /etc/nginx/edge/reload.sh" "the edge reloads nginx in place to load them"
  assert_no_docker "systemctl --user restart edge.service" "...without a restart"
  assert_edge_config_stale 0 "the loaded certificates leave the stale gauge at 0"
  if [[ -s "${T_STATE_DIR}/edge/certs.sha256" ]]; then
    record 1 "the fingerprint is persisted for the next tick"
  else
    record 0 "no fingerprint was written (the volume was never readable?)"
  fi

  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy -- "${fake[@]}" "FAKE_EDGE_PS=edge" "FAKE_EDGE_CERT_LINES=${seeded}" || rc=$?
  assert_exit 0 "$rc" "an unchanged tick succeeds"
  assert_no_docker "reload.sh" "an unchanged certificate reloads nothing"
  assert_no_docker "systemctl --user restart edge.service" "...and recreates nothing"
  assert_edge_config_stale 0 "an unchanged tick keeps the stale gauge at 0"

  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy -- "${fake[@]}" "FAKE_EDGE_PS=edge" "FAKE_EDGE_CERT_LINES=${renewed}" || rc=$?
  assert_exit 0 "$rc" "the renewal tick succeeds"
  assert_docker "podman exec edge sh /etc/nginx/edge/reload.sh" "a renewed certificate is loaded in place"

  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy -- "${fake[@]}" "FAKE_EDGE_PS=edge" "FAKE_EDGE_EXEC_RC=1" || rc=$?
  assert_exit 0 "$rc" "a tick whose certificate read fails still succeeds"
  assert_no_docker "reload.sh" "an unreadable certificate reloads nothing"
  assert_no_docker "systemctl --user restart edge.service" "...and recreates nothing"

  rm -rf "${tmp}"
}

assert_edge_config_stale() {
  local want="$1" desc="$2" line
  line="$(grep '^basetool_edge_config_stale' "${T_STATE_DIR}/textfile/edge-config.prom" 2>/dev/null || true)"
  if [[ "${line}" == "basetool_edge_config_stale{component=\"edge\"} ${want}" ]]; then
    record 1 "${desc}"
  else
    record 0 "${desc} (gauge: '${line:-<absent>}')"
  fi
}

scenario_edge_config_change_reloads_in_place() {
  echo "Scenario: an edge config change reloads nginx in place; a refused one keeps the running edge"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  mkdir -p "${T_COMPOSE_DIR}/docker/edge/conf.d"
  echo "worker_processes auto;" >"${T_COMPOSE_DIR}/docker/edge/nginx.conf"
  echo "# vhost" >"${T_COMPOSE_DIR}/docker/edge/conf.d/10-frontend.conf"
  mkdir -p "${T_STATE_DIR}/edge"
  cp -R "${T_COMPOSE_DIR}/docker/edge" "${T_STATE_DIR}/edge/config"
  echo "worker_shutdown_timeout 2s;" >>"${T_COMPOSE_DIR}/docker/edge/nginx.conf"
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)

  : >"${T_DOCKER_LOG}"
  run_deploy -- "${fake[@]}" "FAKE_EDGE_PS=edge" "FAKE_EDGE_RELOAD_RC=4" || rc=$?
  assert_exit 0 "$rc" "edge config: a refused configuration does not fail the tick"
  assert_contains "nginx refused the new configuration" "edge config: the refusal is a WARN in the log"
  assert_contains "edge: nginx: nginx: [emerg] fake refusal" "edge config: ...quoting nginx"
  assert_no_docker "systemctl --user restart edge.service" "edge config: a refused configuration is never recreated into a dead edge"
  assert_edge_config_stale 1 "edge config: the stale gauge reports the configuration the edge has not loaded"

  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy -- "${fake[@]}" "FAKE_EDGE_PS=edge" || rc=$?
  assert_exit 0 "$rc" "edge config: the next tick succeeds"
  assert_docker "podman exec edge sh /etc/nginx/edge/reload.sh" "edge config: ...retries the reload"
  assert_contains "nginx reloaded in place" "edge config: ...which loads it"
  assert_no_docker "systemctl --user restart edge.service" "edge config: ...without a restart"
  assert_edge_config_stale 0 "edge config: ...and clears the stale gauge"

  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy -- "${fake[@]}" "FAKE_EDGE_PS=edge" || rc=$?
  assert_no_docker "reload.sh" "edge config: a loaded configuration is not reloaded again"

  echo "# vhost changed" >"${T_COMPOSE_DIR}/docker/edge/conf.d/10-frontend.conf"
  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy -- "${fake[@]}" "FAKE_EDGE_PS=edge" "FAKE_EDGE_RELOAD_RC=3" || rc=$?
  assert_contains "the in-place reload failed (exit 3)" "edge config: a reload that fails otherwise is named"
  assert_docker "systemctl --user restart edge.service" "edge config: ...and falls back to recreating the edge"
  assert_edge_config_stale 0 "edge config: ...after which the gauge is 0"

  echo "# vhost changed again" >"${T_COMPOSE_DIR}/docker/edge/conf.d/10-frontend.conf"
  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy -- "${fake[@]}" || rc=$?
  assert_contains "the edge is not running -> recreating edge" "edge config: an edge that is not running is recreated"
  assert_no_docker "reload.sh" "edge config: ...without a reload attempt"

  rm -rf "${tmp}"
}

scenario_check_only_verify_fail() {
  echo "Scenario: --check-only with a bad signature exits non-zero, writes no metric"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)
  run_deploy --check-only -- "${fake[@]}" "FAKE_COSIGN_RC=1" || rc=$?
  assert_exit 1 "$rc" "check-only exits non-zero on a failed verification"
  assert_contains "SIGNATURE VERIFICATION FAILED" "the failure is reported"
  assert_no_apply "nothing is applied"
  if [[ ! -f "${T_STATE_DIR}/textfile/deploy.prom" ]] \
    || ! grep -q 'basetool_deploy_last_failure_timestamp [1-9]' \
      "${T_STATE_DIR}/textfile/deploy.prom" 2>/dev/null; then
    record 1 "no deploy-failure metric is written for a dry-run verification failure"
  else
    record 0 "no deploy-failure metric is written for a dry-run verification failure"
  fi
  rm -rf "${tmp}"
}

scenario_config_mirrors_edge
scenario_config_mirror_ignores_caller_umask
scenario_edge_reloads_a_renewed_certificate
scenario_edge_config_change_reloads_in_place
scenario_infra_digest_refresh_is_not_gated
scenario_token_expiry_metric
scenario_token_expiry_removed_clears_the_gauge
scenario_forced_gated_rollback_keeps_marker
scenario_config_bundle_secret_rejected
scenario_check_only_noop_verifies
scenario_check_only_verify_fail

PDIG_BACKEND="${DIG_BACKEND}"
PDIG_FRONTEND="${DIG_FRONTEND}"
PDIG_INGEST="${DIG_INGEST}"
PDIG_CONFIG="${DIG_CONFIG}"
PDIG_KCSPI="${DIG_KCSPI}"
PDIG_BACKEND_NEW="$(hexdig dead)"
PMARKER="${PDIG_BACKEND}|${PDIG_FRONTEND}|${PDIG_INGEST}|${PDIG_CONFIG}|${PDIG_KCSPI}"
PMARKER_OLD="$(hexdig ba5e)|${PDIG_FRONTEND}|${PDIG_INGEST}|${PDIG_CONFIG}|${PDIG_KCSPI}"

podman_env() {
  printf '%s\n' \
    "RT_BACKEND=podman" \
    "BASETOOL_QUADLET_BIN=${T_FAKE_BIN}/quadlet" \
    "RT_UNIT_DIR=${T_UNIT_DIR}" \
    "FAKE_REMOTE_BACKEND=${PDIG_BACKEND}" \
    "FAKE_REMOTE_FRONTEND=${PDIG_FRONTEND}" \
    "FAKE_REMOTE_INGEST=${PDIG_INGEST}" \
    "FAKE_REMOTE_CONFIG=${PDIG_CONFIG}" \
    "FAKE_REMOTE_KCSPI=${PDIG_KCSPI}"
}

podman_converged_env() {
  printf '%s\n' \
    "FAKE_PS_backend=cid-backend" \
    "FAKE_PS_frontend=cid-frontend" \
    "FAKE_PS_ingest=cid-ingest" \
    "FAKE_REPODIGESTS_backend=ghcr.io/krt-profit/basetool-backend@${PDIG_BACKEND}" \
    "FAKE_REPODIGESTS_frontend=ghcr.io/krt-profit/basetool-frontend@${PDIG_FRONTEND}" \
    "FAKE_REPODIGESTS_ingest=ghcr.io/krt-profit/basetool-ingest@${PDIG_INGEST}"
}

podman_units_empty() {
  T_UNIT_DIR="${1}/units"
  rm -rf "${T_UNIT_DIR}"
  mkdir -p "${T_UNIT_DIR}"
}

podman_units() {
  podman_units_empty "$1"
  write_stack_units "${T_UNIT_DIR}" "$1"
}

scenario_podman_resolves_without_pulling() {
  echo "Scenario: podman resolves a tag through skopeo, and never pulls to do it"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  podman_units "${tmp}"
  write_marker "${PMARKER}"
  mapfile -t pod < <(podman_env)
  mapfile -t conv < <(podman_converged_env)
  run_deploy -- "${pod[@]}" "${conv[@]}" || rc=$?
  assert_exit 0 "$rc" "podman: a converged stack exits 0"
  assert_contains "container runtime: podman" "podman: the runtime is detected as podman"
  assert_docker "skopeo inspect" "podman: the tag is resolved with skopeo"
  assert_no_docker "buildx" "podman: buildx is never reached for a digest"
  assert_no_docker "podman pull" "podman: resolving a tag does not PULL the image"
  assert_no_docker "compose" "podman: compose is never invoked"
  rm -rf "${tmp}"
}

scenario_podman_applies_through_systemd() {
  echo "Scenario: podman applies through systemd, and the unit start IS the health gate"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  podman_units "${tmp}"
  write_marker "${PMARKER_OLD}"
  mapfile -t pod < <(podman_env)
  mapfile -t conv < <(podman_converged_env)
  run_deploy -- "${pod[@]}" "${conv[@]}" || rc=$?
  assert_exit 0 "$rc" "podman: a deploy that moves the backend exits 0"
  assert_contains "deploy successful" "podman: the deploy reports success"
  assert_docker "systemctl --user daemon-reload" "podman: the units are re-read before anything starts"
  assert_docker "systemctl --user stop backend.service" "podman: a re-pinned service is stopped, so the new image actually lands"
  assert_docker "systemctl --user start backend.service" "podman: ...and started again"
  assert_docker "systemctl --user start db-backend.service" "podman: ...and an untouched one is only started, so the database stays up"
  assert_no_docker "compose" "podman: compose is never invoked on the apply path"
  if grep -q "${PMARKER}" "${T_STATE_DIR}/last-deployed.digests"; then
    record 1 "podman: the idempotence marker advances to the new target"
  else
    record 0 "podman: the idempotence marker advances to the new target"
  fi
  rm -rf "${tmp}"
}

scenario_podman_pin_is_a_dropin() {
  echo "Scenario: the digest pin is a Quadlet drop-in, not just a record"
  local tmp
  tmp="$(mktmp)"
  setup_host "${tmp}"
  podman_units "${tmp}"
  write_marker "${PMARKER_OLD}"
  mapfile -t pod < <(podman_env)
  mapfile -t conv < <(podman_converged_env)
  run_deploy -- "${pod[@]}" "${conv[@]}" >/dev/null 2>&1 || true
  local pin="${T_UNIT_DIR}/backend.container.d/10-digest-pin.conf"
  if [[ -f "${pin}" ]] \
    && grep -q '^\[Container\]$' "${pin}" \
    && grep -q "^Image=.*@${PDIG_BACKEND}\$" "${pin}"; then
    record 1 "podman: the pin is a [Container] drop-in binding Image= by digest"
  else
    record 0 "podman: the pin is a [Container] drop-in binding Image= by digest"
  fi
  if grep -rq "${PDIG_BACKEND}" "${T_STATE_DIR}"/*.yml 2>/dev/null; then
    record 1 "podman: the pin record is written beside the drop-ins"
  else
    record 0 "podman: the pin record is written beside the drop-ins"
  fi
  rm -rf "${tmp}"
}

scenario_podman_health_gate_rolls_back() {
  echo "Scenario: a unit that never reports healthy rolls the release BACK, not forward"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  podman_units "${tmp}"
  write_marker "${PMARKER_OLD}"
  mapfile -t pod < <(podman_env)
  mapfile -t conv < <(podman_converged_env)
  run_deploy -- "${pod[@]}" "${conv[@]}" >/dev/null 2>&1 || true
  local pin="${T_UNIT_DIR}/backend.container.d/10-digest-pin.conf"

  : >"${T_DOCKER_LOG}"
  run_deploy -- "${pod[@]}" "${conv[@]}" \
    "FAKE_REMOTE_BACKEND=${PDIG_BACKEND_NEW}" \
    "FAKE_UNHEALTHY_DIGEST=${PDIG_BACKEND_NEW}" || rc=$?
  assert_exit 1 "$rc" "podman: a failed health gate exits non-zero"
  assert_contains "rolling back" "podman: the failed release is rolled back"
  assert_contains "rolled back to previous digest pin successfully" \
    "podman: the rollback's own apply reaches health"
  if grep -q "${PDIG_BACKEND_NEW}" "${pin}" 2>/dev/null; then
    record 0 "podman: the drop-in is rebound away from the failed digest"
  elif grep -q "${PDIG_BACKEND}" "${pin}" 2>/dev/null; then
    record 1 "podman: the drop-in is rebound away from the failed digest"
  else
    record 0 "podman: the drop-in is rebound away from the failed digest"
  fi
  rm -rf "${tmp}"
}

scenario_podman_refuses_without_skopeo() {
  echo "Scenario: a podman host without skopeo refuses instead of proceeding"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  podman_units "${tmp}"
  write_marker "${PMARKER}"
  rm -f "${T_FAKE_BIN}/skopeo"
  local use_minimal=0 eff_path="${T_FAKE_BIN}:${PATH}"
  if [[ "${T_MINIMAL_OK}" == "true" ]]; then
    use_minimal=1
    eff_path="${T_FAKE_BIN}:${T_MINIMAL}"
  fi
  if PATH="${eff_path}" command -v skopeo >/dev/null 2>&1; then
    record 0 "podman: the scenario's PATH really cannot reach a skopeo"
  else
    record 1 "podman: the scenario's PATH really cannot reach a skopeo"
  fi
  mapfile -t pod < <(podman_env)
  mapfile -t conv < <(podman_converged_env)
  RUN_DEPLOY_MINIMAL_PATH="${use_minimal}" run_deploy -- "${pod[@]}" "${conv[@]}" || rc=$?
  assert_exit 1 "$rc" "podman: a host without skopeo refuses"
  assert_contains "skopeo not available" "podman: and names the missing tool"
  rm -rf "${tmp}"
}

scenario_podman_refuses_without_quadlet() {
  echo "Scenario: a podman host whose Quadlet generator is missing refuses"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  podman_units "${tmp}"
  write_marker "${PMARKER}"
  mapfile -t pod < <(podman_env)
  mapfile -t conv < <(podman_converged_env)
  run_deploy -- "${pod[@]}" "${conv[@]}" "BASETOOL_QUADLET_BIN=${tmp}/no-such-quadlet" || rc=$?
  assert_exit 1 "$rc" "podman: a host without the Quadlet generator refuses"
  assert_contains "Quadlet generator is missing" "podman: and says which piece is absent"
  rm -rf "${tmp}"
}

scenario_podman_drops_a_superseded_digest_name() {
  echo "Scenario: a deploy leaves an image one digest name per repository (REQ-OPS-064)"
  local tmp rc=0 img old new
  img="$(hexdig d864)"
  old="docker.io/library/redis@$(hexdig 7188)"
  new="docker.io/library/redis@$(hexdig 7958)"
  tmp="$(mktmp)"
  setup_host "${tmp}"
  podman_units "${tmp}"
  printf '[Container]\nContainerName=redis-session\nImage=docker.io/redis:8-alpine@%s\n' "${new#*@}" \
    >"${T_UNIT_DIR}/redis-session.container"
  write_marker "${PMARKER_OLD}"
  mapfile -t pod < <(podman_env)
  mapfile -t conv < <(podman_converged_env)
  run_deploy -- "${pod[@]}" "${conv[@]}" "FAKE_IMAGE_LIST=${img} ${new} ${old}" || rc=$?
  assert_exit 0 "$rc" "podman: the deploy succeeds"
  assert_docker "podman image untag ${img} ${old}" "podman: the name the old pin left on the image is untagged"
  assert_no_docker "podman image untag ${img} ${new}" "podman: ...and the name the unit pins stays"
  assert_contains "dropped the superseded name ${old}" "podman: the deploy log names the dropped name"
  rm -rf "${tmp}"
}

scenario_podman_resolves_without_pulling
scenario_podman_applies_through_systemd
scenario_podman_pin_is_a_dropin
scenario_podman_health_gate_rolls_back
scenario_podman_refuses_without_skopeo
scenario_podman_refuses_without_quadlet
scenario_podman_drops_a_superseded_digest_name

write_bundle() {
  local b="$1"
  mkdir -p "${b}/quadlet/systemd" "${b}/quadlet/env.d"
  echo "# promoted compose" >"${b}/docker-compose.yml"
  write_stack_units "${b}/quadlet/systemd"
  printf '[Network]\nNetworkName=net-app\n' >"${b}/quadlet/systemd/net-app.network"
  # shellcheck disable=SC2016
  printf 'BACKEND_TOKEN=${BASETOOL_KEYSTORE_HOST_PATH:?}\n' >"${b}/quadlet/env.d/backend.env.tmpl"
}

write_env_renderer() {
  cat >"${T_FAKE_BIN}/render-env-d.py" <<'REND'
#!/usr/bin/env bash
set -euo pipefail
printf 'render-env-d %s\n' "$*" >> "${FAKE_DOCKER_LOG}"
out=""
prev=""
for a in "$@"; do
  [[ "${prev}" == "--out" ]] && out="$a"
  prev="$a"
done
[[ -n "${out}" ]] || exit 2
mkdir -p "${out}"
echo "rendered" > "${out}/backend.env"
REND
  chmod +x "${T_FAKE_BIN}/render-env-d.py"
}

scenario_podman_bundle_installs_the_units() {
  echo "Scenario: the config bundle delivers the Quadlet units, which is how a release reaches a Podman host"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  podman_units "${tmp}"
  write_env_renderer
  local bundle="${tmp}/bundle"
  write_bundle "${bundle}"

  printf '[Container]\nContainerName=backend\nImage=OLD\n' >"${T_UNIT_DIR}/backend.container"
  printf '[Container]\nContainerName=retired\n' >"${T_UNIT_DIR}/retired.container"
  mkdir -p "${T_UNIT_DIR}/backend.container.d"
  echo "# an operator drop-in" >"${T_UNIT_DIR}/backend.container.d/20-host-alias.conf"

  write_marker "${PDIG_BACKEND}|${PDIG_FRONTEND}|${PDIG_INGEST}|$(hexdig 0ldc0)|${PDIG_KCSPI}"
  mapfile -t pod < <(podman_env)
  mapfile -t conv < <(podman_converged_env)
  run_deploy -- "${pod[@]}" "${conv[@]}" \
    "FAKE_CONFIG_BUNDLE=${bundle}" \
    "BASETOOL_ENV_RENDERER=${T_FAKE_BIN}/render-env-d.py" \
    "BASETOOL_ENV_D_DIR=${T_CONFIG_DIR}/env.d" || rc=$?
  assert_exit 0 "$rc" "podman: a deploy that ships new units exits 0"

  if grep -q '^Image=placeholder$' "${T_UNIT_DIR}/backend.container" 2>/dev/null; then
    record 1 "podman: the release's unit replaced the stale one on the host"
  else
    record 0 "podman: the release's unit replaced the stale one on the host"
  fi
  if [[ -f "${T_UNIT_DIR}/net-app.network" ]]; then
    record 1 "podman: networks and volumes ride the same path as containers"
  else
    record 0 "podman: networks and volumes ride the same path as containers"
  fi
  if [[ -f "${T_UNIT_DIR}/backend.container.d/20-host-alias.conf" ]]; then
    record 1 "podman: an operator drop-in survives a unit install"
  else
    record 0 "podman: an operator drop-in survives a unit install"
  fi
  if [[ -f "${T_CONFIG_DIR}/env.d/backend.env" ]]; then
    record 1 "podman: env.d is rendered on the host, from the host's own .env"
  else
    record 0 "podman: env.d is rendered on the host, from the host's own .env"
  fi
  rm -rf "${tmp}"
}

scenario_podman_retired_unit_is_stopped_then_removed() {
  echo "Scenario: a unit the release retires is stopped BEFORE its file is removed"
  local tmp
  tmp="$(mktmp)"
  setup_host "${tmp}"
  podman_units "${tmp}"
  write_env_renderer
  local bundle="${tmp}/bundle"
  write_bundle "${bundle}"
  printf '[Container]\nContainerName=retired\n' >"${T_UNIT_DIR}/retired.container"
  write_marker "${PDIG_BACKEND}|${PDIG_FRONTEND}|${PDIG_INGEST}|$(hexdig 0ldc0)|${PDIG_KCSPI}"
  mapfile -t pod < <(podman_env)
  mapfile -t conv < <(podman_converged_env)
  : >"${T_DOCKER_LOG}"
  run_deploy -- "${pod[@]}" "${conv[@]}" \
    "FAKE_CONFIG_BUNDLE=${bundle}" \
    "BASETOOL_ENV_RENDERER=${T_FAKE_BIN}/render-env-d.py" \
    "BASETOOL_ENV_D_DIR=${T_CONFIG_DIR}/env.d" >/dev/null 2>&1 || true

  if [[ -f "${T_UNIT_DIR}/retired.container" ]]; then
    record 0 "podman: the retired unit file is removed"
  else
    record 1 "podman: the retired unit file is removed"
  fi
  assert_docker "stop retired.service" "podman: ...and it was stopped first, so no container is orphaned"
  rm -rf "${tmp}"
}

scenario_podman_first_deploy_fills_an_empty_unit_dir() {
  echo "Scenario: the first deploy on a freshly provisioned host installs the units it finds none of"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  podman_units_empty "${tmp}"
  write_env_renderer
  local bundle="${tmp}/bundle"
  write_bundle "${bundle}"
  write_marker "${PMARKER}"
  mapfile -t pod < <(podman_env)
  mapfile -t conv < <(podman_converged_env)
  run_deploy -- "${pod[@]}" "${conv[@]}" \
    "FAKE_CONFIG_BUNDLE=${bundle}" \
    "BASETOOL_ENV_RENDERER=${T_FAKE_BIN}/render-env-d.py" \
    "BASETOOL_ENV_D_DIR=${T_CONFIG_DIR}/env.d" || rc=$?
  assert_exit 0 "$rc" "podman: a converged host with no units still exits 0"
  if [[ -f "${T_UNIT_DIR}/backend.container" ]]; then
    record 1 "podman: an empty unit directory is filled from the bundle"
  else
    record 0 "podman: an empty unit directory is filled from the bundle"
  fi
  rm -rf "${tmp}"
}

scenario_podman_runs_without_a_compose_file() {
  echo "Scenario: a Quadlet host has no compose file, and the pre-flight must not demand one"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  podman_units "${tmp}"
  rm -f "${T_COMPOSE_DIR}/docker-compose.yml"
  printf '[Container]\nContainerName=backend\nImage=x\n' >"${T_UNIT_DIR}/backend.container"
  write_marker "${PMARKER}"
  mapfile -t pod < <(podman_env)
  mapfile -t conv < <(podman_converged_env)
  run_deploy -- "${pod[@]}" "${conv[@]}" || rc=$?
  assert_exit 0 "$rc" "podman: a host with no compose file deploys"
  assert_excludes "required file missing" "podman: and the pre-flight does not ask for one"
  rm -rf "${tmp}"
}

scenario_podman_changed_monitoring_and_acme_units_are_restarted() {
  echo "Scenario: a release that changes a monitoring unit or acme restarts them -- once -- and only them"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  podman_units "${tmp}"
  write_env_renderer
  local bundle="${tmp}/bundle"
  write_bundle "${bundle}"
  printf '[Container]\nContainerName=prometheus\nImage=NEW\n' >"${bundle}/quadlet/systemd/prometheus.container"
  printf '[Container]\nContainerName=loki\nImage=same\n' >"${bundle}/quadlet/systemd/loki.container"
  printf '[Container]\nContainerName=acme\nImage=NEW\n' >"${bundle}/quadlet/systemd/acme.container"
  printf '[Container]\nContainerName=prometheus\nImage=OLD\n' >"${T_UNIT_DIR}/prometheus.container"
  printf '[Container]\nContainerName=loki\nImage=same\n' >"${T_UNIT_DIR}/loki.container"
  printf '[Container]\nContainerName=acme\nImage=OLD\n' >"${T_UNIT_DIR}/acme.container"
  write_marker "${PDIG_BACKEND}|${PDIG_FRONTEND}|${PDIG_INGEST}|$(hexdig 0ldc0)|${PDIG_KCSPI}"
  mapfile -t pod < <(podman_env)
  mapfile -t conv < <(podman_converged_env)
  : >"${T_DOCKER_LOG}"
  run_deploy -- "${pod[@]}" "${conv[@]}" \
    "BASETOOL_MONITORING_ENABLED=true" \
    "FAKE_CONFIG_BUNDLE=${bundle}" \
    "BASETOOL_ENV_RENDERER=${T_FAKE_BIN}/render-env-d.py" \
    "BASETOOL_ENV_D_DIR=${T_CONFIG_DIR}/env.d" || rc=$?
  assert_exit 0 "$rc" "podman: the release deploys"

  local n
  n="$(grep -c '^systemctl --user restart prometheus\.service$' "${T_DOCKER_LOG}" || true)"
  if [[ "${n}" == "1" ]]; then
    record 1 "podman: a changed monitoring unit is restarted, so the new definition lands"
  else
    record 0 "podman: a changed monitoring unit is restarted exactly once (restarted ${n} times)"
  fi
  assert_docker "systemctl --user start loki.service" "podman: ...an unchanged one is only started"
  assert_no_docker "systemctl --user restart loki.service" "podman: ...and never recreated for somebody else's change"
  assert_count '^systemctl --user stop .*acme\.service' 1 "podman: a changed acme unit is recreated (stopped, then started) with the stack"
  assert_docker "systemctl --user start acme.service" "podman: ...and started again"
  rm -rf "${tmp}"
}

write_copying_env_renderer() {
  cat >"${T_FAKE_BIN}/render-env-d.py" <<'REND'
#!/usr/bin/env bash
set -euo pipefail
printf 'render-env-d %s\n' "$*" >> "${FAKE_DOCKER_LOG}"
templates="" out="" prev=""
for a in "$@"; do
  [[ "${prev}" == "--templates" ]] && templates="$a"
  [[ "${prev}" == "--out" ]] && out="$a"
  prev="$a"
done
[[ -n "${templates}" && -n "${out}" ]] || exit 2
mkdir -p "${out}"
for t in "${templates}"/*.env.tmpl; do
  [[ -f "${t}" ]] || continue
  name="$(basename "${t}" .env.tmpl)"
  cp "${t}" "${out}/${name}.env"
done
REND
  chmod +x "${T_FAKE_BIN}/render-env-d.py"
}

ENV_D_BUNDLE_UNITS=("${STACK_UNITS[@]}" grafana loki)

# The mirror's rsync quick check compares size and mtime, so a changed value must change the
# template's length when the bundle is rewritten within the same second.
write_env_d_bundle() {
  local b="$1" backend="$2" grafana="$3" edge="${4:-same}" svc
  rm -rf "${b}"
  mkdir -p "${b}/quadlet/systemd" "${b}/quadlet/env.d"
  echo "# promoted compose" >"${b}/docker-compose.yml"
  for svc in "${ENV_D_BUNDLE_UNITS[@]}"; do
    cp "${T_UNIT_DIR}/${svc}.container" "${b}/quadlet/systemd/${svc}.container"
  done
  printf 'BACKEND_SETTING=%s\n' "${backend}" >"${b}/quadlet/env.d/backend.env.tmpl"
  printf 'EDGE_SETTING=%s\n' "${edge}" >"${b}/quadlet/env.d/edge.env.tmpl"
  printf 'FRONTEND_SETTING=same\n' >"${b}/quadlet/env.d/frontend.env.tmpl"
  printf 'INGEST_SETTING=same\n' >"${b}/quadlet/env.d/ingest.env.tmpl"
  printf 'GF_ROLE_PATH=%s\n' "${grafana}" >"${b}/quadlet/env.d/grafana.env.tmpl"
  printf 'LOKI_SETTING=same\n' >"${b}/quadlet/env.d/loki.env.tmpl"
}

env_d_host() {
  local tmp="$1" svc
  setup_host "${tmp}"
  podman_units "${tmp}"
  for svc in grafana loki; do
    printf '[Container]\nContainerName=%s\nImage=placeholder\n' "${svc}" >"${T_UNIT_DIR}/${svc}.container"
  done
  write_copying_env_renderer
  ENV_D_BUNDLE="${tmp}/bundle"
  write_env_d_bundle "${ENV_D_BUNDLE}" old old
  write_marker "${PDIG_BACKEND}|${PDIG_FRONTEND}|${PDIG_INGEST}|$(hexdig 0ldc0)|${PDIG_KCSPI}"
  mapfile -t ENV_D_RUN < <(
    podman_env
    podman_converged_env
    printf '%s\n' \
      "BASETOOL_MONITORING_ENABLED=true" \
      "FAKE_CONFIG_BUNDLE=${ENV_D_BUNDLE}" \
      "BASETOOL_ENV_RENDERER=${T_FAKE_BIN}/render-env-d.py" \
      "BASETOOL_ENV_D_DIR=${T_CONFIG_DIR}/env.d"
  )
  run_deploy -- "${ENV_D_RUN[@]}" >/dev/null 2>&1 || true
  if grep -qx 'BACKEND_SETTING=old' "${T_CONFIG_DIR}/env.d/backend.env" 2>/dev/null; then
    record 1 "env.d: the first release renders the old environment"
  else
    record 0 "env.d: the first release renders the old environment"
  fi
  : >"${T_DOCKER_LOG}"
}

assert_env_d_says() {
  local svc="$1" line="$2" desc="$3"
  if grep -qx -- "${line}" "${T_CONFIG_DIR}/env.d/${svc}.env" 2>/dev/null; then
    record 1 "${desc}"
  else
    record 0 "${desc} (${svc}.env: $(cat "${T_CONFIG_DIR}/env.d/${svc}.env" 2>/dev/null || echo '<absent>'))"
  fi
}

scenario_podman_env_d_only_change_restarts_the_unit() {
  echo "Scenario: a release whose only change for a unit is its rendered env.d file restarts that unit"
  local tmp rc=0
  tmp="$(mktmp)"
  env_d_host "${tmp}"
  write_env_d_bundle "${ENV_D_BUNDLE}" updated updated
  run_deploy -- "${ENV_D_RUN[@]}" "FAKE_REMOTE_CONFIG=$(hexdig c0ff2)" || rc=$?
  assert_exit 0 "$rc" "env.d: the release deploys"
  assert_env_d_says backend 'BACKEND_SETTING=updated' "env.d: the new backend environment is rendered"
  assert_contains "env.d: backend.env differs from the one it replaced" "env.d: the changed app env file is named in the log"
  assert_contains "env.d: grafana.env differs from the one it replaced" "env.d: the changed monitoring env file is named in the log"
  assert_excludes "env.d: frontend.env" "env.d: an unchanged env file is not reported"
  assert_excludes "env.d: loki.env" "env.d: ...nor an unchanged monitoring one"
  assert_contains "unit definitions [backend grafana]" "env.d: both units count as re-defined in the release parts"
  assert_docker "systemctl --user stop backend.service" "env.d: the app unit is stopped in the gated restart window"
  assert_no_docker "stop frontend.service" "env.d: a unit whose env file did not change is not stopped"
  assert_count '^systemctl --user restart grafana\.service$' 1 "env.d: the monitoring unit is restarted once by the monitoring apply"
  assert_no_docker "restart loki.service" "env.d: an unchanged monitoring unit is only started"
  rm -rf "${tmp}"
}

scenario_podman_redefined_edge_restarts_alone_before_the_window() {
  echo "Scenario: a release that re-defines the edge restarts it alone, before the restart window opens"
  local tmp rc=0
  tmp="$(mktmp)"
  env_d_host "${tmp}"
  write_env_d_bundle "${ENV_D_BUNDLE}" updated old updated
  run_deploy -- "${ENV_D_RUN[@]}" "FAKE_REMOTE_CONFIG=$(hexdig c0ff3)" || rc=$?
  assert_exit 0 "$rc" "edge: the release deploys"
  assert_contains "unit definitions [backend edge]" "edge: the edge counts as re-defined"
  assert_contains "the edge is re-defined: restarted on its own before the restart window opens" \
    "edge: the log says the edge restarts alone"
  assert_contains "one restart window: stopping [backend] and what requires them" \
    "edge: the window names the app unit, not the edge"
  assert_before "systemctl --user restart edge.service" "systemctl --user stop backend.service" \
    "edge: the edge is restarted before the window's stop"
  assert_count '^systemctl --user stop .*edge\.service' 0 "edge: the window never stops the edge"
  assert_count '^systemctl --user restart edge\.service$' 1 "edge: the edge is restarted exactly once"
  rm -rf "${tmp}"
}

scenario_podman_env_d_change_is_rolled_back_with_the_config_tree() {
  echo "Scenario: a failed release puts the previous env.d back together with the previous config tree"
  local tmp rc=0
  tmp="$(mktmp)"
  env_d_host "${tmp}"
  write_env_d_bundle "${ENV_D_BUNDLE}" updated updated
  run_deploy -- "${ENV_D_RUN[@]}" "FAKE_REMOTE_CONFIG=$(hexdig c0ff2)" \
    "FAKE_REMOTE_BACKEND=${PDIG_BACKEND_NEW}" \
    "FAKE_UNHEALTHY_DIGEST=${PDIG_BACKEND_NEW}" || rc=$?
  assert_exit 1 "$rc" "env.d: the failing release exits non-zero"
  assert_contains "restoring previous host config" "env.d: the previous config tree is restored"
  assert_contains "rolled back to previous digest pin successfully" "env.d: the rollback reaches health"
  assert_env_d_says backend 'BACKEND_SETTING=old' "env.d: the previous backend environment is rendered again"
  assert_env_d_says grafana 'GF_ROLE_PATH=old' "env.d: ...and the previous monitoring environment"
  assert_count '^systemctl --user stop backend\.service' 2 "env.d: backend is stopped for the release and again for the rollback"
  assert_no_docker "restart grafana.service" "env.d: a monitoring unit is not restarted for a release that was rolled back"
  rm -rf "${tmp}"
}

# Refuses like render-env-d.py: a ${NAME:?...} the host .env leaves unset writes nothing.
write_strict_env_renderer() {
  cat >"${T_FAKE_BIN}/render-env-d.py" <<'REND'
#!/usr/bin/env bash
set -euo pipefail
printf 'render-env-d %s\n' "$*" >> "${FAKE_DOCKER_LOG}"
env_file="" templates="" out="" prev=""
for a in "$@"; do
  [[ "${prev}" == "--env" ]] && env_file="$a"
  [[ "${prev}" == "--templates" ]] && templates="$a"
  [[ "${prev}" == "--out" ]] && out="$a"
  prev="$a"
done
[[ -n "${env_file}" && -n "${templates}" && -n "${out}" ]] || exit 2
missing=""
for name in $(grep -ho '[$][{][A-Za-z_][A-Za-z0-9_]*:?' "${templates}"/*.env.tmpl | sed 's/^[$][{]//; s/:?$//' | sort -u); do
  grep -q "^${name}=." "${env_file}" || missing="${missing} ${name}"
done
if [[ -n "${missing}" ]]; then
  echo "render-env-d: REFUSING to write - required variables are unset:${missing}" >&2
  exit 1
fi
mkdir -p "${out}"
for t in "${templates}"/*.env.tmpl; do
  [[ -f "${t}" ]] || continue
  cp "${t}" "${out}/$(basename "${t}" .env.tmpl).env"
done
REND
  chmod +x "${T_FAKE_BIN}/render-env-d.py"
}

scenario_podman_unset_required_variable_stops_nothing() {
  echo "Scenario: a release whose env.d needs a variable the host .env lacks is refused before anything stops"
  local tmp rc=0
  tmp="$(mktmp)"
  env_d_host "${tmp}"
  write_strict_env_renderer
  write_env_d_bundle "${ENV_D_BUNDLE}" updated old
  # shellcheck disable=SC2016
  printf 'SPRING_DATASOURCE_USERNAME=${BACKEND_DB_USER:?BACKEND_DB_USER must be set in .env}\n' \
    >>"${ENV_D_BUNDLE}/quadlet/env.d/backend.env.tmpl"
  run_deploy -- "${ENV_D_RUN[@]}" "FAKE_REMOTE_CONFIG=$(hexdig c0ff6)" || rc=$?
  assert_exit 1 "$rc" "required variable: the release is refused"
  assert_contains "rendering ${T_CONFIG_DIR}/env.d from the bundle's templates failed" \
    "required variable: the render refusal is what stops it"
  assert_contains "restoring previous host config" "required variable: the previous config tree is put back"
  assert_count '^systemctl --user (stop|restart|start) ' 0 "required variable: no unit is stopped, restarted or started"
  assert_count '^podman (pull|stop|restart) ' 0 "required variable: no release image is pulled and no container is stopped"
  assert_env_d_says backend 'BACKEND_SETTING=old' "required variable: the running units keep the environment they had"

  printf 'BACKEND_DB_USER=basetool_backend\n' >>"${T_CONFIG_DIR}/basetool.env"
  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy --force -- "${ENV_D_RUN[@]}" "FAKE_REMOTE_CONFIG=$(hexdig c0ff6)" || rc=$?
  assert_exit 0 "$rc" "required variable: once the host .env sets it, the same release deploys"
  assert_env_d_says backend 'BACKEND_SETTING=updated' "required variable: ...with the release's environment"
  rm -rf "${tmp}"
}

# The two loops differ in length: the mirror's rsync quick check compares size and mtime, and both
# files are written within the same second.
acme_loop_host() {
  env_d_host "$1"
  mkdir -p "${T_COMPOSE_DIR}/docker/acme" "${ENV_D_BUNDLE}/docker/acme"
  echo "OLD acme" >"${T_COMPOSE_DIR}/docker/acme/publish-loop.sh"
  echo "NEW acme loop" >"${ENV_D_BUNDLE}/docker/acme/publish-loop.sh"
}

scenario_podman_changed_acme_loop_restarts_acme() {
  echo "Scenario: a release whose only change for acme is its loop script restarts acme; an unchanged loop restarts nothing"
  local tmp rc=0
  tmp="$(mktmp)"
  acme_loop_host "${tmp}"
  run_deploy -- "${ENV_D_RUN[@]}" "FAKE_REMOTE_CONFIG=$(hexdig c0ff4)" || rc=$?
  assert_exit 0 "$rc" "acme loop: the release deploys"
  assert_file_says "${T_COMPOSE_DIR}/docker/acme/publish-loop.sh" "NEW acme loop" "acme loop: the release's loop reaches the host"
  assert_contains "docker/acme differs from the one it replaces → acme is re-defined and restarts with this apply" \
    "acme loop: the log names the changed tree"
  assert_contains "unit definitions [acme]" "acme loop: acme counts as re-defined, and nothing else does"
  assert_count '^systemctl --user stop .*acme\.service' 1 "acme loop: acme is stopped in the restart window"
  assert_docker "systemctl --user start acme.service" "acme loop: ...and started again on the new loop"

  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy -- "${ENV_D_RUN[@]}" "FAKE_REMOTE_CONFIG=$(hexdig c0ff5)" || rc=$?
  assert_exit 0 "$rc" "acme loop: a release with the same loop deploys"
  assert_excludes "docker/acme differs" "acme loop: an unchanged loop is not reported"
  assert_count '^systemctl --user stop .*acme\.service' 0 "acme loop: an unchanged loop does not stop acme"
  rm -rf "${tmp}"
}

scenario_podman_changed_keycloak_tree_restarts_keycloak() {
  echo "Scenario: a release whose only change for keycloak is its mounted docker/keycloak tree restarts keycloak"
  local tmp rc=0
  tmp="$(mktmp)"
  env_d_host "${tmp}"
  mkdir -p "${T_COMPOSE_DIR}/docker/keycloak" "${ENV_D_BUNDLE}/docker/keycloak"
  echo "OLD" >"${T_COMPOSE_DIR}/docker/keycloak/quarkus.properties"
  echo "NEW tracing tls" >"${ENV_D_BUNDLE}/docker/keycloak/quarkus.properties"
  run_deploy -- "${ENV_D_RUN[@]}" "FAKE_REMOTE_CONFIG=$(hexdig c0ff8)" || rc=$?
  assert_exit 0 "$rc" "keycloak tree: the release deploys"
  assert_file_says "${T_COMPOSE_DIR}/docker/keycloak/quarkus.properties" "NEW tracing tls" \
    "keycloak tree: the release's Quarkus properties reach the host"
  assert_contains "docker/keycloak differs from the one it replaces → keycloak is re-defined and restarts with this apply" \
    "keycloak tree: the log names the changed tree"
  assert_contains "unit definitions [keycloak]" "keycloak tree: keycloak counts as re-defined, and nothing else does"
  assert_count '^systemctl --user stop .*keycloak\.service' 1 "keycloak tree: keycloak is stopped in the restart window"
  assert_docker "systemctl --user start keycloak.service" "keycloak tree: ...and started again on the new tree"
  rm -rf "${tmp}"
}

scenario_podman_acme_loop_is_rolled_back_with_the_config_tree() {
  echo "Scenario: a failed release puts the previous acme loop back and restarts acme on it"
  local tmp rc=0
  tmp="$(mktmp)"
  acme_loop_host "${tmp}"
  run_deploy -- "${ENV_D_RUN[@]}" "FAKE_REMOTE_CONFIG=$(hexdig c0ff4)" \
    "FAKE_REMOTE_BACKEND=${PDIG_BACKEND_NEW}" \
    "FAKE_UNHEALTHY_DIGEST=${PDIG_BACKEND_NEW}" || rc=$?
  assert_exit 1 "$rc" "acme loop: the failing release exits non-zero"
  assert_contains "rolled back to previous digest pin successfully" "acme loop: the rollback reaches health"
  assert_file_says "${T_COMPOSE_DIR}/docker/acme/publish-loop.sh" "OLD acme" "acme loop: the previous loop is back on the host"
  assert_count '^systemctl --user stop .*acme\.service' 2 "acme loop: acme is stopped for the release and again for the rollback"
  rm -rf "${tmp}"
}

scenario_podman_acme_is_part_of_the_stack() {
  echo "Scenario: acme is started with the stack, like every other prod-profile service"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  podman_units "${tmp}"
  write_marker "${PMARKER_OLD}"
  mapfile -t pod < <(podman_env)
  mapfile -t conv < <(podman_converged_env)
  : >"${T_DOCKER_LOG}"
  run_deploy -- "${pod[@]}" "${conv[@]}" || rc=$?
  assert_exit 0 "$rc" "podman: a deploy that moves the backend exits 0"
  assert_docker "systemctl --user start acme.service" "podman: an unchanged acme unit is started, so a stopped one comes back"
  assert_no_docker "systemctl --user restart acme.service" "podman: ...and not recreated when its unit did not move"
  assert_count '^systemctl --user stop .*acme\.service' 0 "podman: ...not stopped either"
  rm -rf "${tmp}"
}

scenario_podman_keystore_checked_where_the_unit_mounts_it() {
  echo "Scenario: under Quadlet the keystore pre-flight reads the unit's Volume=, not .env"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  podman_units "${tmp}"
  write_marker "${PMARKER}"
  printf 'BASETOOL_KEYSTORE_HOST_PATH=%s/nowhere.p12\n' "${tmp}" >"${T_CONFIG_DIR}/basetool.env"
  mapfile -t pod < <(podman_env)
  mapfile -t conv < <(podman_converged_env)
  run_deploy -- "${pod[@]}" "${conv[@]}" || rc=$?
  assert_exit 0 "$rc" "podman: a stale .env keystore path does not block a host whose units mount an existing file"
  assert_excludes "nowhere.p12" "podman: ...and is not what the pre-flight looked at"
  rm -rf "${tmp}"
}

scenario_podman_missing_mounted_keystore_refuses() {
  echo "Scenario: ...and a keystore the units mount but the host lacks refuses, even when .env's exists"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  podman_units "${tmp}"
  write_marker "${PMARKER}"
  sed -i "s#^Volume=.*:/run/secrets/keystore.p12:ro\$#Volume=${tmp}/absent.p12:/run/secrets/keystore.p12:ro#" \
    "${T_UNIT_DIR}/backend.container"
  mapfile -t pod < <(podman_env)
  mapfile -t conv < <(podman_converged_env)
  run_deploy -- "${pod[@]}" "${conv[@]}" || rc=$?
  assert_exit 1 "$rc" "podman: a missing mounted keystore refuses before anything is applied"
  assert_contains "required file missing: ${tmp}/absent.p12" "podman: ...and names the path the unit mounts"
  rm -rf "${tmp}"
}

scenario_podman_missing_per_service_keystore_refuses() {
  echo "Scenario: every /run/secrets/*.p12 the units mount is checked, not only the first one"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  podman_units "${tmp}"
  write_marker "${PMARKER}"
  printf 'Volume=%s/tls/ingest.p12:/run/secrets/keystore.p12:ro\n' "${tmp}" >>"${T_UNIT_DIR}/ingest.container"
  printf 'Volume=%s/keystore.p12:/run/secrets/internal-truststore.p12:ro\n' "${tmp}" >>"${T_UNIT_DIR}/ingest.container"
  mapfile -t pod < <(podman_env)
  mapfile -t conv < <(podman_converged_env)
  run_deploy -- "${pod[@]}" "${conv[@]}" || rc=$?
  assert_exit 1 "$rc" "podman: a missing per-service keystore refuses before anything is applied"
  assert_contains "required file missing: ${tmp}/tls/ingest.p12" "podman: ...and names that service's file"
  rm -rf "${tmp}"
}

scenario_podman_missing_edge_trust_anchor_refuses() {
  echo "Scenario: ...and so is the edge's Grafana trust anchor, whose absence would keep the edge down"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  podman_units "${tmp}"
  write_marker "${PMARKER}"
  printf 'Volume=%s/certs/grafana.crt:/etc/nginx/grafana-upstream.crt:ro\n' "${tmp}" >>"${T_UNIT_DIR}/backend.container"
  mapfile -t pod < <(podman_env)
  mapfile -t conv < <(podman_converged_env)
  run_deploy -- "${pod[@]}" "${conv[@]}" || rc=$?
  assert_exit 1 "$rc" "podman: a missing edge trust anchor refuses before anything is applied"
  assert_contains "required file missing: ${tmp}/certs/grafana.crt" "podman: ...and names the file"
  rm -rf "${tmp}"
}

scenario_podman_runs_podman_from_root_dir() {
  echo "Scenario: podman is never run from the caller's working directory"
  local tmp rc=0 first
  tmp="$(mktmp)"
  setup_host "${tmp}"
  podman_units "${tmp}"
  write_marker "${PMARKER}"
  mapfile -t pod < <(podman_env)
  mapfile -t conv < <(podman_converged_env)
  : >"${T_DOCKER_LOG}"
  (cd "${tmp}" && run_deploy -- "${pod[@]}" "${conv[@]}") || rc=$?
  assert_exit 0 "$rc" "podman: a converged stack started by hand exits 0"
  first="$(grep -m1 '^podman-cwd ' "${T_DOCKER_LOG}" || true)"
  if [[ "${first}" == "podman-cwd /" ]]; then
    record 1 "podman: the first podman call runs from /, which the service user can always enter"
  else
    record 0 "podman: the first podman call runs from / (got '${first}')"
  fi
  if grep -qx "podman-cwd ${tmp}" "${T_DOCKER_LOG}"; then
    record 0 "podman: no podman call inherits the caller's working directory"
  else
    record 1 "podman: no podman call inherits the caller's working directory"
  fi
  rm -rf "${tmp}"
}

write_rsync_stub() {
  cat >"${T_FAKE_BIN}/rsync" <<'RSYNC'
#!/usr/bin/env bash
set -euo pipefail
printf 'rsync %s\n' "$*" >> "${FAKE_DOCKER_LOG}"
src="${*: -2:1}"
dst="${*: -1}"
for rule in ${FAKE_RSYNC_FAIL_RULES:-}; do
  if [[ "${src}" == *"${rule%%=>*}"* && "${dst}" == *"${rule#*=>}"* ]]; then
    echo "rsync: [receiver] mkstemp \"${dst}.publish-loop.sh.XXXXXX\" failed: Permission denied (13)" >&2
    echo "rsync error: some files/attrs were not transferred (see previous errors) (code 23) at main.c(1338) [generator=3.4.1]" >&2
    exit 23
  fi
done
rm -rf "${dst}"
mkdir -p "${dst}"
cp -R "${src}." "${dst}"
RSYNC
  chmod +x "${T_FAKE_BIN}/rsync"
}

seed_live_config_tree() {
  local t="$1" u
  mkdir -p "${t}/docker/acme" "${t}/docker/edge" "${t}/monitoring/prometheus" "${t}/quadlet/systemd"
  echo "OLD acme" >"${t}/docker/acme/publish-loop.sh"
  echo "OLD edge" >"${t}/docker/edge/nginx.conf"
  echo "OLD prometheus" >"${t}/monitoring/prometheus/prometheus.yml"
  for u in "${T_UNIT_DIR}"/*.container; do
    cp "${u}" "${t}/quadlet/systemd/"
  done
}

write_mirror_bundle() {
  local b="$1" u
  mkdir -p "${b}/docker/acme" "${b}/docker/edge" "${b}/monitoring/prometheus" "${b}/quadlet/systemd"
  echo "# promoted compose" >"${b}/docker-compose.yml"
  echo "NEW acme" >"${b}/docker/acme/publish-loop.sh"
  echo "NEW edge" >"${b}/docker/edge/nginx.conf"
  echo "NEW prometheus" >"${b}/monitoring/prometheus/prometheus.yml"
  for u in "${T_UNIT_DIR}"/*.container; do
    cp "${u}" "${b}/quadlet/systemd/"
  done
  echo "# NEW release" >>"${b}/quadlet/systemd/backend.container"
}

assert_file_says() {
  local file="$1" want="$2" desc="$3" got
  got="$(head -n 1 "${file}" 2>/dev/null || echo "<missing>")"
  if [[ "${got}" == "${want}" ]]; then
    record 1 "${desc}"
  else
    record 0 "${desc} (${file} says '${got}', expected '${want}')"
  fi
}

assert_failure_metric() {
  if grep -q 'basetool_deploy_last_failure_timestamp [1-9]' "${T_STATE_DIR}/textfile/deploy.prom" 2>/dev/null; then
    record 1 "$1"
  else
    record 0 "$1 (no failure timestamp in deploy.prom)"
  fi
}

scenario_config_mirror_failure_is_recorded_and_undone() {
  echo "Scenario: a mirror that fails halfway through the config apply is recorded, undone and backed off (2026-09-25)"
  local tmp rc=0 target
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_rsync_stub
  seed_live_config_tree "${T_COMPOSE_DIR}"
  local bundle="${tmp}/bundle"
  write_mirror_bundle "${bundle}"
  write_marker "${MARKER}"
  echo "# the previous release's pin record" >"${T_STATE_DIR}/current-digest-pin.yml"
  target="${DIG_BACKEND}|${DIG_FRONTEND}|${DIG_INGEST}|${DIG_CONFIG_NEXT}|${DIG_KCSPI}"
  mapfile -t fake < <(converged_env)

  run_deploy -- "${fake[@]}" "FAKE_CONFIG_BUNDLE=${bundle}" "FAKE_REMOTE_CONFIG=${DIG_CONFIG_NEXT}" \
    "FAKE_RSYNC_FAIL_RULES=config-stage=>/docker/acme" || rc=$?
  assert_exit 23 "$rc" "the tick exits with rsync's own code instead of pretending nothing happened"
  assert_contains "Permission denied (13)" "rsync's own error is in the log"
  assert_contains "FATAL: deploy aborted before the health gate — step 'mirror ${T_COMPOSE_DIR}/docker/acme' failed (exit 23)" \
    "a FATAL line names the step, the path and the exit code"
  assert_failure_metric "the failure metric DeployFailed reads is written"
  if grep -qx "${target} 1 [0-9]*" "${T_STATE_DIR}/failed.digests" 2>/dev/null; then
    record 1 "the failure is recorded for the backoff, against this target"
  else
    record 0 "the failure is recorded for the backoff, against this target"
  fi
  assert_file_says "${T_COMPOSE_DIR}/monitoring/prometheus/prometheus.yml" "OLD prometheus" \
    "a subtree mirrored before the failure is restored"
  assert_file_says "${T_COMPOSE_DIR}/docker/edge/nginx.conf" "OLD edge" \
    "the edge configuration is restored too (it is in the snapshot now)"
  assert_file_says "${T_COMPOSE_DIR}/docker/acme/publish-loop.sh" "OLD acme" "the failed subtree is the previous one"
  assert_file_says "${T_STATE_DIR}/config-previous/docker/edge/nginx.conf" "OLD edge" \
    "config-previous/ holds the previous release, edge included"
  assert_contains "previous host config restored" "the restore says it completed"
  if [[ ! -f "${T_STATE_DIR}/config-apply.incomplete" ]]; then
    record 1 "a completed restore leaves no incomplete-apply marker"
  else
    record 0 "a completed restore leaves no incomplete-apply marker"
  fi
  if grep -q '# NEW release' "${T_UNIT_DIR}/backend.container"; then
    record 0 "the unit directory still holds the previous units"
  else
    record 1 "the unit directory still holds the previous units"
  fi
  if [[ ! -e "${T_UNIT_DIR}/backend.container.d/10-digest-pin.conf" ]] \
    && grep -qx '# the previous release.s pin record' "${T_STATE_DIR}/current-digest-pin.yml"; then
    record 1 "the digest pin is untouched by a failed config apply"
  else
    record 0 "the digest pin is untouched by a failed config apply"
  fi
  assert_no_apply "nothing is started or restarted"

  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy -- "${fake[@]}" "FAKE_CONFIG_BUNDLE=${bundle}" "FAKE_REMOTE_CONFIG=${DIG_CONFIG_NEXT}" \
    "FAKE_RSYNC_FAIL_RULES=config-stage=>/docker/acme" || rc=$?
  assert_exit 0 "$rc" "the next tick inside the backoff window is a quiet skip"
  assert_contains "in backoff window" "and says it is backing off"
  assert_excludes "config changed" "no config is staged while backing off"

  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy --force -- "${fake[@]}" "FAKE_CONFIG_BUNDLE=${bundle}" "FAKE_REMOTE_CONFIG=${DIG_CONFIG_NEXT}" || rc=$?
  assert_exit 0 "$rc" "--force after the fix applies the release"
  assert_file_says "${T_COMPOSE_DIR}/docker/acme/publish-loop.sh" "NEW acme" "the release's acme loop reaches the host"
  if [[ ! -f "${T_STATE_DIR}/failed.digests" ]]; then
    record 1 "the successful retry clears the failure record"
  else
    record 0 "the successful retry clears the failure record"
  fi
  rm -rf "${tmp}"
}

scenario_config_restore_failure_keeps_the_anchor() {
  echo "Scenario: when the restore fails as well, the tick says so and the next one does not snapshot the mixed tree"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_rsync_stub
  seed_live_config_tree "${T_COMPOSE_DIR}"
  local bundle="${tmp}/bundle"
  write_mirror_bundle "${bundle}"
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)

  run_deploy -- "${fake[@]}" "FAKE_CONFIG_BUNDLE=${bundle}" "FAKE_REMOTE_CONFIG=${DIG_CONFIG_NEXT}" \
    "FAKE_RSYNC_FAIL_RULES=config-stage=>/code/quadlet config-previous=>/code/monitoring" || rc=$?
  assert_exit 23 "$rc" "the tick exits non-zero"
  assert_contains "restoring the previous host config FAILED" "the failed restore is reported"
  assert_contains "INCONSISTENT" "and the operator is told the tree is mixed"
  assert_failure_metric "the failure metric is written although the restore failed"
  if [[ -f "${T_STATE_DIR}/config-apply.incomplete" ]]; then
    record 1 "the incomplete-apply marker stays"
  else
    record 0 "the incomplete-apply marker stays"
  fi

  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy --force -- "${fake[@]}" "FAKE_CONFIG_BUNDLE=${bundle}" "FAKE_REMOTE_CONFIG=${DIG_CONFIG_NEXT}" || rc=$?
  assert_exit 0 "$rc" "the retry applies the release"
  assert_contains "keeping ${T_STATE_DIR}/config-previous as the rollback anchor" \
    "the retry does not snapshot the half-applied tree"
  assert_file_says "${T_STATE_DIR}/config-previous/docker/edge/nginx.conf" "OLD edge" \
    "config-previous/ still holds the last consistent release"
  if [[ ! -f "${T_STATE_DIR}/config-apply.incomplete" ]]; then
    record 1 "a completed apply clears the marker"
  else
    record 0 "a completed apply clears the marker"
  fi
  rm -rf "${tmp}"
}

scenario_pull_failure_after_config_apply_is_undone() {
  echo "Scenario: a pull that fails after the config was applied puts the config AND the pin back"
  local tmp rc=0 dig_new pin
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_rsync_stub
  seed_live_config_tree "${T_COMPOSE_DIR}"
  local bundle="${tmp}/bundle"
  write_mirror_bundle "${bundle}"
  write_marker "${MARKER}"
  printf 'services:\n  backend:\n    image: %s\n  frontend:\n    image: %s\n  ingest:\n    image: %s\n' \
    "${REPO_BACKEND}" "${REPO_FRONTEND}" "${REPO_INGEST}" >"${T_STATE_DIR}/current-digest-pin.yml"
  pin="${T_UNIT_DIR}/backend.container.d/10-digest-pin.conf"
  mkdir -p "${pin%/*}"
  printf '[Container]\nImage=%s\n' "${REPO_BACKEND}" >"${pin}"
  dig_new="$(hexdig beef2)"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "FAKE_CONFIG_BUNDLE=${bundle}" "FAKE_REMOTE_CONFIG=${DIG_CONFIG_NEXT}" \
    "FAKE_REMOTE_BACKEND=${dig_new}" "FAKE_PULL_RC=1" || rc=$?
  assert_exit 1 "$rc" "a failed pull exits non-zero"
  assert_contains "step 'pull the release images' failed (exit 1)" "the FATAL line names the pull"
  assert_failure_metric "the failure metric is written"
  assert_file_says "${T_COMPOSE_DIR}/docker/edge/nginx.conf" "OLD edge" "the applied config tree is put back"
  if grep -q "${dig_new}" "${pin}" 2>/dev/null; then
    record 0 "the drop-in no longer binds the release that was never pulled"
  elif grep -q "${DIG_BACKEND}" "${pin}" 2>/dev/null; then
    record 1 "the drop-in no longer binds the release that was never pulled"
  else
    record 0 "the drop-in no longer binds the release that was never pulled (drop-in missing)"
  fi
  assert_no_apply "nothing is started or restarted"
  rm -rf "${tmp}"
}

scenario_config_preflight_refuses_an_unwritable_subtree() {
  echo "Scenario: a subtree the deploy account cannot write is refused before anything changes"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  seed_live_config_tree "${T_COMPOSE_DIR}"
  local bundle="${tmp}/bundle"
  write_mirror_bundle "${bundle}"
  write_marker "${MARKER}"
  chmod 0555 "${T_COMPOSE_DIR}/docker/acme"
  if [[ -w "${T_COMPOSE_DIR}/docker/acme" ]]; then
    echo "  skip - this runner cannot make a directory unwritable (root, or a noacl mount)"
    chmod 0755 "${T_COMPOSE_DIR}/docker/acme"
    rm -rf "${tmp}"
    return 0
  fi
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "FAKE_CONFIG_BUNDLE=${bundle}" "FAKE_REMOTE_CONFIG=${DIG_CONFIG_NEXT}" || rc=$?
  chmod 0755 "${T_COMPOSE_DIR}/docker/acme"
  assert_exit 1 "$rc" "the pre-flight refuses"
  assert_contains "PRE-FLIGHT: ${T_COMPOSE_DIR}/docker/acme is not owned or not writable" \
    "and names the directory"
  assert_failure_metric "the refusal is a recorded failure"
  assert_file_says "${T_COMPOSE_DIR}/monitoring/prometheus/prometheus.yml" "OLD prometheus" \
    "no subtree was mirrored"
  if [[ ! -d "${T_STATE_DIR}/config-previous" ]]; then
    record 1 "not even the snapshot was taken"
  else
    record 0 "not even the snapshot was taken"
  fi
  rm -rf "${tmp}"
}

scenario_carve_out_leaves_no_pin_behind() {
  echo "Scenario: a gated stateful-infra change refuses without writing the pin or a failure"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_infra_units "${T_COMPOSE_DIR}" 26.6 \
    aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa
  local bundle="${tmp}/bundle"
  write_infra_units "${bundle}" 26.7 \
    bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "FAKE_CONFIG_BUNDLE=${bundle}" "FAKE_REMOTE_CONFIG=${DIG_CONFIG_NEXT}" \
    "FAKE_REMOTE_BACKEND=$(hexdig beef3)" || rc=$?
  assert_exit 3 "$rc" "the carve-out refuses"
  assert_contains "CARVE-OUT" "and says why"
  if [[ ! -e "${T_UNIT_DIR}/backend.container.d/10-digest-pin.conf" && ! -e "${T_STATE_DIR}/current-digest-pin.yml" ]]; then
    record 1 "no digest pin is written for a release the gate held back"
  else
    record 0 "no digest pin is written for a release the gate held back"
  fi
  assert_excludes "FATAL: deploy aborted" "a deliberate refusal is not recorded as a failure"
  if [[ ! -f "${T_STATE_DIR}/failed.digests" ]]; then
    record 1 "and puts nothing into the backoff"
  else
    record 0 "and puts nothing into the backoff"
  fi
  rm -rf "${tmp}"
}

DIG_KCSPI_OLD="$(hexdig 5b0)"
DIG_BACKEND_OLD="$(hexdig ba5e)"
DIG_FRONTEND_OLD="$(hexdig f00d)"
DIG_INGEST_OLD="$(hexdig 0dd)"

spi_host() {
  local tmp="$1" b="$2" f="$3" i="$4" svc ref
  setup_host "${tmp}"
  mkdir -p "${T_COMPOSE_DIR}/keycloak/providers"
  echo "OLD jar" >"${T_COMPOSE_DIR}/keycloak/providers/keycloak-spi.jar"
  {
    printf 'services:\n'
    for svc in backend frontend ingest; do
      case "${svc}" in
        backend) ref="ghcr.io/krt-profit/basetool-backend@${b}" ;;
        frontend) ref="ghcr.io/krt-profit/basetool-frontend@${f}" ;;
        ingest) ref="ghcr.io/krt-profit/basetool-ingest@${i}" ;;
      esac
      printf '  %s:\n    image: %s\n' "${svc}" "${ref}"
      mkdir -p "${T_UNIT_DIR}/${svc}.container.d"
      printf '# Written by deploy.sh. The digest this release pinned; do not edit.\n[Container]\nImage=%s\n' "${ref}" \
        >"${T_UNIT_DIR}/${svc}.container.d/10-digest-pin.conf"
    done
  } >"${T_STATE_DIR}/current-digest-pin.yml"
  write_marker "${b}|${f}|${i}|${DIG_CONFIG}|${DIG_KCSPI_OLD}"
  T_DOWN="${tmp}/units-down"
}

spi_env() {
  converged_env
  printf '%s\n' \
    "FAKE_KCSPI_JAR=NEW jar" \
    "FAKE_UNIT_DOWN_FILE=${T_DOWN}" \
    "FAKE_REQUIRED_BY_keycloak=backend ingest frontend" \
    "FAKE_REQUIRED_BY_backend=ingest frontend" \
    "FAKE_REQUIRED_BY_db_keycloak=keycloak backend ingest frontend" \
    "FAKE_REQUIRED_BY_db_backend=backend ingest frontend" \
    "FAKE_REQUIRED_BY_redis_session=frontend" \
    "FAKE_REQUIRED_BY_redis_shared=ingest"
}

assert_nothing_down() {
  if [[ ! -s "${T_DOWN}" ]]; then
    record 1 "$1"
  else
    record 0 "$1 (still down: $(tr '\n' ' ' <"${T_DOWN}"))"
  fi
}

assert_starts() {
  local unit="$1" want="$2" desc="$3" got
  got="$(grep -cx "${unit}" "${T_DOWN}.starts" 2>/dev/null || true)"
  if [[ "${got:-0}" -eq "${want}" ]]; then
    record 1 "${desc}"
  else
    record 0 "${desc} (${unit} started ${got:-0} time(s), expected ${want}; starts: $(tr '\n' ' ' <"${T_DOWN}.starts" 2>/dev/null))"
  fi
}

assert_count() {
  local pattern="$1" want="$2" desc="$3" got
  got="$(grep -cE -- "${pattern}" "${T_DOCKER_LOG}" || true)"
  if [[ "${got:-0}" -eq "${want}" ]]; then
    record 1 "${desc}"
  else
    record 0 "${desc} ('${pattern}' matched ${got:-0} time(s), expected ${want})"
  fi
}

assert_marker() {
  if grep -qxF "$1" "${T_STATE_DIR}/last-deployed.digests" 2>/dev/null; then
    record 1 "$2"
  else
    record 0 "$2 (marker is '$(cat "${T_STATE_DIR}/last-deployed.digests" 2>/dev/null)')"
  fi
}

assert_pin_binds() {
  if grep -q "@${2}\$" "${T_UNIT_DIR}/${1}.container.d/10-digest-pin.conf" 2>/dev/null; then
    record 1 "$3"
  else
    record 0 "$3 ($(tail -n 1 "${T_UNIT_DIR}/${1}.container.d/10-digest-pin.conf" 2>/dev/null))"
  fi
}

assert_metric_set() {
  if grep -q "^${1} [1-9]" "${T_STATE_DIR}/textfile/deploy.prom" 2>/dev/null; then
    record 1 "$2"
  else
    record 0 "$2 (no ${1} stamp in deploy.prom)"
  fi
}

assert_no_success_stamp() {
  if grep -q 'basetool_deploy_last_success_timestamp 0$' "${T_STATE_DIR}/textfile/deploy.prom" 2>/dev/null; then
    record 1 "$1"
  else
    record 0 "$1"
  fi
}

scenario_spi_and_apps_move_in_one_restart_window() {
  echo "Scenario: a release that moves the provider JAR AND the app images restarts each unit once, keycloak on the new JAR"
  local tmp rc=0
  tmp="$(mktmp)"
  spi_host "${tmp}" "${DIG_BACKEND_OLD}" "${DIG_FRONTEND_OLD}" "${DIG_INGEST_OLD}"
  mapfile -t fake < <(spi_env)
  run_deploy -- "${fake[@]}" || rc=$?
  assert_exit 0 "$rc" "one window: the deploy succeeds"
  assert_contains "keycloak-spi changed" "one window: the moved JAR is noticed"
  assert_file_says "${T_COMPOSE_DIR}/keycloak/providers/keycloak-spi.jar" "NEW jar" "one window: the new JAR is live"
  assert_docker "keycloak-jar-at-start NEW jar" "one window: keycloak starts on the NEW JAR"
  assert_no_docker "keycloak-jar-at-start OLD jar" "one window: ...and never on the old one"
  assert_starts keycloak 1 "one window: keycloak is started once"
  assert_starts backend 1 "one window: backend is started once"
  assert_starts ingest 1 "one window: ingest is started once, not again after backend's restart"
  assert_starts frontend 1 "one window: frontend is started once, not again after backend's restart"
  assert_before "systemctl --user start frontend.service" "systemctl --user start ingest.service" \
    "one window: frontend starts before ingest, so members do not wait for ingest's start"
  assert_count '^systemctl --user stop ' 1 "one window: the re-defined units go down in ONE stop"
  assert_count '^systemctl --user restart (keycloak|backend|ingest|frontend)\.service' 0 \
    "one window: no stack unit is restarted (a restart travels along Requires= and re-runs dependents)"
  assert_nothing_down "one window: no application unit is left stopped"
  assert_contains "release parts: images [backend frontend ingest]" "one window: the log names the images that move"
  assert_contains "provider JAR: yes" "one window: ...and the JAR"
  assert_contains "keycloak-spi provider JAR applied with the release" "one window: the JAR is reported applied with the release"
  assert_contains "deploy successful" "one window: success is reported"
  assert_contains "restart window closed after " "one window: the log names how long the window was"
  assert_restart_window_metric yes "one window: the window's length is exported"
  assert_marker "${MARKER}" "one window: the marker advances to the new images AND the new JAR"
  rm -rf "${tmp}"
}

scenario_apps_only_restart_each_unit_once() {
  echo "Scenario: a release that re-pins backend, frontend and ingest restarts each of them once, and keycloak not at all"
  local tmp rc=0
  tmp="$(mktmp)"
  spi_host "${tmp}" "${DIG_BACKEND_OLD}" "${DIG_FRONTEND_OLD}" "${DIG_INGEST_OLD}"
  write_marker "${DIG_BACKEND_OLD}|${DIG_FRONTEND_OLD}|${DIG_INGEST_OLD}|${DIG_CONFIG}|${DIG_KCSPI}"
  mapfile -t fake < <(spi_env)
  run_deploy -- "${fake[@]}" || rc=$?
  assert_exit 0 "$rc" "apps only: the deploy succeeds"
  assert_starts backend 1 "apps only: backend is started once"
  assert_starts ingest 1 "apps only: ingest is started once (#2072's finding: it was restarted again after backend)"
  assert_starts frontend 1 "apps only: frontend is started once (#2072's finding: it was restarted again after backend)"
  assert_starts keycloak 0 "apps only: an unchanged JAR does not recreate keycloak"
  assert_no_docker "keycloak.service backend" "apps only: keycloak is not in the stop"
  assert_no_docker "restart keycloak.service" "apps only: ...and not restarted"
  assert_no_docker "stop keycloak.service" "apps only: ...and not stopped"
  assert_file_says "${T_COMPOSE_DIR}/keycloak/providers/keycloak-spi.jar" "OLD jar" "apps only: the JAR is untouched"
  assert_contains "provider JAR: no" "apps only: the log says the JAR did not move"
  assert_nothing_down "apps only: no application unit is left stopped"
  rm -rf "${tmp}"
}

scenario_spi_only_is_the_whole_apply() {
  echo "Scenario: a release that moves only the provider JAR is one keycloak stop and one start of the stack"
  local tmp rc=0
  tmp="$(mktmp)"
  spi_host "${tmp}" "${DIG_BACKEND}" "${DIG_FRONTEND}" "${DIG_INGEST}"
  mapfile -t fake < <(spi_env)
  run_deploy -- "${fake[@]}" || rc=$?
  assert_exit 0 "$rc" "jar only: the deploy succeeds"
  assert_docker "systemctl --user stop keycloak.service" "jar only: keycloak (and what requires it) is stopped"
  assert_count '^systemctl --user stop ' 1 "jar only: once"
  assert_docker "keycloak-jar-at-start NEW jar" "jar only: keycloak starts on the new JAR"
  assert_starts keycloak 1 "jar only: keycloak is started once"
  assert_starts backend 1 "jar only: backend comes back once"
  assert_starts ingest 1 "jar only: ingest comes back once"
  assert_starts frontend 1 "jar only: frontend comes back once"
  assert_contains "release parts: images [none]" "jar only: no image moves"
  assert_nothing_down "jar only: no application unit is left stopped"
  assert_marker "${MARKER}" "jar only: the marker advances to the new JAR"
  rm -rf "${tmp}"
}

scenario_spi_same_jar_under_a_new_digest_restarts_nothing() {
  echo "Scenario: a release whose provider-JAR bundle moved but whose JAR is byte-identical to the live one swaps nothing and restarts nothing"
  local tmp rc=0
  tmp="$(mktmp)"
  spi_host "${tmp}" "${DIG_BACKEND}" "${DIG_FRONTEND}" "${DIG_INGEST}"
  echo "N-1 jar" >"${T_STATE_DIR}/keycloak-spi-previous.jar"
  mapfile -t fake < <(spi_env)
  run_deploy -- "${fake[@]}" "FAKE_KCSPI_JAR=OLD jar" || rc=$?
  assert_exit 0 "$rc" "same jar: the deploy succeeds"
  assert_contains "keycloak-spi changed" "same jar: the moved bundle digest is noticed"
  assert_contains "provider JAR is byte-identical to the live one" "same jar: ...and the staged JAR found identical"
  assert_contains "provider JAR: no" "same jar: the release parts do not count the JAR as a change"
  assert_count '^systemctl --user stop ' 0 "same jar: nothing is stopped"
  assert_starts keycloak 0 "same jar: keycloak is not restarted"
  assert_starts backend 0 "same jar: ...nor backend, which requires it"
  assert_starts frontend 0 "same jar: ...nor frontend"
  assert_file_says "${T_COMPOSE_DIR}/keycloak/providers/keycloak-spi.jar" "OLD jar" "same jar: the live JAR is untouched"
  assert_file_says "${T_STATE_DIR}/keycloak-spi-previous.jar" "N-1 jar" \
    "same jar: keycloak-spi-previous.jar is not rotated onto an identical JAR"
  if [[ ! -e "${T_STATE_DIR}/keycloak-spi-stage.jar" ]]; then
    record 1 "same jar: the staged JAR is removed"
  else
    record 0 "same jar: the staged JAR is removed"
  fi
  assert_contains "deploy successful" "same jar: success is reported"
  assert_marker "${MARKER}" "same jar: the marker records the new bundle digest, so the next tick is a no-op"
  rm -rf "${tmp}"
}

scenario_spi_gate_failure_rolls_back_images_and_jar() {
  echo "Scenario: keycloak failing on the new JAR rolls back the app images AND the JAR, in one rollback"
  local tmp rc=0
  tmp="$(mktmp)"
  spi_host "${tmp}" "${DIG_BACKEND_OLD}" "${DIG_FRONTEND_OLD}" "${DIG_INGEST_OLD}"
  mapfile -t fake < <(spi_env)
  run_deploy -- "${fake[@]}" "FAKE_STUCK_UNITS=keycloak" "FAKE_STUCK_WITH_JAR=NEW jar" || rc=$?
  assert_exit 1 "$rc" "rollback: the run fails"
  assert_excludes "deploy successful" "rollback: success is never reported"
  assert_contains "did not come up, in start order: [keycloak backend frontend ingest]" \
    "rollback: the log names what did not come up, keycloak first"
  assert_contains "KEYCLOAK did not come up, and the provider JAR is the only part of this release that changed keycloak" \
    "rollback: the log says the JAR is the likely cause"
  assert_contains "this release changed: images [backend frontend ingest]" "rollback: ...and what else the release changed"
  assert_file_says "${T_COMPOSE_DIR}/keycloak/providers/keycloak-spi.jar" "OLD jar" "rollback: the previous JAR is live again"
  assert_pin_binds backend "${DIG_BACKEND_OLD}" "rollback: backend is bound to the previous image again"
  assert_pin_binds frontend "${DIG_FRONTEND_OLD}" "rollback: frontend is bound to the previous image again"
  assert_docker "keycloak-jar-at-start OLD jar" "rollback: keycloak comes back on the previous JAR"
  assert_contains "rolled back to previous digest pin successfully — the previous app digests + provider JAR are live again" \
    "rollback: one rollback names both parts"
  assert_nothing_down "rollback: no application unit is left stopped"
  assert_metric_set basetool_deploy_last_rollback_timestamp "rollback: the rollback metric is written"
  assert_no_success_stamp "rollback: no success timestamp is written"
  if grep -q "^${MARKER} 1 " "${T_STATE_DIR}/failed.digests" 2>/dev/null; then
    record 1 "rollback: the failure is recorded for the backoff, against the whole target"
  else
    record 0 "rollback: the failure is recorded for the backoff, against the whole target ($(cat "${T_STATE_DIR}/failed.digests" 2>/dev/null))"
  fi
  assert_marker "${DIG_BACKEND_OLD}|${DIG_FRONTEND_OLD}|${DIG_INGEST_OLD}|${DIG_CONFIG}|${DIG_KCSPI_OLD}" \
    "rollback: the marker stays on the previous release"
  rm -rf "${tmp}"
}

scenario_spi_app_failure_rolls_back_both_and_says_it_cannot_tell() {
  echo "Scenario: an app unit failing in a release that also moved the JAR rolls both back and says it cannot tell which"
  local tmp rc=0
  tmp="$(mktmp)"
  spi_host "${tmp}" "${DIG_BACKEND_OLD}" "${DIG_FRONTEND_OLD}" "${DIG_INGEST_OLD}"
  mapfile -t fake < <(spi_env)
  run_deploy -- "${fake[@]}" "FAKE_STUCK_UNITS=frontend" "FAKE_STUCK_WITH_JAR=NEW jar" || rc=$?
  assert_exit 1 "$rc" "app failure: the run fails"
  assert_contains "keycloak is up on the new provider JAR; the first unit that did not come up is frontend (its image changed: yes)" \
    "app failure: the log names frontend and that keycloak came up"
  assert_contains "cannot tell which of them it was" "app failure: ...and says the blame is not exact"
  assert_file_says "${T_COMPOSE_DIR}/keycloak/providers/keycloak-spi.jar" "OLD jar" "app failure: the JAR is rolled back too"
  assert_pin_binds frontend "${DIG_FRONTEND_OLD}" "app failure: frontend is bound to the previous image again"
  assert_nothing_down "app failure: no application unit is left stopped"
  assert_excludes "deploy successful" "app failure: success is never reported"
  rm -rf "${tmp}"
}

scenario_spi_only_failure_blames_the_jar() {
  echo "Scenario: keycloak failing in a release whose only change is the JAR names the JAR as the cause"
  local tmp rc=0
  tmp="$(mktmp)"
  spi_host "${tmp}" "${DIG_BACKEND}" "${DIG_FRONTEND}" "${DIG_INGEST}"
  mapfile -t fake < <(spi_env)
  run_deploy -- "${fake[@]}" "FAKE_STUCK_UNITS=keycloak" "FAKE_STUCK_WITH_JAR=NEW jar" || rc=$?
  assert_exit 1 "$rc" "jar only, failed: the run fails"
  assert_contains "the provider JAR is the ONLY change in this release — the JAR is the cause" \
    "jar only, failed: the log names the JAR"
  assert_file_says "${T_COMPOSE_DIR}/keycloak/providers/keycloak-spi.jar" "OLD jar" "jar only, failed: the previous JAR is live again"
  assert_contains "rolled back to previous digest pin successfully" "jar only, failed: the rollback reaches health"
  assert_nothing_down "jar only, failed: no application unit is left stopped"
  assert_metric_set basetool_deploy_last_rollback_timestamp "jar only, failed: the rollback metric is written"
  if grep -q "^${MARKER} 1 " "${T_STATE_DIR}/failed.digests" 2>/dev/null; then
    record 1 "jar only, failed: the failure is recorded for the backoff"
  else
    record 0 "jar only, failed: the failure is recorded for the backoff"
  fi
  rm -rf "${tmp}"
}

scenario_spi_rollback_that_does_not_heal_says_so() {
  echo "Scenario: a unit broken whatever the JAR fails the release, and the rollback says it did not heal"
  local tmp rc=0
  tmp="$(mktmp)"
  spi_host "${tmp}" "${DIG_BACKEND}" "${DIG_FRONTEND}" "${DIG_INGEST}"
  mapfile -t fake < <(spi_env)
  run_deploy -- "${fake[@]}" "FAKE_STUCK_UNITS=ingest" "FAKE_STUCK_AFTER_KEYCLOAK_RESTART=true" || rc=$?
  assert_exit 1 "$rc" "no heal: the run fails"
  assert_file_says "${T_COMPOSE_DIR}/keycloak/providers/keycloak-spi.jar" "OLD jar" "no heal: the previous JAR is live again"
  assert_contains "rollback ALSO failed — did not come up: [ingest]" "no heal: the log says the rollback did not heal, and what"
  assert_excludes "rolled back to previous digest pin successfully" "no heal: ...and does not claim it did"
  assert_excludes "deploy successful" "no heal: success is never reported"
  assert_metric_set basetool_deploy_last_rollback_timestamp "no heal: the rollback metric is written"
  rm -rf "${tmp}"
}

scenario_spi_extraction_failure_is_recorded() {
  echo "Scenario: a provider JAR that cannot be extracted is a recorded failure, and nothing on the host changes"
  local tmp rc=0
  tmp="$(mktmp)"
  spi_host "${tmp}" "${DIG_BACKEND_OLD}" "${DIG_FRONTEND_OLD}" "${DIG_INGEST_OLD}"
  mapfile -t fake < <(spi_env)
  run_deploy -- "${fake[@]}" "FAKE_KCSPI_JAR=" || rc=$?
  assert_exit 1 "$rc" "extraction: the run fails"
  assert_contains "FATAL: deploy aborted before the health gate — step 'extract the keycloak-spi provider JAR' failed" \
    "extraction: the log names the step"
  assert_failure_metric "extraction: the failure metric DeployFailed reads is written (#2072's finding: it was silent)"
  if grep -q "^${MARKER} 1 " "${T_STATE_DIR}/failed.digests" 2>/dev/null; then
    record 1 "extraction: the failure is recorded for the backoff"
  else
    record 0 "extraction: the failure is recorded for the backoff"
  fi
  assert_file_says "${T_COMPOSE_DIR}/keycloak/providers/keycloak-spi.jar" "OLD jar" "extraction: the live JAR is untouched"
  assert_pin_binds backend "${DIG_BACKEND_OLD}" "extraction: no pin was moved"
  assert_count '^systemctl --user (start|restart|stop) ' 0 "extraction: no unit was touched"
  rm -rf "${tmp}"
}

heal_host() {
  spi_host "$1" "${DIG_BACKEND}" "${DIG_FRONTEND}" "${DIG_INGEST}"
  write_marker "${MARKER}"
}

assert_health_stamp() {
  local metric="$1" want="$2" desc="$3" got=no
  if grep -q "^${metric} [1-9]" "${T_STATE_DIR}/textfile/deploy-health.prom" 2>/dev/null; then
    got=yes
  fi
  if [[ "${got}" == "${want}" ]]; then
    record 1 "${desc}"
  else
    record 0 "${desc} (${metric} stamped: ${got}, expected ${want})"
  fi
}

scenario_heal_unhealthy_backend_restarts_it_and_its_dependents_once() {
  echo "Scenario: an unhealthy backend is healed in one window -- backend, ingest and frontend start once, keycloak not at all"
  local tmp rc=0
  tmp="$(mktmp)"
  heal_host "${tmp}"
  mapfile -t fake < <(spi_env)
  run_deploy -- "${fake[@]}" "FAKE_STATE_backend=running/unhealthy" || rc=$?
  assert_exit 0 "$rc" "heal backend: the heal succeeds"
  assert_contains "targeted restart (not a release rollback)" "heal backend: the runtime-health path is taken"
  assert_starts backend 1 "heal backend: backend is started once"
  assert_starts ingest 1 "heal backend: ingest, which requires it, is started once"
  assert_starts frontend 1 "heal backend: frontend, which requires it, is started once"
  assert_starts keycloak 0 "heal backend: keycloak, which backend requires, is not touched"
  assert_count '^systemctl --user stop ' 1 "heal backend: one stop"
  assert_docker "systemctl --user stop backend.service" "heal backend: ...naming backend"
  assert_no_docker "stop keycloak.service" "heal backend: keycloak is not stopped"
  assert_count '^systemctl --user restart ' 0 \
    "heal backend: nothing is restarted (a restart returns before its dependents are back)"
  assert_nothing_down "heal backend: frontend and ingest are back before success is written (#2072's shape: they had no container)"
  assert_contains "health drift resolved" "heal backend: resolution is reported"
  assert_health_stamp basetool_deploy_last_stack_healthy_timestamp yes "heal backend: the healthy heartbeat is stamped"
  assert_health_stamp basetool_deploy_last_health_restart_failed_timestamp no "heal backend: no restart failure is stamped"
  assert_restart_window_metric yes "heal backend: the heal window's length is exported"
  assert_no_docker "podman pull" "heal backend: nothing is pulled"
  assert_no_docker "cosign verify" "heal backend: nothing is re-verified"
  rm -rf "${tmp}"
}

scenario_heal_unhealthy_backend_and_frontend_starts_frontend_once() {
  echo "Scenario: an unhealthy backend AND frontend are healed in one window -- frontend is not started a second time"
  local tmp rc=0
  tmp="$(mktmp)"
  heal_host "${tmp}"
  mapfile -t fake < <(spi_env)
  run_deploy -- "${fake[@]}" "FAKE_STATE_backend=running/unhealthy" "FAKE_STATE_frontend=running/unhealthy" || rc=$?
  assert_exit 0 "$rc" "heal two: the heal succeeds"
  assert_starts backend 1 "heal two: backend is started once"
  assert_starts ingest 1 "heal two: ingest is started once"
  assert_starts frontend 1 "heal two: frontend is started once, not again after backend's restart brought it back"
  assert_starts keycloak 0 "heal two: keycloak is not touched"
  assert_count '^systemctl --user stop ' 1 "heal two: both go down in one stop"
  assert_count '^systemctl --user restart ' 0 "heal two: nothing is restarted"
  assert_nothing_down "heal two: nothing is left stopped"
  rm -rf "${tmp}"
}

scenario_heal_unhealthy_frontend_touches_nothing_it_requires() {
  echo "Scenario: an unhealthy frontend is healed alone -- backend, keycloak and the Redis instances are not restarted"
  local tmp rc=0
  tmp="$(mktmp)"
  heal_host "${tmp}"
  mapfile -t fake < <(spi_env)
  run_deploy -- "${fake[@]}" "FAKE_STATE_frontend=running/unhealthy" || rc=$?
  assert_exit 0 "$rc" "heal frontend: the heal succeeds"
  assert_starts frontend 1 "heal frontend: frontend is started once"
  assert_starts backend 0 "heal frontend: backend is not touched"
  assert_starts keycloak 0 "heal frontend: keycloak is not touched"
  assert_starts ingest 0 "heal frontend: ingest is not touched"
  assert_starts redis-session 0 "heal frontend: redis-session is not touched"
  assert_starts redis-shared 0 "heal frontend: redis-shared is not touched"
  assert_no_docker "stop backend.service" "heal frontend: backend is not stopped"
  assert_no_docker "stop keycloak.service" "heal frontend: keycloak is not stopped"
  assert_count '^systemctl --user restart ' 0 "heal frontend: nothing is restarted"
  assert_nothing_down "heal frontend: nothing is left stopped"
  rm -rf "${tmp}"
}

scenario_heal_that_fails_is_recorded_after_the_wait() {
  echo "Scenario: a heal whose backend does not come back records the failure, names what did not come up, and rolls nothing back"
  local tmp rc=0
  tmp="$(mktmp)"
  heal_host "${tmp}"
  mapfile -t fake < <(spi_env)
  run_deploy -- "${fake[@]}" "FAKE_STATE_backend=running/unhealthy" \
    "FAKE_STUCK_UNITS=backend" "FAKE_STUCK_WITH_JAR=OLD jar" || rc=$?
  assert_exit 1 "$rc" "heal fails: the run fails"
  assert_contains "did NOT restore health (attempt #1)" "heal fails: the failure is reported"
  assert_contains "health drift: did not come up, in start order: [backend frontend ingest]" \
    "heal fails: the log names what did not come up, in start order"
  assert_restart_window_metric no "heal fails: a window that did not close healthy is not exported"
  assert_excludes "health drift resolved" "heal fails: resolution is not claimed"
  assert_excludes "rolling back" "heal fails: no release rollback"
  assert_health_stamp basetool_deploy_last_health_restart_failed_timestamp yes \
    "heal fails: the health-restart-failed gauge DeployHealthRestartFailing reads is stamped"
  assert_health_stamp basetool_deploy_last_stack_healthy_timestamp no "heal fails: the healthy heartbeat is not stamped"
  if [[ ! -f "${T_STATE_DIR}/textfile/deploy.prom" ]] \
    || ! grep -q 'basetool_deploy_last_rollback_timestamp [1-9]' "${T_STATE_DIR}/textfile/deploy.prom"; then
    record 1 "heal fails: no DeployRolledBack metric"
  else
    record 0 "heal fails: no DeployRolledBack metric"
  fi
  if grep -qF "${MARKER} 1 " "${T_STATE_DIR}/health-restart.digests" 2>/dev/null; then
    record 1 "heal fails: the heal backoff records attempt 1"
  else
    record 0 "heal fails: the heal backoff records attempt 1"
  fi
  assert_starts backend 0 "heal fails: backend was never started (stuck)"
  assert_count '^systemctl --user restart ' 0 "heal fails: nothing is restarted"
  rm -rf "${tmp}"
}

scenario_missing_frontend_and_ingest_are_started_not_restarted() {
  echo "Scenario: frontend and ingest with no container are started once; backend and keycloak are not touched"
  local tmp rc=0
  tmp="$(mktmp)"
  heal_host "${tmp}"
  printf 'frontend\ningest\n' >"${T_DOWN}"
  mapfile -t fake < <(spi_env)
  run_deploy -- "${fake[@]}" "FAKE_PS_frontend=" "FAKE_PS_ingest=" || rc=$?
  assert_exit 0 "$rc" "missing two: the re-apply succeeds"
  assert_contains "drift: frontend: no container" "missing two: frontend is reported"
  assert_contains "re-applying" "missing two: the structural path is taken"
  assert_starts frontend 1 "missing two: frontend is started once"
  assert_starts ingest 1 "missing two: ingest is started once"
  assert_starts backend 0 "missing two: backend, which they require, is not restarted"
  assert_starts keycloak 0 "missing two: keycloak is not restarted"
  assert_count '^systemctl --user (stop|restart) ' 0 "missing two: nothing is stopped or restarted"
  assert_nothing_down "missing two: nothing is left stopped"
  assert_contains "deploy successful" "missing two: success is reported"
  assert_health_stamp basetool_deploy_last_stack_healthy_timestamp yes "missing two: the healthy heartbeat is stamped"
  rm -rf "${tmp}"
}

scenario_missing_backend_is_started_not_restarted() {
  echo "Scenario: a backend with no container is started once; nothing else is touched"
  local tmp rc=0
  tmp="$(mktmp)"
  heal_host "${tmp}"
  printf 'backend\n' >"${T_DOWN}"
  mapfile -t fake < <(spi_env)
  run_deploy -- "${fake[@]}" "FAKE_PS_backend=" || rc=$?
  assert_exit 0 "$rc" "missing backend: the re-apply succeeds"
  assert_contains "drift: backend: no container" "missing backend: backend is reported"
  assert_starts backend 1 "missing backend: backend is started once"
  assert_starts ingest 0 "missing backend: ingest is not restarted"
  assert_starts frontend 0 "missing backend: frontend is not restarted"
  assert_starts keycloak 0 "missing backend: keycloak is not restarted"
  assert_count '^systemctl --user (stop|restart) ' 0 "missing backend: nothing is stopped or restarted"
  assert_nothing_down "missing backend: nothing is left stopped"
  rm -rf "${tmp}"
}

scenario_mixed_drift_does_not_stamp_an_unhealthy_stack_healthy() {
  echo "Scenario: a re-apply for a missing frontend does not stamp the stack healthy while backend is unhealthy"
  local tmp rc=0
  tmp="$(mktmp)"
  heal_host "${tmp}"
  printf 'frontend\n' >"${T_DOWN}"
  printf '%s 2 %d\n' "${MARKER}" "$(($(date +%s) - 100000))" >"${T_STATE_DIR}/health-restart.digests"
  mapfile -t fake < <(spi_env)
  run_deploy -- "${fake[@]}" "FAKE_PS_frontend=" "FAKE_STATE_backend=running/unhealthy" || rc=$?
  assert_exit 0 "$rc" "mixed: the re-apply succeeds"
  assert_contains "re-applying" "mixed: a structural finding takes the re-apply path (ADR-0083)"
  assert_starts frontend 1 "mixed: frontend is started once"
  assert_starts backend 0 "mixed: backend is not restarted by the re-apply"
  assert_contains "left for the targeted heal of the next tick" "mixed: the log says backend is not healed by this run"
  assert_health_stamp basetool_deploy_last_stack_healthy_timestamp no \
    "mixed: the healthy heartbeat is not stamped over an unhealthy backend"
  if grep -qF "${MARKER} 2 " "${T_STATE_DIR}/health-restart.digests" 2>/dev/null; then
    record 1 "mixed: the heal backoff of the still-unhealthy backend is kept"
  else
    record 0 "mixed: the heal backoff of the still-unhealthy backend is kept"
  fi
  rm -rf "${tmp}"
}

anchor_host() {
  heal_host "$1"
  local svc ref
  {
    printf 'services:\n'
    for svc in backend frontend ingest; do
      case "${svc}" in
        backend) ref="ghcr.io/krt-profit/basetool-backend@${DIG_BACKEND_OLD}" ;;
        frontend) ref="ghcr.io/krt-profit/basetool-frontend@${DIG_FRONTEND_OLD}" ;;
        ingest) ref="ghcr.io/krt-profit/basetool-ingest@${DIG_INGEST_OLD}" ;;
      esac
      printf '  %s:\n    image: %s\n' "${svc}" "${ref}"
    done
  } >"${T_STATE_DIR}/previous-digest-pin.yml"
  seed_release_tree "${T_STATE_DIR}/config-previous" "N-1"
  echo "N-1 jar" >"${T_STATE_DIR}/keycloak-spi-previous.jar"
}

seed_release_tree() {
  local t="$1" label="$2" u
  mkdir -p "${t}/docker/acme" "${t}/docker/edge" "${t}/monitoring/prometheus" "${t}/quadlet/systemd"
  echo "${label} acme" >"${t}/docker/acme/publish-loop.sh"
  echo "${label} edge" >"${t}/docker/edge/nginx.conf"
  echo "${label} prometheus" >"${t}/monitoring/prometheus/prometheus.yml"
  for u in "${T_UNIT_DIR}"/*.container; do
    if [[ -e "${u}" ]]; then
      cp "${u}" "${t}/quadlet/systemd/"
    fi
  done
}

assert_anchors_keep_previous() {
  local p="$1"
  if grep -q "@${DIG_BACKEND_OLD}\$" "${T_STATE_DIR}/previous-digest-pin.yml" 2>/dev/null \
    && ! grep -q "@${DIG_BACKEND}\$" "${T_STATE_DIR}/previous-digest-pin.yml" 2>/dev/null; then
    record 1 "${p}: previous-digest-pin.yml still names N-1"
  else
    record 0 "${p}: previous-digest-pin.yml still names N-1 (it says: $(grep 'image:' "${T_STATE_DIR}/previous-digest-pin.yml" 2>/dev/null | head -n 1))"
  fi
  assert_file_says "${T_STATE_DIR}/config-previous/docker/edge/nginx.conf" "N-1 edge" \
    "${p}: config-previous/ still holds N-1"
  assert_file_says "${T_STATE_DIR}/keycloak-spi-previous.jar" "N-1 jar" \
    "${p}: keycloak-spi-previous.jar still holds N-1"
}

assert_no_deploy_stamp() {
  if grep -q "^${1} [1-9]" "${T_STATE_DIR}/textfile/deploy.prom" 2>/dev/null; then
    record 0 "$2"
  else
    record 1 "$2"
  fi
}

assert_failed_record() {
  if grep -qF "${1} ${2} " "${T_STATE_DIR}/failed.digests" 2>/dev/null; then
    record 1 "$3"
  else
    record 0 "$3 (failed.digests: $(cat "${T_STATE_DIR}/failed.digests" 2>/dev/null || echo '<none>'))"
  fi
}

assert_reapply_record() {
  if grep -qF "${1} ${2} " "${T_STATE_DIR}/reapply-failed.digests" 2>/dev/null; then
    record 1 "$3"
  else
    record 0 "$3 (reapply-failed.digests: $(cat "${T_STATE_DIR}/reapply-failed.digests" 2>/dev/null || echo '<none>'))"
  fi
}

scenario_reapply_that_fails_keeps_the_anchors_and_rolls_nothing_back() {
  echo "Scenario: a drift re-apply that fails its gate keeps the anchors on N-1, rolls nothing back, pages no DeployRolledBack"
  local tmp rc=0
  tmp="$(mktmp)"
  anchor_host "${tmp}"
  printf 'frontend\n' >"${T_DOWN}"
  mapfile -t fake < <(spi_env)
  run_deploy -- "${fake[@]}" "FAKE_PS_frontend=" "FAKE_STUCK_UNITS=frontend" "FAKE_STUCK_WITH_JAR=OLD jar" || rc=$?
  assert_exit 1 "$rc" "re-apply fails: the run fails"
  assert_contains "drift: frontend: no container" "re-apply fails: the drift is reported"
  assert_contains "re-applying" "re-apply fails: the re-apply path is taken"
  assert_contains "on a re-apply of the deployed release — not rolling back" "re-apply fails: the log says nothing is rolled back"
  assert_contains "did not come up, in start order: [frontend]" "re-apply fails: ...and names what did not come up"
  assert_excludes "rolled back to previous digest pin" "re-apply fails: no rollback to itself is claimed"
  assert_excludes "rollback ALSO failed" "re-apply fails: ...and none is attempted"
  assert_excludes "deploy successful" "re-apply fails: success is never reported"
  assert_anchors_keep_previous "re-apply fails"
  assert_pin_binds backend "${DIG_BACKEND}" "re-apply fails: backend stays bound to the deployed release, not to N-1"
  if grep -q "@${DIG_BACKEND}\$" "${T_STATE_DIR}/current-digest-pin.yml" 2>/dev/null; then
    record 1 "re-apply fails: the pin record still names the deployed release"
  else
    record 0 "re-apply fails: the pin record still names the deployed release"
  fi
  assert_marker "${MARKER}" "re-apply fails: the marker still names the deployed release"
  assert_no_deploy_stamp basetool_deploy_last_rollback_timestamp "re-apply fails: no DeployRolledBack stamp"
  assert_no_deploy_stamp basetool_deploy_last_failure_timestamp \
    "re-apply fails: no DeployFailed stamp either (the release had shipped)"
  assert_health_stamp basetool_deploy_last_health_restart_failed_timestamp yes \
    "re-apply fails: the gauge DeployHealthRestartFailing reads is stamped"
  assert_health_stamp basetool_deploy_last_stack_healthy_timestamp no "re-apply fails: the healthy heartbeat is not stamped"
  assert_contains "recorded re-apply failure #1" "re-apply fails: the failure is recorded"
  assert_reapply_record "${MARKER}" 1 "re-apply fails: the backoff record is keyed to the deployed target"

  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy -- "${fake[@]}" "FAKE_PS_frontend=" "FAKE_STUCK_UNITS=frontend" "FAKE_STUCK_WITH_JAR=OLD jar" || rc=$?
  assert_exit 0 "$rc" "re-apply fails: the next tick inside the backoff window is a quiet skip"
  assert_contains "in backoff window" "re-apply fails: ...and says it is backing off"
  assert_count '^systemctl --user (start|restart|stop) ' 0 "re-apply fails: nothing is started while backing off"
  assert_anchors_keep_previous "re-apply fails, backed off"
  rm -rf "${tmp}"
}

scenario_reapply_that_succeeds_keeps_the_anchors() {
  echo "Scenario: a drift re-apply that succeeds leaves every rollback anchor on N-1"
  local tmp rc=0
  tmp="$(mktmp)"
  anchor_host "${tmp}"
  printf 'frontend\n' >"${T_DOWN}"
  mapfile -t fake < <(spi_env)
  run_deploy -- "${fake[@]}" "FAKE_PS_frontend=" || rc=$?
  assert_exit 0 "$rc" "re-apply succeeds: the run succeeds"
  assert_contains "re-applying" "re-apply succeeds: the re-apply path is taken"
  assert_contains "deploy successful" "re-apply succeeds: success is reported"
  assert_contains "${T_STATE_DIR}/previous-digest-pin.yml keeps the previous release as the rollback anchor" \
    "re-apply succeeds: the log says the pin anchor is kept"
  assert_starts frontend 1 "re-apply succeeds: frontend is started once"
  assert_anchors_keep_previous "re-apply succeeds"
  assert_pin_binds frontend "${DIG_FRONTEND}" "re-apply succeeds: frontend is bound to the deployed release"
  assert_marker "${MARKER}" "re-apply succeeds: the marker is unchanged"
  assert_no_deploy_stamp basetool_deploy_last_rollback_timestamp "re-apply succeeds: no rollback stamp"
  rm -rf "${tmp}"
}

scenario_release_after_a_reapply_rotates_the_anchor_to_the_deployed_release() {
  echo "Scenario: a real release after a failed drift re-apply rotates the anchor to N, and its rollback lands on N"
  local tmp rc=0 dig_next
  tmp="$(mktmp)"
  anchor_host "${tmp}"
  printf 'frontend\n' >"${T_DOWN}"
  mapfile -t fake < <(spi_env)
  run_deploy -- "${fake[@]}" "FAKE_PS_frontend=" "FAKE_STUCK_UNITS=frontend" "FAKE_STUCK_WITH_JAR=OLD jar" || rc=$?
  assert_exit 1 "$rc" "release after re-apply: the re-apply fails first"

  dig_next="$(hexdig beef5)"
  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy -- "${fake[@]}" "FAKE_REMOTE_BACKEND=${dig_next}" "FAKE_UNHEALTHY_DIGEST=${dig_next}" || rc=$?
  assert_exit 1 "$rc" "release after re-apply: the failed release fails the run"
  assert_excludes "drift:" "release after re-apply: a change of target is a release, not a drift"
  if grep -q "@${DIG_BACKEND}\$" "${T_STATE_DIR}/previous-digest-pin.yml" 2>/dev/null; then
    record 1 "release after re-apply: previous-digest-pin.yml now names N, the release that was deployed"
  else
    record 0 "release after re-apply: previous-digest-pin.yml now names N, the release that was deployed ($(grep 'image:' "${T_STATE_DIR}/previous-digest-pin.yml" 2>/dev/null | head -n 1))"
  fi
  assert_contains "rolled back to previous digest pin successfully" "release after re-apply: the rollback reaches health"
  assert_pin_binds backend "${DIG_BACKEND}" "release after re-apply: the rollback lands on N, not on N-1 and not on N+1"
  assert_metric_set basetool_deploy_last_rollback_timestamp "release after re-apply: a real rollback does page DeployRolledBack"
  assert_failed_record "${dig_next}|${DIG_FRONTEND}|${DIG_INGEST}|${DIG_CONFIG}|${DIG_KCSPI}" 1 \
    "release after re-apply: the release backoff holds N+1"
  assert_contains "recorded health-check failure #1" \
    "release after re-apply: N+1 starts at failure #1 — the re-apply's record is not its count"
  rm -rf "${tmp}"
}

scenario_reapply_of_lost_units_keeps_config_previous() {
  echo "Scenario: a re-apply that re-delivers the config (unit files gone) keeps config-previous/ on N-1 and restores nothing when it fails"
  local tmp rc=0
  tmp="$(mktmp)"
  anchor_host "${tmp}"
  write_rsync_stub
  seed_release_tree "${T_COMPOSE_DIR}" "N"
  local bundle="${tmp}/bundle"
  seed_release_tree "${bundle}" "N"
  echo "# promoted compose" >"${bundle}/docker-compose.yml"
  rm -rf "${T_UNIT_DIR}"
  mkdir -p "${T_UNIT_DIR}"
  mapfile -t fake < <(spi_env)

  run_deploy -- "${fake[@]}" "FAKE_CONFIG_BUNDLE=${bundle}" "FAKE_RSYNC_FAIL_RULES=config-stage=>/docker/acme" || rc=$?
  assert_exit 23 "$rc" "lost units, failed: the tick exits with rsync's code"
  assert_contains "no Quadlet units on this host" "lost units, failed: the empty unit directory stages the bundle"
  assert_contains "re-applying" "lost units, failed: ...on the re-apply path"
  assert_contains "${T_STATE_DIR}/config-previous keeps the previous release as the rollback anchor" \
    "lost units, failed: the deployed tree is not snapshotted over the anchor"
  assert_anchors_keep_previous "lost units, failed"
  assert_file_says "${T_COMPOSE_DIR}/docker/edge/nginx.conf" "N edge" \
    "lost units, failed: the live tree stays the deployed release -- N-1 is not restored under it"
  assert_excludes "restoring previous host config" "lost units, failed: no restore is attempted"
  if [[ ! -f "${T_STATE_DIR}/config-apply.incomplete" ]]; then
    record 1 "lost units, failed: no incomplete-apply marker (the tree is one release)"
  else
    record 0 "lost units, failed: no incomplete-apply marker (the tree is one release)"
  fi
  assert_no_deploy_stamp basetool_deploy_last_failure_timestamp "lost units, failed: no DeployFailed stamp"
  assert_health_stamp basetool_deploy_last_health_restart_failed_timestamp yes \
    "lost units, failed: the restore-failed gauge is stamped"
  assert_reapply_record "${MARKER}" 1 "lost units, failed: the backoff record is keyed to the deployed target"

  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy --force -- "${fake[@]}" "FAKE_CONFIG_BUNDLE=${bundle}" || rc=$?
  assert_exit 0 "$rc" "lost units, forced: the re-apply succeeds"
  if [[ -f "${T_UNIT_DIR}/backend.container" ]]; then
    record 1 "lost units, forced: the units are back"
  else
    record 0 "lost units, forced: the units are back"
  fi
  assert_anchors_keep_previous "lost units, forced"
  if [[ ! -f "${T_STATE_DIR}/config-apply.incomplete" && ! -f "${T_STATE_DIR}/failed.digests"
    && ! -f "${T_STATE_DIR}/reapply-failed.digests" ]]; then
    record 1 "lost units, forced: no incomplete-apply marker and no failure record remain"
  else
    record 0 "lost units, forced: no incomplete-apply marker and no failure record remain"
  fi
  rm -rf "${tmp}"
}

reapply_host() {
  anchor_host "$1"
  write_rsync_stub
  seed_release_tree "${T_COMPOSE_DIR}" "N"
  T_BUNDLE="$1/bundle"
  seed_release_tree "${T_BUNDLE}" "N"
  echo "# promoted compose" >"${T_BUNDLE}/docker-compose.yml"
}

DIG_BACKEND_NEXT="$(hexdig beef5)"
MARKER_NEXT="${DIG_BACKEND_NEXT}|${DIG_FRONTEND}|${DIG_INGEST}|${DIG_CONFIG}|${DIG_KCSPI}"

seed_rolled_back_next() {
  local now
  now="$(date +%s)"
  printf '%s 1 %d\n' "${MARKER_NEXT}" "$((now - 60))" >"${T_STATE_DIR}/failed.digests"
  mkdir -p "${T_STATE_DIR}/textfile"
  printf '%s\n' \
    "basetool_deploy_last_success_timestamp 1000" \
    "basetool_deploy_last_rollback_timestamp $((now - 60))" \
    "basetool_deploy_last_failure_timestamp 0" \
    "basetool_deploy_last_blocked_timestamp 0" >"${T_STATE_DIR}/textfile/deploy.prom"
}

scenario_reapply_flag_reapplies_the_deployed_release_and_rotates_nothing() {
  echo "Scenario: --reapply re-applies the deployed release N from the marker -- not the tag's N+1 -- and every anchor stays on N-1"
  local tmp rc=0
  tmp="$(mktmp)"
  reapply_host "${tmp}"
  seed_rolled_back_next
  printf '%s 1 %d\n' "${MARKER}" "$(date +%s)" >"${T_STATE_DIR}/reapply-failed.digests"
  mapfile -t fake < <(spi_env)
  run_deploy --reapply -- "${fake[@]}" "FAKE_CONFIG_BUNDLE=${T_BUNDLE}" "FAKE_KCSPI_JAR=OLD jar" \
    "FAKE_REMOTE_BACKEND=${DIG_BACKEND_NEXT}" || rc=$?
  assert_exit 0 "$rc" "--reapply: the run succeeds"
  assert_contains "--reapply: target is the deployed release recorded in" "--reapply: the target is read from the marker"
  assert_no_docker "basetool-backend:stable" "--reapply: no tag is resolved (the tag names N+1)"
  assert_contains "the running stack matches the deployed release — re-applying it anyway" \
    "--reapply: a converged stack is re-applied anyway, not a fast exit"
  assert_contains "--reapply asked for it — retrying now" "--reapply: the re-apply backoff does not hold back an explicit --reapply"
  assert_docker "cosign verify ghcr.io/krt-profit/basetool-backend@${DIG_BACKEND}" \
    "--reapply: the deployed digests are signature-verified like any apply"
  assert_contains "--reapply: re-delivering the deployed config bundle" "--reapply: the config bundle is re-delivered"
  assert_contains "${T_STATE_DIR}/config-previous keeps the previous release as the rollback anchor" \
    "--reapply: the live tree is not snapshotted over config-previous/"
  assert_contains "--reapply: the live provider JAR is the deployed release's — not swapped" \
    "--reapply: an identical live JAR is not swapped"
  assert_starts keycloak 0 "--reapply: ...and keycloak is not restarted for it"
  assert_count '^systemctl --user (stop|restart) (db-backend|db-keycloak|redis-session|redis-shared|keycloak|backend|ingest|frontend)\.service' 0 \
    "--reapply: no stack unit that already matches is stopped or restarted"
  assert_anchors_keep_previous "--reapply"
  assert_pin_binds backend "${DIG_BACKEND}" "--reapply: backend stays bound to N, not to the tag's N+1"
  assert_marker "${MARKER}" "--reapply: the marker still names N"
  assert_contains "deploy successful — the deployed release is re-applied" "--reapply: success is reported as a re-apply"
  assert_health_stamp basetool_deploy_last_stack_healthy_timestamp yes "--reapply: the stack-health heartbeat is stamped"
  if grep -qx 'basetool_deploy_last_success_timestamp 1000' "${T_STATE_DIR}/textfile/deploy.prom" 2>/dev/null; then
    record 1 "--reapply: no success stamp, so N+1's DeployRolledBack keeps firing"
  else
    record 0 "--reapply: no success stamp, so N+1's DeployRolledBack keeps firing ($(grep success "${T_STATE_DIR}/textfile/deploy.prom" 2>/dev/null))"
  fi
  assert_failed_record "${MARKER_NEXT}" 1 "--reapply: N+1's release backoff is left as it was"
  if [[ ! -f "${T_STATE_DIR}/reapply-failed.digests" ]]; then
    record 1 "--reapply: the re-apply's own failure record is cleared"
  else
    record 0 "--reapply: the re-apply's own failure record is cleared"
  fi
  rm -rf "${tmp}"
}

scenario_reapply_flag_puts_back_a_differing_jar_without_rotating_its_anchor() {
  echo "Scenario: --reapply puts the deployed JAR back over a live one that differs, restarts keycloak once, and keeps keycloak-spi-previous.jar on N-1"
  local tmp rc=0
  tmp="$(mktmp)"
  reapply_host "${tmp}"
  mapfile -t fake < <(spi_env)
  run_deploy --reapply -- "${fake[@]}" "FAKE_CONFIG_BUNDLE=${T_BUNDLE}" || rc=$?
  assert_exit 0 "$rc" "--reapply jar: the run succeeds"
  assert_contains "the live provider JAR differed from the deployed release's — put back" "--reapply jar: the swap is reported"
  assert_file_says "${T_COMPOSE_DIR}/keycloak/providers/keycloak-spi.jar" "NEW jar" "--reapply jar: the deployed JAR is live"
  assert_docker "keycloak-jar-at-start NEW jar" "--reapply jar: keycloak starts on it"
  assert_starts keycloak 1 "--reapply jar: keycloak is started once"
  assert_nothing_down "--reapply jar: nothing is left stopped"
  assert_anchors_keep_previous "--reapply jar"
  rm -rf "${tmp}"
}

scenario_reapply_flag_that_fails_rolls_nothing_back_and_backs_off_short() {
  echo "Scenario: a --reapply whose gate fails rolls nothing back, records a re-apply failure with the short backoff, and leaves N+1's backoff alone"
  local tmp rc=0
  tmp="$(mktmp)"
  reapply_host "${tmp}"
  seed_rolled_back_next
  printf 'frontend\n' >"${T_DOWN}"
  mapfile -t fake < <(spi_env)
  run_deploy --reapply -- "${fake[@]}" "FAKE_CONFIG_BUNDLE=${T_BUNDLE}" "FAKE_KCSPI_JAR=OLD jar" \
    "FAKE_REMOTE_BACKEND=${DIG_BACKEND_NEXT}" \
    "FAKE_PS_frontend=" "FAKE_STUCK_UNITS=frontend" "FAKE_STUCK_WITH_JAR=OLD jar" || rc=$?
  assert_exit 1 "$rc" "--reapply fails: the run fails"
  assert_contains "drift: frontend: no container" "--reapply fails: the drift is reported"
  assert_contains "on a re-apply of the deployed release — not rolling back" "--reapply fails: nothing is rolled back"
  assert_excludes "rolled back to previous digest pin" "--reapply fails: no rollback to itself is claimed"
  assert_excludes "rollback ALSO failed" "--reapply fails: ...and none is attempted"
  assert_anchors_keep_previous "--reapply fails"
  assert_pin_binds backend "${DIG_BACKEND}" "--reapply fails: backend stays bound to N"
  assert_marker "${MARKER}" "--reapply fails: the marker still names N"
  assert_contains "recorded re-apply failure #1" "--reapply fails: the failure is recorded as a re-apply failure"
  assert_contains "the next automatic attempt backs off 300s" "--reapply fails: ...with the heal's first backoff, not the release's 600 s"
  assert_reapply_record "${MARKER}" 1 "--reapply fails: the re-apply record is keyed to N"
  assert_failed_record "${MARKER_NEXT}" 1 "--reapply fails: N+1's release backoff is not overwritten"
  assert_health_stamp basetool_deploy_last_health_restart_failed_timestamp yes \
    "--reapply fails: the gauge DeployHealthRestartFailing reads is stamped"
  assert_health_stamp basetool_deploy_last_stack_healthy_timestamp no "--reapply fails: the healthy heartbeat is not stamped"
  if grep -qx 'basetool_deploy_last_failure_timestamp 0' "${T_STATE_DIR}/textfile/deploy.prom" 2>/dev/null; then
    record 1 "--reapply fails: no DeployFailed stamp (the release had shipped)"
  else
    record 0 "--reapply fails: no DeployFailed stamp (the release had shipped)"
  fi

  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy -- "${fake[@]}" "FAKE_CONFIG_BUNDLE=${T_BUNDLE}" "FAKE_KCSPI_JAR=OLD jar" \
    "FAKE_PS_frontend=" "FAKE_STUCK_UNITS=frontend" "FAKE_STUCK_WITH_JAR=OLD jar" || rc=$?
  assert_exit 0 "$rc" "--reapply fails, next tick: a quiet skip"
  assert_contains "s/300s) — skipping this tick" "--reapply fails, next tick: backed off by the 300 s window"
  assert_count '^systemctl --user (start|restart|stop) ' 0 "--reapply fails, next tick: nothing is started while backing off"
  rm -rf "${tmp}"
}

scenario_reapply_flag_is_refused_without_a_deployed_release() {
  echo "Scenario: --reapply is refused on a host with no deployed release, with --tag, and when the pin disagrees with the marker -- before any registry call"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  mapfile -t fake < <(converged_env)
  run_deploy --reapply -- "${fake[@]}" || rc=$?
  assert_exit 1 "$rc" "fresh host: --reapply is refused"
  assert_contains "FATAL: --reapply: no deployed release on this host" "fresh host: the refusal says why"
  assert_contains "Deploy a release instead" "fresh host: ...and what to do instead"
  assert_no_docker "podman login" "fresh host: the registry is not contacted"
  assert_no_docker "skopeo" "fresh host: no tag is resolved"
  assert_no_apply "fresh host: nothing is started"
  if [[ ! -e "${T_STATE_DIR}/textfile/deploy.prom" && ! -e "${T_STATE_DIR}/failed.digests"
    && ! -e "${T_STATE_DIR}/reapply-failed.digests" ]]; then
    record 1 "fresh host: no metric and no failure record -- a refusal is not a deploy failure"
  else
    record 0 "fresh host: no metric and no failure record -- a refusal is not a deploy failure"
  fi

  write_marker "${MARKER}"
  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy --reapply --tag 1.2.3 -- "${fake[@]}" || rc=$?
  assert_exit 1 "$rc" "with --tag: --reapply is refused"
  assert_contains "cannot be combined with --tag" "with --tag: the refusal says why"
  assert_no_docker "podman login" "with --tag: the registry is not contacted"

  printf 'services:\n  backend:\n    image: ghcr.io/krt-profit/basetool-backend@%s\n' "${DIG_BACKEND_OLD}" \
    >"${T_STATE_DIR}/current-digest-pin.yml"
  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy --reapply -- "${fake[@]}" || rc=$?
  assert_exit 1 "$rc" "pin disagrees: --reapply is refused"
  assert_contains "the host disagrees about what is deployed; refusing to guess" "pin disagrees: the refusal says why"
  assert_no_apply "pin disagrees: nothing is started"
  rm -rf "${tmp}"
}

scenario_deleting_the_marker_still_rotates_the_anchors() {
  echo "Scenario: deleting last-deployed.digests still turns N into a new release and rotates the pin and config anchors onto it; the JAR anchor stays, N's JAR being the live one (documented; use --reapply)"
  local tmp rc=0
  tmp="$(mktmp)"
  reapply_host "${tmp}"
  rm -f "${T_STATE_DIR}/last-deployed.digests"
  mapfile -t fake < <(spi_env)
  run_deploy -- "${fake[@]}" "FAKE_CONFIG_BUNDLE=${T_BUNDLE}" "FAKE_KCSPI_JAR=OLD jar" || rc=$?
  assert_exit 0 "$rc" "marker deleted: the run succeeds"
  assert_excludes "re-applying" "marker deleted: it is not a re-apply"
  if grep -q "@${DIG_BACKEND}\$" "${T_STATE_DIR}/previous-digest-pin.yml" 2>/dev/null; then
    record 1 "marker deleted: previous-digest-pin.yml now names N, the deployed release"
  else
    record 0 "marker deleted: previous-digest-pin.yml now names N, the deployed release"
  fi
  assert_file_says "${T_STATE_DIR}/config-previous/docker/edge/nginx.conf" "N edge" \
    "marker deleted: config-previous/ now holds N"
  assert_file_says "${T_STATE_DIR}/keycloak-spi-previous.jar" "N-1 jar" \
    "marker deleted: keycloak-spi-previous.jar stays on N-1, because N's JAR is byte-identical to the live one"
  assert_starts keycloak 0 "marker deleted: keycloak is not restarted for its own JAR"
  rm -rf "${tmp}"
}

scenario_failed_drift_reapply_backs_off_with_the_heal_durations() {
  echo "Scenario: a failed drift re-apply backs off 300 s, doubling, capped at 1 h -- the heal's durations"
  local tmp rc=0
  tmp="$(mktmp)"
  anchor_host "${tmp}"
  printf 'frontend\n' >"${T_DOWN}"
  mapfile -t fake < <(spi_env)
  local -a stuck=("FAKE_PS_frontend=" "FAKE_STUCK_UNITS=frontend" "FAKE_STUCK_WITH_JAR=OLD jar")
  run_deploy -- "${fake[@]}" "${stuck[@]}" || rc=$?
  assert_exit 1 "$rc" "short backoff: the first re-apply fails"
  assert_contains "the next automatic attempt backs off 300s" "short backoff: failure #1 waits 300 s"
  assert_reapply_record "${MARKER}" 1 "short backoff: recorded in reapply-failed.digests"

  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy -- "${fake[@]}" "${stuck[@]}" || rc=$?
  assert_exit 0 "$rc" "short backoff: the next tick is a quiet skip"
  assert_contains "s/300s) — skipping this tick" "short backoff: the first window is 300 s, not the release's 600 s"

  printf '%s 1 %d\n' "${MARKER}" "$(($(date +%s) - 400))" >"${T_STATE_DIR}/reapply-failed.digests"
  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy -- "${fake[@]}" "${stuck[@]}" || rc=$?
  assert_exit 1 "$rc" "short backoff: after 400 s the re-apply is retried (and fails again)"
  assert_contains "backoff of 300s elapsed — retrying" "short backoff: ...because the 300 s window has passed"
  assert_contains "recorded re-apply failure #2" "short backoff: the count goes on"
  assert_contains "the next automatic attempt backs off 600s" "short backoff: failure #2 waits 600 s (doubling)"

  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy -- "${fake[@]}" "${stuck[@]}" || rc=$?
  assert_contains "s/600s) — skipping this tick" "short backoff: the second window is 600 s"

  printf '%s 9 %d\n' "${MARKER}" "$(date +%s)" >"${T_STATE_DIR}/reapply-failed.digests"
  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy -- "${fake[@]}" "${stuck[@]}" || rc=$?
  assert_contains "s/3600s) — skipping this tick" "short backoff: capped at 3600 s, not the release's 21600 s"
  rm -rf "${tmp}"
}

scenario_failed_release_keeps_the_long_backoff() {
  echo "Scenario: a failed RELEASE still backs off 600 s, doubling -- the re-apply durations do not leak into it"
  local tmp rc=0
  tmp="$(mktmp)"
  heal_host "${tmp}"
  mapfile -t fake < <(spi_env)
  local -a next=("FAKE_REMOTE_BACKEND=${DIG_BACKEND_NEXT}" "FAKE_UNHEALTHY_DIGEST=${DIG_BACKEND_NEXT}")
  run_deploy -- "${fake[@]}" "${next[@]}" || rc=$?
  assert_exit 1 "$rc" "long backoff: the release fails and rolls back"
  assert_contains "rolled back to previous digest pin successfully" "long backoff: ...to N"
  assert_failed_record "${MARKER_NEXT}" 1 "long backoff: recorded in failed.digests"
  if [[ ! -f "${T_STATE_DIR}/reapply-failed.digests" ]]; then
    record 1 "long backoff: a release failure writes no re-apply record"
  else
    record 0 "long backoff: a release failure writes no re-apply record"
  fi

  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy -- "${fake[@]}" "${next[@]}" || rc=$?
  assert_exit 0 "$rc" "long backoff: the next tick is a quiet skip"
  assert_contains "s/600s) — skipping this tick" "long backoff: the first window is 600 s"

  printf '%s 2 %d\n' "${MARKER_NEXT}" "$(date +%s)" >"${T_STATE_DIR}/failed.digests"
  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy -- "${fake[@]}" "${next[@]}" || rc=$?
  assert_contains "s/1200s) — skipping this tick" "long backoff: the second window is 1200 s"
  rm -rf "${tmp}"
}

scenario_reapply_flag_reapplies_the_deployed_release_and_rotates_nothing
scenario_reapply_flag_puts_back_a_differing_jar_without_rotating_its_anchor
scenario_reapply_flag_that_fails_rolls_nothing_back_and_backs_off_short
scenario_reapply_flag_is_refused_without_a_deployed_release
scenario_deleting_the_marker_still_rotates_the_anchors
scenario_failed_drift_reapply_backs_off_with_the_heal_durations
scenario_failed_release_keeps_the_long_backoff

scenario_spi_and_apps_move_in_one_restart_window
scenario_apps_only_restart_each_unit_once
scenario_spi_only_is_the_whole_apply
scenario_spi_same_jar_under_a_new_digest_restarts_nothing
scenario_spi_gate_failure_rolls_back_images_and_jar
scenario_spi_app_failure_rolls_back_both_and_says_it_cannot_tell
scenario_spi_only_failure_blames_the_jar
scenario_spi_rollback_that_does_not_heal_says_so
scenario_spi_extraction_failure_is_recorded

scenario_heal_unhealthy_backend_restarts_it_and_its_dependents_once
scenario_heal_unhealthy_backend_and_frontend_starts_frontend_once
scenario_heal_unhealthy_frontend_touches_nothing_it_requires
scenario_heal_that_fails_is_recorded_after_the_wait
scenario_missing_frontend_and_ingest_are_started_not_restarted
scenario_missing_backend_is_started_not_restarted
scenario_mixed_drift_does_not_stamp_an_unhealthy_stack_healthy

scenario_reapply_that_fails_keeps_the_anchors_and_rolls_nothing_back
scenario_reapply_that_succeeds_keeps_the_anchors
scenario_release_after_a_reapply_rotates_the_anchor_to_the_deployed_release
scenario_reapply_of_lost_units_keeps_config_previous

scenario_config_mirror_failure_is_recorded_and_undone
scenario_config_restore_failure_keeps_the_anchor
scenario_pull_failure_after_config_apply_is_undone
scenario_config_preflight_refuses_an_unwritable_subtree
scenario_carve_out_leaves_no_pin_behind

scenario_podman_bundle_installs_the_units
scenario_podman_retired_unit_is_stopped_then_removed
scenario_podman_first_deploy_fills_an_empty_unit_dir
scenario_podman_runs_without_a_compose_file
scenario_podman_changed_monitoring_and_acme_units_are_restarted
scenario_podman_env_d_only_change_restarts_the_unit
scenario_podman_env_d_change_is_rolled_back_with_the_config_tree
scenario_podman_unset_required_variable_stops_nothing
scenario_podman_changed_acme_loop_restarts_acme
scenario_podman_changed_keycloak_tree_restarts_keycloak
scenario_podman_acme_loop_is_rolled_back_with_the_config_tree
scenario_podman_acme_is_part_of_the_stack
scenario_podman_keystore_checked_where_the_unit_mounts_it
scenario_podman_missing_mounted_keystore_refuses
scenario_podman_missing_per_service_keystore_refuses
scenario_podman_missing_edge_trust_anchor_refuses
scenario_podman_runs_podman_from_root_dir

HS_FILES=(deploy.sh lib/common.sh lib/container-runtime.sh render-env-d.py restore-drill.sh)

seed_host_scripts() {
  local dir="$1" rel
  for rel in "${HS_FILES[@]}"; do
    mkdir -p "$(dirname "${dir}/${rel}")"
    printf 'host copy of %s\n' "${rel}" >"${dir}/${rel}"
  done
}

write_script_manifest() {
  local dir="$1" out="$2" rel digest
  : >"${out}"
  for rel in "${HS_FILES[@]}"; do
    digest="$(sha256sum <"${dir}/${rel}")"
    printf '%s  %s\n' "${digest%% *}" "${rel}" >>"${out}"
  done
}

assert_host_scripts_metric() {
  local needle="$1" desc="$2"
  if grep -qF -- "${needle}" "${T_STATE_DIR}/textfile/host-scripts.prom" 2>/dev/null; then
    record 1 "${desc}"
  else
    record 0 "${desc} (host-scripts.prom lacks '${needle}')"
  fi
}

assert_no_host_scripts_metric() {
  local needle="$1" desc="$2"
  if ! grep -qF -- "${needle}" "${T_STATE_DIR}/textfile/host-scripts.prom" 2>/dev/null; then
    record 1 "${desc}"
  else
    record 0 "${desc} (host-scripts.prom unexpectedly has '${needle}')"
  fi
}

host_scripts_release_fixture() {
  HS_DIR="${1}/host-scripts"
  HS_BUNDLE="${1}/bundle"
  seed_host_scripts "${HS_DIR}"
  seed_live_config_tree "${T_COMPOSE_DIR}"
  write_mirror_bundle "${HS_BUNDLE}"
  write_script_manifest "${HS_DIR}" "${HS_BUNDLE}/host-scripts.sha256"
  write_marker "${MARKER}"
  mapfile -t HS_FAKE < <(converged_env)
}

scenario_host_scripts_matching_manifest_is_reported_on_a_noop() {
  echo "Scenario: a tick at target compares the host scripts with the deployed release's manifest"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  seed_host_scripts "${tmp}/host-scripts"
  write_script_manifest "${tmp}/host-scripts" "${T_COMPOSE_DIR}/host-scripts.sha256"
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "BASETOOL_HOST_SCRIPTS_DIR=${tmp}/host-scripts" || rc=$?
  assert_exit 0 "$rc" "a converged stack with current scripts exits 0"
  assert_contains "host scripts: all 5 match the manifest of the deployed release" "the match is logged"
  assert_host_scripts_metric "basetool_host_scripts_check_timestamp_seconds " "the check stamps its liveness"
  assert_no_host_scripts_metric "basetool_host_scripts_drift{" "no drift series is written"
  rm -rf "${tmp}"
}

scenario_host_scripts_drift_between_promotions_warns_and_is_exported() {
  echo "Scenario: a script that differs or is missing is a WARN and a labelled series, never a refusal at target"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  seed_host_scripts "${tmp}/host-scripts"
  write_script_manifest "${tmp}/host-scripts" "${T_COMPOSE_DIR}/host-scripts.sha256"
  echo "edited on the host" >>"${tmp}/host-scripts/deploy.sh"
  rm -f "${tmp}/host-scripts/lib/common.sh"
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "BASETOOL_HOST_SCRIPTS_DIR=${tmp}/host-scripts" || rc=$?
  assert_exit 0 "$rc" "drift between promotions does not fail the tick"
  assert_contains "host scripts: WARN deploy.sh differs from the manifest of the deployed release" "the differing file is named"
  assert_contains "host scripts: WARN lib/common.sh is missing" "the missing file is named"
  assert_contains "bash controller.sh playbook \"\$CONTROLLER_DIGEST\" --limit <host> --tags deploy,scripts --check --diff" "the log says how to fix it"
  assert_host_scripts_metric 'basetool_host_scripts_drift{file="deploy.sh",kind="differs"} 1' "the differing file is exported"
  assert_host_scripts_metric 'basetool_host_scripts_drift{file="lib/common.sh",kind="missing"} 1' "the missing file is exported"
  assert_no_host_scripts_metric 'file="restore-drill.sh"' "a file that matches is not exported"
  rm -rf "${tmp}"
}

scenario_host_scripts_without_a_manifest_say_so_and_export_nothing() {
  echo "Scenario: a deployed release without a manifest is logged, and a stale series is removed"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  seed_host_scripts "${tmp}/host-scripts"
  mkdir -p "${T_STATE_DIR}/textfile"
  echo 'basetool_host_scripts_check_timestamp_seconds 1' >"${T_STATE_DIR}/textfile/host-scripts.prom"
  write_marker "${MARKER}"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "BASETOOL_HOST_SCRIPTS_DIR=${tmp}/host-scripts" || rc=$?
  assert_exit 0 "$rc" "a release without a manifest still no-ops"
  assert_contains "carries no host-scripts.sha256" "the missing reference is logged"
  if [[ -e "${T_STATE_DIR}/textfile/host-scripts.prom" ]]; then
    record 0 "the stale host-scripts.prom is removed"
  else
    record 1 "the stale host-scripts.prom is removed"
  fi
  printf 'not a manifest\n' >"${T_COMPOSE_DIR}/host-scripts.sha256"
  rc=0
  run_deploy -- "${fake[@]}" "BASETOOL_HOST_SCRIPTS_DIR=${tmp}/host-scripts" || rc=$?
  assert_exit 0 "$rc" "a malformed manifest does not fail the tick"
  assert_contains "is empty or malformed" "the malformed manifest is logged"
  rm -rf "${tmp}"
}

scenario_host_scripts_stale_apply_path_refuses_the_release_and_the_fix_applies_it() {
  echo "Scenario: a stale deploy.sh refuses a release before anything changes, with no backoff, and the next tick applies it once fixed"
  local tmp rc=0 target
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_rsync_stub
  host_scripts_release_fixture "${tmp}"
  cp "${HS_DIR}/deploy.sh" "${tmp}/deploy.sh.good"
  echo "an older order" >>"${HS_DIR}/deploy.sh"
  run_deploy -- "${HS_FAKE[@]}" "BASETOOL_HOST_SCRIPTS_DIR=${HS_DIR}" \
    "FAKE_CONFIG_BUNDLE=${HS_BUNDLE}" "FAKE_REMOTE_CONFIG=${DIG_CONFIG_NEXT}" || rc=$?
  assert_exit 1 "$rc" "the release is refused"
  assert_contains "HOST SCRIPTS: [deploy.sh]" "the refusal names the apply-path script"
  assert_contains "--tags deploy,scripts" "the refusal names the fix"
  assert_failure_metric "the refusal is a failed deploy"
  assert_host_scripts_metric 'basetool_host_scripts_drift{file="deploy.sh",kind="differs"} 1' "the drift is exported against the release"
  assert_no_apply "nothing is started or restarted"
  assert_file_says "${T_COMPOSE_DIR}/docker/edge/nginx.conf" "OLD edge" "the live config tree is untouched"
  if [[ -e "${T_STATE_DIR}/failed.digests" ]]; then
    record 0 "the refusal records no backoff"
  else
    record 1 "the refusal records no backoff"
  fi
  cp "${tmp}/deploy.sh.good" "${HS_DIR}/deploy.sh"
  rc=0
  run_deploy -- "${HS_FAKE[@]}" "BASETOOL_HOST_SCRIPTS_DIR=${HS_DIR}" \
    "FAKE_CONFIG_BUNDLE=${HS_BUNDLE}" "FAKE_REMOTE_CONFIG=${DIG_CONFIG_NEXT}" || rc=$?
  assert_exit 0 "$rc" "once the script is installed the very next tick applies the release"
  assert_file_says "${T_COMPOSE_DIR}/docker/edge/nginx.conf" "NEW edge" "the release's config tree is applied"
  target="$(cat "${HS_BUNDLE}/host-scripts.sha256")"
  if [[ "$(cat "${T_COMPOSE_DIR}/host-scripts.sha256" 2>/dev/null)" == "${target}" ]]; then
    record 1 "the release's manifest is applied beside the compose file"
  else
    record 0 "the release's manifest is applied beside the compose file"
  fi
  rm -rf "${tmp}"
}

scenario_host_scripts_stale_apply_path_can_be_forced_or_switched_off() {
  echo "Scenario: --force and BASETOOL_REQUIRE_CURRENT_SCRIPTS=false are the two ways past the host-scripts gate"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_rsync_stub
  host_scripts_release_fixture "${tmp}"
  echo "an older order" >>"${HS_DIR}/lib/container-runtime.sh"
  run_deploy --force -- "${HS_FAKE[@]}" "BASETOOL_HOST_SCRIPTS_DIR=${HS_DIR}" \
    "FAKE_CONFIG_BUNDLE=${HS_BUNDLE}" "FAKE_REMOTE_CONFIG=${DIG_CONFIG_NEXT}" || rc=$?
  assert_exit 0 "$rc" "--force applies past the gate"
  assert_contains "--force given, applying anyway" "the bypass is logged"
  rm -rf "${tmp}"

  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_rsync_stub
  host_scripts_release_fixture "${tmp}"
  echo "an older order" >>"${HS_DIR}/render-env-d.py"
  rc=0
  run_deploy -- "${HS_FAKE[@]}" "BASETOOL_HOST_SCRIPTS_DIR=${HS_DIR}" "BASETOOL_REQUIRE_CURRENT_SCRIPTS=false" \
    "FAKE_CONFIG_BUNDLE=${HS_BUNDLE}" "FAKE_REMOTE_CONFIG=${DIG_CONFIG_NEXT}" || rc=$?
  assert_exit 0 "$rc" "the break-glass applies past the gate"
  assert_contains "host-scripts gate DISABLED" "the bypass is logged"
  rm -rf "${tmp}"
}

scenario_host_scripts_stale_non_apply_script_warns_but_applies() {
  echo "Scenario: a stale script that does not apply the release is a WARN, not a refusal"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_rsync_stub
  host_scripts_release_fixture "${tmp}"
  echo "an older version" >>"${HS_DIR}/restore-drill.sh"
  run_deploy -- "${HS_FAKE[@]}" "BASETOOL_HOST_SCRIPTS_DIR=${HS_DIR}" \
    "FAKE_CONFIG_BUNDLE=${HS_BUNDLE}" "FAKE_REMOTE_CONFIG=${DIG_CONFIG_NEXT}" || rc=$?
  assert_exit 0 "$rc" "the release is applied"
  assert_contains "host scripts: WARN restore-drill.sh differs from the manifest of the release being applied" "the drift is logged"
  assert_host_scripts_metric 'basetool_host_scripts_drift{file="restore-drill.sh",kind="differs"} 1' "the drift is exported"
  rm -rf "${tmp}"
}

scenario_host_scripts_bundle_without_a_manifest_applies_and_drops_the_old_one() {
  echo "Scenario: a bundle without a manifest applies, and the previous release's manifest is not kept"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_rsync_stub
  host_scripts_release_fixture "${tmp}"
  rm -f "${HS_BUNDLE}/host-scripts.sha256"
  echo "stale manifest of the previous release" >"${T_COMPOSE_DIR}/host-scripts.sha256"
  run_deploy -- "${HS_FAKE[@]}" "BASETOOL_HOST_SCRIPTS_DIR=${HS_DIR}" \
    "FAKE_CONFIG_BUNDLE=${HS_BUNDLE}" "FAKE_REMOTE_CONFIG=${DIG_CONFIG_NEXT}" || rc=$?
  assert_exit 0 "$rc" "the release is applied"
  assert_contains "the config bundle carries no host-scripts.sha256" "the missing reference is logged"
  if [[ -e "${T_COMPOSE_DIR}/host-scripts.sha256" ]]; then
    record 0 "the previous release's manifest is removed"
  else
    record 1 "the previous release's manifest is removed"
  fi
  rm -rf "${tmp}"
}

scenario_host_scripts_manifest_follows_a_rollback() {
  echo "Scenario: a rolled-back release puts the previous release's manifest back"
  local tmp rc=0 previous
  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_rsync_stub
  host_scripts_release_fixture "${tmp}"
  previous="$(sed 's/^[0-9a-f]\{4\}/0000/' "${HS_BUNDLE}/host-scripts.sha256")"
  printf '%s\n' "${previous}" >"${T_COMPOSE_DIR}/host-scripts.sha256"
  echo "services: {}" >"${T_STATE_DIR}/current-digest-pin.yml"
  run_deploy -- "${HS_FAKE[@]}" "BASETOOL_HOST_SCRIPTS_DIR=${HS_DIR}" \
    "FAKE_CONFIG_BUNDLE=${HS_BUNDLE}" "FAKE_REMOTE_CONFIG=${DIG_CONFIG_NEXT}" "FAKE_UP_RC=1" || rc=$?
  assert_exit 1 "$rc" "the failing release exits non-zero"
  assert_contains "health check failed" "the release fails its health gate"
  if [[ "$(cat "${T_COMPOSE_DIR}/host-scripts.sha256" 2>/dev/null)" == "${previous}" ]]; then
    record 1 "the previous manifest is back"
  else
    record 0 "the previous manifest is back"
  fi
  rm -rf "${tmp}"
}

scenario_host_scripts_matching_manifest_is_reported_on_a_noop
scenario_host_scripts_drift_between_promotions_warns_and_is_exported
scenario_host_scripts_without_a_manifest_say_so_and_export_nothing
scenario_host_scripts_stale_apply_path_refuses_the_release_and_the_fix_applies_it
scenario_host_scripts_stale_apply_path_can_be_forced_or_switched_off
scenario_host_scripts_stale_non_apply_script_warns_but_applies
scenario_host_scripts_bundle_without_a_manifest_applies_and_drops_the_old_one
scenario_host_scripts_manifest_follows_a_rollback

scenario_before_the_layout_migration_a_failed_release_restores_the_old_tree() {
  echo "Scenario: WITHOUT the migration's parking, a failed first release restores the OLD release tree"
  local tmp rc=0 bundle
  tmp="$(mktmp)"
  setup_host "${tmp}"
  mkdir -p "${T_COMPOSE_DIR}/quadlet/systemd"
  printf '[Container]\nImage=old-release\n' >"${T_COMPOSE_DIR}/quadlet/systemd/backend.container"
  echo "# old release compose" >"${T_COMPOSE_DIR}/docker-compose.yml"
  bundle="${tmp}/bundle"
  mkdir -p "${bundle}/quadlet/systemd"
  echo "# new layout compose" >"${bundle}/docker-compose.yml"
  printf '[Container]\nImage=new-release\n' >"${bundle}/quadlet/systemd/backend.container"
  write_marker "${MARKER}"
  echo "services: {}" >"${T_STATE_DIR}/current-digest-pin.yml"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "FAKE_CONFIG_BUNDLE=${bundle}" "FAKE_REMOTE_CONFIG=${DIG_CONFIG_NEXT}" "FAKE_UP_RC=1" || rc=$?
  assert_exit 1 "$rc" "the failed release rolls back"
  assert_contains "restoring previous host config" "the old tree is restored over the new one"
  if grep -q "old release compose" "${T_COMPOSE_DIR}/docker-compose.yml"; then
    record 1 "the old release's compose file is back, which cannot start on the new layout"
  else
    record 0 "the old release's compose file is back, which cannot start on the new layout"
  fi
  rm -rf "${tmp}"
}

scenario_first_deploy_after_the_layout_migration_has_no_old_release_to_roll_back_to() {
  echo "Scenario: after the migration (anchors, pins and old tree parked) a failing first deploy rolls back to nothing"
  local tmp rc=0 bundle
  tmp="$(mktmp)"
  setup_host "${tmp}"
  rm -f "${T_COMPOSE_DIR}/docker-compose.yml"
  mkdir -p "${T_COMPOSE_DIR}/scripts"
  bundle="${tmp}/bundle"
  mkdir -p "${bundle}/quadlet/systemd"
  echo "# new layout compose" >"${bundle}/docker-compose.yml"
  printf '[Container]\nImage=new-release\n' >"${bundle}/quadlet/systemd/backend.container"
  mapfile -t fake < <(converged_env)
  run_deploy -- "${fake[@]}" "FAKE_CONFIG_BUNDLE=${bundle}" "FAKE_REMOTE_CONFIG=${DIG_CONFIG_NEXT}" "FAKE_UP_RC=1" || rc=$?
  assert_exit 2 "$rc" "the failed first deploy stops for the operator"
  assert_contains "first config bundle on this host" "the config is delivered as a first bundle"
  assert_contains "nothing to restore to" "there is no old tree to put back"
  assert_contains "no previous pin available" "there is no old release pin to roll back to"
  assert_excludes "rolled back to previous digest pin" "no rollback to the old release is claimed"
  assert_excludes "restoring previous host config" "no old config is restored"
  if grep -q "new layout compose" "${T_COMPOSE_DIR}/docker-compose.yml"; then
    record 1 "the new release's tree stays in place for the operator to fix forward"
  else
    record 0 "the new release's tree stays in place for the operator to fix forward"
  fi
  rm -rf "${tmp}"
}

scenario_before_the_layout_migration_a_failed_release_restores_the_old_tree
scenario_first_deploy_after_the_layout_migration_has_no_old_release_to_roll_back_to

assert_unit_installed() {
  if [[ -f "${T_UNIT_DIR}/$1.container" ]]; then
    record 1 "$2"
  else
    record 0 "$2 ($1.container is not installed)"
  fi
}

assert_unit_gone() {
  if [[ ! -e "${T_UNIT_DIR}/$1.container" ]]; then
    record 1 "$2"
  else
    record 0 "$2 ($1.container is still installed)"
  fi
}

write_app_unit() {
  local file="$1" svc="$2" requires="$3"
  printf '[Unit]\nRequires=%s\n[Container]\nContainerName=%s\nImage=placeholder\n' "${requires}" "${svc}" >"${file}"
}

# The release renames redis to redis-session (frontend and ingest Requires= it) and its exporter
# with it; the host runs the previous release, whose tree is also the rollback anchor.
rename_host() {
  local tmp="$1" units
  setup_host "${tmp}"
  podman_units "${tmp}"
  write_app_unit "${T_UNIT_DIR}/ingest.container" ingest "backend.service redis.service"
  write_app_unit "${T_UNIT_DIR}/frontend.container" frontend "backend.service keycloak.service redis.service"
  printf '[Container]\nContainerName=redis-exporter\nImage=placeholder\n' >"${T_UNIT_DIR}/redis-exporter.container"
  mkdir -p "${T_COMPOSE_DIR}/quadlet/systemd"
  cp "${T_UNIT_DIR}"/*.container "${T_COMPOSE_DIR}/quadlet/systemd/"

  RENAME_BUNDLE="${tmp}/bundle"
  units="${RENAME_BUNDLE}/quadlet/systemd"
  mkdir -p "${units}" "${tmp}/redis-session"
  echo "# promoted compose" >"${RENAME_BUNDLE}/docker-compose.yml"
  cp "${T_UNIT_DIR}"/*.container "${units}/"
  rm -f "${units}/redis.container" "${units}/redis-exporter.container"
  printf '[Container]\nContainerName=redis-session\nImage=placeholder\nVolume=%s/redis-session:/data\n' "${tmp}" \
    >"${units}/redis-session.container"
  printf '[Container]\nContainerName=redis-session-exporter\nImage=placeholder\n' >"${units}/redis-session-exporter.container"
  write_app_unit "${units}/ingest.container" ingest "backend.service redis-session.service"
  write_app_unit "${units}/frontend.container" frontend "backend.service keycloak.service redis-session.service"

  printf 'services:\n  backend:\n    image: ghcr.io/krt-profit/basetool-backend@%s\n  frontend:\n    image: ghcr.io/krt-profit/basetool-frontend@%s\n  ingest:\n    image: ghcr.io/krt-profit/basetool-ingest@%s\n' \
    "${PDIG_BACKEND}" "${PDIG_FRONTEND}" "${PDIG_INGEST}" >"${T_STATE_DIR}/current-digest-pin.yml"
  write_marker "${PDIG_BACKEND}|${PDIG_FRONTEND}|${PDIG_INGEST}|$(hexdig 0ldc0)|${PDIG_KCSPI}"
  mapfile -t RENAME_RUN < <(
    podman_env
    podman_converged_env
    printf '%s\n' \
      "BASETOOL_MONITORING_ENABLED=true" \
      "FAKE_CONFIG_BUNDLE=${RENAME_BUNDLE}" \
      "FAKE_REQUIRE_UNIT_FILES=true"
  )
}

scenario_rename_retires_the_old_unit_inside_the_restart_window() {
  echo "Scenario: a release that renames a unit others Requires= retires the old one after the pull, in the restart window"
  local tmp rc=0
  tmp="$(mktmp)"
  rename_host "${tmp}"
  run_deploy -- "${RENAME_RUN[@]}" "FAKE_NOT_LOADED_UNITS=redis-exporter" || rc=$?
  assert_exit 0 "$rc" "rename: the release deploys"
  assert_contains "deploy successful" "rename: ...and reports success"
  assert_before "podman pull" "systemctl --user stop redis.service" \
    "rename: the retired unit is stopped only after the pull, so frontend and ingest stay up while it runs"
  assert_before "systemctl --user stop redis.service" "systemctl --user daemon-reload" \
    "rename: ...while its own definition is still loaded"
  assert_unit_gone redis "rename: the retired unit's file is removed once it is down"
  assert_unit_gone redis-exporter "rename: a retired unit that is not loaded is removed without a stop"
  assert_no_docker "stop redis-exporter.service" "rename: ...which is not attempted"
  assert_unit_installed redis-session "rename: the new unit is installed"
  assert_contains "stack units, from the installed units: [edge db-backend db-keycloak redis-session keycloak backend frontend ingest acme]" \
    "rename: the stack is the installed units, the new one before the first unit that requires it"
  assert_before "systemctl --user start redis-session.service" "systemctl --user start ingest.service" \
    "rename: the new unit starts before what requires it"
  assert_no_docker "start redis.service" "rename: the retired unit is not started again"
  if grep -qE 'retired units \[(redis-exporter redis|redis redis-exporter)\]' <<<"${LAST_OUTPUT}"; then
    record 1 "rename: the release parts name the retired units"
  else
    record 0 "rename: the release parts name the retired units"
  fi
  assert_docker "systemctl --user restart redis-session-exporter.service" "rename: the new monitoring unit is started by the monitoring apply"
  rm -rf "${tmp}"
}

scenario_rename_with_a_failed_pull_leaves_the_previous_stack_running() {
  echo "Scenario: a release that renames a unit and then fails its pull has stopped nothing and puts the previous units back"
  local tmp rc=0
  tmp="$(mktmp)"
  rename_host "${tmp}"
  run_deploy -- "${RENAME_RUN[@]}" "FAKE_PULL_RC=1" \
    "FAKE_NOT_LOADED_UNITS=redis-session redis-session-exporter" || rc=$?
  assert_exit 1 "$rc" "failed pull: the run exits non-zero"
  assert_contains "step 'pull the release images' failed (exit 1)" "failed pull: the FATAL line names the pull"
  assert_failure_metric "failed pull: the failure metric is written"
  assert_no_docker "systemctl --user stop" "failed pull: no unit was stopped, so the previous stack kept running"
  assert_no_apply "failed pull: nothing is started or restarted"
  assert_unit_installed redis "failed pull: the unit the release would retire is still installed"
  assert_unit_installed redis-exporter "failed pull: ...and so is the retired monitoring unit"
  assert_unit_gone redis-session "failed pull: the release's new unit, never loaded, is removed again"
  assert_unit_gone redis-session-exporter "failed pull: ...and its new monitoring unit"
  if grep -q '^Requires=backend.service redis.service$' "${T_UNIT_DIR}/ingest.container"; then
    record 1 "failed pull: the previous definition of a unit that requires the retired one is back"
  else
    record 0 "failed pull: the previous definition of a unit that requires the retired one is back"
  fi
  rm -rf "${tmp}"
}

scenario_retired_unit_that_cannot_be_stopped_fails_the_release() {
  echo "Scenario: a retired unit whose stop fails fails the release, keeps its unit and starts nothing of the release"
  local tmp rc=0
  tmp="$(mktmp)"
  rename_host "${tmp}"
  run_deploy -- "${RENAME_RUN[@]}" "FAKE_STOP_FAIL_UNITS=redis" || rc=$?
  assert_exit 1 "$rc" "stop fails: the release does not complete"
  assert_contains "health gate: the retired unit(s) [redis] could not be stopped — their unit files are kept" \
    "stop fails: the log names the unit and says its file is kept"
  assert_contains "rolling back" "stop fails: the release is rolled back"
  assert_count '^systemctl --user daemon-reload$' 1 "stop fails: the release's units are never loaded (only the rollback reloads)"
  assert_no_docker "start redis-session.service" "stop fails: nothing of the release is started"
  assert_unit_installed redis "stop fails: the unit that is still running keeps its file"
  assert_contains "rolled back to previous digest pin successfully" "stop fails: the previous stack comes back"
  assert_excludes "deploy successful" "stop fails: it is never reported as a success"
  rm -rf "${tmp}"
}

scenario_rollback_after_a_rename_starts_the_restored_units() {
  echo "Scenario: the rollback of a release that renamed units applies the units the restored tree has, monitoring included"
  local tmp rc=0
  tmp="$(mktmp)"
  rename_host "${tmp}"
  run_deploy -- "${RENAME_RUN[@]}" "FAKE_START_FAIL_UNITS=redis-session" || rc=$?
  assert_exit 1 "$rc" "rollback: the failed release exits non-zero"
  assert_contains "the first unit that did not come up is redis-session" "rollback: the gate names the new unit"
  assert_contains "rollback: stack units, from the installed units: [edge db-backend db-keycloak redis keycloak backend frontend ingest acme]" \
    "rollback: the stack is derived from the restored units"
  assert_contains "rolled back to previous digest pin successfully" "rollback: the rollback reaches health (no 'Unit not found')"
  assert_excludes "rollback ALSO failed" "rollback: ...and does not report failure"
  assert_docker "systemctl --user stop redis-session.service" "rollback: the release's new unit is stopped"
  assert_unit_gone redis-session "rollback: ...and its file removed"
  assert_unit_gone redis-session-exporter "rollback: ...and its new monitoring unit's"
  assert_unit_installed redis "rollback: the renamed unit is installed again"
  assert_before "systemctl --user start redis-session.service" "systemctl --user start redis.service" \
    "rollback: ...and started by the rollback"
  assert_unit_installed redis-exporter "rollback: the retired monitoring unit is installed again"
  assert_docker "systemctl --user start redis-exporter.service" "rollback: ...and started"
  assert_no_docker "restart redis-exporter.service" "rollback: ...not restarted"
  rm -rf "${tmp}"
}

scenario_missing_mount_source_of_a_new_unit_refuses_before_anything_changes() {
  echo "Scenario: a new unit that mounts a host path the host lacks is refused before anything changes"
  local tmp rc=0 units
  tmp="$(mktmp)"
  rename_host "${tmp}"
  units="${RENAME_BUNDLE}/quadlet/systemd"
  rmdir "${tmp}/redis-session"
  printf 'Volume=redis-data.volume:/cache\nVolume=%s/docker/redis:/etc/redis:ro\n' "${T_COMPOSE_DIR}" \
    >>"${units}/redis-session.container"
  run_deploy -- "${RENAME_RUN[@]}" || rc=$?
  assert_exit 1 "$rc" "missing source: the release is refused"
  assert_contains "PRE-FLIGHT: required mount source missing: ${tmp}/redis-session (redis-session)" \
    "missing source: the refusal names the path and the unit"
  assert_excludes "mounts redis-data.volume" "missing source: a named volume is not a host path"
  assert_excludes "mounts ${T_COMPOSE_DIR}/docker/redis" "missing source: a path the release tree delivers is not checked"
  assert_failure_metric "missing source: the refusal is a recorded failure"
  assert_no_docker "systemctl --user stop" "missing source: nothing is stopped"
  assert_no_apply "missing source: nothing is started"
  assert_unit_installed redis "missing source: the units are untouched"
  assert_unit_gone redis-session "missing source: ...and the new one is not installed"
  if [[ ! -d "${T_STATE_DIR}/config-previous" ]]; then
    record 1 "missing source: not even the snapshot was taken"
  else
    record 0 "missing source: not even the snapshot was taken"
  fi

  mkdir -p "${tmp}/redis-session"
  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy --force -- "${RENAME_RUN[@]}" || rc=$?
  assert_exit 0 "$rc" "missing source: once the path exists, --force applies the release"
  assert_unit_installed redis-session "missing source: ...and installs the new unit"
  rm -rf "${tmp}"
}

scenario_rename_retires_the_old_unit_inside_the_restart_window
scenario_rename_with_a_failed_pull_leaves_the_previous_stack_running
scenario_retired_unit_that_cannot_be_stopped_fails_the_release
scenario_rollback_after_a_rename_starts_the_restored_units
scenario_missing_mount_source_of_a_new_unit_refuses_before_anything_changes
scenario_podman_redefined_edge_restarts_alone_before_the_window

# The backend's migration step as the generator writes it: a oneshot the backend Requires= (REQ-DATA-051).
migrate_units() {
  local unit="${T_UNIT_DIR}/backend.container" body
  body="$(cat "${unit}")"
  printf '[Unit]\nAfter=db-backend.service backend-migrate.service\nRequires=db-backend.service backend-migrate.service\n%s\n' \
    "${body}" >"${unit}"
  printf '[Unit]\nRequires=db-backend.service\n[Container]\nContainerName=backend-migrate\nImage=placeholder\nExec=migrate\n[Service]\nType=oneshot\n' \
    >"${T_UNIT_DIR}/backend-migrate.container"
}

scenario_podman_migration_step_runs_inside_the_backend_start() {
  echo "Scenario: the migration step runs as part of the backend's start, pinned to the backend's digest"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  podman_units "${tmp}"
  migrate_units
  write_marker "${PMARKER_OLD}"
  mapfile -t pod < <(podman_env)
  mapfile -t conv < <(podman_converged_env)
  run_deploy -- "${pod[@]}" "${conv[@]}" || rc=$?
  assert_exit 0 "$rc" "migrate: a release that moves the backend deploys"
  assert_contains "deploy successful" "migrate: success is reported"
  assert_pin_binds backend "${PDIG_BACKEND}" "migrate: the backend is pinned to the release's digest"
  assert_pin_binds backend-migrate "${PDIG_BACKEND}" "migrate: ...and the step to the same digest, so it migrates for the image that starts"
  assert_docker "systemctl --user start backend.service" "migrate: the backend is started, which runs the step first (Requires=, After=)"
  assert_no_docker "start backend-migrate.service" "migrate: the step is never started on its own, which would run it twice"
  assert_no_docker "stop backend-migrate.service" "migrate: ...nor stopped, which would take the backend down with it"
  assert_contains "one restart window: stopping [backend frontend ingest] and what requires them" \
    "migrate: the window names the re-pinned apps, not the step"
  if grep -A1 -x '  backend-migrate:' "${T_STATE_DIR}/current-digest-pin.yml" 2>/dev/null \
    | grep -qx "    image: ghcr.io/krt-profit/basetool-backend@${PDIG_BACKEND}"; then
    record 1 "migrate: the pin record names the step, so a rollback rebinds it"
  else
    record 0 "migrate: the pin record names the step, so a rollback rebinds it"
  fi
  rm -rf "${tmp}"
}

scenario_podman_failed_migration_rolls_the_release_back() {
  echo "Scenario: a migration step that fails keeps the release's backend from starting and rolls the release back"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  podman_units "${tmp}"
  migrate_units
  write_marker "${PMARKER_OLD}"
  mapfile -t pod < <(podman_env)
  mapfile -t conv < <(podman_converged_env)
  run_deploy -- "${pod[@]}" "${conv[@]}" >/dev/null 2>&1 || true

  : >"${T_DOCKER_LOG}"
  run_deploy -- "${pod[@]}" "${conv[@]}" \
    "FAKE_REMOTE_BACKEND=${PDIG_BACKEND_NEW}" \
    "FAKE_UNHEALTHY_DIGEST=${PDIG_BACKEND_NEW}" \
    "FAKE_FAILED_UNITS=backend-migrate" || rc=$?
  assert_exit 1 "$rc" "failed migration: the release fails"
  assert_contains "did not come up, in start order: [backend-migrate backend]" \
    "failed migration: the step is named before the backend that required it"
  assert_contains "the migration step backend-migrate failed, so the backend never started (the backend image changed: yes)" \
    "failed migration: the gate says the migration is the cause"
  assert_contains "rolled back to previous digest pin successfully" "failed migration: the previous release comes back"
  assert_pin_binds backend "${PDIG_BACKEND}" "failed migration: the backend is rebound to the previous digest"
  assert_pin_binds backend-migrate "${PDIG_BACKEND}" "failed migration: ...and the step with it"
  assert_no_docker "start backend-migrate.service" "failed migration: the step is never started on its own, not even by the rollback"
  rm -rf "${tmp}"
}

scenario_podman_unset_runtime_login_stops_nothing() {
  echo "Scenario: a release whose units need the runtime login the host .env lacks is refused before anything stops"
  local tmp rc=0
  tmp="$(mktmp)"
  env_d_host "${tmp}"
  write_strict_env_renderer
  printf 'BACKEND_DB_USER=basetool_backend\nBACKEND_DB_PASSWORD=owner-thr0waway\n' >>"${T_CONFIG_DIR}/basetool.env"
  write_env_d_bundle "${ENV_D_BUNDLE}" updated old
  # shellcheck disable=SC2016
  printf 'SPRING_DATASOURCE_USERNAME=${BACKEND_DB_APP_USER:?BACKEND_DB_APP_USER must be set in .env}\n' \
    >>"${ENV_D_BUNDLE}/quadlet/env.d/backend.env.tmpl"
  # shellcheck disable=SC2016
  printf 'SPRING_DATASOURCE_USERNAME=${BACKEND_DB_USER:?BACKEND_DB_USER must be set in .env}\n' \
    >"${ENV_D_BUNDLE}/quadlet/env.d/backend-migrate.env.tmpl"
  run_deploy -- "${ENV_D_RUN[@]}" "FAKE_REMOTE_CONFIG=$(hexdig c0ff7)" || rc=$?
  assert_exit 1 "$rc" "runtime login: the release is refused"
  assert_contains "required variables are unset: BACKEND_DB_APP_USER" "runtime login: the missing variable is named"
  assert_contains "rendering ${T_CONFIG_DIR}/env.d from the bundle's templates failed" \
    "runtime login: the render refusal is what stops it"
  assert_count '^systemctl --user (stop|restart|start) ' 0 "runtime login: no unit is stopped, restarted or started"
  assert_env_d_says backend 'BACKEND_SETTING=old' "runtime login: the running backend keeps the environment it had"

  printf 'BACKEND_DB_APP_USER=basetool_backend_app\n' >>"${T_CONFIG_DIR}/basetool.env"
  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy --force -- "${ENV_D_RUN[@]}" "FAKE_REMOTE_CONFIG=$(hexdig c0ff7)" || rc=$?
  assert_exit 0 "$rc" "runtime login: once the host .env sets it, the same release deploys"
  # shellcheck disable=SC2016
  assert_env_d_says backend 'SPRING_DATASOURCE_USERNAME=${BACKEND_DB_APP_USER:?BACKEND_DB_APP_USER must be set in .env}' \
    "runtime login: the backend's environment names the runtime role"
  # shellcheck disable=SC2016
  assert_env_d_says backend-migrate 'SPRING_DATASOURCE_USERNAME=${BACKEND_DB_USER:?BACKEND_DB_USER must be set in .env}' \
    "runtime login: ...and the step's the owner role"
  rm -rf "${tmp}"
}

scenario_podman_migration_step_runs_inside_the_backend_start
scenario_podman_failed_migration_rolls_the_release_back
scenario_podman_unset_runtime_login_stops_nothing

KDIG_A="$(hexdig 4ca)"
KDIG_B="$(hexdig 4cb)"
KDIG_C="$(hexdig 4cc)"
KDIG_D="$(hexdig 4cd)"

# The keycloak container as running_stack_drift sees it when it runs the image with digest $1.
keycloak_converged_env() {
  printf '%s\n' "FAKE_PS_keycloak=cid-keycloak" "FAKE_REPODIGESTS_keycloak=${KC_IMAGE}@$1"
}

assert_no_pin() {
  if [[ ! -f "${T_UNIT_DIR}/${1}.container.d/10-digest-pin.conf" ]]; then
    record 1 "$2"
  else
    record 0 "$2 ($(tail -n 1 "${T_UNIT_DIR}/${1}.container.d/10-digest-pin.conf"))"
  fi
}

scenario_keycloak_image_is_verified_pinned_and_pulled() {
  echo "Scenario: the release's Keycloak image is verified, pinned by digest, pulled and recorded"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  podman_units "${tmp}"
  write_marker "${PMARKER}"
  mapfile -t pod < <(podman_env)
  mapfile -t conv < <(podman_converged_env)
  run_deploy -- "${pod[@]}" "${conv[@]}" "FAKE_REMOTE_KEYCLOAK=${KDIG_A}" "FAKE_KC_LINES=${KDIG_A}=26.8" || rc=$?
  assert_exit 0 "$rc" "keycloak image: the first release that carries one deploys"
  assert_contains "target keycloak ${KDIG_A}" "keycloak image: the target digest is logged"
  assert_docker "cosign verify ${KC_IMAGE}@${KDIG_A}" "keycloak image: its signature is verified"
  assert_pin_binds keycloak "${KDIG_A}" "keycloak image: the keycloak unit is pinned to the digest"
  assert_count "^podman pull .*${KC_IMAGE}@${KDIG_A}" 1 "keycloak image: ...and it is pulled by digest"
  assert_contains "images [backend frontend ingest keycloak]" "keycloak image: the log names it among the images that move"
  assert_excludes "CARVE-OUT" "keycloak image: an image with no pinned predecessor is not a line change"
  assert_marker "${PMARKER}|${KDIG_A}" "keycloak image: the record carries the Keycloak digest as its sixth field"

  : >"${T_DOCKER_LOG}"
  rc=0
  mapfile -t kc < <(keycloak_converged_env "${KDIG_A}")
  run_deploy -- "${pod[@]}" "${conv[@]}" "${kc[@]}" "FAKE_REMOTE_KEYCLOAK=${KDIG_A}" "FAKE_KC_LINES=${KDIG_A}=26.8" || rc=$?
  assert_exit 0 "$rc" "keycloak image: the same release again exits 0"
  assert_no_apply "keycloak image: ...and changes nothing"
  rm -rf "${tmp}"
}

scenario_keycloak_line_change_waits_for_force() {
  echo "Scenario: a same-line Keycloak rebuild applies; a line change waits for --force"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  podman_units "${tmp}"
  write_marker "${PMARKER}"
  mapfile -t pod < <(podman_env)
  mapfile -t conv < <(podman_converged_env)
  local lines="FAKE_KC_LINES=${KDIG_A}=26.8 ${KDIG_B}=26.8 ${KDIG_C}=26.9"
  run_deploy -- "${pod[@]}" "${conv[@]}" "FAKE_REMOTE_KEYCLOAK=${KDIG_A}" "${lines}" >/dev/null 2>&1 || true

  : >"${T_DOCKER_LOG}"
  mapfile -t kc < <(keycloak_converged_env "${KDIG_A}")
  run_deploy -- "${pod[@]}" "${conv[@]}" "${kc[@]}" "FAKE_REMOTE_KEYCLOAK=${KDIG_B}" "${lines}" || rc=$?
  assert_exit 0 "$rc" "same line: a rebuild on the pinned Keycloak line deploys"
  assert_excludes "CARVE-OUT" "same line: it is not gated"
  assert_pin_binds keycloak "${KDIG_B}" "same line: keycloak is pinned to the rebuild"
  assert_contains "images [keycloak]" "same line: the log names only the Keycloak image"
  assert_docker "systemctl --user stop keycloak.service" "same line: keycloak is stopped, so the new image lands"

  : >"${T_DOCKER_LOG}"
  rc=0
  mapfile -t kc < <(keycloak_converged_env "${KDIG_B}")
  run_deploy -- "${pod[@]}" "${conv[@]}" "${kc[@]}" "FAKE_REMOTE_KEYCLOAK=${KDIG_C}" "${lines}" || rc=$?
  assert_exit 3 "$rc" "line change: a new Keycloak line is refused"
  assert_contains "CARVE-OUT: the Keycloak line of ${KC_IMAGE} changed" "line change: the refusal names the gate"
  assert_contains "old: 26.8" "line change: ...the pinned line"
  assert_contains "new: 26.9" "line change: ...and the target line"
  assert_no_apply "line change: nothing is started"
  assert_pin_binds keycloak "${KDIG_B}" "line change: keycloak stays pinned to the running image"
  assert_metric_set basetool_deploy_last_blocked_timestamp "line change: the block is a recorded metric"

  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy -- "${pod[@]}" "${conv[@]}" "${kc[@]}" "FAKE_REMOTE_KEYCLOAK=${KDIG_C}" "${lines}" || rc=$?
  assert_exit 0 "$rc" "line change: the next tick for the same target skips quietly"
  assert_contains "still operator-gated" "line change: ...and says why"

  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy --force -- "${pod[@]}" "${conv[@]}" "${kc[@]}" "FAKE_REMOTE_KEYCLOAK=${KDIG_C}" "${lines}" || rc=$?
  assert_exit 0 "$rc" "line change: --force applies it"
  assert_contains "Keycloak line upgrade 26.8 → 26.9 forced (--force)" "line change: ...and logs the forced upgrade"
  assert_pin_binds keycloak "${KDIG_C}" "line change: keycloak is pinned to the new line"

  : >"${T_DOCKER_LOG}"
  rc=0
  mapfile -t kc < <(keycloak_converged_env "${KDIG_C}")
  run_deploy -- "${pod[@]}" "${conv[@]}" "${kc[@]}" "FAKE_REMOTE_KEYCLOAK=${KDIG_D}" "${lines}" || rc=$?
  assert_exit 3 "$rc" "unlabelled: an image whose line cannot be read is refused"
  assert_contains "new: unknown" "unlabelled: ...and the refusal says the line is unknown"
  rm -rf "${tmp}"
}

# A converged host whose keycloak unit runs the project's image, with a release that has one deployed.
keycloak_lookup_host() {
  setup_host "$1"
  podman_units "$1"
  sed -i "s#^Image=placeholder\$#Image=${KC_IMAGE}:stable#" "${T_UNIT_DIR}/keycloak.container"
  write_marker "${PMARKER}|${KDIG_A}"
  mapfile -t T_LOOKUP_FAKE < <(
    podman_env
    podman_converged_env
    keycloak_converged_env "${KDIG_A}"
  )
}

assert_no_state_file() {
  if [[ ! -e "${T_STATE_DIR}/$1" ]]; then
    record 1 "$2"
  else
    record 0 "$2 ($1 exists)"
  fi
}

scenario_keycloak_lookup_that_fails_once_is_waited_out() {
  echo "Scenario: one failed lookup of the Keycloak image on a converged host changes and reports nothing; a lasting one fails the deploy until the lookup works again"
  local tmp rc=0
  tmp="$(mktmp)"
  keycloak_lookup_host "${tmp}"
  run_deploy -- "${T_LOOKUP_FAKE[@]}" || rc=$?
  assert_exit 0 "$rc" "lookup fails once: the tick is no failure"
  assert_contains "${KC_IMAGE}:stable is not resolvable" "lookup fails once: the log names the image"
  assert_no_docker "podman pull" "lookup fails once: nothing is pulled"
  assert_no_apply "lookup fails once: nothing is started"
  assert_no_deploy_stamp basetool_deploy_last_failure_timestamp "lookup fails once: no failure is stamped"
  rc=0
  run_deploy -- "${T_LOOKUP_FAKE[@]}" "FAKE_REMOTE_KEYCLOAK=${KDIG_A}" || rc=$?
  assert_exit 0 "$rc" "lookup works again: the tick succeeds"
  assert_no_state_file keycloak-unresolved.since "lookup works again: the next failed one starts a new wait"

  printf '%d %s\n' "$(($(date +%s) - 1000))" "${PMARKER}" >"${T_STATE_DIR}/keycloak-unresolved.since"
  rc=0
  run_deploy -- "${T_LOOKUP_FAKE[@]}" || rc=$?
  assert_exit 1 "$rc" "lookup keeps failing: the run fails"
  assert_contains "PRE-FLIGHT: the keycloak unit runs ${KC_IMAGE}, but ${KC_IMAGE}:stable is not resolvable" \
    "lookup keeps failing: the refusal names the image"
  assert_no_docker "podman pull" "lookup keeps failing: nothing is pulled"
  assert_no_docker "systemctl --user stop" "lookup keeps failing: nothing is stopped"
  assert_no_apply "lookup keeps failing: nothing is started"
  assert_no_pin backend "lookup keeps failing: no digest pin is written"
  assert_failure_metric "lookup keeps failing: the failure is stamped"
  rc=0
  run_deploy -- "${T_LOOKUP_FAKE[@]}" "FAKE_REMOTE_KEYCLOAK=${KDIG_A}" || rc=$?
  assert_exit 0 "$rc" "lookup recovered: the tick succeeds"
  assert_contains "already at target digests" "lookup recovered: ...with nothing to do"
  assert_no_deploy_stamp basetool_deploy_last_failure_timestamp "lookup recovered: the failure is no longer reported"
  rm -rf "${tmp}"
}

scenario_failure_of_an_incompletely_resolved_target_ends_with_the_next_good_tick() {
  echo "Scenario: a failure whose target lacks the config or the provider JAR belongs to the deployed release and ends once everything resolves; one with another app image does not"
  local tmp rc=0 missing
  tmp="$(mktmp)"
  keycloak_lookup_host "${tmp}"
  T_LOOKUP_FAKE+=("BASETOOL_COSIGN_VERIFY_ATTEMPTS=1")
  for missing in CONFIG KCSPI; do
    rc=0
    run_deploy -- "${T_LOOKUP_FAKE[@]}" "FAKE_REMOTE_KEYCLOAK=${KDIG_A}" "FAKE_REMOTE_${missing}=" "FAKE_COSIGN_RC=1" || rc=$?
    assert_exit 1 "$rc" "${missing} and signature lookup fail: the run fails"
    assert_failure_metric "${missing} and signature lookup fail: the failure is stamped"
    run_deploy -- "${T_LOOKUP_FAKE[@]}" "FAKE_REMOTE_KEYCLOAK=${KDIG_A}" || true
    assert_no_deploy_stamp basetool_deploy_last_failure_timestamp "${missing} and signature lookup fail: the next good tick ends the report"
  done

  local without_config="${PMARKER%|*|*}||${PMARKER##*|}"
  printf '%d %s\n' "$(($(date +%s) - 1000))" "${without_config}" >"${T_STATE_DIR}/keycloak-unresolved.since"
  rc=0
  run_deploy -- "${T_LOOKUP_FAKE[@]}" "FAKE_REMOTE_CONFIG=" || rc=$?
  assert_exit 1 "$rc" "config and Keycloak lookups keep failing: the run fails"
  assert_failure_metric "config and Keycloak lookups keep failing: the failure is stamped"
  run_deploy -- "${T_LOOKUP_FAKE[@]}" "FAKE_REMOTE_KEYCLOAK=${KDIG_A}" || true
  assert_no_deploy_stamp basetool_deploy_last_failure_timestamp "config and Keycloak lookups keep failing: the next good tick ends the report"

  run_deploy -- "${T_LOOKUP_FAKE[@]}" "FAKE_REMOTE_KEYCLOAK=${KDIG_A}" "FAKE_REMOTE_CONFIG=" \
    "FAKE_REMOTE_INGEST=$(hexdig 1ce9)" "FAKE_COSIGN_RC=1" || true
  run_deploy -- "${T_LOOKUP_FAKE[@]}" "FAKE_REMOTE_KEYCLOAK=${KDIG_A}" || true
  assert_failure_metric "another ingest image, config not resolved: the report stays"

  for missing in CONFIG KCSPI KEYCLOAK; do
    rm -f "${T_STATE_DIR}/deploy-failure.target" "${T_STATE_DIR}/textfile/deploy.prom" "${T_STATE_DIR}/failed.digests"
    run_deploy -- "${T_LOOKUP_FAKE[@]}" "FAKE_REMOTE_KEYCLOAK=${KDIG_A}" "FAKE_REMOTE_${missing}=$(hexdig 07e4)" "FAKE_COSIGN_RC=1" || true
    run_deploy -- "${T_LOOKUP_FAKE[@]}" "FAKE_REMOTE_KEYCLOAK=${KDIG_A}" || true
    assert_failure_metric "another ${missing} digest, resolved: the report stays"
  done
  rm -rf "${tmp}"
}

scenario_wait_that_cannot_be_recorded_fails_the_run() {
  echo "Scenario: a target that would be waited out fails the run when the start of the wait cannot be recorded"
  local tmp rc=0
  tmp="$(mktmp)"
  keycloak_lookup_host "${tmp}"
  mkdir "${T_STATE_DIR}/keycloak-unresolved.since"
  run_deploy -- "${T_LOOKUP_FAKE[@]}" || rc=$?
  assert_exit 1 "$rc" "Keycloak wait not recorded: the run fails"
  assert_contains "FATAL: ${T_STATE_DIR}/keycloak-unresolved.since cannot be written" "Keycloak wait not recorded: the message names the file"
  assert_contains "Make it writable or remove it, then: deploy.sh --force" "Keycloak wait not recorded: the message names the command that repeats the run"
  assert_failure_metric "Keycloak wait not recorded: the failure is stamped"
  rm -rf "${tmp}"

  tmp="$(mktmp)"
  setup_host "${tmp}"
  write_marker "sha256:backend-old|${DIG_FRONTEND}|${DIG_INGEST}|${DIG_CONFIG}|${DIG_KCSPI}"
  mkdir "${T_STATE_DIR}/mixed-release.since"
  mapfile -t fake < <(converged_env)
  rc=0
  run_deploy -- "${fake[@]}" "FAKE_REV_FRONTEND=rev-two" || rc=$?
  assert_exit 1 "$rc" "mixed set, wait not recorded: the run fails"
  assert_contains "FATAL: ${T_STATE_DIR}/mixed-release.since cannot be written" "mixed set, wait not recorded: the message names the file"
  assert_contains "Make it writable or remove it, then: deploy.sh --force" "mixed set, wait not recorded: the message names the command that repeats the run"
  assert_failure_metric "mixed set, wait not recorded: the failure is stamped"
  rm -rf "${tmp}"

  tmp="$(mktmp)"
  install_only_host "${tmp}"
  printf '[Container]\nContainerName=keycloak\nImage=%s:stable\n' "${KC_IMAGE}" >"${T_BUNDLE}/quadlet/systemd/keycloak.container"
  mkdir "${T_STATE_DIR}/keycloak-unresolved.since"
  rc=0
  run_deploy -- "${T_INSTALL_FAKE[@]}" || rc=$?
  assert_exit 1 "$rc" "new bundle, wait not recorded: the run fails"
  assert_contains "Make it writable or remove it, then: deploy.sh --force" "new bundle, wait not recorded: the message names the command that repeats the run"
  rmdir "${T_STATE_DIR}/keycloak-unresolved.since"
  run_deploy -- "${T_INSTALL_FAKE[@]}" || true
  assert_contains "in backoff window" "new bundle, wait not recorded: the next tick does not retry"
  run_deploy --force -- "${T_INSTALL_FAKE[@]}" || true
  assert_contains "is not resolvable — waiting for it" "new bundle, wait not recorded: the named command does"
  rm -rf "${tmp}"
}

scenario_keycloak_lookup_fails_for_a_new_config_bundle() {
  echo "Scenario: the Keycloak image of a release with a new config bundle does not resolve: waited out, then refused; --install-only is refused at once and reports nothing"
  local tmp rc=0
  tmp="$(mktmp)"
  install_only_host "${tmp}"
  printf '[Container]\nContainerName=keycloak\nImage=%s:stable\n' "${KC_IMAGE}" >"${T_BUNDLE}/quadlet/systemd/keycloak.container"
  run_deploy -- "${T_INSTALL_FAKE[@]}" "FAKE_REMOTE_KCSPI=$(hexdig 5b9)" "FAKE_KCSPI_JAR=NEW jar" || rc=$?
  assert_exit 0 "$rc" "new bundle, first sighting: the tick is no failure"
  assert_contains "keycloak-spi changed → staging" "new bundle, first sighting: the provider JAR was staged"
  assert_contains "${KC_IMAGE}:stable is not resolvable" "new bundle, first sighting: the log names the image"
  assert_file_says "${T_COMPOSE_DIR}/docker/edge/nginx.conf" "N edge" "new bundle, first sighting: the live config tree is untouched"
  assert_no_state_file keycloak-spi-stage.jar "new bundle, first sighting: no staged JAR is left"
  assert_no_state_file failed.digests "new bundle, first sighting: no backoff is recorded"
  assert_no_deploy_stamp basetool_deploy_last_failure_timestamp "new bundle, first sighting: no failure is stamped"

  rm -f "${T_STATE_DIR}/keycloak-unresolved.since"
  rc=0
  run_deploy --install-only -- "${T_INSTALL_FAKE[@]}" || rc=$?
  assert_exit 1 "$rc" "new bundle, --install-only: refused at once"
  assert_contains "PRE-FLIGHT: the keycloak unit runs ${KC_IMAGE}" "new bundle, --install-only: the refusal says why"
  assert_no_deploy_stamp basetool_deploy_last_failure_timestamp "new bundle, --install-only: no failure is stamped"
  assert_no_state_file failed.digests "new bundle, --install-only: no backoff is recorded"
  assert_hold no "new bundle, --install-only: the timer is not held"

  printf '%d %s\n' "$(($(date +%s) - 1000))" "${MARKER_INSTALLED}" >"${T_STATE_DIR}/keycloak-unresolved.since"
  rc=0
  run_deploy -- "${T_INSTALL_FAKE[@]}" || rc=$?
  assert_exit 1 "$rc" "new bundle, lasting: the release is refused"
  assert_failure_metric "new bundle, lasting: the failure is stamped"
  assert_file_says "${T_COMPOSE_DIR}/docker/edge/nginx.conf" "N edge" "new bundle, lasting: the live config tree is untouched"
  rm -rf "${tmp}"
}

scenario_keycloak_rollback_drops_a_pin_the_previous_release_lacked() {
  echo "Scenario: a rollback to a release without a Keycloak image returns keycloak to its unit's own image"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_host "${tmp}"
  podman_units "${tmp}"
  write_marker "${PMARKER_OLD}"
  mapfile -t pod < <(podman_env)
  mapfile -t conv < <(podman_converged_env)
  run_deploy -- "${pod[@]}" "${conv[@]}" >/dev/null 2>&1 || true
  assert_no_pin keycloak "rollback: the release without a Keycloak image pins none"

  : >"${T_DOCKER_LOG}"
  run_deploy -- "${pod[@]}" "${conv[@]}" "FAKE_REMOTE_KEYCLOAK=${KDIG_A}" "FAKE_KC_LINES=${KDIG_A}=26.8" \
    "FAKE_UNHEALTHY_DIGEST=${KDIG_A}" "FAKE_FAILED_UNITS=keycloak" || rc=$?
  assert_exit 1 "$rc" "rollback: keycloak failing on its new image fails the release"
  assert_contains "KEYCLOAK did not come up on its new image" "rollback: the gate names the image as the cause"
  assert_contains "rolled back to previous digest pin successfully" "rollback: the previous release comes back"
  assert_no_pin keycloak "rollback: the Keycloak pin the previous release lacked is removed"
  assert_pin_binds backend "${PDIG_BACKEND}" "rollback: the apps stay on the previous release's digests"
  assert_marker "${PMARKER}" "rollback: the record still names the previous release"
  rm -rf "${tmp}"
}

scenario_keycloak_reapply_reads_the_sixth_field() {
  echo "Scenario: --reapply re-applies the recorded Keycloak image and refuses a record it cannot read"
  local tmp rc=0
  tmp="$(mktmp)"
  reapply_host "${tmp}"
  write_marker "${MARKER}|${KDIG_A}"
  mapfile -t fake < <(spi_env)
  run_deploy --reapply -- "${fake[@]}" "FAKE_CONFIG_BUNDLE=${T_BUNDLE}" "FAKE_KCSPI_JAR=OLD jar" \
    "FAKE_REMOTE_KEYCLOAK=${KDIG_B}" "FAKE_KC_LINES=${KDIG_A}=26.8" || rc=$?
  assert_exit 0 "$rc" "reapply: the deployed release is re-applied"
  assert_contains "target keycloak ${KDIG_A}" "reapply: the target is the recorded Keycloak digest"
  assert_no_docker "basetool-keycloak:stable" "reapply: ...and the tag, which names another image, is not resolved"
  assert_pin_binds keycloak "${KDIG_A}" "reapply: keycloak is pinned to the recorded digest"
  assert_marker "${MARKER}|${KDIG_A}" "reapply: the record is unchanged"

  write_marker "${MARKER}|${KDIG_A}|$(hexdig 7)"
  rc=0
  run_deploy --reapply -- "${fake[@]}" || rc=$?
  assert_exit 1 "$rc" "reapply: a record with a seventh field is refused"
  assert_contains "has more than six fields" "reapply: ...and the refusal says why"
  rm -rf "${tmp}"
}

STOPPED_APPLICATIONS="FAKE_NOT_LOADED_UNITS=frontend ingest backend backend-migrate keycloak"
NO_APPLICATION_CONTAINERS=("FAKE_PS_backend=" "FAKE_PS_frontend=" "FAKE_PS_ingest=")
MARKER_INSTALLED="${DIG_BACKEND_NEXT}|${DIG_FRONTEND}|${DIG_INGEST}|${DIG_CONFIG_NEXT}|${DIG_KCSPI}"

install_only_host() {
  reapply_host "$1"
  seed_release_tree "${T_BUNDLE}" "N+1"
  printf '%s\n' frontend ingest backend keycloak >"${T_DOWN}"
  mapfile -t T_INSTALL_FAKE < <(spi_env)
  T_INSTALL_FAKE+=("${NO_APPLICATION_CONTAINERS[@]}" "${STOPPED_APPLICATIONS}" "FAKE_CONFIG_BUNDLE=${T_BUNDLE}"
    "FAKE_REMOTE_BACKEND=${DIG_BACKEND_NEXT}" "FAKE_REMOTE_CONFIG=${DIG_CONFIG_NEXT}")
}

assert_hold() {
  local want="$1" desc="$2" got=no
  [[ -e "${T_STATE_DIR}/install-only.hold" ]] && got=yes
  if [[ "${got}" == "${want}" ]]; then
    record 1 "${desc}"
  else
    record 0 "${desc} (hold present: ${got}, expected ${want})"
  fi
}

assert_untouched_units() {
  assert_count '^systemctl --user (start|restart|stop) ' 0 "$1"
}

scenario_install_only_installs_a_release_and_starts_nothing() {
  echo "Scenario: --install-only --tag installs everything of the release, records it, and starts nothing; the timer waits until --reapply has applied it"
  local tmp rc=0
  tmp="$(mktmp)"
  install_only_host "${tmp}"
  echo "Environment=REDEFINED=1" >>"${T_BUNDLE}/quadlet/systemd/edge.container"
  echo "Environment=REDEFINED=1" >>"${T_BUNDLE}/quadlet/systemd/backend.container"
  printf '%s 3 %d\n' "${MARKER_INSTALLED}" "$(date +%s)" >"${T_STATE_DIR}/failed.digests"
  run_deploy --tag 1.2.3 --install-only -- "${T_INSTALL_FAKE[@]}" || rc=$?
  assert_exit 0 "$rc" "install only: the run succeeds"
  assert_docker "basetool-backend:1.2.3" "install only: the given tag is resolved"
  assert_docker "cosign verify ghcr.io/krt-profit/basetool-backend@${DIG_BACKEND_NEXT}" "install only: its signatures are verified"
  assert_docker "podman pull --quiet ghcr.io/krt-profit/basetool-backend@${DIG_BACKEND_NEXT}" "install only: its images are pulled"
  assert_file_says "${T_COMPOSE_DIR}/docker/edge/nginx.conf" "N+1 edge" "install only: its config tree is live"
  assert_file_says "${T_COMPOSE_DIR}/keycloak/providers/keycloak-spi.jar" "NEW jar" "install only: its provider JAR is live"
  assert_pin_binds backend "${DIG_BACKEND_NEXT}" "install only: its digests are pinned"
  assert_docker "systemctl --user daemon-reload" "install only: systemd knows the installed units"
  assert_before "podman pull" "systemctl --user daemon-reload" "install only: ...once everything is in place"
  assert_untouched_units "install only: no unit is started, restarted or stopped"
  assert_marker "${MARKER_INSTALLED}" "install only: last-deployed.digests names the installed release"
  assert_failed_record "${MARKER_INSTALLED}" 3 "install only: a release in backoff is installed, and its record stays"
  assert_contains "nothing was started" "install only: the log says so"
  assert_contains "deploy.sh --reapply" "install only: ...and how to go on"
  assert_no_deploy_stamp basetool_deploy_last_success_timestamp "install only: no success is stamped"
  assert_health_stamp basetool_deploy_last_stack_healthy_timestamp no "install only: no healthy stack is stamped"
  assert_hold yes "install only: the timer is held"

  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy -- "${T_INSTALL_FAKE[@]}" || rc=$?
  assert_exit 0 "$rc" "held, same release: the tick exits 0"
  assert_contains "--install-only has run on this host and no release has been applied since" "held, same release: the log says why it does nothing"
  assert_untouched_units "held, same release: the missing containers are not brought back"

  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy -- "${T_INSTALL_FAKE[@]}" "FAKE_REMOTE_BACKEND=${DIG_BACKEND}" || rc=$?
  assert_exit 0 "$rc" "held, another release promoted: the tick exits 0"
  assert_no_docker "podman pull" "held, another release promoted: it is not deployed"
  assert_untouched_units "held, another release promoted: nothing is started"
  assert_marker "${MARKER_INSTALLED}" "held, another release promoted: the record still names the installed one"

  : >"${T_DOCKER_LOG}"
  : >"${T_DOWN}.starts"
  rc=0
  run_deploy --reapply -- "${T_INSTALL_FAKE[@]}" || rc=$?
  assert_exit 0 "$rc" "applied: --reapply succeeds"
  assert_starts frontend 1 "applied: frontend is started"
  assert_starts ingest 1 "applied: ingest is started"
  assert_docker "systemctl --user restart edge.service" "applied: the edge, which ran on through the install, gets its new definition"
  assert_docker "systemctl --user stop acme.service" "applied: ...and so does acme, whose mounted files changed"
  assert_count '^systemctl --user (stop|restart) .*(frontend|ingest|backend|keycloak)\.service' 0 \
    "applied: a unit that was stopped during the install is only started"
  assert_nothing_down "applied: the stack is up"
  assert_marker "${MARKER_INSTALLED}" "applied: the record names the installed release"
  assert_health_stamp basetool_deploy_last_stack_healthy_timestamp yes "applied: the healthy heartbeat is stamped"
  assert_hold no "applied: the timer runs again"
  rm -rf "${tmp}"
}

scenario_install_only_of_the_deployed_release_keeps_the_anchors() {
  echo "Scenario: --install-only of the release the host already records re-delivers it and rotates no rollback anchor"
  local tmp rc=0
  tmp="$(mktmp)"
  install_only_host "${tmp}"
  seed_release_tree "${T_BUNDLE}" "N"
  echo "half of another release" >"${T_COMPOSE_DIR}/docker/edge/nginx.conf"
  run_deploy --install-only -- "${T_INSTALL_FAKE[@]}" "FAKE_REMOTE_BACKEND=${DIG_BACKEND}" \
    "FAKE_REMOTE_CONFIG=${DIG_CONFIG}" || rc=$?
  assert_exit 0 "$rc" "install the deployed release: the run succeeds"
  assert_file_says "${T_COMPOSE_DIR}/docker/edge/nginx.conf" "N edge" "install the deployed release: its config is delivered again"
  assert_file_says "${T_COMPOSE_DIR}/keycloak/providers/keycloak-spi.jar" "NEW jar" "install the deployed release: ...and its provider JAR"
  assert_anchors_keep_previous "install the deployed release"
  assert_untouched_units "install the deployed release: nothing is started"
  assert_marker "${MARKER}" "install the deployed release: the record is unchanged"
  assert_hold yes "install the deployed release: the timer is held"

  : >"${T_DOCKER_LOG}"
  rc=0
  mapfile -t fake < <(spi_env)
  run_deploy --reapply -- "${fake[@]}" "FAKE_CONFIG_BUNDLE=${T_BUNDLE}" || rc=$?
  assert_exit 0 "$rc" "services started by hand: --reapply succeeds"
  assert_hold no "services started by hand: ...and ends the hold"
  rm -rf "${tmp}"
}

scenario_install_only_hold_lets_only_a_reapply_start_something() {
  echo "Scenario: while the hold exists --force and --tag are refused, a check and another install are not, and only --reapply starts the stack"
  local tmp rc=0 args
  tmp="$(mktmp)"
  install_only_host "${tmp}"
  run_deploy --tag 1.2.3 --install-only -- "${T_INSTALL_FAKE[@]}" || rc=$?
  assert_exit 0 "$rc" "held: the release is installed"
  : >"${T_DOCKER_LOG}"
  for args in "--force" "--tag stable" "--tag 1.2.4 --force"; do
    rc=0
    # shellcheck disable=SC2086
    run_deploy ${args} -- "${T_INSTALL_FAKE[@]}" "FAKE_REMOTE_BACKEND=${DIG_BACKEND}" || rc=$?
    assert_exit 1 "$rc" "held, ${args}: refused"
    assert_contains "deploy.sh --reapply" "held, ${args}: the refusal names the command that starts the installed release"
    assert_contains "deploy.sh --tag <ref> --install-only" "held, ${args}: ...and the one that installs another"
  done
  assert_no_docker "podman login" "held, refused: the registry is not contacted"
  assert_untouched_units "held, refused: nothing is started"
  assert_marker "${MARKER_INSTALLED}" "held, refused: the record still names the installed release"
  assert_hold yes "held, refused: the hold stays"

  for args in "--check-only" "--check-only --force" "--check-only --tag 1.2.4"; do
    rc=0
    # shellcheck disable=SC2086
    run_deploy ${args} -- "${T_INSTALL_FAKE[@]}" || rc=$?
    assert_exit 0 "$rc" "held, ${args}: allowed"
    assert_contains "check-only: would be refused" "held, ${args}: says that the run itself would not start"
  done
  assert_untouched_units "held, checked: nothing is started"

  rc=0
  run_deploy --tag 1.2.4 --install-only -- "${T_INSTALL_FAKE[@]}" "FAKE_REMOTE_BACKEND=${DIG_BACKEND}" || rc=$?
  assert_exit 0 "$rc" "held: another release can be installed"
  assert_pin_binds backend "${DIG_BACKEND}" "held: ...and its digests are pinned"
  assert_untouched_units "held: ...and nothing is started"
  assert_hold yes "held: ...and the hold stays"
  rm -rf "${tmp}"
}

scenario_install_only_that_fails_halfway_still_restarts_what_ran_on() {
  echo "Scenario: a first --install-only of the recorded release fails after its files changed; the second finds them equal, and --reapply still restarts the units that ran on"
  local tmp rc=0
  tmp="$(mktmp)"
  install_only_host "${tmp}"
  T_INSTALL_FAKE+=("FAKE_REMOTE_BACKEND=${DIG_BACKEND}" "FAKE_REMOTE_CONFIG=${DIG_CONFIG}")
  echo "Environment=REDEFINED=1" >>"${T_BUNDLE}/quadlet/systemd/edge.container"
  echo "Environment=REDEFINED=1" >>"${T_BUNDLE}/quadlet/systemd/backend.container"
  run_deploy --install-only -- "${T_INSTALL_FAKE[@]}" "FAKE_PULL_RC=1" || rc=$?
  assert_exit 1 "$rc" "halfway: the first install fails"
  assert_hold yes "halfway: the timer is held"
  if [[ "$(sort "${T_STATE_DIR}/install-only.hold" | tr '\n' ' ')" == "acme edge " ]]; then
    record 1 "halfway: the hold lists the units that run on, and no stopped one"
  else
    record 0 "halfway: the hold lists the units that run on, and no stopped one (it says: $(tr '\n' ' ' <"${T_STATE_DIR}/install-only.hold"))"
  fi
  rc=0
  run_deploy --install-only -- "${T_INSTALL_FAKE[@]}" || rc=$?
  assert_exit 0 "$rc" "halfway: the second install succeeds"
  assert_contains "[acme edge] still run on their old definition" "halfway: ...and names the units that ran on"

  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy --reapply -- "${T_INSTALL_FAKE[@]}" || rc=$?
  assert_exit 0 "$rc" "halfway: --reapply succeeds"
  assert_docker "systemctl --user restart edge.service" "halfway: the edge gets its new definition"
  assert_docker "systemctl --user stop acme.service" "halfway: ...and so does acme"
  assert_hold no "halfway: the hold ends"
  rm -rf "${tmp}"
}

scenario_install_only_names_the_command_that_goes_on() {
  echo "Scenario: a failed install or a failed --reapply under the hold names the command that repeats it, and promises no automatic retry"
  local tmp rc=0
  tmp="$(mktmp)"
  install_only_host "${tmp}"
  run_deploy --tag 1.2.3 --install-only -- "${T_INSTALL_FAKE[@]}" "FAKE_PULL_RC=1" || rc=$?
  assert_exit 1 "$rc" "failed install: the run fails"
  assert_contains "repeat it with: deploy.sh --tag 1.2.3 --install-only" "failed install: the log names the command"
  assert_excludes "--force retries now" "failed install: ...and not a plain --force"
  assert_excludes "the next attempt backs off" "failed install: ...and promises no retry"

  rc=0
  run_deploy --tag 1.2.3 --install-only -- "${T_INSTALL_FAKE[@]}" || rc=$?
  assert_exit 0 "$rc" "repeated: the install succeeds"
  rc=0
  run_deploy --reapply -- "${T_INSTALL_FAKE[@]}" "FAKE_PULL_RC=1" || rc=$?
  assert_exit 1 "$rc" "failed --reapply: the run fails"
  assert_contains "repeat it with: deploy.sh --reapply" "failed --reapply: the log names the command"
  assert_excludes "the next automatic attempt" "failed --reapply: ...and promises no retry"
  assert_hold yes "failed --reapply: the timer is still held"
  rm -rf "${tmp}"

  tmp="$(mktmp)"
  install_only_host "${tmp}"
  echo "Volume=${tmp}/not-there:/data" >>"${T_BUNDLE}/quadlet/systemd/backend.container"
  rc=0
  run_deploy --tag 1.2.3 --install-only -- "${T_INSTALL_FAKE[@]}" || rc=$?
  assert_exit 1 "$rc" "missing mount source: refused"
  assert_contains "then: deploy.sh --tag 1.2.3 --install-only" "missing mount source: the refusal names the command"
  assert_hold no "missing mount source: nothing was changed, so the timer is not held"
  assert_no_deploy_stamp basetool_deploy_last_failure_timestamp "missing mount source: no failure is stamped"
  if [[ ! -e "${T_STATE_DIR}/failed.digests" ]]; then
    record 1 "missing mount source: ...and no backoff is recorded"
  else
    record 0 "missing mount source: ...and no backoff is recorded"
  fi

  rm -f "${T_STATE_DIR}/last-deployed.digests"
  : >"${T_STATE_DIR}/install-only.hold"
  rc=0
  run_deploy --reapply -- "${T_INSTALL_FAKE[@]}" || rc=$?
  assert_exit 1 "$rc" "nothing installed yet: --reapply is refused"
  assert_contains "deploy.sh --tag <ref> --install-only" "nothing installed yet: the refusal names the command that is allowed"
  rm -rf "${tmp}"
}

scenario_install_only_with_other_host_scripts_needs_force() {
  echo "Scenario: --install-only of a release built with other host scripts is refused without a hold, keeps an earlier one, and names --force instead of the old scripts"
  local tmp rc=0 dir
  tmp="$(mktmp)"
  install_only_host "${tmp}"
  dir="${tmp}/host-scripts"
  seed_host_scripts "${dir}"
  write_script_manifest "${dir}" "${T_BUNDLE}/host-scripts.sha256"
  echo "a newer order" >>"${dir}/deploy.sh"
  T_INSTALL_FAKE+=("BASETOOL_HOST_SCRIPTS_DIR=${dir}")
  run_deploy --tag 1.2.3 --install-only -- "${T_INSTALL_FAKE[@]}" || rc=$?
  assert_exit 1 "$rc" "other host scripts: refused"
  assert_contains "HOST SCRIPTS: [deploy.sh]" "other host scripts: the refusal names them"
  assert_contains "deploy.sh --tag 1.2.3 --install-only --force" "other host scripts: ...and the command that installs anyway"
  assert_excludes "the next tick then applies the release" "other host scripts: ...and promises no tick"
  assert_excludes "Install that release's scripts first" "other host scripts: ...and does not ask for the old release's scripts"
  assert_file_says "${T_COMPOSE_DIR}/docker/edge/nginx.conf" "N edge" "other host scripts: nothing is changed"
  assert_hold no "other host scripts: the timer is not held"
  assert_no_deploy_stamp basetool_deploy_last_failure_timestamp "other host scripts: no failure is stamped"
  assert_excludes "install the scripts of that release" "other host scripts: ...and nothing advises installing the old ones"

  echo "edge" >"${T_STATE_DIR}/install-only.hold"
  rc=0
  run_deploy --tag 1.2.3 --install-only -- "${T_INSTALL_FAKE[@]}" || rc=$?
  assert_exit 1 "$rc" "other host scripts, held before: refused"
  assert_file_says "${T_STATE_DIR}/install-only.hold" "edge" "other host scripts, held before: the hold stays as it was"

  rc=0
  run_deploy --tag 1.2.3 --install-only --force -- "${T_INSTALL_FAKE[@]}" || rc=$?
  assert_exit 0 "$rc" "other host scripts, --force: installed"
  assert_contains "host scripts: WARN deploy.sh differs" "other host scripts, --force: the difference is logged"
  assert_excludes "install the scripts of that release" "other host scripts, --force: ...without the advice to install the old ones"
  rc=0
  run_deploy --reapply -- "${T_INSTALL_FAKE[@]}" || rc=$?
  assert_exit 1 "$rc" "other host scripts, --reapply: refused"
  assert_contains "deploy.sh --reapply --force" "other host scripts, --reapply: the refusal names the command"
  assert_no_deploy_stamp basetool_deploy_last_failure_timestamp "other host scripts, --reapply: no failure is stamped"
  assert_health_stamp basetool_deploy_last_health_restart_failed_timestamp no "other host scripts, --reapply: ...and no failed restart either"
  assert_excludes "install the scripts of that release" "other host scripts, --reapply: ...and the old ones are not advised"
  rm -rf "${tmp}"
}

scenario_install_only_of_a_mixed_release_is_no_success() {
  echo "Scenario: --install-only of a set that is not one release installs nothing and says so with exit 1"
  local tmp rc=0
  tmp="$(mktmp)"
  install_only_host "${tmp}"
  run_deploy --install-only -- "${T_INSTALL_FAKE[@]}" "FAKE_REV_FRONTEND=rev-two" || rc=$?
  assert_exit 1 "$rc" "mixed set: refused"
  assert_contains "frontend is built from rev-two" "mixed set: the refusal names the image"
  assert_contains "nothing was installed" "mixed set: ...and says that nothing was installed"
  assert_excludes "the next tick retries" "mixed set: ...and promises no tick"
  assert_no_docker "podman pull" "mixed set: nothing is pulled"
  assert_marker "${MARKER}" "mixed set: the record is unchanged"
  assert_hold no "mixed set: the timer is not held"
  assert_no_deploy_stamp basetool_deploy_last_failure_timestamp "mixed set: no failure is stamped"
  rm -rf "${tmp}"
}

assert_rebuild_refused() {
  local scenario="$1" reason="$2" rc=0 unit
  shift 2
  : >"${T_DOCKER_LOG}"
  run_deploy --tag 1.2.3 --install-only -- "${T_INSTALL_FAKE[@]}" "$@" || rc=$?
  assert_exit 1 "$rc" "${scenario}: the rebuild is refused"
  assert_contains "${reason}" "${scenario}: the cause is visible"
  assert_no_state_file last-deployed.digests "${scenario}: no release is recorded"
  for unit in backend frontend ingest keycloak; do
    assert_no_pin "${unit}" "${scenario}: ${unit} is not pinned"
  done
  assert_untouched_units "${scenario}: no service is started"
}

setup_new_host() {
  install_only_host "$1"
  rm -rf "${T_UNIT_DIR:?}"/* "${T_STATE_DIR:?}"/* "${T_COMPOSE_DIR:?}/quadlet" "${T_COMPOSE_DIR:?}/keycloak"
}

assert_new_installation() {
  assert_exit 0 "$1" "new host: the run succeeds"
  assert_unit_installed db-backend "new host: the database unit is installed"
  assert_unit_installed backend "new host: ...and the backend's"
  assert_pin_binds backend "${DIG_BACKEND_NEXT}" "new host: the digests are pinned"
  assert_file_says "${T_COMPOSE_DIR}/keycloak/providers/keycloak-spi.jar" "NEW jar" "new host: the provider JAR is in place"
  assert_untouched_units "new host: nothing is started"
  assert_marker "$2" "new host: the release is recorded"
  assert_hold yes "new host: automatic deployment waits for the restore"
}

scenario_install_only_on_a_new_host() {
  echo "Scenario: --install-only on a host that never had a release installs its units and pins and records it"
  local tmp rc=0
  tmp="$(mktmp)"
  setup_new_host "${tmp}"
  run_deploy --install-only -- "${T_INSTALL_FAKE[@]}" || rc=$?
  assert_new_installation "$rc" "${MARKER_INSTALLED}"
  rm -rf "${tmp}"
}

scenario_supply_chain_rebuild() {
  echo "Scenario: supply-chain recovery drill on a new host (REQ-OPS-089)"
  local tmp rc=0 subject
  tmp="$(mktmp)"
  setup_new_host "${tmp}"
  printf '[Container]\nContainerName=keycloak\nImage=%s:stable\n' "${KC_IMAGE}" >"${T_BUNDLE}/quadlet/systemd/keycloak.container"
  seed_host_scripts "${tmp}/host-scripts"
  write_script_manifest "${tmp}/host-scripts" "${T_BUNDLE}/host-scripts.sha256"
  T_INSTALL_FAKE+=("FAKE_REMOTE_KEYCLOAK=${KDIG_A}" "FAKE_KC_LINES=${KDIG_A}=26.8"
    "BASETOOL_HOST_SCRIPTS_DIR=${tmp}/host-scripts" "BASETOOL_COSIGN_VERIFY_ATTEMPTS=1")

  assert_rebuild_refused "registry outage" "${KC_IMAGE}:1.2.3 is not resolvable" "FAKE_REMOTE_KEYCLOAK="
  assert_rebuild_refused "unexpected signer" "none of the expected identities matched" "FAKE_COSIGN_SUBJECT=untrusted"
  assert_rebuild_refused "missing source revision" "carries no readable org.opencontainers.image.revision label" "FAKE_REV_INGEST=none"
  echo "different bytes" >>"${tmp}/host-scripts/deploy.sh"
  assert_rebuild_refused "changed checksum" "HOST SCRIPTS: [deploy.sh]"
  seed_host_scripts "${tmp}/host-scripts"

  : >"${T_DOCKER_LOG}"
  run_deploy --tag 1.2.3 --install-only -- "${T_INSTALL_FAKE[@]}" || rc=$?
  assert_new_installation "$rc" "${MARKER_INSTALLED}|${KDIG_A}"
  assert_pin_binds keycloak "${KDIG_A}" "new host: the Keycloak digest is pinned"
  for subject in "backend@${DIG_BACKEND_NEXT}" "frontend@${DIG_FRONTEND}" "ingest@${DIG_INGEST}" \
    "config@${DIG_CONFIG_NEXT}" "keycloak-spi@${DIG_KCSPI}" "keycloak@${KDIG_A}"; do
    assert_before "cosign verify ghcr.io/krt-profit/basetool-${subject}" "podman create" \
      "new host: verified ${subject%%@*} by digest before staging"
  done
  rm -rf "${tmp}"
}

scenario_install_only_stops_only_a_retired_unit() {
  echo "Scenario: a unit the installed release no longer names is stopped and removed; a unit that will not stop fails the install"
  local tmp rc=0
  tmp="$(mktmp)"
  install_only_host "${tmp}"
  rm -f "${T_BUNDLE}/quadlet/systemd/acme.container"
  run_deploy --install-only -- "${T_INSTALL_FAKE[@]}" "FAKE_STOP_FAIL_UNITS=acme" || rc=$?
  assert_exit 1 "$rc" "retired unit will not stop: the install fails"
  assert_contains "[acme] could not be stopped" "retired unit will not stop: the log names it"
  assert_marker "${MARKER}" "retired unit will not stop: the record still names the release before"

  : >"${T_DOCKER_LOG}"
  rc=0
  run_deploy --install-only -- "${T_INSTALL_FAKE[@]}" || rc=$?
  assert_exit 0 "$rc" "retired unit: the install succeeds"
  assert_docker "systemctl --user stop acme.service" "retired unit: it is stopped"
  assert_unit_gone acme "retired unit: its file is removed"
  assert_count '^systemctl --user (start|restart) ' 0 "retired unit: nothing is started"
  assert_count '^systemctl --user stop ' 1 "retired unit: nothing else is stopped"
  rm -rf "${tmp}"
}

scenario_install_only_is_refused_before_anything_changes() {
  echo "Scenario: --install-only is refused while an application runs, while a deploy holds the lock, with --reapply, and for a release that does not resolve completely"
  local tmp rc=0
  tmp="$(mktmp)"
  install_only_host "${tmp}"
  run_deploy --install-only -- "${T_INSTALL_FAKE[@]}" "FAKE_NOT_LOADED_UNITS=frontend ingest backend-migrate" || rc=$?
  assert_exit 1 "$rc" "applications running: refused"
  assert_contains "--install-only: [backend keycloak] not stopped" "applications running: the refusal names them"
  assert_no_docker "podman login" "applications running: the registry is not contacted"
  assert_hold no "applications running: the timer is not held"

  rc=0
  run_deploy --install-only -- "${T_INSTALL_FAKE[@]}" "FAKE_NOT_LOADED_UNITS=frontend ingest backend keycloak" || rc=$?
  assert_exit 1 "$rc" "migration running: refused"
  assert_contains "--install-only: [backend-migrate] not stopped" "migration running: the refusal names it"

  rc=0
  run_deploy --install-only --reapply -- "${T_INSTALL_FAKE[@]}" || rc=$?
  assert_exit 1 "$rc" "with --reapply: refused"
  assert_contains "cannot be combined with --reapply" "with --reapply: the refusal says why"

  sed -i 's#\*basetool-keycloak-spi:\*) d=.*#*basetool-keycloak-spi:*) exit 1 ;;#' "${T_FAKE_BIN}/skopeo"
  rc=0
  run_deploy --install-only -- "${T_INSTALL_FAKE[@]}" || rc=$?
  assert_exit 1 "$rc" "provider JAR not resolvable: refused"
  assert_contains "basetool-keycloak-spi:stable" "provider JAR not resolvable: the refusal names it"
  assert_file_says "${T_COMPOSE_DIR}/docker/edge/nginx.conf" "N edge" "refused: the live config tree is untouched"
  assert_marker "${MARKER}" "refused: the record is unchanged"
  assert_hold no "refused: the timer is not held"

  printf '#!/usr/bin/env bash\nexit 1\n' >"${T_FAKE_BIN}/flock"
  rc=0
  run_deploy --install-only -- "${T_INSTALL_FAKE[@]}" || rc=$?
  assert_exit 1 "$rc" "a deploy is running: an install that did not happen is no success"
  assert_contains "another deploy is in progress" "a deploy is running: the refusal says why"
  rc=0
  run_deploy --reapply --force -- "${T_INSTALL_FAKE[@]}" || rc=$?
  assert_exit 1 "$rc" "a deploy is running: a --reapply that did not happen is no success either"
  assert_contains "then: deploy.sh --reapply --force" "a deploy is running: ...and the refusal names the command"
  rc=0
  run_deploy -- "${T_INSTALL_FAKE[@]}" || rc=$?
  assert_exit 0 "$rc" "a deploy is running: a tick ends quietly"
  assert_untouched_units "refused: nothing is started or stopped"
  rm -rf "${tmp}"
}

scenario_install_only_that_fails_leaves_the_release_before_and_the_hold() {
  echo "Scenario: an --install-only that fails puts the files of the release before back, starts nothing, and keeps the timer held"
  local tmp rc=0
  tmp="$(mktmp)"
  install_only_host "${tmp}"
  run_deploy --install-only -- "${T_INSTALL_FAKE[@]}" "FAKE_PULL_RC=1" || rc=$?
  assert_exit 1 "$rc" "install fails: the run fails"
  assert_contains "step 'pull the release images' failed" "install fails: the log names the step"
  assert_file_says "${T_COMPOSE_DIR}/docker/edge/nginx.conf" "N edge" "install fails: the config tree is the one before"
  assert_pin_binds backend "${DIG_BACKEND}" "install fails: ...and so is the pin"
  assert_marker "${MARKER}" "install fails: the record still names the release before"
  assert_untouched_units "install fails: nothing is started"
  assert_hold yes "install fails: the timer is held"
  assert_failure_metric "install fails: the failure is stamped"
  rc=0
  run_deploy -- "${T_INSTALL_FAKE[@]}" || rc=$?
  assert_untouched_units "install fails: the next tick starts nothing either"

  : >"${T_DOCKER_LOG}"
  : >"${T_DOWN}.starts"
  rc=0
  mapfile -t fake < <(spi_env)
  seed_release_tree "${T_BUNDLE}" "N"
  run_deploy --reapply -- "${fake[@]}" "${NO_APPLICATION_CONTAINERS[@]}" "FAKE_CONFIG_BUNDLE=${T_BUNDLE}" || rc=$?
  assert_exit 0 "$rc" "install fails, given up: --reapply succeeds"
  assert_starts backend 1 "install fails, given up: the applications start again"
  assert_pin_binds backend "${DIG_BACKEND}" "install fails, given up: ...on the release before"
  assert_marker "${MARKER}" "install fails, given up: ...which the record names"
  assert_hold no "install fails, given up: the hold ends"
  assert_no_deploy_stamp basetool_deploy_last_failure_timestamp "install fails, given up: the failure is no longer reported"
  rm -rf "${tmp}"
}

scenario_install_only_of_the_recorded_release_that_fails_keeps_its_files() {
  echo "Scenario: an --install-only of the recorded release that fails keeps what it applied and reports a failed deploy, not a stack that cannot be restored"
  local tmp rc=0
  tmp="$(mktmp)"
  install_only_host "${tmp}"
  run_deploy --install-only -- "${T_INSTALL_FAKE[@]}" "FAKE_REMOTE_BACKEND=${DIG_BACKEND}" \
    "FAKE_REMOTE_CONFIG=${DIG_CONFIG}" "FAKE_PULL_RC=1" || rc=$?
  assert_exit 1 "$rc" "recorded release, install fails: the run fails"
  assert_file_says "${T_COMPOSE_DIR}/docker/edge/nginx.conf" "N+1 edge" "recorded release, install fails: what was applied stays"
  assert_contains "what was applied stays" "recorded release, install fails: ...and the log says so"
  assert_contains "repeat it with: deploy.sh --install-only" "recorded release, install fails: ...and names the command"
  assert_failure_metric "recorded release, install fails: the failure is stamped"
  assert_health_stamp basetool_deploy_last_health_restart_failed_timestamp no "recorded release, install fails: no failed restart is stamped"
  if [[ ! -e "${T_STATE_DIR}/reapply-failed.digests" ]]; then
    record 1 "recorded release, install fails: no failed re-apply is recorded"
  else
    record 0 "recorded release, install fails: no failed re-apply is recorded"
  fi
  assert_hold yes "recorded release, install fails: the timer is held"
  rm -rf "${tmp}"
}

scenario_install_only_hold_that_lists_a_stopped_or_no_unit() {
  echo "Scenario: a unit the hold lists that is stopped by now is not re-defined again, and a hold that cannot be read is named"
  local tmp rc=0
  tmp="$(mktmp)"
  install_only_host "${tmp}"
  seed_release_tree "${T_BUNDLE}" "N"
  printf '%s\n' edge backend >"${T_STATE_DIR}/install-only.hold"
  run_deploy --install-only -- "${T_INSTALL_FAKE[@]}" "FAKE_REMOTE_BACKEND=${DIG_BACKEND}" \
    "FAKE_REMOTE_CONFIG=${DIG_CONFIG}" || rc=$?
  assert_exit 0 "$rc" "stopped unit in the hold: the install succeeds"
  assert_contains "unit definitions [edge" "stopped unit in the hold: the running one is taken over"
  assert_excludes "unit definitions [edge backend" "stopped unit in the hold: ...and the stopped one is not"

  chmod 000 "${T_STATE_DIR}/install-only.hold"
  rc=0
  run_deploy --reapply -- "${T_INSTALL_FAKE[@]}" || rc=$?
  chmod 600 "${T_STATE_DIR}/install-only.hold"
  assert_exit 1 "$rc" "unreadable hold: refused"
  assert_contains "FATAL: ${T_STATE_DIR}/install-only.hold cannot be read and written" "unreadable hold: the message names the file"
  assert_contains "deploy.sh --reapply" "unreadable hold: ...and the command to repeat"
  assert_health_stamp basetool_deploy_last_health_restart_failed_timestamp no "unreadable hold: no failed restart is stamped"
  rm -rf "${tmp}"
}

scenario_install_only_of_another_database_image_needs_force() {
  echo "Scenario: --install-only of a release with another PostgreSQL image is refused every time, records no operator gate, and installs with --force"
  local tmp rc=0
  tmp="$(mktmp)"
  install_only_host "${tmp}"
  echo "Image=docker.io/library/postgres:18.1" >>"${T_COMPOSE_DIR}/quadlet/systemd/db-backend.container"
  echo "Image=docker.io/library/postgres:17.9" >>"${T_BUNDLE}/quadlet/systemd/db-backend.container"
  for _ in 1 2; do
    rc=0
    run_deploy --install-only -- "${T_INSTALL_FAKE[@]}" || rc=$?
    assert_exit 1 "$rc" "other database image: refused"
    assert_contains "in the release: postgres:17.9" "other database image: the refusal names it"
    assert_contains "deploy.sh --install-only --force" "other database image: ...and the command that installs it"
    assert_hold no "other database image: the timer is not held"
  done
  rc=0
  run_deploy --reapply -- "${T_INSTALL_FAKE[@]}" || rc=$?
  assert_exit 1 "$rc" "other database image, --reapply: refused"
  assert_contains "deploy.sh --reapply --force" "other database image, --reapply: the refusal names the command"
  assert_file_says "${T_COMPOSE_DIR}/docker/edge/nginx.conf" "N edge" "other database image: nothing is changed"
  if [[ ! -e "${T_STATE_DIR}/config-blocked.marker" && ! -e "${T_STATE_DIR}/textfile/deploy.prom" ]]; then
    record 1 "other database image: no gate and no metric is recorded"
  else
    record 0 "other database image: no gate and no metric is recorded"
  fi
  rc=0
  run_deploy --install-only --force -- "${T_INSTALL_FAKE[@]}" || rc=$?
  assert_exit 0 "$rc" "other database image, --force: installed"
  assert_marker "${MARKER_INSTALLED}" "other database image, --force: recorded"
  rm -rf "${tmp}"
}

# Runs --install-only while directory $1 cannot be written and expects the refusal $2 without a trace.
check_install_refused_for_unwritable() {
  local dir="$1" needle="$2" rc=0
  chmod 0555 "${dir}"
  if [[ -w "${dir}" ]]; then
    echo "  skip - this runner cannot make a directory unwritable (root, or a noacl mount)"
    chmod 0755 "${dir}"
    return 0
  fi
  run_deploy --install-only -- "${T_INSTALL_FAKE[@]}" || rc=$?
  chmod 0755 "${dir}"
  assert_exit 1 "$rc" "unwritable ${needle#PRE-FLIGHT: "${T_TMP}/"}: refused"
  assert_contains "${needle}" "unwritable: ...the refusal names it"
  assert_no_deploy_stamp basetool_deploy_last_failure_timestamp "unwritable: ...no failure is stamped"
  assert_no_state_file failed.digests "unwritable: ...no backoff is recorded"
  assert_hold no "unwritable: ...the timer is not held"
  assert_file_says "${T_COMPOSE_DIR}/docker/edge/nginx.conf" "N edge" "unwritable: ...nothing was changed"
}

scenario_install_only_refused_for_an_unwritable_tree_reports_nothing() {
  echo "Scenario: --install-only is refused without a failure for every place the config apply could not write"
  T_TMP="$(mktmp)"
  install_only_host "${T_TMP}"
  mkdir -p "${T_BUNDLE}/env.d"
  check_install_refused_for_unwritable "${T_COMPOSE_DIR}" "PRE-FLIGHT: ${T_COMPOSE_DIR} is not writable"
  check_install_refused_for_unwritable "${T_UNIT_DIR}" "PRE-FLIGHT: ${T_UNIT_DIR} is not writable"
  check_install_refused_for_unwritable "${T_CONFIG_DIR}" "PRE-FLIGHT: ${T_CONFIG_DIR}/env.d does not exist"
  mkdir "${T_CONFIG_DIR}/env.d"
  check_install_refused_for_unwritable "${T_CONFIG_DIR}/env.d" "PRE-FLIGHT: ${T_CONFIG_DIR}/env.d is not writable"
  check_install_refused_for_unwritable "${T_COMPOSE_DIR}/docker/acme" "PRE-FLIGHT: ${T_COMPOSE_DIR}/docker/acme is not owned or not writable"
  rm -r "${T_COMPOSE_DIR}/docker/acme"
  check_install_refused_for_unwritable "${T_COMPOSE_DIR}/docker" "PRE-FLIGHT: ${T_COMPOSE_DIR}/docker is not writable"
  rm -rf "${T_TMP}"
}

# Runs one tick for N+1 whose signature does not verify, so DeployFailed reports N+1.
fail_next_release() {
  run_deploy -- "$@" "FAKE_CONFIG_BUNDLE=${T_BUNDLE}" "FAKE_REMOTE_BACKEND=${DIG_BACKEND_NEXT}" "FAKE_COSIGN_RC=1" \
    "BASETOOL_COSIGN_VERIFY_ATTEMPTS=1" || true
  assert_failure_metric "a failed N+1 is reported"
}

scenario_reapply_ends_only_a_failure_of_its_own() {
  echo "Scenario: a completed --reapply ends the reported failure of the release it applies, and leaves the one of a release that has not shipped"
  local tmp rc=0
  tmp="$(mktmp)"
  reapply_host "${tmp}"
  mapfile -t fake < <(spi_env)
  fake+=("FAKE_CONFIG_BUNDLE=${T_BUNDLE}" "FAKE_KCSPI_JAR=OLD jar")
  run_deploy --reapply -- "${fake[@]}" "FAKE_COSIGN_RC=1" "BASETOOL_COSIGN_VERIFY_ATTEMPTS=1" || rc=$?
  assert_exit 1 "$rc" "own failure: a --reapply whose signature does not verify fails"
  assert_failure_metric "own failure: ...and is reported"
  rc=0
  run_deploy --reapply -- "${fake[@]}" || rc=$?
  assert_exit 0 "$rc" "own failure: the next --reapply succeeds"
  assert_no_deploy_stamp basetool_deploy_last_failure_timestamp "own failure: ...and ends the report"

  fail_next_release "${fake[@]}"
  rc=0
  run_deploy --reapply -- "${fake[@]}" || rc=$?
  assert_exit 0 "$rc" "failure of N+1: --reapply of N succeeds"
  assert_failure_metric "failure of N+1: it is still reported, since N+1 has not shipped"
  run_deploy -- "${fake[@]}" || true
  assert_failure_metric "failure of N+1: a tick that finds N in place does not end it either"
  run_deploy --reapply -- "${fake[@]}" "FAKE_COSIGN_RC=1" "BASETOOL_COSIGN_VERIFY_ATTEMPTS=1" || true
  run_deploy --reapply -- "${fake[@]}" || true
  assert_failure_metric "failure of N+1: a failed --reapply of N in between does not hide it"

  rm -f "${T_STATE_DIR}/deploy-failure.target"
  run_deploy --reapply -- "${fake[@]}" || true
  assert_failure_metric "a failure nobody noted the target of is left alone"
  rm -rf "${tmp}"
}

scenario_restore_given_up_keeps_the_failure_reported_before_it() {
  echo "Scenario: a failed --install-only that is given up leaves the failure of another release reported before the restore"
  local tmp rc=0
  tmp="$(mktmp)"
  install_only_host "${tmp}"
  seed_release_tree "${T_BUNDLE}" "N"
  mapfile -t fake < <(spi_env)
  fail_next_release "${fake[@]}" "${NO_APPLICATION_CONTAINERS[@]}"
  run_deploy --tag 1.2.3 --install-only -- "${T_INSTALL_FAKE[@]}" "FAKE_REMOTE_BACKEND=${DIG_BACKEND_OLD}" "FAKE_PULL_RC=1" || true
  assert_hold yes "given up: the failed install holds the timer"
  run_deploy --reapply -- "${fake[@]}" "${NO_APPLICATION_CONTAINERS[@]}" "FAKE_CONFIG_BUNDLE=${T_BUNDLE}" || rc=$?
  assert_exit 0 "$rc" "given up: --reapply starts the release before"
  assert_hold no "given up: ...and ends the hold"
  assert_failure_metric "given up: N+1 is still reported"
  rm -rf "${tmp}"
}

scenario_install_only_check_changes_nothing() {
  echo "Scenario: --check-only --install-only verifies the release under a running stack and changes nothing"
  local tmp rc=0
  tmp="$(mktmp)"
  install_only_host "${tmp}"
  run_deploy --install-only --check-only -- "${T_INSTALL_FAKE[@]}" "FAKE_NOT_LOADED_UNITS=" || rc=$?
  assert_exit 0 "$rc" "check: the run succeeds"
  assert_contains "check-only: would install the release and start nothing" "check: the log says what a run would do"
  assert_contains "all signatures verified OK" "check: the signatures are verified"
  assert_no_docker "podman pull" "check: nothing is pulled"
  assert_marker "${MARKER}" "check: the record is unchanged"
  assert_hold no "check: the timer is not held"
  rm -rf "${tmp}"
}

scenario_keycloak_image_is_verified_pinned_and_pulled
scenario_keycloak_line_change_waits_for_force
scenario_keycloak_lookup_that_fails_once_is_waited_out
scenario_failure_of_an_incompletely_resolved_target_ends_with_the_next_good_tick
scenario_wait_that_cannot_be_recorded_fails_the_run
scenario_keycloak_lookup_fails_for_a_new_config_bundle
scenario_keycloak_rollback_drops_a_pin_the_previous_release_lacked
scenario_keycloak_reapply_reads_the_sixth_field
scenario_install_only_installs_a_release_and_starts_nothing
scenario_install_only_of_the_deployed_release_keeps_the_anchors
scenario_install_only_hold_lets_only_a_reapply_start_something
scenario_install_only_that_fails_halfway_still_restarts_what_ran_on
scenario_install_only_names_the_command_that_goes_on
scenario_install_only_with_other_host_scripts_needs_force
scenario_install_only_of_a_mixed_release_is_no_success
scenario_install_only_on_a_new_host
scenario_supply_chain_rebuild
scenario_install_only_stops_only_a_retired_unit
scenario_install_only_is_refused_before_anything_changes
scenario_install_only_that_fails_leaves_the_release_before_and_the_hold
scenario_install_only_of_the_recorded_release_that_fails_keeps_its_files
scenario_install_only_hold_that_lists_a_stopped_or_no_unit
scenario_install_only_of_another_database_image_needs_force
scenario_install_only_refused_for_an_unwritable_tree_reports_nothing
scenario_reapply_ends_only_a_failure_of_its_own
scenario_restore_given_up_keeps_the_failure_reported_before_it
scenario_install_only_check_changes_nothing

echo
if [[ "$tests_failed" -eq 0 ]]; then
  echo "All ${tests_run} deploy.sh tests passed."
  exit 0
fi
echo "${tests_failed}/${tests_run} deploy.sh test(s) failed."
exit 1
