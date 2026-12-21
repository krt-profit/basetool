#!/usr/bin/env bash
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
MONITORING_DIR="${MONITORING_DIR:-${REPO_ROOT}/monitoring}"
COMPOSE_FILE="${COMPOSE_FILE:-${REPO_ROOT}/docker-compose.monitoring.yml}"
TEST_TLS_DIR="${TEST_TLS_DIR:-${REPO_ROOT}/docker/test-tls}"

PYTHON="${PYTHON:-python3}"
command -v "$PYTHON" >/dev/null 2>&1 || PYTHON=python

declare -A AM_DUMMY=(
  [SMTP_SMARTHOST]="smtp.example.invalid:587"
  [SMTP_FROM]="alerts@example.invalid"
  [SMTP_AUTH_USERNAME]="ci-dummy-user"
  [SMTP_AUTH_PASSWORD]="ci-dummy-password"
  [ALERT_EMAIL_TO]="ops@example.invalid"
  [HEARTBEAT_URL]="https://heartbeat.example.invalid/ping/ci"
)

failures=()
WORK="$(mktemp -d)"
trap 'rm -rf "${WORK}"' EXIT

image_of() {
  local ref
  ref="$("$PYTHON" -c '
import sys, yaml
with open(sys.argv[1], encoding="utf-8") as f:
    doc = yaml.safe_load(f)
print(((doc.get("services") or {}).get(sys.argv[2]) or {}).get("image", ""))
' "$COMPOSE_FILE" "$1")"
  case "$ref" in
    *@sha256:*) printf '%s' "$ref" ;;
    *)
      echo "::error title=monitoring-configs::service '$1' in ${COMPOSE_FILE##*/} has no digest-pinned image ('${ref}')" >&2
      return 1
      ;;
  esac
}

run_check() {
  local name="$1"
  shift
  echo "=== ${name}"
  if "$@"; then
    echo "--- ${name}: OK"
  else
    echo "::error title=monitoring-configs::${name} failed"
    failures+=("$name")
  fi
}

# Mounts the committed throwaway leaf of one monitoring process where the configs expect it.
test_tls_mounts() {
  printf '%s\n' \
    -v "${TEST_TLS_DIR}/basetool-test-$1.crt:/etc/tls/tls.crt:ro" \
    -v "${TEST_TLS_DIR}/basetool-test-$1.key:/etc/tls/tls.key:ro" \
    -v "${TEST_TLS_DIR}/basetool-test-ca.crt:/etc/tls/ca.crt:ro"
}

check_prometheus() {
  local image mounts
  image="$(image_of prometheus)" || return 1
  mapfile -t mounts < <(test_tls_mounts prometheus)
  docker run --rm --entrypoint promtool "${mounts[@]}" \
    -v "${MONITORING_DIR}/prometheus/prometheus.yml:/etc/prometheus/prometheus.yml:ro" \
    -v "${MONITORING_DIR}/prometheus/alerts:/etc/prometheus/alerts:ro" \
    "$image" check config /etc/prometheus/prometheus.yml
}

check_web_config() {
  local web="$1" leaf="$2" image mounts
  image="$(image_of prometheus)" || return 1
  mapfile -t mounts < <(test_tls_mounts "$leaf")
  docker run --rm --entrypoint promtool "${mounts[@]}" \
    -v "${MONITORING_DIR}/${web}:/etc/tls/web.yml:ro" \
    "$image" check web-config /etc/tls/web.yml
}

check_alertmanager() {
  local image template rendered name used unknown=0
  image="$(image_of alertmanager)" || return 1
  template="${MONITORING_DIR}/alertmanager/alertmanager.yml.tmpl"
  rendered="${WORK}/alertmanager.yml"
  used="$(grep -v '^[[:space:]]*#' "$template" | grep -o "\\\${[A-Za-z_][A-Za-z0-9_]*}" | sort -u || true)"
  for name in $used; do
    name="${name#\$\{}"
    name="${name%\}}"
    if [[ -z "${AM_DUMMY[$name]+set}" ]]; then
      echo "alertmanager.yml.tmpl uses \${${name}}, which the documented render does not set — it would render EMPTY" >&2
      unknown=1
    fi
  done
  [[ "$unknown" -eq 0 ]] || return 1
  (
    for name in "${!AM_DUMMY[@]}"; do
      export "${name}=${AM_DUMMY[$name]}"
    done
    envsubst <"$template" >"$rendered"
  )
  if grep -nF "\${" "$rendered" | grep -v '^[0-9]*:[[:space:]]*#'; then
    echo "the rendered alertmanager.yml still contains \${...}" >&2
    return 1
  fi
  chmod 0755 "$WORK"
  chmod 0644 "$rendered"
  docker run --rm --entrypoint amtool \
    -v "${rendered}:/etc/alertmanager/alertmanager.yml:ro" \
    "$image" check-config /etc/alertmanager/alertmanager.yml
}

