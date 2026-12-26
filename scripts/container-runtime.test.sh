#!/usr/bin/env bash
set -uo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
LIB="${HERE}/lib/container-runtime.sh"
[[ -f "$LIB" ]] || {
  echo "FATAL: ${LIB} not found" >&2
  exit 1
}

PASSED=0
FAILED=0
say() { printf '%s\n' "$*"; }
ok() {
  PASSED=$((PASSED + 1))
  printf '  ok    %s\n' "$*"
}
bad() {
  FAILED=$((FAILED + 1))
  printf '  FAIL  %s\n' "$*"
}

WORK="$(mktemp -d "${TMPDIR:-/tmp}/rt-test.XXXXXX")"
trap 'rm -rf "$WORK"' EXIT
BIN="${WORK}/bin"
LOG="${WORK}/calls.log"
mkdir -p "$BIN"

make_stub() {
  local name="$1" extra="${2:-}"
  local bash_path
  bash_path="$(command -v bash)"
  cat >"${BIN}/${name}" <<STUB
#!${bash_path}
printf '%s %s\n' "${name}" "\$*" >> "${LOG}"
for pat in \${STUB_FAIL:-}; do
  case "\$*" in *"\${pat//_/ }"*) exit 1 ;; esac
done
${extra}
exit 0
STUB
  chmod +x "${BIN}/${name}"
}

# shellcheck disable=SC2016
make_stub podman 'case "$*" in
  *"image list"*) [ -z "${STUB_IMAGE_LIST:-}" ] || printf "%s\n" "${STUB_IMAGE_LIST}" ;;
  *"volume inspect"*) exit 0 ;;
  *"ps -aq"*) echo "cid-podman-1" ;;
  *"ps --format"*) echo "backend" ;;
  *"inspect --format"*) echo "running/healthy" ;;
  *"inspect prometheus --format"*) printf "\n10.89.1.7\n10.89.2.3\n" ;;
  *create*) echo "created-cid" ;;
esac'
make_stub skopeo 'echo "{\"Digest\":\"sha256:2222222222222222222222222222222222222222222222222222222222222222\"}"'
# shellcheck disable=SC2016
make_stub systemctl 'case "$*" in
  *is-active*)
    for u in ${STUB_ACTIVE:-}; do
      case "$*" in *" ${u}.service"*) echo active; exit 0 ;; esac
    done
    echo inactive; exit 3 ;;
  *is-failed*)
    for u in ${STUB_FAILED_UNITS:-}; do
      case "$*" in *" ${u}.service"*) exit 0 ;; esac
    done
    exit 1 ;;
esac'
export PATH="${BIN}:${PATH}"

run_rt() {
  local backend="$1" snippet="$2"
  : >"$LOG"
  # shellcheck disable=SC2030,SC2031
  (
    set +e
    export RT_BACKEND="$backend"
    export RT_CLI="" RT_SYSTEMCTL="" RT_UNIT_DIR="${WORK}/units"
    # shellcheck disable=SC1090
    . "$LIB"
    rt_detect
    eval "$snippet"
  )
}

expect_call() {
  local label="$1" backend="$2" snippet="$3" want="$4"
  run_rt "$backend" "$snippet" >/dev/null 2>&1
  if grep -qF -- "$want" "$LOG"; then ok "$label"; else
    bad "$label"
    printf '        wanted a call containing: %s\n' "$want"
    printf '        recorded:\n'
    sed 's/^/          /' "$LOG"
  fi
}

expect_no_call() {
  local label="$1" backend="$2" snippet="$3" unwanted="$4"
  run_rt "$backend" "$snippet" >/dev/null 2>&1
  if grep -qF -- "$unwanted" "$LOG"; then
    bad "$label"
    printf '        must not have called: %s\n' "$unwanted"
  else ok "$label"; fi
}

expect_out() {
  local label="$1" backend="$2" snippet="$3" want="$4" got
  got="$(run_rt "$backend" "$snippet" 2>/dev/null)"
  if [[ "$got" == *"$want"* ]]; then ok "$label"; else
    bad "$label"
    printf '        wanted: %s\n        got   : %s\n' "$want" "$got"
  fi
}

say "== detecting the runtime, which is where this class of bug lives =="
MINIMAL="${WORK}/coreutils"
mkdir -p "$MINIMAL"
for util in bash sh env id basename getent cut ls sudo sleep stat; do
  util_path="$(command -v "$util" 2>/dev/null)" || continue
  ln -sf "$util_path" "${MINIMAL}/${util}" 2>/dev/null || cp "$util_path" "${MINIMAL}/${util}" 2>/dev/null || true
done
if ! PATH="${MINIMAL}" id -un >/dev/null 2>&1; then
  minimal_srcdir="$(dirname "$(command -v id)")"
  for runtime_lib in "${minimal_srcdir}"/msys-*.dll "${minimal_srcdir}"/cyg*.dll; do
    [[ -e "${runtime_lib}" ]] || continue
    cp "${runtime_lib}" "${MINIMAL}/" 2>/dev/null || true
  done
fi
if [[ ! -x "${MINIMAL}/bash" ]]; then
  say "  FATAL: could not stage a minimal PATH (no bash found)"
  exit 2
fi
if PATH="${MINIMAL}" id -un >/dev/null 2>&1; then
  ok "the staged PATH can actually run its utilities"
else
  bad "the staged PATH cannot run \`id\` — every detection case below is meaningless"
fi

NO_LINGER="${WORK}/linger-none"
mkdir -p "$NO_LINGER"
SELF_LINGER="${WORK}/linger-self"
mkdir -p "$SELF_LINGER"
: >"${SELF_LINGER}/$(id -un)"

detect_in() {
  # shellcheck disable=SC2030,SC2031
  (
    set +e
    PATH="$1:${MINIMAL}"
    unset RT_BACKEND RT_CLI RT_SYSTEMCTL
    # shellcheck disable=SC2034
    RT_LINGER_DIR="${2:-${SELF_LINGER}}"
    # shellcheck disable=SC1090
    . "$LIB"
    rt_detect 2>/dev/null && printf '%s' "${RT_BACKEND}"
  )
}

detect_detail() {
  # shellcheck disable=SC2030,SC2031,SC2034
  (
    set +e
    PATH="$1:${MINIMAL}"
    unset RT_BACKEND RT_CLI RT_SYSTEMCTL RT_UNIT_DIR
    RT_LINGER_DIR="${2:-${SELF_LINGER}}"
    HOME="${WORK}/not-the-owner"
    # shellcheck disable=SC1090
    . "$LIB"
    rt_detect 2>/dev/null
    printf '%s|%s|%s' "${RT_BACKEND}" "${RT_CLI}" "${RT_UNIT_DIR}"
  )
}
if PATH="$MINIMAL" command -v podman >/dev/null 2>&1; then
  bad "the minimal PATH can still reach a podman -- the detection cases prove nothing"
else
  ok "the minimal PATH reaches no podman, so a host-installed one cannot leak in"
fi

ONLY_PODMAN="${WORK}/only-podman"
mkdir -p "$ONLY_PODMAN"
cp "${BIN}/podman" "$ONLY_PODMAN/"
NEITHER="${WORK}/neither"
mkdir -p "$NEITHER"
ONLY_DOCKER="${WORK}/only-docker"
mkdir -p "$ONLY_DOCKER"
printf '#!/usr/bin/env bash\nexit 0\n' >"${ONLY_DOCKER}/docker"
chmod +x "${ONLY_DOCKER}/docker"

got="$(detect_in "$ONLY_PODMAN")"
if [[ "$got" == podman ]]; then ok "a host with podman is podman"; else bad "expected podman, got '${got}'"; fi
got="$(detect_in "$NEITHER")"
if [[ -z "$got" ]]; then ok "a host with no podman refuses instead of guessing"; else bad "expected a refusal, got '${got}'"; fi
got="$(detect_in "$ONLY_DOCKER")"
if [[ -z "$got" ]]; then ok "a working docker alone is refused -- the Docker runtime is retired"; else bad "docker was accepted as '${got}'"; fi
got="$(RT_BACKEND=docker bash -c '. "$1"; rt_detect' _ "$LIB" 2>&1 || true)"
if [[ "$got" == *"retired"* ]]; then ok "a preset RT_BACKEND=docker is refused and says why"; else bad "RT_BACKEND=docker was not refused: '${got}'"; fi

got="$(detect_detail "$ONLY_PODMAN" "$NO_LINGER")"
if [[ "${got}" == "podman|podman|"* ]]; then
  bad "a user that merely HAS podman was taken for the owner (got '${got}')"
else
  ok "an account that can run podman but does not linger is not taken for the owner"
fi
got="$(detect_detail "$ONLY_PODMAN" "$SELF_LINGER")"
if [[ "${got}" == "podman|podman|"*"/.config/containers/systemd" ]]; then
  ok "...while a lingering user IS the owner, and its own unit directory is used"
else
  bad "expected the lingering user's own store, got '${got}'"
fi

say ""
say "== the boot race: a lingering user whose runtime is not up YET =="
BRIDGE="${WORK}/bridge"
mkdir -p "$BRIDGE"
cp "${BIN}/podman" "$BRIDGE/"
REAL_ID="$(command -v id)"
ABS_BASH="$(command -v bash)"
MY_UID="$("$REAL_ID" -u)"
# shellcheck disable=SC2016
printf '#!%s\nif [ "$1" = "-u" ] && [ "$2" = "svcuser" ]; then echo "${STUB_SVC_UID:-%s}"; exit 0; fi\nexec "%s" "$@"\n' \
  "$ABS_BASH" "$MY_UID" "$REAL_ID" >"${BRIDGE}/id"
cat >"${BRIDGE}/sudo" <<STUB
#!${ABS_BASH}
printf '%s\n' "\$*" >> "${WORK}/sudo.log"
case "\$*" in
  *"podman ps"*)
    [ -d "\${STUB_READY_DIR:-/nonexistent}" ] && exit 0
    echo 'Error: set sticky bit on: chmod /run/user/4242/libpod: read-only file system' >&2
    exit 1 ;;
  *"is-system-running"*)
    state="\${STUB_MANAGER_STATE:-running}"
    [ "\${state}" = "-" ] && exit 1
    printf '%s\n' "\${state}"
    [ "\${state}" = "running" ] ;;
esac
exit 0
STUB
chmod +x "${BRIDGE}/id" "${BRIDGE}/sudo"
LINGER_SVC="${WORK}/linger-svc"
mkdir -p "$LINGER_SVC"
: >"${LINGER_SVC}/svcuser"
RUNBASE="${WORK}/run-user"
mkdir -p "$RUNBASE"
RUNDIR="${RUNBASE}/${MY_UID}"

detect_bridge() {
  # shellcheck disable=SC2030,SC2031,SC2034
  (
    set +e
    : >"${WORK}/sudo.log"
    : >"${WORK}/detect-waits.log"
    # shellcheck disable=SC2317,SC2329
    sleep() {
      printf '%s\n' "$*" >>"${WORK}/detect-waits.log"
      command sleep "$@"
    }
    PATH="${BRIDGE}:${MINIMAL}"
    unset RT_BACKEND RT_CLI RT_SYSTEMCTL RT_UNIT_DIR
    RT_LINGER_DIR="${LINGER_SVC}"
    RT_RUNTIME_BASE="${RUNBASE}"
    RT_POLL_INTERVAL=1
    RT_RUNTIME_WAIT="${1:-10}"
    HOME="${WORK}/not-the-owner"
    # shellcheck disable=SC1090
    . "$LIB"
    rt_detect 2>"${WORK}/detect.err"
    printf '%s|%s' "${RT_BACKEND}" "${RT_CLI}"
  )
}
detect_err() { tr '\n' ' ' <"${WORK}/detect.err"; }
detect_waits() {
  local count=0 interval
  while IFS= read -r interval; do
    [[ "${interval}" == 1 ]] || {
      printf '%s' -1
      return
    }
    count=$((count + 1))
  done <"${WORK}/detect-waits.log"
  printf '%s' "${count}"
}

