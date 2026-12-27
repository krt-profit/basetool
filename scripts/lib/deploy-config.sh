# shellcheck shell=bash

mirror_dir() {
  local src="$1" dst="$2" rc=0
  DEPLOY_STEP="mirror ${dst}"
  if command -v rsync >/dev/null 2>&1; then
    rsync -rlpt --delete "${src}/" "${dst}/" || rc=$?
  else
    { rm -rf "${dst}" && install -d "${dst%/*}" && cp -R "${src}" "${dst}"; } || rc=$?
  fi
  if ((rc != 0)); then
    log "mirror of ${src} onto ${dst} failed (exit ${rc}) — the tool's own error is above"
    return "${rc}"
  fi
  return 0
}

extract_config_bundle() {
  local ref="$1" dest="$2"
  rm -rf "${dest}"
  install -d -m 0755 "${dest}"
  rt_extract_from_image "${ref}" "/config/." "${dest}/" /bundle \
    || fail "cannot extract /config from config image ${ref}"
}

assert_no_secrets() {
  local dir="$1"
  if find "${dir}" \( \
    -iname '.env' -o -iname '*.p12' -o -iname '*.jks' \
    -o -iname '*.pem' -o -iname '*.key' -o -iname 'realm-export.json' \
    \) -print -quit 2>/dev/null | grep -q .; then
    local hit
    hit="$(find "${dir}" \( \
      -iname '.env' -o -iname '*.p12' -o -iname '*.jks' \
      -o -iname '*.pem' -o -iname '*.key' -o -iname 'realm-export.json' \
      \) -print -quit 2>/dev/null)"
    fail "SECURITY: promoted config bundle contains a forbidden secret-shaped file '${hit}' — aborting before apply"
  fi
  if [[ -d "${dir}/keycloak/providers" ]]; then
    fail "SECURITY: promoted config bundle contains keycloak/providers — aborting before apply"
  fi
}

