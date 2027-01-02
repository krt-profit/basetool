#!/usr/bin/env bash
set -euo pipefail

export MSYS2_ARG_CONV_EXCL='/CN='

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ROLE_DIR="${REPO_ROOT}/ansible/roles/basetool_host"
IMAGE="$(sed -n 's/^[[:space:]]*image:[[:space:]]*\(nginx\/nginx-unprivileged:[^[:space:]]*\).*/\1/p' "${REPO_ROOT}/docker-compose.yml" | head -1)"
TOOLS_IMAGE="python:3.15-slim-trixie@sha256:0f67aa500f18586fe4e9bb124c4431661e28e5254fddab76027fc8b8fc751b8a"
# Fedora's curl speaks HTTP/3 through ngtcp2. Debian's uses OpenSSL's QUIC client, which can send a
# request referencing QPACK entries it never sends, so the request stalls.
CLIENT_IMAGE="fedora:45@sha256:a7d72ba2745b100a3351087472e5ee7b2450af7cf331e7673007e3817612839c"
# A loopback port outside the edge's allow-list, and an address no network routes (RFC 5737).
FOREIGN_PORT=9999
FOREIGN_ADDRESS=192.0.2.1

fail() {
  echo "FAIL: $*"
  exit 1
}

ok() { echo "  ok: $*"; }

fail_with_edge_log() {
  docker logs --tail 40 "${EDGE_C}" 2>&1 | sed 's/^/  edge: /'
  fail "$@"
}

command -v openssl >/dev/null || fail "openssl not on PATH"
[[ -n "${IMAGE}" ]] || fail "no nginx-unprivileged image in docker-compose.yml - the edge service changed"

WORK="$(mktemp -d)"
SUFFIX="$$-${RANDOM}"
NET="edge-firewall-check-${SUFFIX}"
HOST_C="edge-firewall-host-${SUFFIX}"
EDGE_C="edge-firewall-edge-${SUFFIX}"
CLIENT_C="edge-firewall-client-${SUFFIX}"
LOCAL_C="edge-firewall-local-${SUFFIX}"
NET_CREATED=false

cleanup() {
  docker rm -f "${EDGE_C}" "${CLIENT_C}" "${LOCAL_C}" "${HOST_C}" >/dev/null 2>&1 || true
  if [[ "${NET_CREATED}" == true ]]; then
    docker network rm "${NET}" >/dev/null 2>&1 || true
  fi
  rm -rf "${WORK}"
}
trap cleanup EXIT

to_native() { if command -v cygpath >/dev/null 2>&1; then cygpath -m "$1"; else printf '%s' "$1"; fi; }

on_host() { docker exec "${HOST_C}" "$@"; }

as_edge() { docker exec "${HOST_C}" setpriv --reuid "${EDGE_UID}" --regid "${EDGE_UID}" --clear-groups "$@"; }

refused_count() {
  on_host nft list counter inet basetool_edge edge_egress_refused | sed -n 's/.*packets \([0-9]*\).*/\1/p'
}

echo "==> a host network namespace with the role's table"
docker network create "${NET}" >/dev/null
NET_CREATED=true
docker run -d --name "${HOST_C}" --network "${NET}" --cap-add NET_ADMIN --env DEBIAN_FRONTEND=noninteractive \
  -v "$(to_native "${ROLE_DIR}"):/role:ro" \
  -v "$(to_native "${REPO_ROOT}/.github/requirements"):/ci/requirements:ro" \
  -v "$(to_native "${REPO_ROOT}/.github/actions/setup-python-tools"):/ci/actions/setup-python-tools:ro" \
  -v "$(to_native "${REPO_ROOT}/scripts/render-edge-nft.py"):/render-edge-nft.py:ro" \
  --entrypoint sleep "${TOOLS_IMAGE}" 900 >/dev/null
on_host sh -c 'apt-get update -qq && apt-get install -y -qq --no-install-recommends nftables curl ca-certificates util-linux >/dev/null' \
  || fail "the host container could not install its tools"
docker exec --user nobody "${HOST_C}" python3 -I /ci/actions/setup-python-tools/install.py edge /tmp/edge-tools \
  || fail "the locked renderer could not be installed"
docker exec --user nobody "${HOST_C}" /tmp/edge-tools/bin/python -I /render-edge-nft.py \
  /role/templates/basetool-edge.nft.j2 /role/defaults/main.yml /tmp/edge.nft \
  >"${WORK}/manifest" || fail "the template does not render with the role's defaults"