rm -rf "${RUNDIR:?}"
export STUB_READY_DIR="${RUNDIR}"
(
  sleep 3
  mkdir -p "${RUNDIR}"
) &
got="$(detect_bridge 15)"
waits="$(detect_waits)"
wait
if [[ "$got" == "podman|sudo -n -u svcuser podman" && $waits -ge 1 && $waits -le 15 ]] \
  && grep -q "runtime answered after" "${WORK}/detect.err"; then
  ok "a runtime that comes up late is waited for, and then found (${waits} polls)"
else
  bad "the boot race is not waited out: got '${got}' after ${waits} polls -- $(detect_err)"
fi

rm -rf "${RUNDIR:?}"
got="$(detect_bridge 3)"
waits="$(detect_waits)"
if [[ -z "$got" && $waits -eq 3 ]] && grep -q "after waiting 3s" "${WORK}/detect.err" \
  && grep -q "never became visible" "${WORK}/detect.err"; then
  ok "...and the wait is bounded: it refuses after three polls and says the runtime never showed"
else
  bad "a runtime that never comes up was not refused within the bound: got '${got}' after ${waits} polls -- $(detect_err)"
fi

mkdir -p "${RUNBASE}/4242"
export STUB_READY_DIR="${RUNBASE}/4242"
got="$(STUB_SVC_UID=4242 detect_bridge 3)"
waits="$(detect_waits)"
rm -rf "${RUNBASE:?}/4242"
if [[ -z "$got" && $waits -eq 3 ]] && ! grep -q "podman" "${WORK}/sudo.log" \
  && grep -q "20-service-user.conf" "${WORK}/detect.err"; then
  ok "a runtime directory the service user does not own is not a runtime: three polls, no podman, and the refusal names the ordering"
else
  bad "the bare mount point was taken for a runtime: got '${got}' after ${waits} polls, sudo calls: $(tr '\n' ';' <"${WORK}/sudo.log") -- $(detect_err)"
fi

mkdir -p "${RUNDIR}"
export STUB_READY_DIR="${WORK}/first-container"
rm -rf "${STUB_READY_DIR:?}"
(
  sleep 3
  mkdir -p "${WORK}/first-container"
) &
got="$(STUB_MANAGER_STATE=starting detect_bridge 15)"
waits="$(detect_waits)"
wait
if [[ "$got" == "podman|sudo -n -u svcuser podman" && $waits -ge 1 && $waits -le 15 ]] \
  && grep -q "runtime answered after" "${WORK}/detect.err" \
  && [[ "$(grep -c 'podman ps' "${WORK}/sudo.log")" -eq $((waits + 1)) ]]; then
  ok "a visible runtime that refuses while its manager is STARTING is waited out, and then found (${waits} polls)"
else
  bad "the visible starting manager is not waited out: got '${got}' after ${waits} polls -- $(detect_err)"
fi
rm -rf "${WORK}/first-container"

export STUB_READY_DIR="${WORK}/never-ready"
got="$(STUB_MANAGER_STATE=- detect_bridge 3)"
waits="$(detect_waits)"
if [[ -z "$got" && $waits -eq 3 ]] && grep -q "after waiting 3s" "${WORK}/detect.err" \
  && [[ "$(grep -c 'podman ps' "${WORK}/sudo.log")" -eq 4 ]] \
  && grep -q "podman said: Error: set sticky bit on" "${WORK}/detect.err"; then
  ok "...bounded too, for a manager that never answers, and the refusal quotes podman"
else
  bad "a manager that never finishes coming up was not refused within the bound: got '${got}' after ${waits} polls -- $(detect_err)"
fi

for state in running degraded; do
  got="$(STUB_MANAGER_STATE=${state} detect_bridge 15)"
  waits="$(detect_waits)"
  if [[ -z "$got" && $waits -eq 0 ]] && grep -q "podman said:" "${WORK}/detect.err" \
    && [[ "$(grep -c 'podman ps' "${WORK}/sudo.log")" -eq 1 ]]; then
    ok "a runtime whose manager is ${state} but refuses is answered without waiting, with podman's reason"
  else
    bad "detection waited on a runtime that was already ${state}: got '${got}' after ${waits} polls -- $(detect_err)"
  fi
done

export STUB_READY_DIR="${RUNDIR}"
got="$(detect_bridge 15)"
waits="$(detect_waits)"
if [[ "$got" == "podman|sudo -n -u svcuser podman" && $waits -eq 0 ]] \
  && ! grep -q "is-system-running" "${WORK}/sudo.log"; then
  ok "a runtime that answers is used at once, without asking the manager anything"
else
  bad "the steady-state probe changed: got '${got}' after ${waits} polls, sudo calls: $(tr '\n' ';' <"${WORK}/sudo.log")"
fi
unset STUB_READY_DIR

