# shellcheck shell=bash

RT_BACKEND="${RT_BACKEND:-}"

RT_CLI="${RT_CLI:-}"

RT_SYSTEMCTL="${RT_SYSTEMCTL:-}"

RT_UNIT_DIR="${RT_UNIT_DIR:-}"

RT_LINGER_DIR="${RT_LINGER_DIR:-/var/lib/systemd/linger}"

RT_RUNTIME_BASE="${RT_RUNTIME_BASE:-/run/user}"

RT_RUNTIME_WAIT="${RT_RUNTIME_WAIT:-120}"
RT_STARTUP_WAIT="${RT_STARTUP_WAIT:-600}"
RT_POLL_INTERVAL="${RT_POLL_INTERVAL:-2}"

RT_RUNTIME_WAITED=0
RT_RUNTIME_SEEN=0
RT_PROBE_ERROR=""

RT_HOST_SERVICES="${RT_HOST_SERVICES:-alloy}"

RT_HOST_SYSTEMCTL="${RT_HOST_SYSTEMCTL:-}"

RT_CHANGED_SERVICES="${RT_CHANGED_SERVICES:-}"

# A function called with each service rt_note_changed adds; empty for none.
RT_CHANGED_HOOK=""

RT_FAILED_SERVICES=""

# Seconds from the restart window's stop until the last stack unit started; empty when no window opened.
RT_WINDOW_SECONDS="${RT_WINDOW_SECONDS:-}"

# The edge serves the maintenance page: it starts first and is never stopped inside a restart window.
RT_EDGE_SERVICE="${RT_EDGE_SERVICE:-edge}"

# frontend precedes ingest: it does not require ingest, so members do not wait for ingest's start.
RT_STACK_ORDER="${RT_STACK_ORDER:-edge db-backend db-keycloak redis redis-session redis-shared keycloak backend frontend ingest acme}"

RT_RETIRED_SERVICES="${RT_RETIRED_SERVICES:-}"

RT_RETIRE_FAILED=""

rt_die() {
  if declare -F fail >/dev/null 2>&1; then
    fail "$*"
  fi
  printf 'container-runtime: %s\n' "$*" >&2
  exit 1
}