EDGE_UID="$(awk '$1 == "edge_uid" { print $2 }' "${WORK}/manifest")"
HEALTH="$(awk '$1 == "health" { print $2 }' "${WORK}/manifest")"
mapfile -t UPSTREAMS < <(awk '$1 == "upstream" { print $2 }' "${WORK}/manifest")
mapfile -t REDIRECTS < <(awk '$1 == "redirect" { print $2, $3, $4 }' "${WORK}/manifest")
((${#UPSTREAMS[@]} >= 2)) || fail "the check needs two upstream ports, the role names ${#UPSTREAMS[@]}"
((${#REDIRECTS[@]} > 0)) || fail "the role names no redirect"
for port in "${HEALTH}" "${UPSTREAMS[@]}"; do
  [[ "${port}" != "${FOREIGN_PORT}" ]] || fail "FOREIGN_PORT ${FOREIGN_PORT} is on the edge's allow-list; pick another"
done

on_host nft --check --file /tmp/edge.nft || fail "nft --check refuses the rendered table"
on_host nft --file /tmp/edge.nft || fail "the kernel refuses the rendered table"
on_host nft --file /tmp/edge.nft || fail "a second load does not replace the table"
[[ "$(on_host nft list tables | grep -c '^table inet basetool_edge$')" == 1 ]] \
  || fail "two loads leave other than exactly one basetool_edge table"
ok "the table renders, passes nft --check and replaces itself on a reload"

echo "==> the edge image, as host uid ${EDGE_UID}, behind the redirect"
# An edge port that a udp redirect reaches serves TLS and QUIC; one reached over tcp alone serves HTTP.
declare -A TLS_PORTS=() PLAIN_PORTS=()
for redirect in "${REDIRECTS[@]}"; do
  read -r _ edge protocol <<<"${redirect}"
  if [[ "${protocol}" == udp ]]; then
    TLS_PORTS["${edge}"]=1
  fi
done
for redirect in "${REDIRECTS[@]}"; do
  read -r _ edge _ <<<"${redirect}"
  if [[ -z "${TLS_PORTS[${edge}]:-}" ]]; then
    PLAIN_PORTS["${edge}"]=1
  fi
done
((${#TLS_PORTS[@]} > 0)) || fail "no udp redirect, so nothing carries HTTP/3"
mapfile -t TLS_PORT_LIST < <(printf '%s\n' "${!TLS_PORTS[@]}" | sort -n)
mkdir -p "${WORK}/cert"
openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:secp384r1 -nodes -sha384 -days 1 \
  -subj "/CN=edge.check.invalid" -keyout "${WORK}/cert/tls.key" -out "${WORK}/cert/tls.crt" >/dev/null 2>&1
{
  printf '%s\n' 'pid /tmp/nginx.pid;' 'error_log /dev/stderr info;' 'events {}' 'http {' '  access_log off;'
  for temp in client_body proxy fastcgi uwsgi scgi; do printf '  %s_temp_path /tmp/%s;\n' "${temp}" "${temp}"; done
  for port in "${!TLS_PORTS[@]}"; do
    printf '  server {\n    listen %s ssl;\n    listen %s quic reuseport;\n' "${port}" "${port}"
    printf '    http2 on;\n    http3 on;\n    quic_retry on;\n    ssl_protocols TLSv1.2 TLSv1.3;\n'
    printf '    ssl_certificate /cert/tls.crt;\n    ssl_certificate_key /cert/tls.key;\n'
    printf '    location / { return 200 "edge\\n"; }\n  }\n'
  done
  for port in "${!PLAIN_PORTS[@]}"; do
    printf '  server {\n    listen %s;\n    location / { return 200 "edge\\n"; }\n  }\n' "${port}"
  done
  printf '}\n'
} >"${WORK}/nginx.conf"
chmod -R a+rX "${WORK}"
docker run -d --name "${EDGE_C}" --network "container:${HOST_C}" --user "${EDGE_UID}:${EDGE_UID}" \
  --read-only --cap-drop ALL --security-opt no-new-privileges:true \
  --tmpfs /tmp:rw,noexec,nosuid,size=16m,mode=1777 --tmpfs /var/cache/nginx:rw,noexec,nosuid,size=16m,mode=1777 \
  -v "$(to_native "${WORK}/nginx.conf"):/etc/nginx/nginx.conf:ro" -v "$(to_native "${WORK}/cert"):/cert:ro" \
  --entrypoint nginx "${IMAGE}" -g 'daemon off;' >/dev/null

on_host sh -c 'mkdir -p /tmp/up && echo upstream >/tmp/up/index.html'
for listener in "127.0.0.1 ${UPSTREAMS[0]}" "127.0.0.1 ${HEALTH}" "127.0.0.1 ${FOREIGN_PORT}" "0.0.0.0 ${UPSTREAMS[1]}"; do
  read -r bind port <<<"${listener}"
  docker exec -d "${HOST_C}" python3 -m http.server --bind "${bind}" --directory /tmp/up "${port}"
done
# The local client shares the host's network namespace, so its requests are the host's own.
docker run -d --name "${CLIENT_C}" --network "${NET}" --entrypoint sleep "${CLIENT_IMAGE}" 900 >/dev/null
docker run -d --name "${LOCAL_C}" --network "container:${HOST_C}" --entrypoint sleep "${CLIENT_IMAGE}" 900 >/dev/null
for client in "${CLIENT_C}" "${LOCAL_C}"; do
  docker exec "${client}" sh -c 'curl -V | grep -qw HTTP3' || fail "the client's curl lacks HTTP/3"
done
HOST_IP="$(docker inspect -f "{{(index .NetworkSettings.Networks \"${NET}\").IPAddress}}" "${HOST_C}")"

tries=0
until [[ "$(on_host curl -s --max-time 2 "http://127.0.0.1:${UPSTREAMS[0]}/" || true)" == upstream ]] \
  && [[ "$(on_host curl -sk --max-time 2 "https://127.0.0.1:${TLS_PORT_LIST[0]}/" || true)" == edge ]]; do
  tries=$((tries + 1))
  if ((tries > 40)); then
    fail_with_edge_log "the edge or the upstream listeners did not come up, or the table drops the edge's replies"
  fi
  sleep 0.5
done

# from: client or local; target: the address the request is sent to.
request() {
  local from="$1" target="$2" port="$3" scheme="$4"
  shift 4
  local -a run=(docker exec "${CLIENT_C}")
  [[ "${from}" == local ]] && run=(docker exec "${LOCAL_C}")
  "${run[@]}" curl -sSk "$@" -o /dev/null -w '%{http_code} %{http_version}' --max-time 10 \
    "${scheme}://${target}:${port}/" || true
}

echo "==> clients reach the edge through the public ports, from outside and from the host itself"
before="$(refused_count)"
for redirect in "${REDIRECTS[@]}"; do
  read -r public edge protocol <<<"${redirect}"
  [[ "${protocol}" == tcp ]] || continue
  for origin in "client ${HOST_IP}" "local ${HOST_IP}" "local 127.0.0.1"; do
    read -r from target <<<"${origin}"
    if [[ -n "${PLAIN_PORTS[${edge}]:-}" ]]; then
      got="$(request "${from}" "${target}" "${public}" http)"
      [[ "${got}" == "200 1.1" ]] \
        || fail_with_edge_log "${from} http://${target}:${public} answered [${got}], not the edge's ${edge}"
      ok "${from} ${target}:${public}/tcp reaches ${edge}"
      continue
    fi
    for spec in "1.1 --http1.1 --tlsv1.2 --tls-max 1.2" "2 --http2 --tlsv1.3" "3 --http3-only"; do
      read -r version flags <<<"${spec}"
      read -r -a flag_list <<<"${flags}"
      for round in 1 2; do
        got="$(request "${from}" "${target}" "${public}" https "${flag_list[@]}")"
        [[ "${got}" == "200 ${version}" ]] \
          || fail_with_edge_log "${from} https://${target}:${public} over ${flags} answered [${got}] in round ${round}"
      done
      ok "${from} ${target}:${public} over HTTP/${version} reaches ${edge}"
    done
  done
done
after="$(refused_count)"
[[ "${after}" == "${before}" ]] || fail "the edge's replies were refused (${before} -> ${after})"
ok "no reply of the edge counts as a refused connection"
if docker logs "${EDGE_C}" 2>&1 | grep -E 'sendmsg\(\) failed|\[(alert|emerg)\]'; then
  fail "the edge could not send a reply"
fi

echo "==> the edge reaches its upstreams and its health port on loopback, and nothing else"
for port in "${UPSTREAMS[0]}" "${HEALTH}"; do
  [[ "$(as_edge curl -s --max-time 5 "http://127.0.0.1:${port}/" || true)" == upstream ]] \
    || fail "the edge cannot reach 127.0.0.1:${port}"
  ok "the edge reaches 127.0.0.1:${port}"
done
before="$(refused_count)"
for target in "127.0.0.1:${FOREIGN_PORT}" "${HOST_IP}:${UPSTREAMS[1]}" "${FOREIGN_ADDRESS}:80"; do
  if as_edge curl -s --max-time 5 -o /dev/null "http://${target}/"; then
    fail "the edge reached ${target}"
  fi
  ok "the edge is refused ${target}"
done
for target in "127.0.0.1:${FOREIGN_PORT}" "${HOST_IP}:${UPSTREAMS[1]}"; do
  [[ "$(on_host curl -s --max-time 5 "http://${target}/" || true)" == upstream ]] \
    || fail "root cannot reach ${target}, so the refusal above proves nothing"
done
after="$(refused_count)"
((after - before >= 3)) || fail "the refusals were not counted (${before} -> ${after})"
ok "every refusal is counted (${before} -> ${after}); other users are not limited"

echo "PASS: the edge firewall redirects every public port and holds the edge to its allow-list"