say ""
say "== waiting for the service user's manager to FINISH starting =="
STARTUP="${WORK}/startup"
mkdir -p "$STARTUP"
printf '#!%s\n' "$ABS_BASH" >"${STARTUP}/systemctl"
cat >>"${STARTUP}/systemctl" <<'STUB'
read -r -a states <<< "${STUB_STATES}"
n="$(cat "${STUB_COUNTER}" 2>/dev/null || echo 0)"
i=$(( n < ${#states[@]} ? n : ${#states[@]} - 1 ))
echo $(( n + 1 )) > "${STUB_COUNTER}"
state="${states[$i]}"
[ "${state}" = "-" ] && exit 1
printf '%s\n' "${state}"
[ "${state}" = "running" ]
STUB
chmod +x "${STARTUP}/systemctl"

startup_case() {
  # shellcheck disable=SC2030,SC2031,SC2034
  (
    set +e
    export STUB_STATES="$2" STUB_COUNTER="${WORK}/startup.count"
    rm -f "${STUB_COUNTER}"
    export RT_BACKEND="$1" RT_CLI="" RT_SYSTEMCTL="${STARTUP}/systemctl --user" RT_UNIT_DIR="${WORK}/units"
    RT_POLL_INTERVAL=1
    RT_STARTUP_WAIT="${3:-10}"
    # shellcheck disable=SC1090
    . "$LIB"
    rt_detect
    (rt_wait_for_startup) 2>"${WORK}/startup.err"
    rc=$?
    printf 'rc=%s calls=%s' "$rc" "$(cat "${STUB_COUNTER}" 2>/dev/null || echo 0)"
  )
}
expect_startup() {
  local got
  got="$(startup_case "$2" "$3" "$4")"
  if [[ "$got" == "$5" ]]; then ok "$1"; else
    bad "$1 -- wanted '$5', got '${got}' ($(tr '\n' ' ' <"${WORK}/startup.err"))"
  fi
}
expect_startup "a manager that is running is not waited for" podman "running" 10 "rc=0 calls=1"
expect_startup "degraded is finished too -- a failed healthcheck unit is routine" \
  podman "degraded" 10 "rc=0 calls=1"
expect_startup "a manager still starting is waited out" podman "starting starting running" 10 "rc=0 calls=3"
expect_startup "a manager not answering yet is waited out too" podman "- - degraded" 10 "rc=0 calls=3"
expect_startup "shutting down is not a moment to start a job, and it says so at once" \
  podman "stopping" 10 "rc=1 calls=1"
got="$(startup_case podman "starting" 3)"
if [[ "$got" == rc=1* ]] && grep -q "still 'starting' after 3s" "${WORK}/startup.err"; then
  ok "a startup that never finishes is refused after the bound, naming the state it was stuck in"
else
  bad "a stuck startup was not refused within the bound: got '${got}' ($(tr '\n' ' ' <"${WORK}/startup.err"))"
fi

for job in backup restore-drill container-cleanup; do
  if awk '/^rt_detect$/ { d = 1; next } d && /^rt_wait_for_startup$/ { found = 1 } END { exit !found }' \
    "${HERE}/${job}.sh"; then
    ok "${job}.sh waits for the manager's startup after detecting the runtime"
  else
    bad "${job}.sh no longer calls rt_wait_for_startup after rt_detect"
  fi
done
if grep -q '^[[:space:]]*rt_wait_for_startup' "${HERE}/deploy.sh"; then
  bad "deploy.sh waits for startup -- it must not; it may be the fix for a stuck one"
else
  ok "...and deploy.sh deliberately does not"
fi

say ""
say "== what starts the jobs at boot, and what they are ordered after =="
timers=0
for timer in "${HERE}"/basetool-*.timer; do
  [[ -e "${timer}" ]] || continue
  timers=$((timers + 1))
  name="$(basename "${timer}")"
  if grep -Eq '^[[:space:]]*(Requires|Wants|BindsTo|Requisite|Upholds)[[:space:]]*=' "${timer}"; then
    bad "${name} pulls a unit in -- a timer only triggers, through Unit=; a pull-in runs the job at every boot"
  else
    ok "${name} pulls nothing in"
  fi
  if grep -Eq "^Unit=${name%.timer}\.service$" "${timer}"; then
    ok "${name} triggers ${name%.timer}.service through Unit="
  else
    bad "${name} does not name ${name%.timer}.service in Unit="
  fi
done
((timers >= 6)) || bad "expected the six basetool-*.timer files beside this suite, found ${timers}"

DEPLOY_TIMER="${HERE}/basetool-deploy.timer"
if grep -Eq '^OnCalendar=\*-\*-\* \*:00/5:00$' "${DEPLOY_TIMER}" \
  && grep -Eq '^AccuracySec=1s$' "${DEPLOY_TIMER}" \
  && grep -Eq '^RandomizedDelaySec=0$' "${DEPLOY_TIMER}" \
  && grep -Eq '^Persistent=false$' "${DEPLOY_TIMER}"; then
  ok "basetool-deploy.timer fires on the 5-minute wall-clock grid, to the second, without jitter or catch-up"
else
  bad "basetool-deploy.timer must be OnCalendar=*-*-* *:00/5:00 with AccuracySec=1s, RandomizedDelaySec=0, Persistent=false"
fi
if grep -Eq '^[[:space:]]*On(Boot|Startup|Active|UnitActive|UnitInactive)Sec[[:space:]]*=' "${DEPLOY_TIMER}"; then
  bad "basetool-deploy.timer has a monotonic trigger -- it fires off the grid"
else
  ok "...and has no monotonic trigger that would fire between the marks"
fi

ROLE="${HERE}/../ansible/roles/basetool_host"
ORDER_TMPL="${ROLE}/templates/basetool-deploy-account-order.conf.j2"
if grep -Eq '^After=.*systemd-logind\.service' "${ORDER_TMPL}" 2>/dev/null \
  && grep -Eq '^After=.*user@\{\{ basetool_host_service_uid \}\}\.service' "${ORDER_TMPL}"; then
  ok "the ordering drop-in orders after systemd-logind and user@<service uid>"
else
  bad "the ordering drop-in (${ORDER_TMPL}) does not order after systemd-logind.service and user@<uid>.service"
fi
if grep -Eq '^[[:space:]]*(Requires|Wants|BindsTo|Requisite|Upholds)[[:space:]]*=' "${ORDER_TMPL}" 2>/dev/null; then
  bad "the ordering drop-in pulls a unit in -- it must only order"
else
  ok "...and pulls nothing in"
fi
if awk '/src: basetool-deploy-account-order\.conf\.j2/ { t = 1 }
        t && /dest: .*\{\{ item \}\}\.d\/20-service-user\.conf/ { d = 1 }
        t && d && /loop: "\{\{ basetool_host_deploy_account_units \}\}"/ { found = 1; exit }
        END { exit !found }' "${ROLE}/tasks/25-scripts.yml"; then
  ok "the role installs it beside every deploy-account unit"
else
  bad "tasks/25-scripts.yml no longer installs 20-service-user.conf beside basetool_host_deploy_account_units"
fi

say ""
say "== resolving a tag to a digest without pulling =="
expect_call "podman asks skopeo, which is why the role installs it" podman \
  'rt_resolve_digest ghcr.io/x/y:stable' 'skopeo inspect --no-tags docker://ghcr.io/x/y:stable'
expect_out "podman returns the registry digest" podman \
  'rt_resolve_digest ghcr.io/x/y:stable' 'sha256:2222222222222222222222222222222222222222222222222222222222222222'
expect_no_call "resolving a tag never PULLS it" podman \
  'rt_resolve_digest ghcr.io/x/y:stable' 'podman pull'

say ""
say "== bringing the stack up, and WAITING for health =="
expect_call "podman reloads before starting, because units may have moved" podman \
  'rt_apply backend' 'systemctl --user daemon-reload'
expect_call "podman starts the unit, whose Type=notify IS the wait" podman \
  'rt_apply backend' 'systemctl --user start backend.service'
expect_out "podman reports failure when a start does not reach healthy" podman \
  'STUB_FAIL="start_backend.service" rt_apply backend; echo "rc=$?"' 'rc=1'
expect_out "...and success when it does" podman \
  'rt_apply backend; echo "rc=$?"' 'rc=0'

say ""
say "== pre-pulling the release, where a service name and a reference are NOT the same thing =="
PULL_PAIRS="'backend=ghcr.io/krt-profit/basetool-backend@sha256:3333333333333333333333333333333333333333333333333333333333333333' 'ingest=ghcr.io/krt-profit/basetool-ingest@sha256:4444444444444444444444444444444444444444444444444444444444444444'"
expect_call "podman pulls the REFERENCE, the only form it can resolve" podman \
  "rt_pull ${PULL_PAIRS}" \
  'pull --quiet ghcr.io/krt-profit/basetool-backend@sha256:3333333333333333333333333333333333333333333333333333333333333333'
expect_no_call "...and never the bare service name" podman \
  "rt_pull ${PULL_PAIRS}" 'pull --quiet backend'
expect_call "every image is attempted, so the journal names all of them" podman \
  "rt_pull ${PULL_PAIRS}" \
  'pull --quiet ghcr.io/krt-profit/basetool-ingest@sha256:4444444444444444444444444444444444444444444444444444444444444444'
expect_out "a failed pull is reported, because these three images ARE the release" podman \
  "STUB_FAIL='pull' rt_pull ${PULL_PAIRS}; echo \"rc=\$?\"" 'rc=1'
expect_out "...and success stays success" podman \
  "rt_pull ${PULL_PAIRS}; echo \"rc=\$?\"" 'rc=0'

say ""
say "== finding the containers that belong to a service =="
expect_call "podman filters on the label Quadlet stamps, not on the name" podman \
  'rt_service_container_ids backend' 'label=PODMAN_SYSTEMD_UNIT=backend.service'
expect_out "podman returns the id" podman 'rt_service_container_ids backend' 'cid-podman-1'

say ""
say "== judging one container =="
expect_out "a container reads as <state>/<health>" podman \
  'rt_container_probe cid-1' 'running/healthy'
expect_out "an unknown container reads as gone, not as an empty state" podman \
  'STUB_FAIL="inspect_--format" rt_container_probe cid-1' 'gone'

say ""
say "== the digest pin, which stops a tag flip moving the stack =="
run_rt podman 'rt_pin_write backend ghcr.io/x/backend@sha256:abc' >/dev/null 2>&1
PIN="${WORK}/units/backend.container.d/10-digest-pin.conf"
if [[ -f "$PIN" ]]; then ok "podman writes a drop-in beside the unit"; else bad "podman wrote no drop-in at ${PIN}"; fi
if grep -q '^\[Container\]$' "$PIN" 2>/dev/null; then ok "the drop-in carries a [Container] section"; else bad "the drop-in has no [Container] section"; fi
if grep -q '^Image=ghcr.io/x/backend@sha256:abc$' "$PIN" 2>/dev/null; then
  ok "the drop-in sets Image=, which MEASURABLY replaces the base unit's value"
else bad "the drop-in does not set Image="; fi
case "$(basename "$PIN")" in
  10-*) ok "numbered 10-, so an operator drop-in can still outrank it" ;;
  *) bad "the pin is not numbered, so ordering against an operator drop-in is undefined" ;;
esac
run_rt podman 'rt_pin_write backend ghcr.io/x/backend@sha256:abc; rt_pin_clear backend' >/dev/null 2>&1
if [[ ! -f "$PIN" ]]; then ok "clearing the pin removes the file"; else bad "the pin survived rt_pin_clear"; fi

say ""
say "== the pin's TWO halves, and the rollback that has to restore both =="
PINDIR="${WORK}/pinstate"
mkdir -p "$PINDIR"
pin_env() {
  printf 'export RT_PIN_FILE=%q RT_PIN_FILE_PREVIOUS=%q;' \
    "${PINDIR}/current.yml" "${PINDIR}/previous.yml"
}
DROPIN="${WORK}/units/backend.container.d/10-digest-pin.conf"

rm -rf "${WORK}/units" "$PINDIR"
mkdir -p "$PINDIR"
run_rt podman "$(pin_env) rt_pin_apply backend=img@sha256:OLD ingest=img2@sha256:OLDI" >/dev/null 2>&1
if grep -q 'image: img@sha256:OLD' "${PINDIR}/current.yml" 2>/dev/null; then
  ok "the record names the pinned reference"
else bad "the record does not name the reference: $(cat "${PINDIR}/current.yml" 2>/dev/null)"; fi
if grep -q '^Image=img@sha256:OLD$' "$DROPIN" 2>/dev/null; then
  ok "...and the drop-in binds it"
else bad "the drop-in does not bind it"; fi

got="$(run_rt podman "$(pin_env) rt_pin_record_pairs \"${PINDIR}/current.yml\"" 2>/dev/null | tr '\n' ' ')"
if [[ "$got" == *"backend=img@sha256:OLD"* && "$got" == *"ingest=img2@sha256:OLDI"* ]]; then
  ok "the record round-trips into service=reference pairs"
else bad "the record did not round-trip: '${got}'"; fi

run_rt podman "$(pin_env) rt_pin_save; rt_pin_apply backend=img@sha256:NEW" >/dev/null 2>&1
if grep -q '^Image=img@sha256:NEW$' "$DROPIN" 2>/dev/null; then
  ok "applying a new pin rebinds the drop-in"
else bad "the drop-in was not rebound to the new digest"; fi
run_rt podman "$(pin_env) rt_pin_rollback" >/dev/null 2>&1
if grep -q 'image: img@sha256:OLD' "${PINDIR}/current.yml" 2>/dev/null; then
  ok "rollback restores the record"
else bad "rollback did not restore the record"; fi
if grep -q '^Image=img@sha256:OLD$' "$DROPIN" 2>/dev/null; then
  ok "rollback ALSO rebinds the drop-in -- it rolls back, not forward"
else
  bad "rollback left the drop-in on the failed release: $(grep '^Image=' "$DROPIN" 2>/dev/null)"
fi
if run_rt podman "$(pin_env) rm -f \"${PINDIR}/previous.yml\"; rt_pin_rollback" >/dev/null 2>&1; then
  bad "rollback reported success with no previous pin to roll back to"
else ok "rollback with no anchor fails instead of silently doing nothing"; fi

say ""
say "== lifting a file out of an image without running it =="
expect_call "podman creates, streams a tar out, and removes" podman \
  'rt_extract_from_image img:tag /a /b' 'cp created-cid:/a -'
expect_call "a trailing slash means a tree, unpacked in place" podman 'rt_extract_from_image img:tag /config/. /tmp/rt-extract-dir/' 'cp created-cid:/config/. -'
expect_no_call "...and a tree is never streamed to a single file" podman 'rt_extract_from_image img:tag /config/. /tmp/rt-extract-dir/' 'xOf'

expect_call "a command reaches create, for an image that declares none" podman \
  'rt_extract_from_image img:tag /a /b /bundle' 'create img:tag /bundle'
expect_call "the container is removed even when the copy FAILS" podman \
  'STUB_FAIL="cp_created-cid" rt_extract_from_image img:tag /a /b' 'rm -f created-cid'
expect_out "...and the failure is still reported" podman \
  'STUB_FAIL="cp_created-cid" rt_extract_from_image img:tag /a /b; echo "rc=$?"' 'rc=1'

say ""
say "== pruning must never reach a volume, because they hold the databases =="
expect_no_call "no system prune" podman 'rt_prune' 'system prune'
expect_no_call "no volume prune" podman 'rt_prune' 'volume prune'
expect_call "images and networks only" podman 'rt_prune' 'image prune --force'
expect_call "the age filter that protects the rollback images" podman \
  'rt_prune_images 720h' 'image prune --force --filter until=720h'

say ""
say "== the monitoring plane, a set of units told apart from the stack by name =="
mon() { printf 'export RT_MONITORING_SERVICES=%q;' "prometheus loki grafana"; }

# shellcheck disable=SC2016
# shellcheck disable=SC2016
expect_call "a service this run re-pinned is STOPPED, so the start that follows creates it anew" podman 'RT_PIN_FILE="${WORK}/pin.yml" RT_UNIT_DIR="${WORK}/units" rt_pin_apply "backend=ghcr.io/x/backend@sha256:aaaa"; RT_STACK_SERVICES="backend db-backend" rt_apply_stack' 'systemctl --user stop backend.service'
# shellcheck disable=SC2016
expect_call "...and then started" podman 'RT_PIN_FILE="${WORK}/pin.yml" RT_UNIT_DIR="${WORK}/units" rt_pin_apply "backend=ghcr.io/x/backend@sha256:abab"; RT_STACK_SERVICES="backend db-backend" rt_apply_stack' 'systemctl --user start backend.service'
# shellcheck disable=SC2016
expect_call "...and one it did not is merely started, so the databases stay up" podman 'RT_PIN_FILE="${WORK}/pin.yml" RT_UNIT_DIR="${WORK}/units" rt_pin_apply "backend=ghcr.io/x/backend@sha256:bbbb"; RT_STACK_SERVICES="backend db-backend" rt_apply_stack' 'start db-backend.service'
# shellcheck disable=SC2016
expect_out "...and the database is never stopped for somebody else's change" podman 'RT_PIN_FILE="${WORK}/pin.yml" RT_UNIT_DIR="${WORK}/units" rt_pin_apply "backend=ghcr.io/x/backend@sha256:cccc"; RT_STACK_SERVICES="backend db-backend" rt_apply_stack; echo "stops-naming-db=$(grep " stop " "${LOG}" | grep -c db-backend);"' 'stops-naming-db=0;'
# shellcheck disable=SC2016
expect_no_call "...nor restarted" podman 'RT_PIN_FILE="${WORK}/pin.yml" RT_UNIT_DIR="${WORK}/units" rt_pin_apply "backend=ghcr.io/x/backend@sha256:cdcd"; RT_STACK_SERVICES="backend db-backend" rt_apply_stack' 'restart'
# shellcheck disable=SC2016
expect_no_call "an unchanged pin does not stop anything" podman 'RT_PIN_FILE="${WORK}/pin2.yml" RT_UNIT_DIR="${WORK}/units2" rt_pin_apply "backend=ghcr.io/x/backend@sha256:dddd"; RT_CHANGED_SERVICES=""; rt_pin_apply "backend=ghcr.io/x/backend@sha256:dddd"; RT_STACK_SERVICES="backend" rt_apply_stack' ' stop '