rt_detect() {
  if [[ -n "${RT_BACKEND}" ]]; then
    case "${RT_BACKEND}" in
      podman)
        RT_CLI="${RT_CLI:-podman}"
        RT_SYSTEMCTL="${RT_SYSTEMCTL:-systemctl --user}"
        ;;
      *) rt_die "RT_BACKEND=${RT_BACKEND} is not podman -- the Docker runtime was retired on 2026-09-22" ;;
    esac
    return 0
  fi

  if command -v podman >/dev/null 2>&1; then
    RT_BACKEND=podman
    local me
    me="$(id -un 2>/dev/null || true)"
    if [[ -n "${me}" && -e "${RT_LINGER_DIR}/${me}" ]] \
      && podman ps --format '{{.Names}}' >/dev/null 2>&1; then
      RT_CLI=podman
      RT_SYSTEMCTL="systemctl --user"
      RT_HOST_SYSTEMCTL="${RT_HOST_SYSTEMCTL:-systemctl}"
      RT_UNIT_DIR="${RT_UNIT_DIR:-${HOME}/.config/containers/systemd}"
      return 0
    fi
    local lingerfile u uid
    for lingerfile in "${RT_LINGER_DIR}"/*; do
      [[ -e "${lingerfile}" ]] || continue
      u="$(basename "${lingerfile}")"
      uid="$(id -u "${u}" 2>/dev/null)" || continue
      if rt_probe_service_user "${u}" "${uid}"; then
        RT_CLI="sudo -n -u ${u} podman"
        RT_SYSTEMCTL="sudo -n -u ${u} XDG_RUNTIME_DIR=${RT_RUNTIME_BASE}/${uid} systemctl --user"
        RT_HOST_SYSTEMCTL="${RT_HOST_SYSTEMCTL:-sudo -n systemctl}"
        RT_UNIT_DIR="${RT_UNIT_DIR:-/etc/containers/systemd/users/${uid}}"
        return 0
      fi
    done
    local why=""
    ((RT_RUNTIME_WAITED > 0)) && why+=", after waiting ${RT_RUNTIME_WAITED}s for the service user's runtime under ${RT_RUNTIME_BASE} to come up"
    if ((RT_RUNTIME_WAITED > 0 && RT_RUNTIME_SEEN == 0)); then
      why+="; it never became visible to this process -- a unit that starts before user@<uid>.service never sees it (the 20-service-user.conf ordering drop-in, ansible/roles/basetool_host/tasks/25-scripts.yml)"
    fi
    [[ -n "${RT_PROBE_ERROR}" ]] && why+="; podman said: ${RT_PROBE_ERROR}"
    rt_die "podman is installed but no lingering user could be found that owns the containers (looked in ${RT_LINGER_DIR}${why})"
  fi

  rt_die "this host has no podman"
}

rt_runtime_visible() {
  local dir="${RT_RUNTIME_BASE}/$1" owner
  [[ -d "${dir}" ]] || return 1
  owner="$(stat -c '%u' "${dir}" 2>/dev/null)" || return 1
  [[ "${owner}" == "$1" ]]
}

rt_probe_service_user() {
  local u="$1" uid="$2" waited=0 err state announced=""
  RT_PROBE_ERROR=""
  while :; do
    if rt_runtime_visible "${uid}"; then
      RT_RUNTIME_SEEN=1
      if err="$(sudo -n -u "${u}" podman ps --format '{{.Names}}' 2>&1 >/dev/null)"; then
        ((waited > 0)) && echo "container-runtime: ${u}'s runtime answered after ${waited}s" >&2
        return 0
      fi
      err="${err%$'\n'}"
      RT_PROBE_ERROR="${err##*$'\n'}"
      state="$(sudo -n -u "${u}" XDG_RUNTIME_DIR="${RT_RUNTIME_BASE}/${uid}" systemctl --user is-system-running 2>/dev/null)" || true
      case "${state}" in
        initializing | starting | "") ;;
        *) return 1 ;;
      esac
    fi
    ((waited >= RT_RUNTIME_WAIT)) && return 1
    if [[ -z "${announced}" ]]; then
      announced=1
      if ((RT_RUNTIME_SEEN)); then
        echo "container-runtime: ${u}'s manager is '${state:-not answering}' and its runtime refuses yet --" \
          "waiting up to ${RT_RUNTIME_WAIT}s for its first container" >&2
      else
        echo "container-runtime: ${u} lingers but its runtime ${RT_RUNTIME_BASE}/${uid} is not up yet --" \
          "waiting up to ${RT_RUNTIME_WAIT}s for its manager to start" >&2
      fi
    fi
    sleep "${RT_POLL_INTERVAL}"
    waited=$((waited + RT_POLL_INTERVAL))
    RT_RUNTIME_WAITED=${waited}
  done
}

rt_wait_for_startup() {
  local waited=0 state
  while :; do
    state="$(${RT_SYSTEMCTL} is-system-running 2>/dev/null)" || true
    case "${state}" in
      running | degraded)
        ((waited > 0)) && echo "container-runtime: the service user's manager is ${state} after ${waited}s" >&2
        return 0
        ;;
      initializing | starting | "") ;;
      *) rt_die "the service user's manager reports '${state}' -- refusing to start a maintenance job now" ;;
    esac
    if ((waited >= RT_STARTUP_WAIT)); then
      rt_die "the service user's manager was still '${state:-not answering}' after ${RT_STARTUP_WAIT}s -- refusing to run against a stack that has not finished starting"
    fi
    ((waited == 0)) && echo "container-runtime: the service user's manager is '${state:-not answering}' -- waiting up to ${RT_STARTUP_WAIT}s for its startup to finish" >&2
    sleep "${RT_POLL_INTERVAL}"
    waited=$((waited + RT_POLL_INTERVAL))
  done
}

rt_resolve_digest() {
  local ref="$1" out
  [[ -n "${RT_BACKEND}" ]] || rt_die "rt_resolve_digest before rt_detect"
  command -v skopeo >/dev/null 2>&1 || rt_die "skopeo is not installed; it is how a tag is resolved without pulling"
  out="$(skopeo inspect --no-tags "docker://${ref}" 2>/dev/null)" || return 1
  printf '%s' "${out}" | sed -n 's/.*"Digest"[[:space:]]*:[[:space:]]*"\(sha256:[a-f0-9]\{64\}\)".*/\1/p' | head -1
}