infra_image_pins() {
  local tree="$1"
  {
    [[ -d "${tree}/quadlet/systemd" ]] \
      && grep -Eho '^Image=((docker\.io/)?(library/)?postgres:[^[:space:]]+|quay\.io/keycloak/keycloak:[^[:space:]]+)' \
        "${tree}"/quadlet/systemd/*.container 2>/dev/null
  } | sed -E 's/^Image=//; s#^docker\.io/(library/)?##; s/@sha256:[0-9a-f]+$//' | sort -u || true
}

KEYCLOAK_LINE_LABEL="de.greluc.krt.profit.basetool.keycloak.line"

# Refuses a keycloak unit file $1 that runs this project's Keycloak image when the target has no
# resolved digest for it: the unit's own tag would be pulled unverified (REQ-OPS-070). One failed
# lookup is no missing image, so the target is waited out first; --install-only and --reapply are
# refused at once.
assert_keycloak_image_resolved() {
  local ref problem waited
  [[ -z "${KEYCLOAK_DIGEST}" && -f "$1" ]] || return 0
  ref="$(sed -n 's/^Image=\([^[:space:]]\{1,\}\)[[:space:]]*$/\1/p' "$1" | tail -n 1)"
  [[ "${ref}" == "${KEYCLOAK_IMAGE}:"* || "${ref}" == "${KEYCLOAK_IMAGE}@"* ]] || return 0
  problem="the keycloak unit runs ${KEYCLOAK_IMAGE}, but ${KEYCLOAK_IMAGE}:${TARGET_TAG} is not resolvable"
  if [[ "${INSTALL_ONLY}" != "true" && "${REAPPLY_REQUESTED}" != "true" ]]; then
    waited="$(target_waited_seconds "${KEYCLOAK_UNRESOLVED_FILE}")" \
      || refuse_unrecorded_wait "${KEYCLOAK_UNRESOLVED_FILE}"
    if ((waited < MIXED_RELEASE_GRACE)); then
      log "${problem} — waiting for it (${waited}s/${MIXED_RELEASE_GRACE}s), nothing applied, the next tick looks it up again"
      rm -f "${KEYCLOAK_SPI_STAGE_JAR}"
      exit 0
    fi
  fi
  refuse "PRE-FLIGHT: ${problem} — refusing to start an image whose signature was not verified; nothing was changed"
}

# Prints "<bound line> <target line>" when the Keycloak image pinned on this host and the target
# carry different Keycloak lines, or a line label is unreadable ("unknown"); prints nothing when no
# image of this project is pinned or the target is the pinned image (REQ-OPS-006).
keycloak_line_change() {
  local bound old new pin
  pin="$(rt_pin_path keycloak)"
  [[ -n "${KEYCLOAK_DIGEST}" && -f "${pin}" ]] || return 0
  bound="$(sed -n 's/^Image=//p' "${pin}" | tail -n 1)"
  [[ "${bound}" == "${KEYCLOAK_IMAGE}@sha256:"* && "${bound}" != "${KEYCLOAK_IMAGE}@${KEYCLOAK_DIGEST}" ]] || return 0
  old="$(rt_image_label "${bound}" "${KEYCLOAK_LINE_LABEL}")" || old=""
  new="$(rt_image_label "${KEYCLOAK_IMAGE}@${KEYCLOAK_DIGEST}" "${KEYCLOAK_LINE_LABEL}")" || new=""
  if [[ -z "${old}" || -z "${new}" || "${old}" != "${new}" ]]; then
    printf '%s %s\n' "${old:-unknown}" "${new:-unknown}"
  fi
}

snapshot_config_tree() {
  local dst="$1"
  rm -rf "${dst}"
  install -d -m 0755 "${dst}"
  [[ -f "${COMPOSE_DIR}/docker-compose.yml" ]] \
    && cp -a "${COMPOSE_DIR}/docker-compose.yml" "${dst}/docker-compose.yml"
  local sub
  for sub in maintenance edge acme postgres; do
    if [[ -d "${COMPOSE_DIR}/docker/${sub}" ]]; then
      install -d "${dst}/docker"
      cp -a "${COMPOSE_DIR}/docker/${sub}" "${dst}/docker/${sub}"
    fi
  done
  [[ -d "${COMPOSE_DIR}/keycloak-theme" ]] \
    && cp -a "${COMPOSE_DIR}/keycloak-theme" "${dst}/keycloak-theme"
  [[ -f "${COMPOSE_DIR}/docker-compose.monitoring.yml" ]] \
    && cp -a "${COMPOSE_DIR}/docker-compose.monitoring.yml" "${dst}/docker-compose.monitoring.yml"
  [[ -d "${COMPOSE_DIR}/monitoring" ]] \
    && cp -a "${COMPOSE_DIR}/monitoring" "${dst}/monitoring"
  [[ -d "${COMPOSE_DIR}/quadlet" ]] \
    && cp -a "${COMPOSE_DIR}/quadlet" "${dst}/quadlet"
  [[ -f "${COMPOSE_DIR}/${HOST_SCRIPTS_MANIFEST_NAME}" ]] \
    && cp -a "${COMPOSE_DIR}/${HOST_SCRIPTS_MANIFEST_NAME}" "${dst}/${HOST_SCRIPTS_MANIFEST_NAME}"
  return 0
}

apply_config_tree() {
  local src="$1" dst="$2"
  if [[ -f "${src}/docker-compose.yml" ]]; then
    install -m 0644 "${src}/docker-compose.yml" "${dst}/.docker-compose.yml.tmp"
    mv -f "${dst}/.docker-compose.yml.tmp" "${dst}/docker-compose.yml"
  fi
  if [[ -f "${src}/docker-compose.monitoring.yml" ]]; then
    install -m 0644 "${src}/docker-compose.monitoring.yml" "${dst}/.docker-compose.monitoring.yml.tmp"
    mv -f "${dst}/.docker-compose.monitoring.yml.tmp" "${dst}/docker-compose.monitoring.yml"
  fi
  if [[ -d "${src}/monitoring" ]]; then
    install -d "${dst}/monitoring"
    mirror_dir "${src}/monitoring" "${dst}/monitoring"
  fi
  if [[ -d "${src}/docker/maintenance" ]]; then
    install -d "${dst}/docker"
    mirror_dir "${src}/docker/maintenance" "${dst}/docker/maintenance"
  fi
  if [[ -d "${src}/docker/edge" ]]; then
    install -d "${dst}/docker"
    mirror_dir "${src}/docker/edge" "${dst}/docker/edge"
  fi
  if [[ -d "${src}/docker/acme" ]]; then
    install -d "${dst}/docker"
    note_mounted_tree_change "${src}" "${dst}" docker/acme acme
    mirror_dir "${src}/docker/acme" "${dst}/docker/acme"
  fi
  if [[ -d "${src}/docker/redis" ]]; then
    install -d "${dst}/docker"
    note_mounted_tree_change "${src}" "${dst}" docker/redis redis-session redis-shared
    mirror_dir "${src}/docker/redis" "${dst}/docker/redis"
  fi
  if [[ -d "${src}/docker/keycloak" ]]; then
    install -d "${dst}/docker"
    note_mounted_tree_change "${src}" "${dst}" docker/keycloak keycloak
    mirror_dir "${src}/docker/keycloak" "${dst}/docker/keycloak"
  fi
  # The init scripts run only on an empty data directory, so a changed tree restarts no database.
  if [[ -d "${src}/docker/postgres" ]]; then
    install -d "${dst}/docker"
    mirror_dir "${src}/docker/postgres" "${dst}/docker/postgres"
  fi
  if [[ -d "${src}/keycloak-theme" ]]; then
    mirror_dir "${src}/keycloak-theme" "${dst}/keycloak-theme"
  fi
  if [[ -d "${src}/quadlet" ]]; then
    mirror_dir "${src}/quadlet" "${dst}/quadlet"
  fi
  if [[ -f "${src}/${HOST_SCRIPTS_MANIFEST_NAME}" ]]; then
    install -m 0644 "${src}/${HOST_SCRIPTS_MANIFEST_NAME}" "${dst}/.${HOST_SCRIPTS_MANIFEST_NAME}.tmp"
    mv -f "${dst}/.${HOST_SCRIPTS_MANIFEST_NAME}.tmp" "${dst}/${HOST_SCRIPTS_MANIFEST_NAME}"
  else
    rm -f "${dst}/${HOST_SCRIPTS_MANIFEST_NAME}"
  fi
}

env_d_digests() {
  local f sum
  for f in "${ENV_D_DIR}"/*.env; do
    [[ -f "${f}" ]] || continue
    sum="$(sha256sum <"${f}")"
    printf '%s %s\n' "$(basename "${f}" .env)" "${sum%% *}"
  done
}

# A unit reads its EnvironmentFile only when its container is created, so a changed
# <service>.env re-defines that unit exactly like a changed .container file does.
note_env_d_changes() {
  local before="$1" units="$2" line svc
  while IFS= read -r line; do
    [[ -n "${line}" ]] || continue
    grep -qxF -- "${line}" <<<"${before}" && continue
    svc="${line%% *}"
    [[ -f "${units}/${svc}.container" ]] || continue
    log "env.d: ${svc}.env differs from the one it replaced → ${svc} is re-defined and restarts with this apply"
    rt_note_changed "${svc}"
  done <<<"$(env_d_digests)"
}

# A process reads the files of its mounted tree (acme's loop, Redis's entrypoint, Keycloak's
# quarkus.properties) once, when its container starts, so a changed tree re-defines each unit that
# mounts it exactly like a changed unit file does.
note_mounted_tree_change() {
  local src="$1" dst="$2" tree="$3" svc
  shift 3
  diff -rq "${src}/${tree}" "${dst}/${tree}" >/dev/null 2>&1 && return 0
  for svc in "$@"; do
    [[ -f "${src}/quadlet/systemd/${svc}.container" ]] || continue
    log "${tree} differs from the one it replaces → ${svc} is re-defined and restarts with this apply"
    rt_note_changed "${svc}"
  done
}

install_quadlet_units() {
  local src="${1}/quadlet" installed=0 removed=0

  if [[ ! -d "${src}/systemd" ]]; then
    log "config bundle carries no quadlet/systemd — units left as they are (pre-2026-09-18 bundle)"
    return 0
  fi

  local unit_dir="${RT_UNIT_DIR:?RT_UNIT_DIR is unset}"
  install -d "${unit_dir}"

  DEPLOY_STEP="render ${ENV_D_DIR}"
  if [[ -d "${src}/env.d" ]]; then
    if [[ -x "${ENV_RENDERER}" ]]; then
      local env_before
      env_before="$(env_d_digests)"
      if ! "${ENV_RENDERER}" --env "${ENV_FILE}" --templates "${src}/env.d" --out "${ENV_D_DIR}" >/dev/null; then
        fail "rendering ${ENV_D_DIR} from the bundle's templates failed — a unit whose EnvironmentFile is missing does not start"
      fi
      log "rendered env.d from the bundle's templates"
      note_env_d_changes "${env_before}" "${src}/systemd"
    else
      fail "the bundle carries env.d templates but ${ENV_RENDERER} is not on this host (ansible role: 25-scripts.yml)"
    fi
  fi

  DEPLOY_STEP="install quadlet units into ${unit_dir}"
  local f base
  for f in "${src}"/systemd/*; do
    [[ -f "${f}" ]] || continue
    base="$(basename "${f}")"
    if [[ ! -f "${unit_dir}/${base}" ]] || ! cmp -s "${f}" "${unit_dir}/${base}"; then
      install -m 0644 "${f}" "${unit_dir}/${base}"
      installed=$((installed + 1))
      [[ "${base}" == *.container ]] && rt_note_changed "${base%.container}"
    fi
  done

  local existing name
  for existing in "${unit_dir}"/*.network "${unit_dir}"/*.volume; do
    [[ -f "${existing}" ]] || continue
    name="$(basename "${existing}")"
    [[ -f "${src}/systemd/${name}" ]] && continue
    rm -f "${existing}"
    removed=$((removed + 1))
  done

  RT_RETIRED_SERVICES="$(retired_container_services "$1")"
  local -a retired=()
  read -ra retired <<<"${RT_RETIRED_SERVICES}"
  removed=$((removed + ${#retired[@]}))
  log "quadlet units: ${installed} installed/updated, ${removed} retired (${unit_dir})"
  if ((${#retired[@]} > 0)); then
    log "quadlet units: [${RT_RETIRED_SERVICES}] are retired in the restart window — each is stopped there, and its unit file removed once it is down"
  fi
  return 0
}

retired_container_services() {
  local units="$1/quadlet/systemd" f name out=""
  if [[ -d "${units}" ]]; then
    for f in "${RT_UNIT_DIR:?RT_UNIT_DIR is unset}"/*.container; do
      [[ -f "${f}" ]] || continue
      name="$(basename "${f}")"
      [[ -f "${units}/${name}" ]] || out="${out}${out:+ }${name%.container}"
    done
  fi
  printf '%s\n' "${out}"
}

assert_unit_mount_sources_exist() {
  local units="$1/quadlet/systemd" unit name src
  local -a missing=()
  [[ -d "${units}" ]] || return 0
  DEPLOY_STEP="pre-flight: the host paths the new units mount exist"
  for unit in "${units}"/*.container; do
    [[ -f "${unit}" ]] || continue
    name="$(basename "${unit}")"
    cmp -s "${unit}" "${RT_UNIT_DIR}/${name}" && continue
    # Only an absolute source is a host path (a named volume is not); the release tree under
    # COMPOSE_DIR is delivered by this apply itself.
    while IFS= read -r src; do
      [[ "${src}" == "${COMPOSE_DIR}"/* || -e "${src}" ]] && continue
      log "PRE-FLIGHT: ${name%.container} mounts ${src} (Volume=), which does not exist on this host"
      missing+=("${src} (${name%.container})")
    done < <(sed -n -E 's#^Volume=(/[^:]+):.*#\1#p' "${unit}")
  done
  ((${#missing[@]} == 0)) && return 0
  refuse "PRE-FLIGHT: required mount source missing: $(printf '%s, ' "${missing[@]}" | sed 's/, $//') — podman does not create a bind-mount source, so the unit would not start; nothing was changed. Create it on the host, then: $(repeat_command)"
}

assert_config_tree_writable() {
  local src="$1" me sub d parent bad count
  me="$(id -u)"
  # shellcheck disable=SC2034
  DEPLOY_STEP="pre-flight: the config tree is writable"
  for d in "${COMPOSE_DIR}" "${RT_UNIT_DIR}"; do
    [[ -w "${d}" ]] \
      || refuse "PRE-FLIGHT: ${d} is not writable by $(id -un) — nothing was changed; fix the owner (docs/deployment.md → Troubleshooting, 'deploy stuck on a config apply')"
  done
  if [[ -e "${ENV_D_DIR}" ]]; then
    [[ -w "${ENV_D_DIR}" ]] \
      || refuse "PRE-FLIGHT: ${ENV_D_DIR} is not writable by $(id -un) — nothing was changed; the role's --tags directories restores deploy:basetool 2750"
  elif [[ -d "${src}/env.d" && ! -w "${ENV_D_DIR%/*}" ]]; then
    refuse "PRE-FLIGHT: ${ENV_D_DIR} does not exist and ${ENV_D_DIR%/*} is not writable by $(id -un), so it cannot be created — nothing was changed; the role's --tags directories creates it"
  fi
  for sub in monitoring docker/maintenance docker/edge docker/acme docker/redis docker/keycloak docker/postgres keycloak-theme quadlet; do
    [[ -d "${src}/${sub}" ]] || continue
    d="${COMPOSE_DIR}/${sub}"
    if [[ -e "${d}" ]]; then
      bad="$(find "${d}" -type d \( ! -user "${me}" -o ! -writable \) -print 2>/dev/null || true)"
      if [[ -n "${bad}" ]]; then
        count="$(printf '%s\n' "${bad}" | wc -l | tr -d '[:space:]')"
        refuse "PRE-FLIGHT: $(printf '%s\n' "${bad}" | head -n 1) is not owned or not writable by $(id -un) (${count} such directories under ${d}) — nothing was changed; fix with 'chown -R $(id -un):$(id -un) ${d}' or the role's --tags directories (docs/deployment.md → Troubleshooting)"
      fi
    else
      parent="${d%/*}"
      while [[ ! -e "${parent}" && "${parent}" == "${COMPOSE_DIR}"/* ]]; do
        parent="${parent%/*}"
      done
      [[ -w "${parent}" ]] \
        || refuse "PRE-FLIGHT: ${parent} is not writable by $(id -un), so ${d} cannot be created — nothing was changed"
    fi
  done
  return 0
}

restore_previous_config_tree() {
  local rc=0 errexit_was_on=false
  if [[ ! -d "${CONFIG_PREVIOUS_DIR}/quadlet/systemd" ]]; then
    log "no previous definition in ${CONFIG_PREVIOUS_DIR} (the first bundle on this host) — nothing to restore to"
    return 2
  fi
  log "restoring previous host config from ${CONFIG_PREVIOUS_DIR}"
  [[ "$-" == *e* ]] && errexit_was_on=true
  set +e
  (
    set -e
    apply_config_tree "${CONFIG_PREVIOUS_DIR}" "${COMPOSE_DIR}"
    install_quadlet_units "${COMPOSE_DIR}"
  )
  rc=$?
  if [[ "${errexit_was_on}" == "true" ]]; then
    set -e
  fi
  if ((rc != 0)); then
    RT_RETIRED_SERVICES=""
    log "restoring the previous host config FAILED (exit ${rc})"
    return 1
  fi
  log "previous host config restored"
  RT_RETIRED_SERVICES="$(retired_container_services "${COMPOSE_DIR}")"
  if [[ -n "${RT_RETIRED_SERVICES}" ]]; then
    log "retiring [${RT_RETIRED_SERVICES}], which the previous release does not name"
    if ! rt_retire_services; then
      log "WARN: [${RT_RETIRE_FAILED}] could not be stopped — their unit files are kept until a stop succeeds"
    fi
  fi
  return 0
}

stage_keycloak_spi_jar() {
  local ref="$1"
  rm -f "${KEYCLOAK_SPI_STAGE_JAR}"
  rt_extract_from_image "${ref}" /providers/keycloak-spi.jar "${KEYCLOAK_SPI_STAGE_JAR}" /bundle \
    || fail "cannot extract /providers/keycloak-spi.jar from ${ref}"
  [[ -s "${KEYCLOAK_SPI_STAGE_JAR}" ]] \
    || fail "the provider JAR extracted from ${ref} is empty"
}

swap_in_keycloak_spi_jar() {
  if [[ "${REAPPLY}" == "true" ]]; then
    install -D -m 0644 "${KEYCLOAK_SPI_STAGE_JAR}" "${KEYCLOAK_SPI_JAR}"
    rm -f "${KEYCLOAK_SPI_STAGE_JAR}"
    rt_note_changed keycloak
    return 0
  fi
  if [[ -f "${KEYCLOAK_SPI_JAR}" ]]; then
    cp -a "${KEYCLOAK_SPI_JAR}" "${KEYCLOAK_SPI_PREVIOUS_JAR}"
    KEYCLOAK_SPI_HAD_PREVIOUS=true
  else
    rm -f "${KEYCLOAK_SPI_PREVIOUS_JAR}"
    KEYCLOAK_SPI_HAD_PREVIOUS=false
  fi
  # shellcheck disable=SC2034
  KEYCLOAK_SPI_TOUCHED=true
  install -D -m 0644 "${KEYCLOAK_SPI_STAGE_JAR}" "${KEYCLOAK_SPI_JAR}"
  rm -f "${KEYCLOAK_SPI_STAGE_JAR}"
  rt_note_changed keycloak
}

restore_previous_keycloak_spi_jar() {
  if [[ "${KEYCLOAK_SPI_HAD_PREVIOUS}" == "true" ]]; then
    install -D -m 0644 "${KEYCLOAK_SPI_PREVIOUS_JAR}" "${KEYCLOAK_SPI_JAR}" || return 1
  else
    rm -f "${KEYCLOAK_SPI_JAR}" || return 1
  fi
  return 0
}