say ""
say "== one restart window: every re-defined unit goes down in ONE stop, then the stack starts in order =="
stack5='RT_STACK_SERVICES="db-backend keycloak backend frontend ingest"'
expect_call "all re-defined units are named in one stop call" podman \
  "RT_CHANGED_SERVICES='keycloak backend frontend'; ${stack5} rt_apply_stack" \
  'systemctl --user stop keycloak.service backend.service frontend.service'
expect_out "...exactly one" podman \
  "RT_CHANGED_SERVICES='keycloak backend frontend'; ${stack5} rt_apply_stack; grep -c ' stop ' \"\${LOG}\"" '1'
expect_no_call "...and no unit is restarted" podman \
  "RT_CHANGED_SERVICES='keycloak backend frontend'; ${stack5} rt_apply_stack" 'restart'
expect_out "the stop comes first, then every stack unit is started in stack order" podman \
  "RT_CHANGED_SERVICES='backend'; ${stack5} rt_apply_stack; grep -oE '(stop|start) [a-z-]+' \"\${LOG}\" | tr '\n' ' '" \
  'stop backend start db-backend start keycloak start backend start frontend start ingest '
expect_out "the window is timed from its stop to the end of the start pass" podman \
  "date() { local n; n=\$((\$(cat \"\${WORK}/clock\" 2>/dev/null || echo 100) + 42)); echo \"\${n}\" >\"\${WORK}/clock\"; echo \"\${n}\"; }; rm -f \"\${WORK}/clock\"; RT_CHANGED_SERVICES='backend'; ${stack5} rt_apply_stack; echo \"window=[\${RT_WINDOW_SECONDS}]\"" \
  'window=[42]'
expect_out "...and an apply that stops nothing opens no window to time" podman \
  "RT_WINDOW_SECONDS=7; RT_CHANGED_SERVICES=''; ${stack5} rt_apply_stack; echo \"window=[\${RT_WINDOW_SECONDS}]\"" \
  'window=[]'
expect_out "a failed stop fails the apply (the unit would keep its old definition)" podman \
  "export STUB_FAIL='stop_backend.service'; RT_CHANGED_SERVICES='backend'; ${stack5} rt_apply_stack; echo \"rc=\$?;\"" 'rc=1;'
expect_call "...but the start pass still runs, so nothing the stop took down stays down" podman \
  "export STUB_FAIL='stop_backend.service'; RT_CHANGED_SERVICES='backend'; ${stack5} rt_apply_stack" 'systemctl --user start frontend.service'
expect_out "what did not come up is named, in start order" podman \
  "STUB_FAIL='start_keycloak.service start_backend.service' ${stack5} rt_await_stack; echo \"failed=[\${RT_FAILED_SERVICES}]\"" \
  'failed=[keycloak backend]'
expect_out "...and cleared by the next wait" podman \
  "STUB_FAIL='start_keycloak.service' ${stack5} rt_await_stack; STUB_FAIL=''; ${stack5} rt_await_stack; echo \"failed=[\${RT_FAILED_SERVICES}]\"" \
  'failed=[]'

say ""
say "== the edge serves the maintenance page: a re-defined edge restarts alone, before the window opens =="
stackE='RT_STACK_SERVICES="edge db-backend keycloak backend frontend ingest"'
expect_call "a re-defined edge is restarted on its own" podman \
  "RT_CHANGED_SERVICES='edge backend'; ${stackE} rt_apply_stack" 'systemctl --user restart edge.service'
expect_out "...before the window's stop, and the stack then starts in order with the edge already up" podman \
  "RT_CHANGED_SERVICES='backend edge'; ${stackE} rt_apply_stack; grep -oE '(restart|stop|start) [a-z-]+' \"\${LOG}\" | tr '\n' ' '" \
  'restart edge stop backend start edge start db-backend start keycloak start backend start frontend start ingest '
expect_out "...and the window's stop never names it" podman \
  "RT_CHANGED_SERVICES='edge keycloak backend'; ${stackE} rt_apply_stack; grep ' stop ' \"\${LOG}\" | sed 's/.* stop \(.*\)$/stopped=[\1]/'" \
  'stopped=[keycloak.service backend.service]'
expect_no_call "an edge alone opens no window at all" podman \
  "RT_CHANGED_SERVICES='edge'; ${stackE} rt_apply_stack" ' stop '
expect_out "...so there is no window to time" podman \
  "RT_CHANGED_SERVICES='edge'; ${stackE} rt_apply_stack; echo \"window=[\${RT_WINDOW_SECONDS}]\"" 'window=[]'
expect_out "an edge that does not come back fails the apply, and is named" podman \
  "export STUB_FAIL='restart_edge.service'; RT_CHANGED_SERVICES='edge backend'; ${stackE} rt_apply_stack; echo \"rc=\$?; failed=[\${RT_FAILED_SERVICES}]\"" \
  'rc=1; failed=[edge]'
expect_no_call "...before anything else is stopped" podman \
  "export STUB_FAIL='restart_edge.service'; RT_CHANGED_SERVICES='edge backend'; ${stackE} rt_apply_stack" ' stop '
expect_out "the window's services are the re-defined ones without the edge" podman \
  "RT_CHANGED_SERVICES='keycloak edge backend'; echo \"window=[\$(rt_window_services)]\"" 'window=[keycloak backend]'
expect_out "a sick edge is healed alone too: restarted, nothing stopped" podman \
  "${stackE} rt_heal_stack edge; grep -oE '(restart|stop) [a-z-]+' \"\${LOG}\" | tr '\n' ' '" 'restart edge '

say ""
say "== the runtime-health heal is the same window: one stop of the sick units, then the stack in order =="
expect_call "the sick units go down in one stop" podman \
  "${stack5} rt_heal_stack backend frontend" 'systemctl --user stop backend.service frontend.service'
expect_out "...first, then every stack unit is started in stack order" podman \
  "${stack5} rt_heal_stack backend frontend; grep -oE '(stop|start) [a-z-]+' \"\${LOG}\" | tr '\n' ' '" \
  'stop backend start db-backend start keycloak start backend start frontend start ingest '
expect_out "...and the heal's window is timed like a release's" podman \
  "${stack5} rt_heal_stack backend; [[ \"\${RT_WINDOW_SECONDS}\" =~ ^[0-9]+\$ ]] && echo timed" 'timed'
expect_no_call "...and nothing is restarted" podman \
  "${stack5} rt_heal_stack keycloak" 'restart'
expect_out "a sick keycloak is the one unit stopped -- systemd, not the heal, takes what requires it" podman \
  "${stack5} rt_heal_stack keycloak; grep ' stop ' \"\${LOG}\" | sed 's/.* stop \(.*\)$/stopped=[\1]/'" 'stopped=[keycloak.service]'
expect_out "the healed units are forgotten afterwards, so a later apply does not recreate them again" podman \
  "RT_CHANGED_SERVICES='ingest'; ${stack5} rt_heal_stack backend; echo \"changed=[\${RT_CHANGED_SERVICES}]\"" 'changed=[ingest]'
expect_out "a unit that does not come back fails the heal, and is named" podman \
  "STUB_FAIL='start_backend.service' ${stack5} rt_heal_stack backend; echo \"rc=\$?; failed=[\${RT_FAILED_SERVICES}]\"" \
  'rc=1; failed=[backend]'

say ""
say "== waiting out a restart that travelled along Requires= =="
expect_call "every stack unit is started, the last one included" podman \
  'RT_STACK_SERVICES="keycloak backend ingest frontend" rt_await_stack' 'systemctl --user start frontend.service'
expect_no_call "...never restarted, even one this run re-defined" podman \
  'RT_CHANGED_SERVICES="backend frontend"; RT_STACK_SERVICES="keycloak backend ingest frontend" rt_await_stack' 'restart'
expect_out "a unit that does not come back fails the wait" podman \
  'STUB_FAIL="start_frontend.service" RT_STACK_SERVICES="keycloak backend ingest frontend" rt_await_stack; echo "rc=$?;"' 'rc=1;'
expect_call "...after the others were still waited for" podman \
  'STUB_FAIL="start_backend.service" RT_STACK_SERVICES="keycloak backend ingest frontend" rt_await_stack' 'systemctl --user start frontend.service'
expect_call "named services narrow it" podman \
  'RT_STACK_SERVICES="keycloak backend" rt_await_stack ingest' 'systemctl --user start ingest.service'
expect_no_call "...to exactly those" podman \
  'RT_STACK_SERVICES="keycloak backend" rt_await_stack ingest' 'start keycloak.service'

say ""
say "== a one-shot unit runs inside the start of the unit that requires it (REQ-DATA-051) =="
ONESHOT_DIR="${WORK}/oneshot-units"
mkdir -p "$ONESHOT_DIR"
printf '[Container]\n' >"${ONESHOT_DIR}/db-backend.container"
printf '[Unit]\nRequires=db-backend.service backend-migrate.service\n[Container]\n' >"${ONESHOT_DIR}/backend.container"
printf '[Unit]\nRequires=db-backend.service\n[Container]\n[Service]\nType=oneshot\n' >"${ONESHOT_DIR}/backend-migrate.container"
stackM="RT_UNIT_DIR='${ONESHOT_DIR}'; RT_STACK_SERVICES='db-backend backend-migrate backend';"
expect_out "the stack walk puts the step between the database and the backend" podman \
  "RT_UNIT_DIR='${ONESHOT_DIR}'; RT_STACK_ORDER='db-backend backend'; echo \"[\$(rt_installed_stack_services)]\"" \
  '[db-backend backend-migrate backend]'
expect_no_call "the step is not started on its own -- the backend's start runs it, once" podman \
  "${stackM} rt_await_stack" 'start backend-migrate.service'
expect_call "...the backend is started" podman \
  "${stackM} rt_await_stack" 'systemctl --user start backend.service'
expect_no_call "a re-pinned step is not stopped, which would take the backend down with it" podman \
  "${stackM} RT_CHANGED_SERVICES='backend-migrate'; rt_apply_stack" ' stop '
expect_out "...nor named in the restart window" podman \
  "${stackM} RT_CHANGED_SERVICES='backend-migrate backend'; echo \"window=[\$(rt_window_services)]\"" \
  'window=[backend]'
expect_out "a failed step is named before the backend whose start it failed" podman \
  "export STUB_FAIL='start_backend.service' STUB_FAILED_UNITS='backend-migrate'; ${stackM} rt_await_stack; echo \"rc=\$?; failed=[\${RT_FAILED_SERVICES}]\"" \
  'rc=1; failed=[backend-migrate backend]'