rt_image_label() {
  local ref="$1" key="$2" out
  command -v skopeo >/dev/null 2>&1 || rt_die "skopeo is not installed; it is how an image label is read without pulling"
  [[ "${key}" =~ ^[A-Za-z0-9._-]+$ ]] || rt_die "rt_image_label: '${key}' is not a label key"
  out="$(skopeo inspect --config "docker://${ref}" 2>/dev/null)" || return 1
  printf '%s' "${out}" | tr -d '\n' \
    | sed -n "s/.*\"${key//./\\.}\"[[:space:]]*:[[:space:]]*\"\\([^\"]*\\)\".*/\\1/p" | head -1
}

rt_image_revision() {
  rt_image_label "$1" org.opencontainers.image.revision
}

rt_login() {
  local registry="$1" user="$2" pwfile="$3"
  ${RT_CLI} login "${registry}" --username "${user}" --password-stdin <"${pwfile}" || return 1

  # The caller's own credential (REGISTRY_AUTH_FILE, read by skopeo and cosign) goes through skopeo:
  # a podman call here would leave a libpod lock in /dev/shm that RemoveIPC= cannot unlink under SELinux.
  skopeo login "${registry}" --username "${user}" --password-stdin <"${pwfile}"
}

rt_service_container_ids() {
  local svc="$1"
  ${RT_CLI} ps -aq --filter "label=PODMAN_SYSTEMD_UNIT=${svc}.service" 2>/dev/null || true
}

rt_container_probe() {
  local cid="$1"
  ${RT_CLI} inspect \
    --format '{{.State.Status}}/{{if .State.Health}}{{.State.Health.Status}}{{else}}no-healthcheck{{end}}' \
    "${cid}" 2>/dev/null || printf 'gone'
}

rt_container_image_id() {
  ${RT_CLI} inspect --format '{{.Image}}' "$1" 2>/dev/null || true
}

rt_image_repo_digests() {
  ${RT_CLI} image inspect --format '{{join .RepoDigests " "}}' "$1" 2>/dev/null || true
}

rt_apply() {
  ${RT_SYSTEMCTL} daemon-reload || return 1
  local svc rc=0
  for svc in "$@"; do
    ${RT_SYSTEMCTL} start "${svc}.service" || rc=1
  done
  return "${rc}"
}

rt_pull() {
  local pair rc=0
  for pair in "$@"; do
    ${RT_CLI} pull --quiet "${pair#*=}" >/dev/null 2>&1 || rc=1
  done
  return "${rc}"
}

rt_unit_requires() {
  local line word
  local -a words=()
  while IFS= read -r line; do
    read -ra words <<<"${line}"
    for word in "${words[@]}"; do
      if [[ "${word}" == *.service ]]; then
        printf '%s\n' "${word%.service}"
      fi
    done
  done < <(sed -n 's/^Requires=//p' "${RT_UNIT_DIR}/$1.container" 2>/dev/null)
}

# Appends to the caller's `seen` and `found` (bash dynamic scope): a unit's Requires= first, then the unit.
rt_stack_visit() {
  local svc="$1" dep
  local -a deps=()
  case "${seen}" in *" ${svc} "*) return 0 ;; esac
  case " ${RT_RETIRED_SERVICES} " in *" ${svc} "*) return 0 ;; esac
  [[ -f "${RT_UNIT_DIR}/${svc}.container" ]] || return 0
  seen="${seen}${svc} "
  mapfile -t deps < <(rt_unit_requires "${svc}")
  for dep in "${deps[@]}"; do
    rt_stack_visit "${dep}"
  done
  found="${found}${found:+ }${svc}"
}

rt_installed_stack_services() {
  local seen=" " found="" svc
  local -a known=()
  read -ra known <<<"${RT_STACK_ORDER}"
  for svc in "${known[@]}"; do
    rt_stack_visit "${svc}"
  done
  printf '%s\n' "${found}"
}