check_alloy_fmt() {
  local image
  image="$(image_of alloy)" || return 1
  docker run --rm -v "${MONITORING_DIR}/alloy:/cfg:ro" "$image" fmt --test /cfg/config.alloy
}

check_alloy_validate() {
  local image out status=0
  image="$(image_of alloy)" || return 1
  out="$(docker run --rm -v "${MONITORING_DIR}/alloy:/cfg:ro" "$image" validate /cfg/config.alloy 2>&1)" || status=$?
  if ((status != 0)) || [[ -n "$out" ]]; then
    printf '%s\n' "$out" >&2
    return 1
  fi
  echo "alloy validate: no output"
}

# Pushes journald-shaped lines through the configured container_mask pipeline into a loki.echo sink.
# Podman's journald driver ends every MESSAGE with a newline; the pipeline must cut it, or no LogQL
# `$` anchor matches a container line. The push is BusyBox wget from the pinned Prometheus image,
# run in the harness's network namespace, so no port is published.
check_alloy_container_lines() {
  local image client dir cid ns payload got="" want pushed=0
  local edge='203.0.113.7 - - [17/Dec/2026:12:46:35 +0000] "GET /missions HTTP/2.0" 200 5120 "-" "Mozilla/5.0" - profit-base.online X25519MLKEM768'
  local config="${MONITORING_DIR}/alloy/config.alloy"
  image="$(image_of alloy)" || return 1
  client="$(image_of prometheus)" || return 1
  if ! grep -q '^loki\.process "container_mask" {' "$config"; then
    echo 'config.alloy has no top-level loki.process "container_mask" block' >&2
    return 1
  fi
  dir="${WORK}/alloy-lines"
  mkdir -p "$dir"
  {
    cat <<'ALLOY'
logging {
	level  = "info"
	format = "json"
}

loki.source.api "journal" {
	http {
		listen_address = "0.0.0.0"
		listen_port    = 3500
	}
	forward_to = [loki.process.container_mask.receiver]
}

loki.echo "out" { }

ALLOY
    awk '/^loki\.process "container_mask" \{/,/^\}/' "$config" \
      | sed 's/forward_to = \[loki\.write\.default\.receiver\]/forward_to = [loki.echo.out.receiver]/'
  } >"${dir}/harness.alloy"
  chmod 0755 "$WORK" "$dir"
  chmod 0644 "${dir}/harness.alloy"
  cid="$(docker run -d -v "${dir}:/cfg:ro" "$image" run /cfg/harness.alloy --storage.path=/tmp/alloy)" \
    || return 1
  ns="$(date +%s%N)"
  payload="$(jq -cn --arg ts "$ns" --arg edge "$edge" '{streams: [
    {stream: {app: "edge"}, values: [[$ts, ($edge + "\n")], [$ts, $edge]]},
    {stream: {app: "backend-stdout"}, values: [[$ts, "first\nsecond\n"]]}]}')"
  for _ in $(seq 1 60); do
    if docker run --rm --network "container:${cid}" --entrypoint wget "$client" -q -O /dev/null \
      --header 'Content-Type: application/json' --post-data "$payload" \
      http://127.0.0.1:3500/loki/api/v1/push 2>/dev/null; then
      pushed=1
      break
    fi
    sleep 1
  done
  for _ in $(seq 1 30); do
    ((pushed == 1)) || break
    got="$(docker logs "$cid" 2>&1 \
      | jq -Rc 'fromjson? | select(.component_id == "loki.echo.out" and .msg == "received log entry") | .entry' \
      | sort)"
    (($(grep -c . <<<"$got") >= 3)) && break
    sleep 1
  done
  if ((pushed == 0)); then
    echo "the Alloy harness never accepted a push:" >&2
    docker logs "$cid" 2>&1 | tail -n 20 >&2
  fi
  docker rm -f "$cid" >/dev/null
  ((pushed == 1)) || return 1
  want="$(jq -cn --arg edge "$edge" '$edge, $edge, "first\nsecond"' | sort)"
  if [[ "$got" != "$want" ]]; then
    printf 'lines after loki.process "container_mask":\n%s\nexpected:\n%s\n' "$got" "$want" >&2
    return 1
  fi
  echo "container lines arrive without the journald newline"
}