expect_out "...and a backend that failed on its own is named alone" podman \
  "export STUB_FAIL='start_backend.service'; ${stackM} rt_await_stack; echo \"failed=[\${RT_FAILED_SERVICES}]\"" \
  'failed=[backend]'
got="$(run_rt podman "RT_MONITORING_SERVICES=''; RT_UNIT_DIR='${ONESHOT_DIR}'; RT_STACK_SERVICES='db-backend backend'; rt_monitoring_services" 2>/dev/null | tr '\n' ' ')"
if [[ "$got" != *backend-migrate* ]]; then
  ok "a one-shot unit outside the stack is never taken for a monitoring unit"
else
  bad "a one-shot unit outside the stack was taken for a monitoring unit: '${got}'"
fi

expect_call "podman starts each named unit" podman \
  "$(mon) rt_monitoring_up" 'systemctl --user start prometheus.service'
expect_call "...all of them, not just the first" podman \
  "$(mon) rt_monitoring_up" 'systemctl --user start grafana.service'
expect_call "podman RESTARTS a monitoring unit this run re-defined" podman \
  "$(mon) RT_CHANGED_SERVICES='prometheus'; rt_monitoring_up" 'systemctl --user restart prometheus.service'
expect_no_call "...and leaves the others alone" podman \
  "$(mon) RT_CHANGED_SERVICES='prometheus'; rt_monitoring_up" 'restart loki.service'
expect_out "...once: a second apply in the same run only starts it" podman \
  "$(mon) RT_CHANGED_SERVICES='prometheus'; rt_monitoring_up; : > \"\${LOG}\"; rt_monitoring_up; grep -c 'restart prometheus' \"\${LOG}\" || true" '0'
expect_out "...but a FAILED restart stays pending for the retry" podman \
  "$(mon) RT_CHANGED_SERVICES='prometheus'; norestart() { [[ \"\$1\" != restart ]]; }; RT_SYSTEMCTL=norestart; rt_monitoring_up; printf '[%s]' \"\${RT_CHANGED_SERVICES}\"" '[prometheus]'
expect_out "...and a successful one is not" podman \
  "$(mon) RT_CHANGED_SERVICES='prometheus'; rt_monitoring_up; printf '[%s]' \"\${RT_CHANGED_SERVICES}\"" '[]'
expect_call "a monitoring recreate touches one service only" podman \
  "$(mon) rt_monitoring_recreate loki" 'systemctl --user restart loki.service'
expect_no_call "...and never the whole plane" podman \
  "$(mon) rt_monitoring_recreate loki" 'start prometheus.service'

expect_call "a host service is restarted through the SYSTEM manager" podman \
  "$(mon) RT_HOST_SYSTEMCTL=systemctl rt_monitoring_recreate alloy" 'systemctl restart alloy.service'
expect_no_call "...and never through the service user's, which has no such unit" podman \
  "$(mon) RT_HOST_SYSTEMCTL=systemctl rt_monitoring_recreate alloy" 'systemctl --user restart alloy.service'
expect_call "a containerised one still goes to the service user" podman \
  "$(mon) RT_HOST_SYSTEMCTL=systemctl rt_monitoring_recreate prometheus" 'systemctl --user restart prometheus.service'

MONDIR="${WORK}/mon-units"
mkdir -p "$MONDIR"
for u in backend db-backend prometheus loki acme; do printf '[Container]\n' >"${MONDIR}/${u}.container"; done
got="$(run_rt podman "RT_MONITORING_SERVICES=''; RT_UNIT_DIR='${MONDIR}'; RT_STACK_SERVICES='db-backend backend acme'; rt_monitoring_services" 2>/dev/null | sort | tr '\n' ' ')"
if [[ "$got" == "loki prometheus " ]]; then
  ok "the monitoring units are the unit directory minus the stack"
else
  bad "derived monitoring set was '${got}', wanted 'loki prometheus'"
fi
expect_call "...and rt_monitoring_up starts exactly those" podman \
  "RT_MONITORING_SERVICES=''; RT_UNIT_DIR='${MONDIR}'; RT_STACK_SERVICES='db-backend backend acme'; rt_monitoring_up" \
  'systemctl --user start loki.service'
expect_no_call "...never an application unit" podman \
  "RT_MONITORING_SERVICES=''; RT_UNIT_DIR='${MONDIR}'; RT_STACK_SERVICES='db-backend backend acme'; rt_monitoring_up" \
  'start backend.service'
expect_out "an empty unit directory is 'not configured', not an error" podman \
  "RT_MONITORING_SERVICES=''; RT_UNIT_DIR='${WORK}/nothing-here'; rt_monitoring_configured; echo \"rc=\$?\"" 'rc=1'

say ""
say "== the stack is the installed units, in the known order =="
# shellcheck disable=SC2016
expect_out "the known order starts the edge first, so the maintenance page is up before the slow units" podman \
  'echo "[${RT_STACK_ORDER}]"' '[edge db-backend db-keycloak redis redis-session redis-shared keycloak backend frontend ingest acme]'
# shellcheck disable=SC2016
expect_out "...and the frontend before ingest, which it does not require, so members do not wait for ingest's start" podman \
  'o=" ${RT_STACK_ORDER} "; before_frontend="${o%% frontend *}"; before_ingest="${o%% ingest *}"; ((${#before_frontend} < ${#before_ingest})) && echo frontend-first' 'frontend-first'
STACKDIR="${WORK}/stack-units"
mkdir -p "$STACKDIR"
for u in db-backend keycloak backend legacy prometheus; do printf '[Container]\n' >"${STACKDIR}/${u}.container"; done
printf '[Unit]\nRequires=backend.service keycloak.service cache.service\n[Container]\n' >"${STACKDIR}/frontend.container"
printf '[Unit]\nRequires=db-backend.service\n[Container]\n' >"${STACKDIR}/cache.container"
stack_in="RT_UNIT_DIR='${STACKDIR}'; RT_STACK_ORDER='db-backend redis keycloak backend frontend';"
expect_out "a known unit that is not installed is left out, an unknown one a stack unit Requires= comes before it" podman \
  "${stack_in} echo \"[\$(rt_installed_stack_services)]\"" '[db-backend keycloak backend cache frontend]'
expect_out "a unit being retired is not part of the stack" podman \
  "${stack_in} RT_RETIRED_SERVICES='cache'; echo \"[\$(rt_installed_stack_services)]\"" '[db-backend keycloak backend frontend]'
got="$(run_rt podman "RT_MONITORING_SERVICES=''; ${stack_in} rt_use_installed_stack; rt_monitoring_services" 2>/dev/null | sort | tr '\n' ' ')"
if [[ "$got" == "legacy prometheus " ]]; then
  ok "a unit outside the stack that no stack unit requires is a monitoring unit"
else
  bad "derived monitoring set was '${got}', wanted 'legacy prometheus'"
fi
got="$(run_rt podman "RT_MONITORING_SERVICES=''; ${stack_in} RT_RETIRED_SERVICES='legacy'; rt_use_installed_stack; rt_monitoring_services" 2>/dev/null | sort | tr '\n' ' ')"
if [[ "$got" == "prometheus " ]]; then
  ok "...and a retired one is not"
else
  bad "derived monitoring set with legacy retired was '${got}', wanted 'prometheus'"
fi

say ""
say "== a retired unit is stopped before its unit file goes =="
RETIRE_DIR="${WORK}/retire-units"
retire() {
  printf 'mkdir -p %q && rm -f %q/.stopped && printf "[Container]\\n" > %q/legacy.container; RT_UNIT_DIR=%q; RT_RETIRED_SERVICES=legacy; %s' \
    "${RETIRE_DIR}" "${RETIRE_DIR}" "${RETIRE_DIR}" "${RETIRE_DIR}" "$1"
}
# shellcheck disable=SC2016
retire_state='echo "rc=$?; file=$([[ -f "${RT_UNIT_DIR}/legacy.container" ]] && echo kept || echo gone); failed=[${RT_RETIRE_FAILED}]; pending=[${RT_RETIRED_SERVICES}]"'
expect_out "a retired unit that is not running loses its file" podman \
  "$(retire "rt_retire_services; ${retire_state}")" 'rc=0; file=gone; failed=[]; pending=[]'
expect_no_call "...without a stop" podman "$(retire 'rt_retire_services')" 'stop legacy.service'
expect_call "a running retired unit is stopped" podman \
  "$(retire 'STUB_ACTIVE=legacy rt_retire_services')" 'systemctl --user stop legacy.service'
expect_out "...and then loses its file" podman \
  "$(retire "STUB_ACTIVE=legacy rt_retire_services; ${retire_state}")" 'rc=0; file=gone'
expect_out "a running retired unit whose stop fails keeps its file and is named" podman \
  "$(retire "STUB_ACTIVE=legacy STUB_FAIL='stop_legacy.service' rt_retire_services; ${retire_state}")" \
  'rc=1; file=kept; failed=[legacy]; pending=[legacy]'
expect_out "...which fails the apply" podman \
  "$(retire "STUB_ACTIVE=legacy STUB_FAIL='stop_legacy.service' RT_STACK_SERVICES='backend' rt_apply_stack; echo \"rc=\$?\"")" 'rc=1'
expect_no_call "...before anything is reloaded" podman \
  "$(retire "STUB_ACTIVE=legacy STUB_FAIL='stop_legacy.service' RT_STACK_SERVICES='backend' rt_apply_stack")" 'daemon-reload'
expect_no_call "...or started" podman \
  "$(retire "STUB_ACTIVE=legacy STUB_FAIL='stop_legacy.service' RT_STACK_SERVICES='backend' rt_apply_stack")" 'start backend.service'
# shellcheck disable=SC2016
flaky='flaky() { case "$1" in is-active) if [[ -f "${RT_UNIT_DIR}/.stopped" ]]; then echo inactive; else echo active; fi ;; stop) : > "${RT_UNIT_DIR}/.stopped"; return 1 ;; esac; }; RT_SYSTEMCTL=flaky;'
expect_out "a stop job that fails while the unit still goes down is no error" podman \
  "$(retire "${flaky} rt_retire_services; ${retire_state}")" 'rc=0; file=gone; failed=[]'

say ""
say "== reading state out for the backup =="
expect_call "a named volume is read through the helper" podman \
  'rt_read_mount edge-certs postgres:18-alpine tar -C /src -cz .' \
  'run --rm --log-driver=none -v edge-certs:/src:ro postgres:18-alpine tar -C /src -cz .'
expect_call "...and a host path identically" podman \
  'rt_read_mount /var/lib/basetool/monitoring postgres:18-alpine cat /src/x' \
  'run --rm --log-driver=none -v /var/lib/basetool/monitoring:/src:ro'
expect_call "the mount is read-only, so a backup cannot write to what it reads" podman \
  'rt_read_mount edge-certs img tar -C /src -cz .' ':/src:ro'
expect_call "the streamed bytes bypass every log driver, so no secret lands in the journal" podman \
  'rt_read_mount /etc/basetool img cat /src/keystore.p12' 'run --rm --log-driver=none '
expect_no_call "...not even the default one, which under systemd is journald" podman \
  'rt_read_mount /etc/basetool img cat /src/keystore.p12' 'run --rm -v '
expect_out "a volume that does not exist is reported, not assumed present" podman \
  'STUB_FAIL="volume inspect" rt_volume_exists edge-certs; echo "rc=$?"' 'rc=1'