rt_use_installed_stack() {
  RT_STACK_SERVICES="$(rt_installed_stack_services)"
  export RT_STACK_SERVICES
}

# A one-shot unit runs inside the start of the unit that Requires= it, so it is neither started nor
# stopped on its own: a start would run it twice, a stop would take what requires it down.
rt_unit_is_oneshot() {
  grep -qx 'Type=oneshot' "${RT_UNIT_DIR:-}/$1.container" 2>/dev/null
}

# Prints each one-shot unit $1 Requires= whose last run failed, which is why the start of $1 failed.
rt_failed_oneshots() {
  local dep
  while IFS= read -r dep; do
    rt_unit_is_oneshot "${dep}" || continue
    if ${RT_SYSTEMCTL} is-failed --quiet "${dep}.service" 2>/dev/null; then
      printf '%s\n' "${dep}"
    fi
  done < <(rt_unit_requires "$1")
}

rt_note_failed() {
  case " ${RT_FAILED_SERVICES} " in
    *" $1 "*) return 0 ;;
  esac
  RT_FAILED_SERVICES="${RT_FAILED_SERVICES}${RT_FAILED_SERVICES:+ }$1"
}

rt_unit_down() {
  case "$(${RT_SYSTEMCTL} is-active "$1.service" 2>/dev/null)" in
    inactive | failed | unknown) return 0 ;;
  esac
  return 1
}

# A retired unit is stopped while systemd still holds its definition, and its file is removed only
# once it is down, so no container keeps running without the unit that manages it.
rt_retire_services() {
  local svc kept="" rc=0
  for svc in ${RT_RETIRED_SERVICES}; do
    if rt_unit_down "${svc}" || ${RT_SYSTEMCTL} stop "${svc}.service" || rt_unit_down "${svc}"; then
      if rm -f "${RT_UNIT_DIR:?RT_UNIT_DIR is unset}/${svc}.container"; then
        continue
      fi
    fi
    rc=1
    kept="${kept}${kept:+ }${svc}"
  done
  RT_RETIRED_SERVICES="${kept}"
  # shellcheck disable=SC2034
  RT_RETIRE_FAILED="${kept}"
  return "${rc}"
}

rt_edge_redefined() {
  case " ${RT_CHANGED_SERVICES} " in
    *" ${RT_EDGE_SERVICE} "*) return 0 ;;
  esac
  return 1
}

rt_window_services() {
  local svc out=""
  for svc in ${RT_CHANGED_SERVICES}; do
    [[ "${svc}" == "${RT_EDGE_SERVICE}" ]] && continue
    rt_unit_is_oneshot "${svc}" && continue
    out="${out}${out:+ }${svc}"
  done
  printf '%s\n' "${out}"
}

# Stops and removes the retired units and makes systemd read the installed ones; starts nothing.
rt_load_definitions() {
  rt_retire_services || return 1
  ${RT_SYSTEMCTL} daemon-reload
}