check_loki() {
  local image
  image="$(image_of loki)" || return 1
  docker run --rm \
    -v "${MONITORING_DIR}/loki/loki-config.yml:/etc/loki/loki-config.yml:ro" \
    -v "${MONITORING_DIR}/loki/rules:/etc/loki/rules:ro" \
    "$image" -config.file=/etc/loki/loki-config.yml -verify-config
}

check_grafana_plugins() {
  local image cid port health="" versions minimums plugin minimum bundled lowest status=0
  image="$(image_of grafana)" || return 1
  minimums="${MONITORING_DIR}/grafana/plugin-minimums.json"
  # Anonymous admin on a loopback-only throwaway container needs no credential; preinstall is off
  # so the reported versions are the ones bundled in the pinned image, not a catalog download.
  cid="$(docker run -d -p 127.0.0.1::3000 \
    -e GF_AUTH_ANONYMOUS_ENABLED=true -e GF_AUTH_ANONYMOUS_ORG_ROLE=Admin \
    -e GF_PLUGINS_PREINSTALL_DISABLED=true "$image")" || return 1
  port="$(docker port "$cid" 3000/tcp | head -n1 | sed 's/.*://')"
  for _ in $(seq 1 60); do
    health="$(curl -fsS "http://127.0.0.1:${port}/api/health" 2>/dev/null || true)"
    [[ -n "$health" ]] && break
    sleep 2
  done
  if [[ -z "$health" ]]; then
    echo "the pinned Grafana image did not become healthy" >&2
    docker rm -f "$cid" >/dev/null
    return 1
  fi
  versions="$(curl -fsS "http://127.0.0.1:${port}/api/plugins?type=datasource")" || status=1
  docker rm -f "$cid" >/dev/null
  [[ "$status" -eq 0 ]] || return 1
  while IFS=$'\t' read -r plugin minimum; do
    bundled="$(jq -r --arg id "$plugin" '.[] | select(.id == $id) | .info.version' <<<"$versions")"
    if [[ -z "$bundled" ]]; then
      echo "the pinned Grafana image bundles no '${plugin}' data source" >&2
      status=1
      continue
    fi
    lowest="$(printf '%s\n%s\n' "$minimum" "$bundled" | sort -V | head -n1)"
    if [[ "$lowest" != "$minimum" ]]; then
      echo "the pinned Grafana image bundles '${plugin}' ${bundled}, below the required ${minimum}" >&2
      status=1
    else
      echo "grafana data source ${plugin}: ${bundled} (>= ${minimum})"
    fi
  done < <(jq -r 'to_entries[] | [.key, .value.minimum] | @tsv' "$minimums")
  return "$status"
}

run_check "alert catalogue" "$PYTHON" "$SCRIPT_DIR/monitoring-alert-catalog.py" --monitoring-dir "$MONITORING_DIR" --check
run_check "internal mutual TLS 1.3" "$PYTHON" "$SCRIPT_DIR/check-monitoring-tls.py" --monitoring-dir "$MONITORING_DIR"
run_check "prometheus: promtool check config" check_prometheus
run_check "scraped exporters: promtool check web-config" check_web_config tls/web-scraped.yml node-exporter
run_check "alertmanager: promtool check web-config" check_web_config alertmanager/web.yml alertmanager
run_check "prometheus: promtool check web-config (TLS half)" check_web_config prometheus/web-tls.yml prometheus
run_check "alertmanager: amtool check-config (rendered template)" check_alertmanager
run_check "alloy: fmt --test" check_alloy_fmt
run_check "alloy: validate (empty output)" check_alloy_validate
run_check "alloy: container lines arrive without the journald newline" check_alloy_container_lines
run_check "loki: -verify-config" check_loki
if [[ "${CHECK_GRAFANA_PLUGINS:-1}" == "1" ]]; then
  run_check "grafana: bundled data source plugins meet their minimum versions" check_grafana_plugins
fi

if [[ "${#failures[@]}" -ne 0 ]]; then
  echo "FAIL: ${#failures[@]} monitoring config check(s) failed: ${failures[*]}" >&2
  exit 1
fi
echo "OK: all monitoring config checks passed"