expect_out "...and one that does" podman 'rt_volume_exists edge-certs; echo "rc=$?"' 'rc=0'

say ""
say "== the helper and drill image is db-backend's own digest pin (OPS-SEC-03) =="
mkdir -p "${WORK}/units" "${WORK}/bundle"
printf '[Container]\nImage=docker.io/postgres:18-alpine@sha256:%s\nContainerName=db-backend\n' \
  "$(printf 'd%.0s' $(seq 1 64))" >"${WORK}/units/db-backend.container"
printf '[Container]\nImage=docker.io/postgres:18-alpine@sha256:%s\n' \
  "$(printf 'b%.0s' $(seq 1 64))" >"${WORK}/bundle/db-backend.container"
expect_out "the installed unit's Image= is read, digest and all" podman \
  'rt_unit_image db-backend '"${WORK}"'/bundle' \
  'docker.io/postgres:18-alpine@sha256:dddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd'
expect_out "the bundle copy is the fallback when the installed unit is not there" podman \
  'RT_UNIT_DIR='"${WORK}"'/nowhere rt_unit_image db-backend '"${WORK}"'/bundle' \
  'sha256:bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb'
expect_out "no unit anywhere is a non-zero answer, not an empty image name" podman \
  'RT_UNIT_DIR='"${WORK}"'/nowhere rt_unit_image db-backend '"${WORK}"'/nowhere; echo "rc=$?"' \
  'rc=1'
expect_out "the generated db-backend unit carries a digest the backup can use" podman \
  'RT_UNIT_DIR='"${HERE}"'/../quadlet/systemd rt_unit_image db-backend' \
  '@sha256:'

say ""
say "== the helper image fails closed: no digest pin, no run (S-09) =="
mkdir -p "${WORK}/unpinned" "${WORK}/empty"
printf '[Container]\nImage=docker.io/library/postgres:18-alpine\n' >"${WORK}/unpinned/db-backend.container"
expect_out "an unpinned tag in the unit is not an answer" podman \
  'RT_UNIT_DIR='"${WORK}"'/unpinned rt_unit_image db-backend '"${WORK}"'/nowhere; echo "rc=$?"' 'rc=1'
expect_out "...but a pinned bundle copy behind it still is" podman \
  'RT_UNIT_DIR='"${WORK}"'/unpinned rt_unit_image db-backend '"${WORK}"'/bundle' '@sha256:bbbb'
expect_out "an unreadable unit refuses with a FATAL and a non-zero exit" podman \
  'RT_UNIT_DIR='"${WORK}"'/nowhere; { rt_require_pinned_image backup "" db-backend '"${WORK}"'/nowhere; echo survived; } 2>&1' \
  'refusing to run with an unpinned image'
# shellcheck disable=SC2016
expect_no_call "...and no container is started for it" podman \
  'RT_UNIT_DIR='"${WORK}"'/nowhere rt_require_pinned_image backup "" db-backend '"${WORK}"'/nowhere; rt_read_mount x "${RT_PINNED_IMAGE}" true' 'run '
# shellcheck disable=SC2016
expect_out "a pinned unit is resolved into RT_PINNED_IMAGE" podman \
  'rt_require_pinned_image backup "" db-backend '"${WORK}"'/nowhere; echo "got=${RT_PINNED_IMAGE}"' \
  'got=docker.io/postgres:18-alpine@sha256:dddd'
expect_out "an unpinned override is refused" podman \
  '{ rt_require_pinned_image backup docker.io/library/postgres:18-alpine db-backend '"${WORK}"'/bundle; echo survived; } 2>&1' \
  'is not digest-pinned'
# shellcheck disable=SC2016
expect_out "a pinned override is honoured" podman \
  'rt_require_pinned_image backup docker.io/x/y@sha256:'"$(printf 'e%.0s' $(seq 1 64))"' db-backend; echo "got=${RT_PINNED_IMAGE}"' \
  'got=docker.io/x/y@sha256:eeee'
expect_out "a truncated digest is not a pin" podman \
  'rt_is_digest_pinned docker.io/x/y@sha256:abc; echo "rc=$?"' 'rc=1'

SCRIPT_BIN="${WORK}/script-bin"
mkdir -p "${SCRIPT_BIN}"
cp "${BIN}/podman" "${SCRIPT_BIN}/podman"
printf '#!%s\nprintf "systemctl %%s\\n" "$*" >>"%s"\necho running\n' "$(command -v bash)" "${LOG}" >"${SCRIPT_BIN}/systemctl"
chmod +x "${SCRIPT_BIN}/systemctl"
SCRIPT_COMPOSE="${WORK}/compose"
mkdir -p "${SCRIPT_COMPOSE}/quadlet/systemd" "${WORK}/state"
mkdir -p "${WORK}/config"
: >"${WORK}/config/basetool.env"
printf 'RESTIC_REPOSITORY=local:%s/repo\nRESTIC_PASSWORD=throwaway\n' "${WORK}" >"${WORK}/backup.env"
SCRIPT_LOCK="${WORK}/deploy.lock"

run_job() {
  local job="$1" unit="$2"
  shift 2
  : >"$LOG"
  rm -f "${SCRIPT_COMPOSE}/quadlet/systemd/db-backend.container"
  [[ -n "$unit" ]] && printf '%s\n' "$unit" >"${SCRIPT_COMPOSE}/quadlet/systemd/db-backend.container"
  # shellcheck disable=SC2031
  PATH="${SCRIPT_BIN}:${PATH}" RT_BACKEND=podman RT_UNIT_DIR="${WORK}/nowhere" RT_STARTUP_WAIT=0 \
    BASETOOL_COMPOSE_DIR="${SCRIPT_COMPOSE}" BASETOOL_CONFIG_DIR="${WORK}/config" BASETOOL_BACKUP_ENV="${WORK}/backup.env" BASETOOL_STATE_DIR="${WORK}/state" \
    BASETOOL_BACKUP_DIR="${WORK}/backupdir" TEXTFILE_DIR="${WORK}/textfile" BASETOOL_CACHE_DIR="${WORK}/cache" \
    BASETOOL_LOCKFILE="${SCRIPT_LOCK}" BASETOOL_BACKUP_LOCK_WAIT=1 \
    bash "${HERE}/${job}.sh" "$@" 2>&1
}
PIN="Image=docker.io/postgres:18-alpine@sha256:$(printf 'a%.0s' $(seq 1 64))"
for job in backup restore-drill; do
  got="$(run_job "$job" "")"
  rc=$?
  if [[ $rc -ne 0 && "$got" == *"refusing to run with an unpinned image"* ]] && ! grep -q ' run ' "$LOG"; then
    ok "${job}.sh refuses to start when db-backend's pin is unreadable"
  else bad "${job}.sh with no unit: rc=${rc} out='${got}'"; fi
  got="$(run_job "$job" "Image=docker.io/library/postgres:18-alpine")"
  rc=$?
  if [[ $rc -ne 0 && "$got" == *"refusing to run with an unpinned image"* ]] && ! grep -q ' run ' "$LOG"; then
    ok "${job}.sh refuses an unpinned tag"
  else bad "${job}.sh with an unpinned tag: rc=${rc} out='${got}'"; fi
  got="$(run_job "$job" "$PIN")"
  if [[ "$got" == *"image: docker.io/postgres:18-alpine@sha256:aaaa"* ]]; then
    ok "${job}.sh proceeds past the image check with a pinned digest"
  else bad "${job}.sh with a pinned unit did not get past the image check: '${got}'"; fi
done
if [[ ! -e "${WORK}/textfile/backup.prom" ]]; then ok "a refused backup writes no success metric, so BackupStaleOrMissing keeps counting"; else bad "a refused backup wrote backup.prom"; fi

say ""
say "== the nightly backup dumps online; only --quiesce stops the writers (REQ-OPS-009) =="
cat >"${SCRIPT_BIN}/restic" <<STUB
#!$(command -v bash)
printf 'restic %s :: %s\n' "\${RESTIC_REPOSITORY#local:${WORK}/}" "\$*" >>"${LOG}"
case "\${RESTIC_REPOSITORY}" in
  *-metrics-*) [[ "\$1" != backup ]] || exit "\${STUB_METRICS_RC:-0}" ;;
esac
[[ "\$1" != cat || " \${STUB_PRESENT:-} " == *" \${RESTIC_REPOSITORY##*/} "* ]] || exit 10
exit 0
STUB
chmod +x "${SCRIPT_BIN}/restic"
first_call() { grep -nF -- "$1" "$LOG" | head -n 1 | cut -d: -f1; }
WRITERS="frontend backend ingest"

got="$(run_job backup "$PIN" --skip-upload)"
rc=$?
if [[ $rc -eq 0 && "$got" == *"dumping online"* ]]; then ok "a run without flags dumps online"; else bad "an online run: rc=${rc} out='${got}'"; fi
stopped=""
for svc in ${WRITERS}; do
  grep -qF "systemctl --user stop ${svc}.service" "$LOG" && stopped="${stopped} ${svc}"
done
if [[ -z "${stopped}" ]]; then ok "...and stops no writer"; else bad "an online run stopped:${stopped}"; fi
at_backend="$(first_call 'podman exec db-backend')"
at_keycloak="$(first_call 'podman exec db-keycloak')"
if [[ -n "${at_backend}" && -n "${at_keycloak}" && "${at_backend}" -lt "${at_keycloak}" ]]; then
  ok "...and dumps krt_basetool before keycloak"
else bad "dump order: db-backend at '${at_backend}', db-keycloak at '${at_keycloak}'"; fi

got="$( (flock 9 && run_job backup "$PIN" --skip-upload) 9>"${SCRIPT_LOCK}")"
rc=$?
if [[ $rc -ne 0 && "$got" == *"could not acquire deploy lock"* ]] && ! grep -qF 'podman exec db-' "$LOG"; then
  ok "an online dump still waits for the deploy lock and dumps nothing while a deploy holds it"
else bad "a held deploy lock: rc=${rc} out='${got}'"; fi

got="$(run_job backup "$PIN" --quiesce --skip-upload)"
rc=$?
at_dump="$(first_call 'podman exec db-backend')"
at_last_dump="$(first_call 'podman exec db-keycloak')"
order_ok=true
for svc in ${WRITERS}; do
  at_stop="$(first_call "systemctl --user stop ${svc}.service")"
  at_start="$(first_call "systemctl --user start ${svc}.service")"
  if [[ -z "${at_stop}" || -z "${at_start}" || -z "${at_dump}" || -z "${at_last_dump}" ]] \
    || ((at_stop >= at_dump || at_start <= at_last_dump)); then
    order_ok=false
    bad "--quiesce: ${svc} stopped at '${at_stop}', started at '${at_start}', dumps at '${at_dump}'..'${at_last_dump}'"
  fi
done
if [[ $rc -eq 0 && "${order_ok}" == "true" ]]; then
  ok "--quiesce stops every writer before the dumps and starts it after them"
elif [[ $rc -ne 0 ]]; then bad "--quiesce run: rc=${rc} out='${got}'"; fi