# A re-defined edge is restarted alone before the window opens, so the maintenance page answers while
# it is open; an edge that does not come back fails the apply before anything else is stopped.
rt_apply_stack() {
  RT_FAILED_SERVICES=""
  RT_WINDOW_SECONDS=""
  rt_load_definitions || return 1
  local svc rc=0
  if [[ $# -eq 0 ]]; then
    local -a svcs=()
    read -ra svcs <<<"${RT_STACK_SERVICES:?RT_STACK_SERVICES is unset and no services were named}"
    set -- "${svcs[@]}"
  fi
  local -a redefined=()
  for svc in "$@"; do
    case " ${RT_CHANGED_SERVICES} " in
      *" ${svc} "*) ;;
      *) continue ;;
    esac
    rt_unit_is_oneshot "${svc}" && continue
    if [[ "${svc}" != "${RT_EDGE_SERVICE}" ]]; then
      redefined+=("${svc}.service")
    elif ! ${RT_SYSTEMCTL} restart "${svc}.service"; then
      RT_FAILED_SERVICES="${svc}"
      return 1
    fi
  done
  local window_start=""
  if ((${#redefined[@]} > 0)); then
    window_start="$(date +%s)"
    ${RT_SYSTEMCTL} stop "${redefined[@]}" || rc=1
  fi
  rt_await_stack "$@" || rc=1
  if [[ -n "${window_start}" ]]; then
    RT_WINDOW_SECONDS=$(($(date +%s) - window_start))
  fi
  return "${rc}"
}

rt_heal_stack() {
  local svc rc=0
  for svc in "$@"; do
    rt_note_changed "${svc}"
  done
  rt_apply_stack || rc=1
  for svc in "$@"; do
    rt_forget_changed "${svc}"
  done
  return "${rc}"
}

rt_recreate() {
  ${RT_SYSTEMCTL} daemon-reload || return 1
  ${RT_SYSTEMCTL} restart "$1.service"
}

rt_await_stack() {
  local svc dep rc=0
  RT_FAILED_SERVICES=""
  if [[ $# -eq 0 ]]; then
    local -a svcs=()
    read -ra svcs <<<"${RT_STACK_SERVICES:?RT_STACK_SERVICES is unset and no services were named}"
    set -- "${svcs[@]}"
  fi
  for svc in "$@"; do
    rt_unit_is_oneshot "${svc}" && continue
    if ! ${RT_SYSTEMCTL} start "${svc}.service"; then
      rc=1
      while IFS= read -r dep; do
        rt_note_failed "${dep}"
      done < <(rt_failed_oneshots "${svc}")
      rt_note_failed "${svc}"
    fi
  done
  return "${rc}"
}

rt_exec() {
  local c="$1"
  shift
  ${RT_CLI} exec "${c}" "$@"
}

rt_extract_from_image() {
  local ref="$1" src="$2" dst="$3" cmd="${4:-}" cid rc=0
  if [[ -n "${cmd}" ]]; then
    cid="$(${RT_CLI} create "${ref}" "${cmd}" 2>/dev/null)" || return 1
  else
    cid="$(${RT_CLI} create "${ref}" 2>/dev/null)" || return 1
  fi
  if [[ "${dst}" == */ || -d "${dst}" ]]; then
    ${RT_CLI} cp "${cid}:${src}" - 2>/dev/null | tar -xf - -C "${dst%/}" || rc=1
  else
    ${RT_CLI} cp "${cid}:${src}" - 2>/dev/null | tar -xOf - >"${dst}" || rc=1
  fi
  ${RT_CLI} rm -f "${cid}" >/dev/null 2>&1 || true
  return "${rc}"
}

rt_pin_path() {
  printf '%s/%s.container.d/10-digest-pin.conf' "${RT_UNIT_DIR:?RT_UNIT_DIR is unset}" "$1"
}

rt_pin_write() {
  local svc="$1" ref="$2" path body
  path="$(rt_pin_path "${svc}")"
  mkdir -p "$(dirname "${path}")"
  body="$(printf '# Written by deploy.sh. The digest this release pinned; do not edit.\n[Container]\nImage=%s\n' "${ref}")"
  if [[ ! -f "${path}" ]] || [[ "$(cat "${path}")" != "${body}" ]]; then
    printf '%s\n' "${body}" >"${path}"
    rt_note_changed "${svc}"
  fi
}

rt_note_changed() {
  local svc="$1"
  case " ${RT_CHANGED_SERVICES} " in
    *" ${svc} "*) return 0 ;;
  esac
  RT_CHANGED_SERVICES="${RT_CHANGED_SERVICES}${RT_CHANGED_SERVICES:+ }${svc}"
  [[ -z "${RT_CHANGED_HOOK}" ]] || "${RT_CHANGED_HOOK}" "${svc}"
}

rt_forget_changed() {
  local svc="$1" out="" s
  for s in ${RT_CHANGED_SERVICES}; do
    [[ "${s}" == "${svc}" ]] && continue
    out="${out}${out:+ }${s}"
  done
  RT_CHANGED_SERVICES="${out}"
}

rt_pin_clear() {
  rm -f "$(rt_pin_path "$1")"
}

rt_pin_record_pairs() {
  awk '
    /^  [a-z][a-z0-9-]*:[[:space:]]*$/ { svc = $1; sub(/:$/, "", svc); next }
    /^    image:[[:space:]]/          { if (svc != "") print svc "=" $2 }
  ' "$1" 2>/dev/null
}

# A service the pin record $1 names and the pairs after it do not runs its unit's own Image= again.
rt_pin_clear_unlisted() {
  local record="$1" pair svc keep=" "
  shift
  for pair in "$@"; do keep+="${pair%%=*} "; done
  while IFS= read -r pair; do
    svc="${pair%%=*}"
    [[ -n "${svc}" && "${keep}" != *" ${svc} "* && -f "$(rt_pin_path "${svc}")" ]] || continue
    rt_pin_clear "${svc}"
    rt_note_changed "${svc}"
  done < <(rt_pin_record_pairs "${record}")
}

rt_pin_apply() {
  local pair svc ref
  [[ ! -f "${RT_PIN_FILE:?RT_PIN_FILE is unset}" ]] || rt_pin_clear_unlisted "${RT_PIN_FILE}" "$@"
  {
    printf '# Auto-generated by scripts/deploy.sh. Do not edit by hand -- it is rewritten\n'
    printf '# on every deploy. Pinning to the exact image digests makes a subsequent\n'
    printf '# tag flip in the registry a no-op until the next deploy.sh run.\n'
    printf 'services:\n'
    for pair in "$@"; do
      printf '  %s:\n    image: %s\n' "${pair%%=*}" "${pair#*=}"
    done
  } >"${RT_PIN_FILE:?RT_PIN_FILE is unset}"

  for pair in "$@"; do
    svc="${pair%%=*}"
    ref="${pair#*=}"
    rt_pin_write "${svc}" "${ref}"
  done
}

rt_pin_save() {
  [[ -f "${RT_PIN_FILE:?RT_PIN_FILE is unset}" ]] || return 0
  cp "${RT_PIN_FILE}" "${RT_PIN_FILE_PREVIOUS:?RT_PIN_FILE_PREVIOUS is unset}"
}

rt_pin_rollback() {
  [[ -f "${RT_PIN_FILE_PREVIOUS:?RT_PIN_FILE_PREVIOUS is unset}" ]] || return 1
  local pair
  local -a previous=()
  mapfile -t previous < <(rt_pin_record_pairs "${RT_PIN_FILE_PREVIOUS}")
  [[ ! -f "${RT_PIN_FILE:?RT_PIN_FILE is unset}" ]] || rt_pin_clear_unlisted "${RT_PIN_FILE}" "${previous[@]}"
  cp "${RT_PIN_FILE_PREVIOUS}" "${RT_PIN_FILE}"

  while IFS= read -r pair; do
    [[ -n "${pair}" ]] || continue
    rt_pin_write "${pair%%=*}" "${pair#*=}"
  done < <(rt_pin_record_pairs "${RT_PIN_FILE}")
}

rt_monitoring_services() {
  if [[ -n "${RT_MONITORING_SERVICES:-}" ]]; then
    local -a listed=()
    read -ra listed <<<"${RT_MONITORING_SERVICES}"
    printf '%s\n' "${listed[@]}"
    return 0
  fi
  local f name
  for f in "${RT_UNIT_DIR:-}"/*.container; do
    [[ -f "${f}" ]] || continue
    name="$(basename "${f}" .container)"
    case " ${RT_STACK_SERVICES:-} ${RT_RETIRED_SERVICES} " in
      *" ${name} "*) continue ;;
    esac
    rt_unit_is_oneshot "${name}" && continue
    printf '%s\n' "${name}"
  done
}

rt_monitoring_configured() {
  [[ -n "$(rt_monitoring_services)" ]]
}

rt_monitoring_up() {
  ${RT_SYSTEMCTL} daemon-reload || return 1
  local svc rc=0
  if [[ $# -eq 0 ]]; then
    local -a msvcs=()
    mapfile -t msvcs < <(rt_monitoring_services)
    set -- "${msvcs[@]}"
  fi
  for svc in "$@"; do
    case " ${RT_CHANGED_SERVICES} " in
      *" ${svc} "*)
        if ${RT_SYSTEMCTL} restart "${svc}.service"; then
          rt_forget_changed "${svc}"
        else
          rc=1
        fi
        ;;
      *) ${RT_SYSTEMCTL} start "${svc}.service" || rc=1 ;;
    esac
  done
  return "${rc}"
}

rt_monitoring_is_running() {
  local svc
  while IFS= read -r svc; do
    [[ -n "${svc}" ]] || continue
    rt_is_running "${svc}" && return 0
  done < <(rt_monitoring_services)
  return 1
}

rt_monitoring_recreate() {
  case " ${RT_HOST_SERVICES} " in
    *" $1 "*) ${RT_HOST_SYSTEMCTL:-systemctl} restart "$1.service" ;;
    *) ${RT_SYSTEMCTL} restart "$1.service" ;;
  esac
}

rt_read_mount() {
  local src="$1" image="$2"
  shift 2
  ${RT_CLI} run --rm --log-driver=none -v "${src}:/src:ro" "${image}" "$@"
}

rt_volume_exists() {
  ${RT_CLI} volume inspect "$1" >/dev/null 2>&1
}

rt_unit_image() {
  local svc="$1" fallback="${2:-}" dir file ref
  for dir in "${RT_UNIT_DIR:-}" "${fallback}"; do
    [[ -n "${dir}" ]] || continue
    file="${dir}/${svc}.container"
    [[ -r "${file}" ]] || continue
    ref="$(sed -n 's/^Image=\([^[:space:]]\{1,\}\)[[:space:]]*$/\1/p' "${file}" | tail -n 1)"
    if rt_is_digest_pinned "${ref}"; then
      printf '%s\n' "${ref}"
      return 0
    fi
  done
  return 1
}

rt_is_digest_pinned() {
  [[ "${1:-}" =~ @sha256:[0-9a-f]{64}$ ]]
}

export RT_PINNED_IMAGE=""

rt_require_pinned_image() {
  local label="$1" override="$2" svc="$3" fallback="${4:-}" ref
  RT_PINNED_IMAGE=""
  if [[ -n "${override}" ]]; then
    rt_is_digest_pinned "${override}" \
      || rt_die "${label}: the image override '${override}' is not digest-pinned (@sha256:<64 hex>) -- refusing to mount secrets into an unpinned image"
    RT_PINNED_IMAGE="${override}"
    return 0
  fi
  ref="$(rt_unit_image "${svc}" "${fallback}")" \
    || rt_die "${label}: no digest-pinned Image= readable in ${svc}.container -- refusing to run with an unpinned image"
  RT_PINNED_IMAGE="${ref}"
}

# Prometheus serves only mutual TLS 1.3 (REQ-SEC-093): the host's curl asks it from the rootless
# network namespace with Prometheus's own leaf, and reads the basic-auth password itself.
rt_prometheus_snapshot() {
  local tls_dir="$1" password_file="$2" addr
  addr="$(${RT_CLI} inspect prometheus --format '{{range .NetworkSettings.Networks}}{{.IPAddress}}{{"\n"}}{{end}}' \
    | awk 'NF { print; exit }')"
  [[ "${addr}" =~ ^[0-9]+(\.[0-9]+){3}$ ]] || return 1
  ${RT_CLI} unshare --rootless-netns /usr/bin/curl -q -fsS --max-time 300 --tlsv1.3 \
    --cacert "${tls_dir}/ca.crt" --cert "${tls_dir}/prometheus.crt" --key "${tls_dir}/prometheus.key" \
    --resolve "prometheus:9090:${addr}" \
    --variable "web_password@${password_file}" --expand-user 'grafana:{{web_password:trim}}' \
    --data '' https://prometheus:9090/api/v1/admin/tsdb/snapshot
}

rt_prometheus_snapshot_remove() {
  local name="$1"
  [[ "${name}" =~ ^[0-9A-Za-z-]+$ ]] || return 1
  rt_exec prometheus rm -rf "/prometheus/snapshots/${name}"
}

rt_rm_force() {
  ${RT_CLI} rm -f -v "$1" >/dev/null 2>&1 || true
}

rt_run_detached() {
  local name="$1" image="$2"
  shift 2
  ${RT_CLI} run -d --name "${name}" "$@" "${image}" >/dev/null
}

rt_cp_to() {
  local src="$1" ctr="$2" dst="$3" want got
  # shellcheck disable=SC2016
  ${RT_CLI} exec -i "${ctr}" sh -c 'cat > "$1"' sh "${dst}" <"${src}" || return 1
  want="$(wc -c <"${src}" | tr -d '[:space:]')"
  got="$(${RT_CLI} exec "${ctr}" stat -c %s "${dst}" 2>/dev/null | tr -d '[:space:]')"
  if [[ "${want}" != "${got}" ]]; then
    echo "rt_cp_to: ${dst} is ${got:-0} bytes in ${ctr}, expected ${want}" >&2
    return 1
  fi
}

rt_service_stop() {
  local svc rc=0
  for svc in "$@"; do ${RT_SYSTEMCTL} stop "${svc}.service" || rc=1; done
  return "${rc}"
}

rt_service_start() {
  local svc rc=0
  for svc in "$@"; do ${RT_SYSTEMCTL} start "${svc}.service" || rc=1; done
  return "${rc}"
}

rt_prune_images() {
  ${RT_CLI} image prune --force --filter "until=$1" >/dev/null 2>&1 || true
}

rt_unit_pinned_digests() {
  local dir="${RT_UNIT_DIR:-}" file
  [[ -d "${dir}" ]] || return 0
  for file in "${dir}"/*.container "${dir}"/*.container.d/*.conf; do
    if [[ -f "${file}" ]]; then
      sed -n 's/^Image=[^[:space:]]*@\(sha256:[0-9a-f]\{64\}\)[[:space:]]*$/\1/p' "${file}"
    fi
  done
}

# Reads "<image id> <name>..." lines and prints "<image id> <name>" for every digest name beyond one
# per repository (REQ-OPS-064). Kept is the name whose digest $1 lists, else the first one listed.
rt_superseded_digest_names() {
  local pinned=" ${1//$'\n'/ } " id rest name repo
  local -a names=()
  local -A seen=() kept=()
  while read -r id rest; do
    [[ -n "${id}" && -z "${seen[${id}]:-}" ]] || continue
    seen[${id}]=1
    read -ra names <<<"${rest}"
    kept=()
    for name in "${names[@]}"; do
      [[ "${name}" == *@sha256:* ]] || continue
      repo="${name%@sha256:*}"
      if [[ -z "${kept[${repo}]:-}" ]] \
        || [[ "${pinned}" != *" ${kept[${repo}]##*@} "* && "${pinned}" == *" ${name##*@} "* ]]; then
        kept[${repo}]="${name}"
      fi
    done
    for name in "${names[@]}"; do
      [[ "${name}" == *@sha256:* && "${name}" != "${kept[${name%@sha256:*}]}" ]] || continue
      printf '%s %s\n' "${id}" "${name}"
    done
  done
}

# A pin moved to a new index digest of an image already in the store adds a name to that image
# instead of a new image; the old name stays until it is untagged.
rt_drop_superseded_digest_names() {
  local listing pinned id name short rc=0
  listing="$(${RT_CLI} image list --no-trunc --format '{{.ID}} {{join .Names " "}}')" || return 1
  pinned="$(rt_unit_pinned_digests)"
  while read -r id name; do
    if ${RT_CLI} image untag "${id}" "${name}"; then
      short="${id#sha256:}"
      echo "container-runtime: dropped the superseded name ${name} from image ${short:0:12}" >&2
    else
      rc=1
    fi
  done < <(rt_superseded_digest_names "${pinned}" <<<"${listing}")
  return "${rc}"
}

rt_prune_networks() {
  ${RT_CLI} network prune -f >/dev/null 2>&1 || true
}

rt_prune() {
  rt_prune_images 720h
  rt_prune_networks
}

rt_is_running() {
  ${RT_CLI} ps --format '{{.Names}}' 2>/dev/null | grep -qx -- "$1"
}