say ""
say "== every month has its own repository, and the host deletes nothing (REQ-OPS-074) =="
BACKUP_PROM="${WORK}/textfile/backup.prom"
this_month="$(date -u +%Y-%m)"
last_month="$(date -u -d "${this_month}-01 -1 month" +%Y-%m)"
long_ago="$(date -u -d "${this_month}-01 -7 months" +%Y-%m)"
mkdir -p "${WORK}/textfile"
got="$(run_job backup "$PIN")"
rc=$?
if [[ $rc -eq 0 ]] && grep -q "^restic repo-${this_month} :: init" "$LOG" \
  && grep -q "^restic repo-${this_month} :: backup .*--tag basetool " "$LOG"; then
  ok "the first run of a month creates the month's repository and uploads into it"
else bad "a monthly upload: rc=${rc} out='${got}' calls='$(grep '^restic' "$LOG")'"; fi
if grep -qE '^restic .* :: (forget|prune)' "$LOG"; then bad "the host tried to delete snapshots"; else ok "...without forget or prune"; fi
if grep -qx 'basetool_backup_overdue_repositories 0' "${BACKUP_PROM}"; then ok "...and reports that no expired month is left at the store"; else bad "backup.prom: $(cat "${BACKUP_PROM}" 2>&1)"; fi
STUB_PRESENT="repo-${this_month} repo-${long_ago} repo-metrics-${long_ago}" run_job backup "$PIN" >/dev/null
if grep -qx 'basetool_backup_overdue_repositories 2' "${BACKUP_PROM}"; then ok "a month the store should have deleted is counted, per kind"; else bad "backup.prom: $(cat "${BACKUP_PROM}" 2>&1)"; fi
if grep -q "^restic repo-${this_month} :: init" "$LOG"; then bad "an existing month was initialised again"; else ok "an existing month is not initialised again"; fi

STUB_PRESENT="repo-${this_month} repo-${last_month}" run_job restore-drill "$PIN" >/dev/null
if grep -q "^restic repo-${this_month} :: restore latest" "$LOG"; then ok "the drill restores from this month"; else bad "drill calls: $(grep '^restic' "$LOG")"; fi
STUB_PRESENT="repo-${last_month}" run_job restore-drill "$PIN" >/dev/null
if grep -q "^restic repo-${last_month} :: restore latest" "$LOG"; then ok "...and from the month before while this month has no repository"; else bad "drill calls: $(grep '^restic' "$LOG")"; fi

say ""
say "== the weekly cleanup leaves an installed, stopped release alone (REQ-OPS-075) =="
export BASETOOL_CLEANUP_LOCKFILE="${WORK}/cleanup.lock"
CLEANUP_PROM="${WORK}/textfile/container_cleanup.prom"
touch "${WORK}/state/install-only.hold"
got="$(run_job container-cleanup "$PIN")"
rc=$?
if [[ $rc -eq 0 && "$got" == *"--install-only has run on this host"* ]] && ! grep -qE ' prune |untag' "$LOG"; then
  ok "while install-only.hold exists the cleanup removes nothing and says why"
else bad "a held cleanup: rc=${rc} out='${got}' calls='$(cat "$LOG")'"; fi
if [[ ! -e "${CLEANUP_PROM}" ]]; then ok "...and counts as no cleanup"; else bad "a held cleanup wrote $(cat "${CLEANUP_PROM}")"; fi
got="$(run_job container-cleanup "$PIN" --dry-run)"
if [[ "$got" == *"[dry-run] unused images"* ]]; then ok "...while --dry-run still prints the plan"; else bad "a held dry run: '${got}'"; fi
rm -f "${WORK}/state/install-only.hold"
cp "${SCRIPT_BIN}/systemctl" "${WORK}/systemctl.plain"
printf '[[ "$*" != *is-system-running* ]] || : >"%s"\n' "${WORK}/state/install-only.hold" >>"${SCRIPT_BIN}/systemctl"
got="$(run_job container-cleanup "$PIN")"
rc=$?
if [[ $rc -eq 0 && "$got" == *"--install-only has run on this host"* ]] && ! grep -qE ' prune |untag' "$LOG"; then
  ok "...also when the hold appears while the cleanup waits for the service user's manager"
else bad "a hold during the wait: rc=${rc} out='${got}' calls='$(cat "$LOG")'"; fi
mv "${WORK}/systemctl.plain" "${SCRIPT_BIN}/systemctl"
rm -f "${WORK}/state/install-only.hold"
got="$(run_job container-cleanup "$PIN")"
rc=$?
if [[ $rc -eq 0 ]] && grep -q 'image prune --all' "$LOG" && grep -q 'network prune' "$LOG" && [[ -s "${CLEANUP_PROM}" ]]; then
  ok "without the hold it prunes images and networks and stamps its success"
else bad "a cleanup without the hold: rc=${rc} out='${got}'"; fi

say ""
say "== on Sundays the metrics follow into their own repository, after the databases =="
printf '#!%s\n[[ "$*" != "-u +%%u" ]] || { echo 7; exit 0; }\nexec %s "$@"\n' \
  "$(command -v bash)" "$(command -v date)" >"${SCRIPT_BIN}/date"
cat >"${SCRIPT_BIN}/podman" <<STUB
#!$(command -v bash)
printf 'podman %s\n' "\$*" >>"${LOG}"
case "\$*" in
  *"ps --format"*) echo prometheus ;;
  *"inspect prometheus --format"*) echo 10.89.1.7 ;;
  *unshare*) echo '{"status":"success","data":{"name":"20260927T041500Z-7a1b2c3d4e5f"}}' ;;
  *snapshots/20260927T041500Z-7a1b2c3d4e5f*) echo tsdb ;;
esac
STUB
chmod +x "${SCRIPT_BIN}/date" "${SCRIPT_BIN}/podman"
got="$(RT_MONITORING_SERVICES=prometheus run_job backup "$PIN")"
rc=$?
at_core="$(first_call "restic repo-${this_month} :: backup")"
at_metrics="$(first_call "restic repo-metrics-${this_month} :: backup")"
if [[ $rc -eq 0 && -n "${at_core}" && -n "${at_metrics}" && "${at_core}" -lt "${at_metrics}" ]]; then
  ok "the TSDB snapshot goes to the metrics repository after the databases"
else bad "a Sunday run: rc=${rc} core at '${at_core}', metrics at '${at_metrics}', out='${got}'"; fi
if [[ "$(grep -cE '^restic .* :: backup .*-metrics$' "$LOG")" == 1 ]] \
  && grep "^restic repo-${this_month} :: backup" "$LOG" | grep -qv -- '-metrics$'; then
  ok "...and each upload takes its own staging directory"
else bad "uploads: $(grep ':: backup' "$LOG")"; fi
rm -f "${BACKUP_PROM}"
got="$(STUB_METRICS_RC=1 RT_MONITORING_SERVICES=prometheus run_job backup "$PIN")"
rc=$?
if [[ $rc -ne 0 && "$got" != *"backup complete"* ]] && grep -q '^basetool_backup_last_success_timestamp ' "${BACKUP_PROM}"; then
  ok "a refused metrics upload fails the unit, while the databases count as backed up"
else bad "a refused metrics upload: rc=${rc} out='${got}'"; fi
if [[ -z "$(ls -A "${WORK}/backupdir/staging")" ]]; then ok "no staging directory survives any of these runs"; else bad "left behind: $(ls "${WORK}/backupdir/staging")"; fi

say ""
say "== the weekly TSDB snapshot is asked over mutual TLS from the rootless netns (OPS-SEC-02) =="
SNAP='rt_prometheus_snapshot /etc/basetool/secrets/tls /etc/basetool/monitoring/secrets/prometheus_web_password'
expect_call "the snapshot is requested by the host's curl inside the rootless network namespace" podman \
  "$SNAP" 'podman unshare --rootless-netns /usr/bin/curl -q -fsS'
expect_call "...over TLS 1.3 only" podman "$SNAP" '--tlsv1.3'
expect_call "...presenting Prometheus's own leaf and verifying against the internal CA" podman "$SNAP" \
  '--cacert /etc/basetool/secrets/tls/ca.crt --cert /etc/basetool/secrets/tls/prometheus.crt --key /etc/basetool/secrets/tls/prometheus.key'
expect_call "...at the container's first address, under the name its leaf carries" podman "$SNAP" \
  '--resolve prometheus:9090:10.89.1.7'
expect_call "...reading the password from its file, never from the command line" podman "$SNAP" \
  '--variable web_password@/etc/basetool/monitoring/secrets/prometheus_web_password --expand-user grafana:{{web_password:trim}}'
expect_call "...and POSTing to the admin API" podman "$SNAP" \
  "--data  https://prometheus:9090/api/v1/admin/tsdb/snapshot"
expect_no_call "no helper container is started for it" podman "$SNAP" 'run --rm'
expect_no_call "...and no curl image is named at all" podman "$SNAP" 'curlimages'
# shellcheck disable=SC2016
expect_out "no request is made when prometheus has no IPv4 address" podman \
  'RT_CLI="podman" ; podman() { [[ "$1" == inspect ]] && return 0; command podman "$@"; }; '"$SNAP"'; echo "rc=$?"' 'rc=1'
expect_call "the snapshot is removed inside the container that owns the TSDB" podman \
  'rt_prometheus_snapshot_remove 20260927T041500Z-7a1b2c3d4e5f' \
  'exec prometheus rm -rf /prometheus/snapshots/20260927T041500Z-7a1b2c3d4e5f'
expect_out "a name that could leave the snapshot directory is refused before it reaches rm" podman \
  'rt_prometheus_snapshot_remove "../../etc"; echo "rc=$?"' 'rc=1'
expect_no_call "...and nothing is run for it" podman \
  'rt_prometheus_snapshot_remove "../x"' 'rm -rf'

say ""
say "== the quiesce: a pause, not a release =="
expect_call "podman stops each writer unit" podman \
  'rt_service_stop frontend backend' 'systemctl --user stop frontend.service'
expect_call "and starts them again" podman \
  'rt_service_start frontend' 'systemctl --user start frontend.service'
expect_no_call "the quiesce does not re-apply the digest pin" podman \
  'RT_PIN_FILE=/tmp/pin.yml rt_service_start frontend' '/tmp/pin.yml'

say ""
say "== the throwaway container the restore drill proves recoverability in =="
expect_call "it is started detached, by name" podman \
  'rt_run_detached basetool-restore-drill postgres:18-alpine -e POSTGRES_USER=drill' \
  'run -d --name basetool-restore-drill -e POSTGRES_USER=drill postgres:18-alpine'
expect_no_call "it joins none of the deployment's networks" podman \
  'rt_run_detached basetool-restore-drill img -e A=b' '--network'
printf 'a dump\n' >"${WORK}/krt_basetool.dump"
expect_call "a dump is streamed in on stdin, not read by the service user" podman \
  'rt_cp_to '"${WORK}"'/krt_basetool.dump basetool-restore-drill /tmp/krt_basetool.dump' \
  'exec -i basetool-restore-drill sh -c'
expect_no_call "...and never through podman cp -, which exits 125 on a completed copy" podman \
  'rt_cp_to '"${WORK}"'/krt_basetool.dump basetool-restore-drill /tmp/krt_basetool.dump' \
  'cp -'
expect_no_call "...so the service user never opens the deploy account's file" podman \
  'rt_cp_to '"${WORK}"'/krt_basetool.dump basetool-restore-drill /tmp/krt_basetool.dump' \
  "cp ${WORK}/krt_basetool.dump"
expect_call "and it is removed whatever state it is in" podman \
  'rt_rm_force basetool-restore-drill' 'rm -f -v basetool-restore-drill'

say ""
say "== an image carries one digest name per repository (REQ-OPS-064) =="
D_OLD="sha256:$(printf '1%.0s' $(seq 1 64))"
D_NEW="sha256:$(printf '2%.0s' $(seq 1 64))"
D_THIRD="sha256:$(printf '3%.0s' $(seq 1 64))"
IMG="sha256:$(printf 'd%.0s' $(seq 1 64))"
IMG2="sha256:$(printf 'e%.0s' $(seq 1 64))"
REDIS="docker.io/library/redis"
superseded() {
  run_rt podman "$(printf 'rt_superseded_digest_names %q <<<%q' "$1" "$2")" 2>/dev/null
}
expect_superseded() {
  local label="$1" pinned="$2" listing="$3" want="$4" got
  got="$(superseded "$pinned" "$listing")"
  if [[ "$got" == "$want" ]]; then ok "$label"; else
    bad "$label"
    printf '        wanted: %s\n        got   : %s\n' "$want" "$got"
  fi
}
expect_superseded "the old index digest of a pinned image is superseded" "$D_NEW" \
  "${IMG} ${REDIS}@${D_NEW} ${REDIS}@${D_OLD}" "${IMG} ${REDIS}@${D_OLD}"
expect_superseded "...whichever of the two podman lists first" "$D_NEW" \
  "${IMG} ${REDIS}@${D_OLD} ${REDIS}@${D_NEW}" "${IMG} ${REDIS}@${D_OLD}"
expect_superseded "with no pinned name the first listed, the most recent, stays" "" \
  "${IMG} ${REDIS}@${D_NEW} ${REDIS}@${D_OLD}" "${IMG} ${REDIS}@${D_OLD}"
expect_superseded "of two pinned names the first listed stays, and every other name goes" "$(printf '%s\n%s' "$D_THIRD" "$D_NEW")" \
  "${IMG} ${REDIS}@${D_OLD} ${REDIS}@${D_NEW} ${REDIS}@${D_THIRD}" \
  "$(printf '%s\n%s' "${IMG} ${REDIS}@${D_OLD}" "${IMG} ${REDIS}@${D_THIRD}")"
expect_superseded "a tagged name beside one digest name is no pair" "" \
  "${IMG} ${REDIS}:8-alpine ${REDIS}@${D_OLD}" ""
expect_superseded "one digest name in each of two repositories is no pair" "" \
  "${IMG} ${REDIS}@${D_OLD} docker.io/library/valkey@${D_NEW}" ""
expect_superseded "an image podman lists once per tag is handled once" "$D_NEW" \
  "$(printf '%s\n%s' "${IMG} ${REDIS}:8 ${REDIS}@${D_NEW} ${REDIS}@${D_OLD}" "${IMG} ${REDIS}:8 ${REDIS}@${D_NEW} ${REDIS}@${D_OLD}")" \
  "${IMG} ${REDIS}@${D_OLD}"
expect_superseded "each image is judged on its own names" "$D_NEW" \
  "$(printf '%s\n%s' "${IMG} ${REDIS}@${D_NEW} ${REDIS}@${D_OLD}" "${IMG2} ${REDIS}@${D_THIRD}")" \
  "${IMG} ${REDIS}@${D_OLD}"
PINS="${WORK}/pins"
mkdir -p "${PINS}/redis-session.container.d" "${PINS}/redis-shared.container.d"
printf '[Container]\nImage=docker.io/redis:8-alpine@%s\n' "$D_NEW" >"${PINS}/redis-session.container"
printf '[Container]\nImage=placeholder\n' >"${PINS}/redis-shared.container"
printf '[Container]\nImage=docker.io/redis@%s\n' "$D_THIRD" >"${PINS}/redis-shared.container.d/10-digest-pin.conf"
expect_out "the pins are read from the units and their drop-ins" podman \
  "RT_UNIT_DIR=$(printf %q "${PINS}"); rt_unit_pinned_digests | sort | tr '\n' ' '" "${D_NEW} ${D_THIRD} "
expect_out "a missing unit directory pins nothing, and is no error" podman \
  "RT_UNIT_DIR=$(printf %q "${WORK}/absent"); rt_unit_pinned_digests; echo rc=\$?" 'rc=0'
DROP_PAIR="$(printf 'export STUB_IMAGE_LIST=%q; RT_UNIT_DIR=%q; rt_drop_superseded_digest_names' \
  "${IMG} ${REDIS}@${D_NEW} ${REDIS}@${D_OLD}" "${PINS}")"
expect_call "the store is listed with full ids and every name" podman "${DROP_PAIR}" \
  'podman image list --no-trunc --format {{.ID}} {{join .Names " "}}'
expect_call "the superseded name is untagged from its image" podman "${DROP_PAIR}" \
  "podman image untag ${IMG} ${REDIS}@${D_OLD}"
expect_no_call "...and the name a unit pins is not" podman "${DROP_PAIR}" "untag ${IMG} ${REDIS}@${D_NEW}"
expect_no_call "nothing is pulled for it" podman "${DROP_PAIR}" 'pull'
expect_no_call "...and no image is removed" podman "${DROP_PAIR}" 'image rm'
expect_out "the dropped name is reported" podman "${DROP_PAIR} 2>&1" \
  "dropped the superseded name ${REDIS}@${D_OLD} from image dddddddddddd"
expect_out "a store without a pair untags nothing and succeeds" podman \
  "$(printf 'export STUB_IMAGE_LIST=%q; rt_drop_superseded_digest_names; echo "rc=$?"; grep -c untag %q' \
    "${IMG} ${REDIS}@${D_NEW}" "${LOG}")" \
  "$(printf 'rc=0\n0')"
expect_out "a listing that fails fails the step" podman \
  "export STUB_FAIL=image_list; ${DROP_PAIR}; echo rc=\$?" 'rc=1'
expect_out "an untag that fails fails the step" podman \
  "export STUB_FAIL=image_untag; ${DROP_PAIR}; echo rc=\$?" 'rc=1'

say ""
say "== credentials never reach a command line =="
printf 'hunter2\n' >"${WORK}/token"
expect_call "the password is piped, not passed" podman \
  'rt_login ghcr.io someone '"${WORK}"'/token' '--password-stdin'
expect_no_call "the value itself is never in an argv" podman \
  'rt_login ghcr.io someone '"${WORK}"'/token' 'hunter2'
expect_call "the caller's own credential is written by skopeo, which leaves no libpod lock behind" podman \
  'rt_login ghcr.io someone '"${WORK}"'/token' 'skopeo login ghcr.io --username someone --password-stdin'
run_rt podman 'rt_login ghcr.io someone '"${WORK}"'/token' >/dev/null 2>&1
if [[ "$(grep -c '^podman login' "$LOG")" == "1" ]]; then ok "...and podman logs in once, for the service user only"; else
  bad "podman login ran $(grep -c '^podman login' "$LOG") times"
fi

say ""
say "== lib/common.sh: the helpers the four operational scripts share (OPS-SIMP-04) =="
COMMON="${HERE}/lib/common.sh"
CENV="${WORK}/common-env"
mkdir -p "${CENV}/textfile"
printf 'A=1\nBASETOOL_MONITORING_ENABLED = "true"\nKEY=first\nKEY=last\nQ=\x27single\x27\n' >"${CENV}/basetool.env"
common() {
  (
    set +e
    export CONFIG_DIR="${CENV}" TEXTFILE_DIR="${CENV}/textfile"
    # shellcheck disable=SC1090
    . "$COMMON"
    eval "$1"
  )
}
# shellcheck disable=SC2016
got="$(env -u CONFIG_DIR -u ENV_FILE -u ENV_D_DIR -u COMPOSE_DIR bash -c '. "$1"; printf "%s %s %s %s" "$COMPOSE_DIR" "$CONFIG_DIR" "$ENV_FILE" "$ENV_D_DIR"' _ "$COMMON")"
if [[ "$got" == "/opt/basetool /etc/basetool /etc/basetool/basetool.env /etc/basetool/env.d" ]]; then ok "the release tree and the host config are separate roots"; else bad "defaults gave '${got}'"; fi
got="$(BASETOOL_CONFIG_DIR=/x BASETOOL_ENV_FILE=/y/e.env bash -c '. "$1"; printf "%s %s" "$ENV_FILE" "$ENV_D_DIR"' _ "$COMMON")"
if [[ "$got" == "/y/e.env /x/env.d" ]]; then ok "BASETOOL_ENV_FILE and BASETOOL_CONFIG_DIR override independently"; else bad "overrides gave '${got}'"; fi
got="$(common 'read_env BASETOOL_MONITORING_ENABLED')"
if [[ "$got" == "true" ]]; then ok "read_env strips whitespace and quotes"; else bad "read_env gave '${got}'"; fi
got="$(common 'read_env KEY')"
if [[ "$got" == "last" ]]; then ok "the last assignment wins, as for compose"; else bad "read_env gave '${got}'"; fi
got="$(common 'read_env Q')"
if [[ "$got" == "single" ]]; then ok "single quotes are stripped too"; else bad "read_env gave '${got}'"; fi
got="$(common 'read_env MISSING; echo "[$?]"')"
if [[ "$got" == "[0]" ]]; then ok "a missing key is empty, not an error"; else bad "read_env gave '${got}'"; fi
got="$(common 'read_env "A;rm -rf x"; echo "rc=$?"')"
if [[ "$got" == "rc=1" ]]; then ok "a key that is not a variable name is refused before it reaches sed"; else bad "read_env gave '${got}'"; fi
common 'printf "m 1\n" | write_textfile t.prom' >/dev/null
if [[ "$(cat "${CENV}/textfile/t.prom" 2>/dev/null)" == "m 1" ]]; then ok "write_textfile writes stdin to the named file"; else bad "write_textfile wrote nothing"; fi
leftovers="$(find "${CENV}/textfile" -name '.t.prom.*' | wc -l | tr -d ' ')"
if [[ "$leftovers" == 0 ]]; then ok "...through a temporary file that does not survive"; else bad "${leftovers} temp file(s) left"; fi
got="$(common 'printf "x\n" | write_textfile "../evil.prom"; echo "rc=$?"')"
if [[ "$got" == *"rc=1" ]]; then ok "a name that leaves the directory is refused"; else bad "write_textfile accepted ../evil.prom: '${got}'"; fi
got="$(common 'TEXTFILE_DIR=/nonexistent/x/y; printf "x\n" | write_textfile u.prom; echo "rc=$?"')"
if [[ "$got" == *"WARN"*"rc=1" ]]; then ok "an unwritable directory is a WARN and a non-zero return, never a crash"; else bad "write_textfile on an unwritable dir: '${got}'"; fi
got="$(common 'fail "boom"; echo survived' 2>&1)"
if [[ "$got" == *"FATAL: boom"* && "$got" != *survived* ]]; then ok "fail logs FATAL and exits"; else bad "fail gave '${got}'"; fi
for job in deploy backup restore-drill container-cleanup; do
  # shellcheck disable=SC2016
  if grep -q '^\. "\${[A-Z_]*SCRIPT_DIR}/lib/common.sh"' "${HERE}/${job}.sh" \
    && ! grep -qE '^(log|fail|read_env)\(\)' "${HERE}/${job}.sh"; then
    ok "${job}.sh uses lib/common.sh and keeps no copy of its helpers"
  else
    bad "${job}.sh does not source lib/common.sh, or still defines its own log/fail/read_env"
  fi
done

say ""
printf '%d passed, %d failed\n' "$PASSED" "$FAILED"
[[ $FAILED -eq 0 ]]
