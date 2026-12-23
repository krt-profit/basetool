#!/usr/bin/env bash
set -euo pipefail

export MSYS2_ARG_CONV_EXCL='/CN='

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
EDGE_DIR="${REPO_ROOT}/docker/edge"
IMAGE="$(sed -n 's/^[[:space:]]*image:[[:space:]]*\(nginx\/nginx-unprivileged:[^[:space:]]*\).*/\1/p' "${REPO_ROOT}/docker-compose.yml" | head -1)"
# The request and handshake client; its openssl can still offer TLS 1.1 for the refusal check.
CLIENT_IMAGE="debian:trixie-slim@sha256:faa19aad47c2bab02ff384beff2e98af8a452d6a089015a639b502e123d48979"
# Fedora's curl speaks HTTP/3 through ngtcp2. Debian's uses OpenSSL's QUIC client, which can send a
# request referencing QPACK entries it never sends, so the request stalls.
H3_CLIENT_IMAGE="fedora:45@sha256:a7d72ba2745b100a3351087472e5ee7b2450af7cf331e7673007e3817612839c"
[[ -n "${IMAGE}" ]] \
  || {
    echo "FAIL: no nginx-unprivileged image in docker-compose.yml - the edge service changed"
    exit 1
  }

[[ -d "${EDGE_DIR}" ]] || {
  echo "FAIL: ${EDGE_DIR} does not exist"
  exit 1
}
command -v openssl >/dev/null || {
  echo "FAIL: openssl not on PATH"
  exit 1
}

fail() {
  echo "FAIL: $*"
  exit 1
}

mapfile -t EDGE_VARS < <(
  # shellcheck disable=SC2016
  grep -rhoE '\$\{EDGE_HOST_[A-Z_]+\}' "${EDGE_DIR}" | tr -d '${}' | sort -u
)
((${#EDGE_VARS[@]} > 0)) || fail "no \${EDGE_HOST_*} reference under ${EDGE_DIR} — are the vhost templates still templates?"

missing=()
for v in "${EDGE_VARS[@]}"; do
  grep -qE "^[[:space:]]+${v}:" "${REPO_ROOT}/docker-compose.yml" || missing+=("${v}")
done
((${#missing[@]} == 0)) || fail "the edge templates use variables docker-compose.yml does not pass: ${missing[*]}"

grep -qE '^[[:space:]]+ACME_HOSTS:' "${REPO_ROOT}/docker-compose.yml" \
  || fail "docker-compose.yml no longer passes ACME_HOSTS to the acme service"

declare -A RENDER=()
i=0
for v in "${EDGE_VARS[@]}"; do
  i=$((i + 1))
  RENDER["${v}"]="vhost${i}.check.invalid"
done
mapfile -t HOSTS < <(printf '%s
' "${RENDER[@]}" | sort -u)

CERT_DIR="$(mktemp -d)"
RT_NET=""
RT_CONTAINERS=()

cleanup() {
  if ((${#RT_CONTAINERS[@]} > 0)); then
    docker rm -f "${RT_CONTAINERS[@]}" >/dev/null 2>&1 || true
  fi
  if [[ -n "${RT_NET}" ]]; then
    docker network rm "${RT_NET}" >/dev/null 2>&1 || true
  fi
  rm -rf "${CERT_DIR}"
}
trap cleanup EXIT

mint_ca() {
  local name="$1"
  openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:secp384r1 -nodes -sha384 -days 1 \
    -subj "/CN=${name}" -addext 'basicConstraints=critical,CA:TRUE,pathlen:0' \
    -addext 'keyUsage=critical,keyCertSign,cRLSign' \
    -keyout "${CERT_DIR}/${name}.key" -out "${CERT_DIR}/${name}.crt" >/dev/null 2>&1
}

mint_leaf() {
  local ca="$1" name="$2" san="$3"
  openssl req -new -newkey ec -pkeyopt ec_paramgen_curve:secp384r1 -nodes -subj "/CN=${name%%-*}" \
    -keyout "${CERT_DIR}/${name}.key" -out "${CERT_DIR}/${name}.csr" >/dev/null 2>&1
  printf '%s\n' 'basicConstraints=critical,CA:FALSE' 'keyUsage=critical,digitalSignature' \
    'extendedKeyUsage=serverAuth,clientAuth' "subjectAltName=${san}" >"${CERT_DIR}/${name}.ext"
  openssl x509 -req -in "${CERT_DIR}/${name}.csr" -CA "${CERT_DIR}/${ca}.crt" \
    -CAkey "${CERT_DIR}/${ca}.key" -CAcreateserial -days 1 -sha384 \
    -extfile "${CERT_DIR}/${name}.ext" -out "${CERT_DIR}/${name}.crt" >/dev/null 2>&1
}

echo "==> minting throwaway P-384 certificates for ${#HOSTS[@]} hosts and the internal hops"
for h in "${HOSTS[@]}"; do
  mkdir -p "${CERT_DIR}/vhosts/${h}"
  openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:secp384r1 -nodes -days 1 \
    -subj "/CN=${h}" -addext "subjectAltName=DNS:${h}" \
    -keyout "${CERT_DIR}/vhosts/${h}/privkey.pem" \
    -out "${CERT_DIR}/vhosts/${h}/fullchain.pem" >/dev/null 2>&1
done

UPSTREAM_SANS='DNS:frontend,DNS:keycloak,DNS:ingest,DNS:grafana'
mint_ca internal-ca
mint_ca stranger-ca
mint_leaf internal-ca edge 'DNS:edge,DNS:localhost,IP:127.0.0.1'
mint_leaf internal-ca upstream "${UPSTREAM_SANS}"
mint_leaf stranger-ca upstream-stranger "${UPSTREAM_SANS}"
mkdir -p "${CERT_DIR}/tls"
cp "${CERT_DIR}/edge.crt" "${CERT_DIR}/tls/tls.crt"
cp "${CERT_DIR}/edge.key" "${CERT_DIR}/tls/tls.key"
cp "${CERT_DIR}/internal-ca.crt" "${CERT_DIR}/tls/ca.crt"
rm -f "${CERT_DIR}"/*-ca.key "${CERT_DIR}"/*.csr "${CERT_DIR}"/*.ext "${CERT_DIR}"/*.srl
# The runtime check's containers run as the edge's uid 101, not as the user that minted the files.
chmod -R a+rX "${CERT_DIR}"

echo "==> validating ${EDGE_DIR} with ${IMAGE}"

to_native() { if command -v cygpath >/dev/null 2>&1; then cygpath -m "$1"; else printf '%s' "$1"; fi; }

NOFILE="$(awk '
  /^  [a-z0-9-]+:$/ { in_edge = ($0 == "  edge:") }
  in_edge && /^ *soft:/ { print $2; exit }
' "${REPO_ROOT}/docker-compose.yml")"
[[ -n "${NOFILE}" ]] || fail "the edge service declares no ulimits.nofile.soft"

mapfile -t EDGE_TMPFS < <(awk '
  /^  [a-z0-9-]+:$/ { in_edge = ($0 == "  edge:") }
  in_edge && /^    tmpfs:$/ { in_tmpfs = 1; next }
  in_edge && in_tmpfs && /^      - / { sub(/^      - /, ""); print; next }
  in_tmpfs && !/^      #/ { in_tmpfs = 0 }
' "${REPO_ROOT}/docker-compose.yml")
((${#EDGE_TMPFS[@]} > 0)) || fail "the edge service declares no tmpfs"

ENV_ARGS=()
for v in "${EDGE_VARS[@]}"; do ENV_ARGS+=(-e "${v}=${RENDER[${v}]}"); done

# The non-comment lines of one file's section in an `nginx -T` dump.
config_section() {
  local file="$1" dump_file="$2"
  awk -v want="# configuration file ${file}:" '
    /^# configuration file / { in_file = ($0 == want); next }
    in_file && !/^[[:space:]]*(#|$)/ { print }
  ' "${dump_file}"
}

check_mode() {
  local mode="$1" admin_allow="$2"
  local out="${CERT_DIR}/${mode}-nginx-t.out"
  echo "==> validating the '${mode}' shape"
  docker run --rm --user 0:0 --network none \
    "${ENV_ARGS[@]}" -e EDGE_RENDER_ONLY=1 -e EDGE_ADMIN_ALLOW="${admin_allow}" \
    --ulimit "nofile=${NOFILE}:${NOFILE}" \
    -v "$(to_native "${EDGE_DIR}"):/edge:ro" \
    -v "$(to_native "${CERT_DIR}"):/certs:ro" \
    --entrypoint sh \
    "${IMAGE}" -c '
  set -eu
  cp -r /edge /etc/nginx/edge
  cp -r /certs/vhosts /etc/nginx/certs
  cp -r /certs/tls /etc/tls
  mkdir -p /var/www/acme /usr/share/nginx/html/maintenance /tmp/nginx
  : > /usr/share/nginx/html/maintenance/maintenance.html
  : > /usr/share/nginx/html/maintenance/maintenance.json
  sh /etc/nginx/edge/render-and-run.sh
  nginx -t -c /etc/nginx/edge/nginx.conf
  echo "@@@CONFIG-DUMP@@@"
  # -q keeps the test verdict off stderr, which the caller merges into this dump.
  nginx -T -q -c /etc/nginx/edge/nginx.conf
  echo "@@@RUNTIME@@@"
  nginx -g "daemon off;" -c /etc/nginx/edge/nginx.conf > /tmp/runtime.log 2>&1 &
  npid=$!
  sleep 2
  if sh /etc/nginx/edge/reload.sh; then echo "@@@RELOAD-OK@@@"; else echo "@@@RELOAD-FAILED@@@"; fi
  sleep 1
  kill "$npid" 2>/dev/null || true
  wait "$npid" 2>/dev/null || true
  cat /tmp/runtime.log
' 2>&1 | tee "${out}"

  sed -n '1,/@@@CONFIG-DUMP@@@/p' "${out}" >"${CERT_DIR}/${mode}-warnings"
  grep -q '\[warn\]' "${CERT_DIR}/${mode}-warnings" \
    && fail "nginx -t emitted a warning (shown above). Fix it or state why it is acceptable."

  for h in "${HOSTS[@]}"; do
    grep -qF "server_name ${h};" "${out}" || fail "${h} is missing from the assembled configuration"
  done

  sed -n '/@@@RUNTIME@@@/,$p' "${out}" >"${CERT_DIR}/${mode}-runtime.out"
  if grep -qE '\[(warn|alert|emerg)\]' "${CERT_DIR}/${mode}-runtime.out"; then
    grep -E '\[(warn|alert|emerg)\]' "${CERT_DIR}/${mode}-runtime.out" | sed 's/^/  /'
    fail "the edge logged a warning or worse when it actually started"
  fi
  grep -qF '@@@RELOAD-OK@@@' "${CERT_DIR}/${mode}-runtime.out" \
    || fail "${mode}: reload.sh did not reload the running edge in place"

  local dump="${CERT_DIR}/${mode}-directives"
  grep -vE '^[[:space:]]*#' "${out}" >"${dump}"
  local config_dump="${CERT_DIR}/${mode}-config-dump"
  sed -n '/@@@CONFIG-DUMP@@@/,/@@@RUNTIME@@@/p' "${out}" >"${config_dump}"

  grep -qE 'proxy_protocol|set_real_ip_from|real_ip_header' "${dump}" \
    && fail "${mode}: the edge trusts a forwarded client address; it is the first hop (ADR-0439)"

  check_transport "${mode}" "${dump}" "${config_dump}"

  local gz
  gz="$(grep -E '^[[:space:]]*gzip_types ' "${dump}" || true)"
  [[ -n "${gz}" ]] || fail "${mode}: no gzip_types - the edge compresses text/html only"
  local gz_list t
  gz_list="$(tr -s ' ;\t' '\n' <<<"${gz}")"
  for t in text/css text/javascript application/javascript application/json image/svg+xml; do
    grep -qxF "${t}" <<<"${gz_list}" || fail "${mode}: gzip_types does not list ${t}"
  done
  grep -qxF 'text/event-stream' <<<"${gz_list}" \
    && fail "${mode}: gzip_types lists text/event-stream - gzip would buffer the SSE streams"
  grep -qE '^[[:space:]]*gzip_vary on;' "${dump}" || fail "${mode}: gzip_vary is not on"

  grep -qE '^[[:space:]]*access_log /dev/stdout krt_no_query;' "${dump}" \
    || fail "${mode}: the access log does not use the query-free krt_no_query format"
  grep -vqE 'access_log (off|/dev/stdout krt_no_query);' <<<"$(grep -E '^[[:space:]]*access_log ' "${dump}")" \
    && fail "${mode}: an access_log uses another format - it would log query strings"
  local fmt
  fmt="$(awk '/log_format krt_no_query/,/;$/' "${dump}")"
  [[ -n "${fmt}" ]] || fail "${mode}: the krt_no_query log format is missing"
  # shellcheck disable=SC2016
  grep -qE '\$(request|request_uri|args|query_string|http_referer)([^_a-z]|$)' <<<"${fmt}" \
    && fail "${mode}: the krt_no_query format logs the query string or the raw referrer"
  # The public catalogue's cache hit ratio is read from this field (REQ-OBS-027).
  # shellcheck disable=SC2016
  grep -qF '$upstream_cache_status $host $ssl_curve' <<<"${fmt}" \
    || fail "${mode}: the krt_no_query format does not log the cache status before the host and the key-exchange group"

  grep -qE '^[[:space:]]*error_log stderr warn;' "${dump}" \
    || fail "${mode}: the error log does not go to stderr, the redaction filter's FIFO"
  [[ "$(grep -cE '^[[:space:]]*error_log ' "${dump}")" == 1 ]] \
    || fail "${mode}: a second error_log would write past the redaction filter"

  grep -qE '^[[:space:]]*client_max_body_size 1m;' <<<"$(config_section /etc/nginx/edge/nginx.conf "${config_dump}")" \
    || fail "${mode}: the http-level body limit is not the 1m fallback"
  grep -qE '^[[:space:]]*client_max_body_size[[:space:]]+(0|[0-9]+[gG]);' "${dump}" \
    && fail "${mode}: a body limit is unlimited or counted in gigabytes"
  local largest
  largest="$(grep -oE '^[[:space:]]*client_max_body_size[[:space:]]+[0-9]+m;' "${dump}" \
    | tr -dc '0-9\n' | sort -n | tail -n 1)"
  ((${largest:-0} <= 65)) || fail "${mode}: a body limit of ${largest}m exceeds the P4K import's 65m"
  local p4k
  p4k="$(awk '/location = \/admin\/p4k-import\/jobs \{/,/^[[:space:]]*}/' "${dump}")"
  grep -qE 'client_max_body_size[[:space:]]+65m;' <<<"${p4k}" \
    || fail "${mode}: the P4K import location does not admit its 65m"
  grep -qE 'proxy_request_buffering[[:space:]]+off;' <<<"${p4k}" \
    || fail "${mode}: the P4K import is buffered into the edge's tmpfs instead of streamed"
  [[ "$(grep -cE 'proxy_request_buffering[[:space:]]+off;' "${dump}")" == 1 ]] \
    || fail "${mode}: a location other than the P4K import streams its body unbuffered"
  grep -qE '^[[:space:]]*client_body_temp_path[[:space:]]+/var/cache/nginx/' "${dump}" \
    || fail "${mode}: buffered bodies do not go to the /var/cache/nginx tmpfs"
  grep -qE '_temp_path[[:space:]]+/tmp/' "${dump}" \
    && fail "${mode}: a temp path shares /tmp with the pid file, the FIFO and the rendered configuration"

  # shellcheck disable=SC2016
  grep -qF '$proxy_add_x_forwarded_for' "${dump}" \
    && fail "${mode}: a location appends the client's own X-Forwarded-For"
  local common header
  common="$(config_section /etc/nginx/edge/include/proxy-common.conf "${config_dump}")"
  # shellcheck disable=SC2016
  for header in 'X-Forwarded-Host +\$host' 'X-Forwarded-For +\$remote_addr' 'X-Forwarded-Port +""' \
    'X-Forwarded-Prefix +""' 'X-Forwarded-Ssl +""' 'Forwarded +""'; do
    grep -qE "^[[:space:]]*proxy_set_header +${header};" <<<"${common}" \
      || fail "${mode}: proxy-common.conf does not set ${header%% *} itself"
  done
  local stray
  stray="$(awk '
    /^# configuration file / { file = $4; next }
    /^[[:space:]]*#/ { next }
    /proxy_set_header/ && file != "/etc/nginx/edge/include/proxy-common.conf:" &&
      !(file == "/etc/nginx/edge/include/websocket.conf:" && /(Upgrade|Connection) /) &&
      !(file == "/etc/nginx/edge/include/catalog-public-proxy.conf:" &&
        /proxy_set_header +(Authorization|DPoP|Cookie|Accept-Language) +"";/) &&
      !(file == "/etc/nginx/edge/nginx.conf:" && /Accept-Encoding/) { print file " " $0 }
  ' "${config_dump}")"
  [[ -z "${stray}" ]] \
    || fail "${mode}: a proxy_set_header outside proxy-common.conf drops the forwarding set there: ${stray}"
  local unprotected
  unprotected="$(awk '
    function report() { if (file != "" && pass && !(common && tls)) print file }
    /^# configuration file / { report(); file = $4; pass = 0; common = 0; tls = 0; next }
    /^[[:space:]]*#/ { next }
    /proxy_pass / { pass = 1 }
    /include \/etc\/nginx\/edge\/include\/proxy-common\.conf;/ { common = 1 }
    /include \/etc\/nginx\/edge\/include\/upstream-tls\.conf;/ { tls = 1 }
    END { report() }
  ' "${config_dump}")"
  [[ -z "${unprotected}" ]] \
    || fail "${mode}: ${unprotected} proxies without proxy-common.conf and upstream-tls.conf"

  grep -qE 'listen (127\.0\.0\.1|\[::1\]):8081;' "${dump}" || fail "${mode}: the loopback health listener is missing"

  local allow_list
  allow_list="$(config_section /etc/nginx/edge/include/admin-allow.conf "${config_dump}" | sed 's/^[[:space:]]*//')"
  [[ "${allow_list}" == $'allow 127.0.0.1;\nallow ::1;\ndeny all;' ]] \
    || fail "${mode}: include/admin-allow.conf is not exactly the SSH tunnel's loopback and a closing 'deny all': ${allow_list}"

  local admin_location admin a
  for admin_location in '/auth/admin' '/auth/realms/master'; do
    admin="$(awk -v start="location ^~ ${admin_location} {" '
      index($0, start) { found = 1 }
      found { print }
      found && /^[[:space:]]*}/ { exit }
    ' "${dump}")"
    [[ -n "${admin}" ]] || fail "${mode}: there is no location ^~ ${admin_location} - the Keycloak admin surface is open"
    grep -qF 'include /etc/nginx/edge/include/admin-allow.conf;' <<<"${admin}" \
      || fail "${mode}: ${admin_location} does not include the admin allow-list"
    for a in ${admin_allow}; do
      grep -qF "allow ${a};" <<<"${admin}" || fail "${mode}: ${admin_location} does not admit EDGE_ADMIN_ALLOW's ${a}"
    done
    [[ "$(grep -cE '^[[:space:]]*allow ' <<<"${admin}")" == "$(wc -w <<<"${admin_allow}")" ]] \
      || fail "${mode}: ${admin_location} admits an address EDGE_ADMIN_ALLOW does not name"
  done

  grep -qE '^[[:space:]]*proxy_hide_header Strict-Transport-Security;' "${dump}" \
    || fail "${mode}: the edge passes an upstream's HSTS header through beside its own"
  [[ "$(grep -cF 'include /etc/nginx/edge/include/error-pages.conf;' "${dump}")" == "$((${#HOSTS[@]} + 1))" ]] \
    || fail "${mode}: not every vhost and the plain-HTTP listener include the neutral error pages"
  local grafana_path
  for grafana_path in /metrics /api/health /swagger; do
    grep -qE "location = ${grafana_path}[[:space:]]+\{ return 404; \}" "${dump}" \
      || fail "${mode}: Grafana's ${grafana_path} is no longer denied at the edge"
  done

  check_catalog_public "${mode}" "${dump}" "${config_dump}"

  local fonts
  fonts="$(awk '/location \^~ \/maintenance\/fonts\/ \{/,/\}/' "${dump}")"
  grep -qE '^[[:space:]]*root[[:space:]]+/usr/share/nginx/html;' <<<"${fonts}" \
    || fail "${mode}: the maintenance page's fonts are not served from disk"
  grep -q 'proxy_pass' <<<"${fonts}" \
    && fail "${mode}: the maintenance page's fonts are proxied, so they fail while the applications are down"

  echo "==> '${mode}' is valid, ${#HOSTS[@]} vhosts rendered and present, and starts clean"
}

# The protocol contract of ADR-0439 as configuration: clients get TLS 1.2/1.3 over HTTP/1.1, /2
# and /3; every upstream hop is mutual TLS 1.3 over HTTP/2 to a loopback port.
check_transport() {
  local mode="$1" dump="$2" config_dump="$3"
  if [[ "$(grep -cE '^[[:space:]]*ssl_protocols ' "${dump}")" != 1 ]] \
    || ! grep -qE '^[[:space:]]*ssl_protocols TLSv1\.2 TLSv1\.3;' "${dump}"; then
    fail "${mode}: the public listeners do not offer exactly TLS 1.2 and 1.3"
  fi
  local ciphers c
  ciphers="$(sed -nE "s/^[[:space:]]*ssl_ciphers '?([^';]+)'?;/\1/p" "${dump}")"
  [[ -n "${ciphers}" ]] || fail "${mode}: no ssl_ciphers - TLS 1.2 would offer OpenSSL's defaults"
  for c in ${ciphers//:/ }; do
    [[ "${c}" =~ ^ECDHE-(ECDSA|RSA)-(AES128-GCM-SHA256|AES256-GCM-SHA384|CHACHA20-POLY1305)$ ]] \
      || fail "${mode}: TLS 1.2 offers ${c}, which is not ECDHE with an AEAD cipher"
  done

  local listen want
  listen="$(config_section /etc/nginx/edge/include/vhost-listen.conf "${config_dump}")"
  # shellcheck disable=SC2016
  for want in 'listen 8443 ssl;' 'listen \[::\]:8443 ssl;' 'listen 8443 quic;' 'listen \[::\]:8443 quic;' \
    'http2 on;' 'http3 on;' 'add_header Alt-Svc \$alt_svc_header always;'; do
    grep -qE "^[[:space:]]*${want}\$" <<<"${listen}" || fail "${mode}: include/vhost-listen.conf lacks ${want}"
  done
  [[ "$(grep -cF 'include /etc/nginx/edge/include/vhost-listen.conf;' "${dump}")" == "${#HOSTS[@]}" ]] \
    || fail "${mode}: not every vhost listens through include/vhost-listen.conf"
  grep -qE '^[[:space:]]*listen 8443 quic reuseport default_server;' "${dump}" \
    || fail "${mode}: the default server does not own the reuseport QUIC socket"
  grep -qE '^[[:space:]]*quic_retry on;' "${dump}" || fail "${mode}: QUIC address validation is off"

  local tls
  tls="$(config_section /etc/nginx/edge/include/upstream-tls.conf "${config_dump}")"
  for want in 'proxy_ssl_protocols +TLSv1\.3;' 'proxy_ssl_certificate +/etc/tls/tls\.crt;' \
    'proxy_ssl_certificate_key +/etc/tls/tls\.key;' 'proxy_ssl_trusted_certificate +/etc/tls/ca\.crt;' \
    'proxy_ssl_verify +on;' 'proxy_ssl_server_name +on;'; do
    grep -qE "^[[:space:]]*${want}\$" <<<"${tls}" || fail "${mode}: include/upstream-tls.conf lacks ${want}"
  done
  grep -vqE 'proxy_pass +https://(frontend|keycloak|ingest|grafana);' <<<"$(grep -E '^[[:space:]]*proxy_pass ' "${dump}")" \
    && fail "${mode}: a proxy_pass leaves the four mutual-TLS upstreams"
  [[ "$(grep -cE '^[[:space:]]*proxy_ssl_name ' "${dump}")" == 4 ]] \
    || fail "${mode}: not every upstream include names the leaf it expects"
  grep -qE '^[[:space:]]*proxy_http_version 2;' <<<"$(config_section /etc/nginx/edge/nginx.conf "${config_dump}")" \
    || fail "${mode}: the upstream hops are not HTTP/2"
  local v11
  v11="$(awk '
    /^# configuration file / { file = $4; next }
    /^[[:space:]]*proxy_http_version/ && !/ 2;/ && file != "/etc/nginx/edge/include/websocket.conf:" { print file }
  ' "${config_dump}")"
  [[ -z "${v11}" ]] || fail "${mode}: ${v11} downgrades an upstream hop below HTTP/2 outside a WebSocket location"
  local servers
  servers="$(config_section /tmp/edge-conf.d/01-upstreams.conf "${config_dump}" | grep -E '^[[:space:]]*server ' || true)"
  if [[ "$(wc -l <<<"${servers}")" != 4 ]] \
    || grep -qvE '^[[:space:]]*server 127\.0\.0\.1:[0-9]+;$' <<<"${servers}"; then
    fail "${mode}: an upstream is not one loopback port: ${servers}"
  fi
}

# The public catalogue route as configuration: version pages cached in a tmpfs of their own,
# nothing else cached, no 404 kept and no stale page over a 503.
check_catalog_public() {
  local mode="$1" dump="$2" config_dump="$3"
  local relay cache_dirs dir
  relay="$(config_section /etc/nginx/edge/include/catalog-public-proxy.conf "${config_dump}")"
  [[ -n "${relay}" ]] || fail "${mode}: include/catalog-public-proxy.conf is not part of the configuration"
  local want
  # shellcheck disable=SC2016
  for want in 'limit_except GET \{ deny all; \}' 'rewrite \^\(\.\*\)\$ \$1\? break;' \
    'include /etc/nginx/edge/include/limits\.conf;' 'limit_req zone=krt_catalog_perip burst=60 nodelay;' \
    'error_page 429 @edge_catalog_429;' 'error_page 502 503 504 =503 @maintenance;' \
    'include /etc/nginx/edge/include/upstream-ingest\.conf;'; do
    grep -qE "^[[:space:]]*${want}\$" <<<"${relay}" \
      || fail "${mode}: include/catalog-public-proxy.conf lacks ${want}"
  done
  [[ "$(grep -cF 'include /etc/nginx/edge/include/catalog-public.conf;' "${dump}")" == 1 ]] \
    || fail "${mode}: the public catalogue route is not on exactly one vhost"
  [[ "$(grep -cE '^[[:space:]]*proxy_cache[[:space:]]+krt_catalog_public;' "${dump}")" == 1 ]] \
    || fail "${mode}: not exactly one location caches the public catalogue"
  [[ "$(grep -cE '^[[:space:]]*proxy_cache[[:space:]]' "${dump}")" == 1 ]] \
    || fail "${mode}: a location other than the public catalogue's version pages caches"
  # shellcheck disable=SC2016
  grep -qE '^[[:space:]]*proxy_cache_key[[:space:]]+\$host\$uri;' "${dump}" \
    || fail "${mode}: the catalogue cache key is not \$host\$uri - a query string would split it"
  grep -qE '^[[:space:]]*proxy_cache_valid[^;]*([^0-9]404|any)' "${dump}" \
    && fail "${mode}: the edge caches a 404"
  grep -qE '^[[:space:]]*proxy_cache_use_stale[^;]*(http_503|updating)' "${dump}" \
    && fail "${mode}: a stale page could mask the gateway's 503"
  grep -qE '^[[:space:]]*proxy_cache_use_stale[[:space:]]+error timeout http_502 http_504;' "${dump}" \
    || fail "${mode}: a stale page no longer stands in for an unreachable gateway"
  grep -qE '^[[:space:]]*proxy_cache_lock[[:space:]]+on;' "${dump}" || fail "${mode}: the catalogue cache does not lock a miss"
  cache_dirs="$(sed -nE 's/^[[:space:]]*proxy_cache_path[[:space:]]+([^[:space:]]+).*/\1/p' "${dump}")"
  [[ -n "${cache_dirs}" ]] || fail "${mode}: no proxy_cache_path"
  for dir in ${cache_dirs}; do
    grep -qE "^${dir}:" <<<"$(printf '%s\n' "${EDGE_TMPFS[@]}")" \
      || fail "${mode}: the cache ${dir} is not a tmpfs of its own in the edge service"
  done
}

refuses_admin() {
  local label="$1" value="$2"
  if docker run --rm --user 0:0 --network none "${ENV_ARGS[@]}" \
    -e EDGE_RENDER_ONLY=1 -e EDGE_ADMIN_ALLOW="${value}" \
    -v "$(to_native "${EDGE_DIR}"):/edge:ro" --entrypoint sh "${IMAGE}" -c '
         set -eu; cp -r /edge /etc/nginx/edge; sh /etc/nginx/edge/render-and-run.sh
       ' >/dev/null 2>&1; then
    fail "EDGE_ADMIN_ALLOW='${value}' (${label}) was ACCEPTED - it must be refused"
  fi
  echo "==> refused admin ${label}: ${value}"
}

# Recorded shapes of nginx error lines and what docker/edge/redact-error-log.awk must make of them.
REDACT_IN=(
  '2026/11/30 10:00:00 [error] 30#30: *5 client intended to send too large body: 3145728 bytes, client: 203.0.113.7, server: vhost1.check.invalid, request: "POST /members/api/search?q=Jane+Doe HTTP/2.0", host: "vhost1.check.invalid", referrer: "https://vhost1.check.invalid/members?q=Jane"'
  '2026/11/30 10:00:01 [error] 31#31: *6 upstream prematurely closed connection while reading response header from upstream, client: 203.0.113.7, server: vhost1.check.invalid, request: "GET /login/oauth2/code/keycloak?code=c0de&state=5tate HTTP/1.1", upstream: "https://172.28.3.5:18081/login/oauth2/code/keycloak?code=c0de&state=5tate", host: "vhost1.check.invalid"'
  '2026/11/30 10:00:02 [error] 31#31: *7 upstream timed out (110: Operation timed out) while reading response header from upstream, client: 203.0.113.7, server: vhost1.check.invalid, request: "GET /auth/realms/basetool/protocol/openid-connect/logout?id_token_hint=eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiJ4In0.c2lnbmF0dXJl&post_logout_redirect_uri=https%3A%2F%2Fvhost1.check.invalid HTTP/2.0", upstream: "https://172.28.4.5:18443/auth/realms/basetool/protocol/openid-connect/logout?id_token_hint=eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiJ4In0.c2lnbmF0dXJl&post_logout_redirect_uri=https%3A%2F%2Fvhost1.check.invalid", host: "vhost1.check.invalid", referrer: "https://vhost1.check.invalid/profile"'
  '2026/11/30 10:00:03 [warn] 32#32: *8 limiting requests, excess: 150.500 by zone "krt_req_perip", client: 203.0.113.7, server: vhost1.check.invalid, request: "POST /personal-inventory/blueprints/import/staged?handoff=0f6e2c HTTP/2.0", host: "vhost1.check.invalid", referrer: "https://vhost1.check.invalid/personal-inventory?handoff=0f6e2c"'
  '2026/11/30 10:00:04 [error] 32#32: *9 client intended to send too large body: 9437185 bytes, client: 203.0.113.7, server: vhost1.check.invalid, request: "POST /a?q="x" HTTP/1.1", host: "vhost1.check.invalid"'
  '2026/11/30 10:00:05 [info] 32#32: *10 client sent invalid request while reading client request line, client: 203.0.113.7, server: vhost1.check.invalid, request: "GET /members/api/search?q=Jane Do'
  '2026/11/30 10:00:06 [error] 32#32: *11 client sent invalid method, client: 203.0.113.7, server: vhost1.check.invalid, request: "GET /a?x=1"'
  '2026/11/30 10:00:07 [error] 32#32: *12 client intended to send too large body: 2097153 bytes, client: 203.0.113.7, server: vhost1.check.invalid, request: "POST /missions HTTP/2.0", host: "vhost1.check.invalid"'
  'nginx: [emerg] cannot load certificate "/etc/nginx/certs/missing.check.invalid/fullchain.pem"'
  '2026/12/23 10:00:00 [error] 31#31: *13 upstream timed out (110: Operation timed out) while reading response header from upstream, client: 203.0.113.7, server: vhost1.check.invalid, request: "GET /loadouts/code/R1KQ2M9X0D HTTP/1.1", upstream: "https://172.28.3.5:18081/loadouts/code/R1KQ2M9X0D", host: "vhost1.check.invalid", referrer: "https://vhost1.check.invalid/Trade-Routes/code/r1kq-2m9x-0d/copy?q=x"'
)
REDACT_OUT=(
  '2026/11/30 10:00:00 [error] 30#30: *5 client intended to send too large body: 3145728 bytes, client: 203.0.113.7, server: vhost1.check.invalid, request: "POST /members/api/search?*** HTTP/2.0", host: "vhost1.check.invalid", referrer: "https://vhost1.check.invalid/members?***"'
  '2026/11/30 10:00:01 [error] 31#31: *6 upstream prematurely closed connection while reading response header from upstream, client: 203.0.113.7, server: vhost1.check.invalid, request: "GET /login/oauth2/code/keycloak?*** HTTP/1.1", upstream: "https://172.28.3.5:18081/login/oauth2/code/keycloak?***", host: "vhost1.check.invalid"'
  '2026/11/30 10:00:02 [error] 31#31: *7 upstream timed out (110: Operation timed out) while reading response header from upstream, client: 203.0.113.7, server: vhost1.check.invalid, request: "GET /auth/realms/basetool/protocol/openid-connect/logout?*** HTTP/2.0", upstream: "https://172.28.4.5:18443/auth/realms/basetool/protocol/openid-connect/logout?***", host: "vhost1.check.invalid", referrer: "https://vhost1.check.invalid/profile"'
  '2026/11/30 10:00:03 [warn] 32#32: *8 limiting requests, excess: 150.500 by zone "krt_req_perip", client: 203.0.113.7, server: vhost1.check.invalid, request: "POST /personal-inventory/blueprints/import/staged?*** HTTP/2.0", host: "vhost1.check.invalid", referrer: "https://vhost1.check.invalid/personal-inventory?***"'
  '2026/11/30 10:00:04 [error] 32#32: *9 client intended to send too large body: 9437185 bytes, client: 203.0.113.7, server: vhost1.check.invalid, request: "POST /a?*** HTTP/1.1", host: "vhost1.check.invalid"'
  '2026/11/30 10:00:05 [info] 32#32: *10 client sent invalid request while reading client request line, client: 203.0.113.7, server: vhost1.check.invalid, request: "GET /members/api/search?***'
  '2026/11/30 10:00:06 [error] 32#32: *11 client sent invalid method, client: 203.0.113.7, server: vhost1.check.invalid, request: "GET /a?***"'
  '2026/11/30 10:00:07 [error] 32#32: *12 client intended to send too large body: 2097153 bytes, client: 203.0.113.7, server: vhost1.check.invalid, request: "POST /missions HTTP/2.0", host: "vhost1.check.invalid"'
  'nginx: [emerg] cannot load certificate "/etc/nginx/certs/missing.check.invalid/fullchain.pem"'
  '2026/12/23 10:00:00 [error] 31#31: *13 upstream timed out (110: Operation timed out) while reading response header from upstream, client: 203.0.113.7, server: vhost1.check.invalid, request: "GET /loadouts/code/*** HTTP/1.1", upstream: "https://172.28.3.5:18081/loadouts/code/***", host: "vhost1.check.invalid", referrer: "https://vhost1.check.invalid/Trade-Routes/code/***/copy?***"'
)

check_redaction_filter() {
  echo "==> checking the error-log redaction filter on recorded line shapes"
  ((${#REDACT_IN[@]} == ${#REDACT_OUT[@]})) || fail "the redaction cases are not in pairs"
  local -a got
  local i
  mapfile -t got < <(printf '%s\n' "${REDACT_IN[@]}" \
    | docker run --rm -i --network none -v "$(to_native "${EDGE_DIR}"):/edge:ro" \
      --entrypoint sh "${IMAGE}" -c 'exec awk -f /edge/redact-error-log.awk')
  ((${#got[@]} == ${#REDACT_IN[@]})) \
    || fail "the redaction filter returned ${#got[@]} of ${#REDACT_IN[@]} lines"
  for i in "${!REDACT_IN[@]}"; do
    [[ "${got[i]}" == "${REDACT_OUT[i]}" ]] \
      || fail "redaction case $((i + 1)) became [${got[i]}], expected [${REDACT_OUT[i]}]"
  done
  echo "==> the redaction filter masks all ${#REDACT_IN[@]} recorded shapes"
}

RT_EDGE=""
RT_ECHO=""
RT_CLIENT=""
RT_H3_CLIENT=""
RT_CLIENT_IP=""
# Request bodies the runtime check sends, in bytes: just under or just over each edge limit.
RT_SIZES=(524288 1048577 1572864 2097153 2621440 3145729 3670016 4194305 8912896 9437185 68157441)

rt_curl() {
  docker exec "${RT_CLIENT}" curl -sk --http1.1 --max-time 30 --connect-to "::${RT_EDGE}:8443" "$@" || true
}

rt_status() {
  rt_curl -o /dev/null -w '%{http_code}' "$@"
}

rt_handshake() {
  docker exec "${RT_CLIENT}" sh -c 'edge="$1" host="$2"; shift 2
    openssl s_client -connect "${edge}" -servername "${host}" "$@" </dev/null 2>&1' \
    _ "${RT_EDGE}:8443" "${RENDER[EDGE_HOST_FRONTEND]}" "$@" || true
}

rt_logs() {
  docker logs "${RT_EDGE}" >"${CERT_DIR}/rt-stdout" 2>"${CERT_DIR}/rt-stderr"
}

rt_zombies() {
  docker exec "${RT_EDGE}" sh -c 'cat /proc/[0-9]*/stat 2>/dev/null' | awk '$3 == "Z"' | wc -l
}

# A client sends every forwarding header it can; the echo upstream reports what reached it, over
# which protocol and from which client leaf.
rt_forwarding() {
  local label="$1" host="$2" client="$3" seen want
  shift 3
  seen="$(rt_curl -H 'X-Forwarded-Host: evil.check.invalid' -H 'X-Forwarded-Port: 1234' \
    -H 'X-Forwarded-For: 203.0.113.66' -H 'X-Forwarded-Prefix: /evil' -H 'X-Forwarded-Ssl: on' \
    -H 'Forwarded: for=203.0.113.66;host=evil.check.invalid' "$@")"
  for want in "host=[${host}]" "xfh=[${host}]" 'xfport=[]' 'xfproto=[https]' \
    "xff=[${RT_CLIENT_IP}]" "xrealip=[${RT_CLIENT_IP}]" 'xfprefix=[]' 'xfssl=[]' 'fwd=[]' \
    'proto=[HTTP/2.0]' 'tls=[TLSv1.3]' "client=[${client}]"; do
    grep -qF "${want}" <<<"${seen}" \
      || fail "runtime: ${label}: the upstream did not get ${want}; it got: ${seen}"
  done
}

rt_websocket() {
  local label="$1" url="$2" seen want
  seen="$(rt_curl -H 'Upgrade: websocket' -H 'Connection: Upgrade' "${url}")"
  for want in 'proto=[HTTP/1.1]' 'upgrade=[websocket]' 'conn=[upgrade]' 'tls=[TLSv1.3]'; do
    grep -qF "${want}" <<<"${seen}" || fail "runtime: ${label}: the upstream did not get ${want}; it got: ${seen}"
  done
}

rt_limit() {
  local label="$1" url="$2" accepted="$3" refused="$4" got
  got="$(rt_status --data-binary "@/tmp/body-${accepted}" "${url}")"
  [[ "${got}" == 200 ]] \
    || fail "runtime: ${label}: a ${accepted}-byte body was answered ${got}, not passed on"
  got="$(rt_status --data-binary "@/tmp/body-${refused}" "${url}")"
  [[ "${got}" == 413 ]] \
    || fail "runtime: ${label}: a ${refused}-byte body was answered ${got}, not refused with 413"
}

rt_refused_with_query() {
  local url="$1" got
  shift
  got="$(rt_status --data-binary @/tmp/body-2097153 "$@" "${url}")"
  [[ "${got}" == 413 ]] || fail "runtime: ${url} was answered ${got}, not 413"
}

# The public catalogue route against the echo upstream, which answers every /catalog/ path with
# Cache-Control: no-store, a Set-Cookie and a per-request id, and answers 503 below .../down/.
rt_catalog() {
  local host="$1" got first second want p
  local base="https://${host}/catalog/v1/public"
  local entry="${base}/manufacturers" page="${base}/manufacturers/v/1/1"

  first="$(rt_curl -D - "${page}?x=1" | tr -d '\r')"
  grep -qE '^HTTP/1\.1 200' <<<"${first}" || fail "runtime: a catalogue page was not relayed: ${first}"
  grep -qixF 'x-cache-status: MISS' <<<"${first}" || fail "runtime: the first page fetch was no cache miss: ${first}"
  grep -qF 'uri=[/catalog/v1/public/manufacturers/v/1/1]' <<<"${first}" \
    || fail "runtime: the gateway saw a query string or another path: ${first}"
  grep -qi '^set-cookie:' <<<"${first}" && fail "runtime: a catalogue page passed the gateway's Set-Cookie on"
  grep -qi '^strict-transport-security: max-age=' <<<"${first}" || fail "runtime: a catalogue page lacks HSTS: ${first}"
  grep -qixF 'alt-svc: h3=":443"; ma=86400' <<<"${first}" || fail "runtime: a catalogue page lacks Alt-Svc: ${first}"
  second="$(rt_curl -D - "${page}" | tr -d '\r')"
  grep -qixF 'x-cache-status: HIT' <<<"${second}" \
    || fail "runtime: the page without the query was not served from the cache entry with it: ${second}"
  [[ "$(grep -F 'id=[' <<<"${first}")" == "$(grep -F 'id=[' <<<"${second}")" ]] \
    || fail "runtime: the cache hit did not return the cached body"
  [[ "$(rt_status -I "${page}")" == 200 ]] || fail "runtime: HEAD on a catalogue page was refused"

  got="$(rt_curl -H 'Authorization: DPoP edgecheck' -H 'DPoP: edgecheck' -H 'Cookie: SESSION=edgecheck' \
    -H 'Accept-Language: de' "${base}/manufacturers/v/1/2")"
  for want in 'auth=[]' 'dpop=[]' 'cookie=[]' 'lang=[]'; do
    grep -qF "${want}" <<<"${got}" || fail "runtime: a catalogue page passed ${want%%=*} to the gateway: ${got}"
  done

  first="$(rt_curl -D - -H 'Authorization: DPoP edgecheck' -H 'DPoP: edgecheck' -H 'Cookie: SESSION=edgecheck' \
    -H 'Accept-Language: de' "${entry}?x=1" | tr -d '\r')"
  for want in 'uri=[/catalog/v1/public/manufacturers]' 'auth=[]' 'dpop=[]' 'cookie=[]' 'lang=[]'; do
    grep -qF "${want}" <<<"${first}" || fail "runtime: the entry point did not reach the gateway with ${want}: ${first}"
  done
  grep -qi '^x-cache-status:' <<<"${first}" && fail "runtime: the entry point went through the cache"
  second="$(rt_curl "${entry}")"
  [[ "$(grep -F 'id=[' <<<"${first}")" != "${second}" ]] || fail "runtime: the entry point was answered from a cache"

  for p in "${entry}" "${page}"; do
    [[ "$(rt_status -X POST -d x "${p}")" == 403 ]] || fail "runtime: a POST to ${p} was not refused with 403"
  done
  for p in /catalog /catalog/ /catalog/v1/public /catalog/v1/public/manufacturers/ /catalog/v1/members/manufacturers \
    /catalog/v1/public/Manufacturers /catalog/v1/public/manufacturers/v/1 /catalog/v1/public/manufacturers/v/0/1 \
    /catalog/v1/public/manufacturers/v/1/1/x; do
    got="$(rt_curl -w ' %{http_code}' "https://${host}${p}")"
    [[ "${got}" == $'Not Found\n 404' ]] || fail "runtime: ${p} was not refused by the edge itself: ${got}"
  done

  for p in 1 2; do
    got="$(rt_curl -D - "${base}/down/v/1/1" | tr -d '\r')"
    if ! grep -qE '^HTTP/1\.1 503' <<<"${got}" || ! grep -qx 'down' <<<"${got}" \
      || ! grep -qixF 'x-cache-status: MISS' <<<"${got}" || grep -qi '^x-basetool-maintenance:' <<<"${got}"; then
      fail "runtime: fetch ${p} of a page the gateway answers 503 was not that 503, uncached: ${got}"
    fi
  done

  # The dozen catalogue requests above drain from the zone at 2 r/s; then 100 requests on one
  # connection: the burst of 60 admits the first, the zone's 2 r/s hardly any of the rest.
  sleep 8
  docker exec "${RT_CLIENT}" sh -c 'edge="$1" url="$2"; set --; i=0
    while [ "${i}" -lt 99 ]; do set -- "$@" -o /dev/null "${url}"; i=$((i + 1)); done
    curl -sk --http1.1 --max-time 60 --connect-to "::${edge}:8443" -w "%{http_code}\n" "$@" \
      -D /tmp/catalog-429.head -o /tmp/catalog-429.body "${url}" >/tmp/catalog-burst.codes' \
    _ "${RT_EDGE}" "${entry}" || true
  got="$(docker exec "${RT_CLIENT}" cat /tmp/catalog-burst.codes)"
  (($(grep -c '^200$' <<<"${got}") >= 60)) || fail "runtime: the catalogue burst admitted fewer than 60 requests: $(sort <<<"${got}" | uniq -c | tr -s ' \n' ' ')"
  grep -qx 429 <<<"${got}" || fail "runtime: the catalogue zone refused nothing of a 100-request burst"
  got="$(docker exec "${RT_CLIENT}" cat /tmp/catalog-429.head /tmp/catalog-429.body | tr -d '\r')"
  for want in 'content-type: application/problem+json' 'retry-after: 1' 'cache-control: no-store'; do
    grep -qixF "${want}" <<<"${got}" || fail "runtime: the catalogue's 429 lacks ${want}: ${got}"
  done
  grep -qE '^HTTP/1\.1 429' <<<"${got}" || fail "runtime: the last request of the burst was not refused: ${got}"
  grep -qF '"code":"RATE_LIMITED"' <<<"${got}" || fail "runtime: the catalogue's 429 is not the problem document: ${got}"
  sleep 3
}

# The echo upstream: the four loopback ports of production, mutual TLS 1.3 over HTTP/2 against the
# internal CA, Grafana without a client certificate. It accepts the hybrid post-quantum group alone,
# so every hop that reaches it proves the edge offers that group to its upstreams.
write_echo_conf() {
  local leaf="$1"
  # shellcheck disable=SC2016
  printf '%s\n' \
    'pid /tmp/echo.pid;' \
    'error_log stderr warn;' \
    'events {}' \
    'http {' \
    '  access_log off;' \
    '  client_max_body_size 0;' \
    '  ssl_protocols TLSv1.3;' \
    '  ssl_ecdh_curve X25519MLKEM768;' \
    "  ssl_certificate     /check/${leaf}.crt;" \
    "  ssl_certificate_key /check/${leaf}.key;" \
    '  ssl_client_certificate /check/tls/ca.crt;' \
    '  http2 on;' \
    '  server {' \
    '    listen 127.0.0.1:18081 ssl;' \
    '    listen 127.0.0.1:18443 ssl;' \
    '    listen 127.0.0.1:11262 ssl;' \
    '    ssl_verify_client on;' \
    '    include /check/rt-echo-locations.conf;' \
    '  }' \
    '  server {' \
    '    listen 127.0.0.1:3000 ssl;' \
    '    include /check/rt-echo-locations.conf;' \
    '  }' \
    '}' >"${CERT_DIR}/rt-echo.conf"
}

check_runtime() {
  echo "==> running the edge as production does (uid 101, read-only, tmpfs) before a mutual-TLS echo upstream"
  local tag="edge-check-$$-${RANDOM}"
  local frontend="${RENDER[EDGE_HOST_FRONTEND]}" ingest="${RENDER[EDGE_HOST_INGEST]}"
  local grafana="${RENDER[EDGE_HOST_GRAFANA]}" marker="EDGECHECK-SECRET"
  local tries got v
  RT_NET="${tag}"
  RT_EDGE="${tag}-edge"
  RT_ECHO="${tag}-echo"
  RT_CLIENT="${tag}-client"
  RT_H3_CLIENT="${tag}-h3-client"
  RT_CONTAINERS=("${RT_ECHO}" "${RT_EDGE}" "${RT_CLIENT}" "${RT_H3_CLIENT}")
  docker network create "${RT_NET}" >/dev/null

  # shellcheck disable=SC2016
  printf '%s\n' \
    'location / {' \
    '  if ($arg_code) { return 444; }' \
    '  default_type text/plain;' \
    '  return 200 "host=[$http_host] xfh=[$http_x_forwarded_host] xfport=[$http_x_forwarded_port] xfproto=[$http_x_forwarded_proto] xff=[$http_x_forwarded_for] xrealip=[$http_x_real_ip] xfprefix=[$http_x_forwarded_prefix] xfssl=[$http_x_forwarded_ssl] fwd=[$http_forwarded] proto=[$server_protocol] tls=[$ssl_protocol] client=[$ssl_client_s_dn] upgrade=[$http_upgrade] conn=[$http_connection]\n";' \
    '}' \
    'location /catalog/ {' \
    '  default_type application/json;' \
    '  add_header Cache-Control "no-store" always;' \
    '  add_header Set-Cookie "edgecheck=1" always;' \
    '  return 200 "uri=[$request_uri] id=[$request_id] auth=[$http_authorization] dpop=[$http_dpop] cookie=[$http_cookie] lang=[$http_accept_language]\n";' \
    '}' \
    'location /catalog/v1/public/down/ { return 503 "down\n"; }' >"${CERT_DIR}/rt-echo-locations.conf"
  write_echo_conf upstream
  chmod a+r "${CERT_DIR}"/rt-echo*.conf

  local -a rt_run=(--network "${RT_NET}" --user 101:101 --read-only --cap-drop ALL
    --security-opt no-new-privileges:true
    --tmpfs "/var/www/acme:rw,noexec,nosuid,size=1m" --ulimit "nofile=${NOFILE}:${NOFILE}"
    -v "$(to_native "${EDGE_DIR}"):/etc/nginx/edge:ro"
    -v "$(to_native "${CERT_DIR}/vhosts"):/etc/nginx/certs:ro"
    -v "$(to_native "${CERT_DIR}/tls"):/etc/tls:ro"
    -v "$(to_native "${REPO_ROOT}/docker/maintenance/static"):/usr/share/nginx/html/maintenance:ro")
  for v in "${EDGE_TMPFS[@]}"; do rt_run+=(--tmpfs "${v}"); done
  docker run -d --name "${RT_EDGE}" "${rt_run[@]}" "${ENV_ARGS[@]}" "${IMAGE}" \
    sh -c 'exec sh /etc/nginx/edge/render-and-run.sh' >/dev/null
  # The edge reaches its upstreams on loopback, as in the host network namespace of production.
  docker run -d --name "${RT_ECHO}" --network "container:${RT_EDGE}" \
    -v "$(to_native "${CERT_DIR}"):/check:ro" --entrypoint sh "${IMAGE}" \
    -c 'exec nginx -g "daemon off;" -c /check/rt-echo.conf' >/dev/null
  docker run -d --name "${RT_CLIENT}" --network "${RT_NET}" --entrypoint sh "${CLIENT_IMAGE}" \
    -c 'exec sleep 900' >/dev/null
  docker exec "${RT_CLIENT}" sh -c 'apt-get update -qq && apt-get install -y -qq --no-install-recommends curl openssl >/dev/null' \
    || fail "runtime: the client could not install curl"
  docker run -d --name "${RT_H3_CLIENT}" --network "${RT_NET}" --entrypoint sleep "${H3_CLIENT_IMAGE}" 900 >/dev/null
  docker exec "${RT_H3_CLIENT}" sh -c 'curl -V | grep -qw HTTP3' || fail "runtime: the HTTP/3 client's curl lacks HTTP/3"
  docker exec "${RT_CLIENT}" sh -c 'for n in "$@"; do head -c "$n" /dev/zero >"/tmp/body-$n"; done' \
    _ "${RT_SIZES[@]}"
  RT_CLIENT_IP="$(docker inspect -f "{{(index .NetworkSettings.Networks \"${RT_NET}\").IPAddress}}" "${RT_CLIENT}")"

  tries=0
  until docker exec "${RT_EDGE}" sh /etc/nginx/edge/healthcheck.sh >/dev/null 2>&1 \
    && [[ "$(rt_status "https://${frontend}/missions")" == 200 ]]; do
    tries=$((tries + 1))
    if ((tries > 40)); then
      docker logs "${RT_EDGE}" 2>&1 | sed 's/^/  /'
      docker logs "${RT_ECHO}" 2>&1 | sed 's/^/  echo: /'
      fail "runtime: the edge did not become healthy before the echo upstream"
    fi
    sleep 0.5
  done
  [[ "$(docker exec "${RT_EDGE}" cat /proc/1/comm)" == nginx ]] \
    || fail "runtime: nginx is not PID 1, so the container's stop signal would not reach it"
  rt_logs
  grep -qF 'the error log runs through the redaction filter' "${CERT_DIR}/rt-stdout" \
    || fail "runtime: render-and-run.sh did not start the redaction filter"
  if grep -qE '\[(warn|alert|emerg)\]' "${CERT_DIR}/rt-stderr"; then
    sed 's/^/  /' "${CERT_DIR}/rt-stderr"
    fail "runtime: the edge logged a warning or worse when it started"
  fi

  echo "==> runtime: every upstream gets the edge's forwarding headers over mutual TLS 1.3 and HTTP/2"
  rt_forwarding 'frontend pages' "${frontend}" 'CN=edge' "https://${frontend}/missions"
  rt_forwarding 'frontend static assets' "${frontend}" 'CN=edge' "https://${frontend}/js/app.js"
  rt_forwarding 'the P4K import' "${frontend}" 'CN=edge' "https://${frontend}/admin/p4k-import/jobs"
  rt_forwarding 'the ship import' "${frontend}" 'CN=edge' "https://${frontend}/hangar/import/ships"
  rt_forwarding 'Keycloak' "${frontend}" 'CN=edge' "https://${frontend}/auth/realms/basetool/account"
  rt_forwarding 'the token endpoint' "${frontend}" 'CN=edge' -d 'grant_type=x' \
    "https://${frontend}/auth/realms/basetool/protocol/openid-connect/token"
  rt_forwarding 'ingest' "${ingest}" 'CN=edge' "https://${ingest}/exchange"
  rt_forwarding 'Grafana' "${grafana}" '' "https://${grafana}/d/x"

  echo "==> runtime: a WebSocket upgrade travels as HTTP/1.1, every other request as HTTP/2"
  rt_websocket 'the live-sync channel' "https://${frontend}/ws/sync"
  rt_websocket 'Grafana Live' "https://${grafana}/api/live/ws"
  got="$(rt_curl -H 'Upgrade: websocket' -H 'Connection: Upgrade' "https://${frontend}/missions")"
  if ! grep -qF 'proto=[HTTP/2.0]' <<<"${got}" || ! grep -qF 'upgrade=[]' <<<"${got}"; then
    fail "runtime: an upgrade outside a WebSocket location reached the upstream: ${got}"
  fi

  echo "==> runtime: the public catalogue caches version pages alone, drops queries and credentials, limits and refuses"
  rt_catalog "${ingest}"

  echo "==> runtime: clients speak HTTP/1.1, HTTP/2 and HTTP/3 over TLS 1.2 or 1.3, on X25519MLKEM768 or X25519"
  local version
  for version in 1.1 2 3; do
    local flag="--http${version}"
    [[ "${version}" == 3 ]] && flag='--http3-only'
    got="$(docker exec "${RT_H3_CLIENT}" curl -sk "${flag}" --max-time 30 --connect-to "::${RT_EDGE}:8443" \
      -o /dev/null -w '%{http_code} %{http_version}' "https://${frontend}/missions" || true)"
    [[ "${got}" == "200 ${version}" ]] || fail "runtime: an HTTP/${version} request was answered [${got}]"
  done
  got="$(rt_curl -D - -o /dev/null "https://${frontend}/missions" | tr -d '\r')"
  grep -qixF 'alt-svc: h3=":443"; ma=86400' <<<"${got}" || fail "runtime: no Alt-Svc announces HTTP/3: ${got}"
  [[ "$(rt_status --tlsv1.2 --tls-max 1.2 "https://${frontend}/missions")" == 200 ]] \
    || fail "runtime: a TLS 1.2 client was refused"
  [[ "$(rt_status --tlsv1.3 "https://${frontend}/missions")" == 200 ]] || fail "runtime: a TLS 1.3 client was refused"
  got="$(rt_handshake -tls1_3 -groups X25519MLKEM768 -brief)"
  grep -qF 'Negotiated TLS1.3 group: X25519MLKEM768' <<<"${got}" \
    || fail "runtime: a TLS 1.3 client offering only X25519MLKEM768 did not negotiate it: ${got}"
  got="$(rt_handshake -quic -alpn h3 -groups X25519MLKEM768 -brief)"
  grep -qF 'Protocol version: QUICv1' <<<"${got}" \
    || fail "runtime: a QUIC client offering only X25519MLKEM768 was refused: ${got}"
  # s_client names a classical group on its "Peer Temp Key" line and a hybrid one on its own line.
  got="$(rt_handshake -tls1_3 -groups X25519 -brief)"
  grep -qF 'Peer Temp Key: X25519,' <<<"${got}" \
    || fail "runtime: a TLS 1.3 client without the hybrid group lost its X25519 fallback: ${got}"
  [[ "$(rt_status --tlsv1.2 --tls-max 1.2 --ciphers ECDHE-ECDSA-AES128-GCM-SHA256 "https://${frontend}/missions")" == 200 ]] \
    || fail "runtime: TLS 1.2 refused ECDHE-ECDSA-AES128-GCM-SHA256"
  # The alert comes from the edge: the client offers the protocol or suite at security level 0.
  got="$(rt_handshake -tls1_2 -cipher 'ECDHE-ECDSA-AES128-SHA:@SECLEVEL=0')"
  grep -qF 'alert handshake failure' <<<"${got}" || fail "runtime: TLS 1.2 did not refuse a CBC suite: ${got}"
  got="$(rt_handshake -tls1_1 -cipher 'DEFAULT:@SECLEVEL=0')"
  grep -qF 'alert protocol version' <<<"${got}" || fail "runtime: the edge did not refuse TLS 1.1: ${got}"

  echo "==> runtime: the Keycloak admin console answers only the SSH tunnel's loopback"
  [[ "$(rt_status "https://${frontend}/auth/admin/master/console/")" == 403 ]] \
    || fail "runtime: the admin console answered a container-network client"
  got="$(docker exec "${RT_ECHO}" curl -sk --http2 --max-time 30 -o /dev/null -w '%{http_code}' \
    --resolve "${frontend}:8443:127.0.0.1" "https://${frontend}:8443/auth/admin/master/console/" || true)"
  [[ "${got}" == 200 ]] || fail "runtime: the admin console answered the loopback tunnel with ${got}"

  echo "==> runtime: each location admits its own body size and no more"
  rt_limit 'frontend pages (2m)' "https://${frontend}/missions" 1572864 2097153
  rt_limit 'Keycloak (1m)' "https://${frontend}/auth/realms/basetool/login-actions/authenticate" \
    524288 1048577
  rt_limit 'the token endpoint (1m)' \
    "https://${frontend}/auth/realms/basetool/protocol/openid-connect/token" 524288 1048577
  rt_limit 'the refinery import (3m)' "https://${frontend}/refinery-orders/import" 2621440 3145729
  rt_limit 'the ship import (9m)' "https://${frontend}/hangar/import/ships" 8912896 9437185
  rt_limit 'the blueprint import (9m)' \
    "https://${frontend}/personal-inventory/blueprints/import/preview" 8912896 9437185
  rt_limit 'the blueprint apply (9m)' \
    "https://${frontend}/personal-inventory/blueprints/import/apply" 8912896 9437185
  rt_limit 'the admin blueprint import (9m)' \
    "https://${frontend}/admin/personal-blueprints/00000000-0000-0000-0000-000000000009/import/preview" \
    8912896 9437185
  rt_limit 'the admin blueprint apply (9m)' \
    "https://${frontend}/admin/personal-blueprints/00000000-0000-0000-0000-000000000009/import/apply" \
    8912896 9437185
  rt_limit 'the P4K import (65m)' "https://${frontend}/admin/p4k-import/jobs" 3670016 68157441
  rt_limit 'ingest (2m)' "https://${ingest}/exchange" 1572864 2097153
  rt_limit 'Grafana (4m)' "https://${grafana}/api/dashboards/db" 3670016 4194305
  sleep 1
  rt_logs
  grep -qF 'buffered to a temporary file /var/cache/nginx/client_body/' "${CERT_DIR}/rt-stderr" \
    || fail "runtime: a buffered upload did not land in the /var/cache/nginx tmpfs"
  grep -qF '/admin/p4k-import/jobs' <<<"$(grep -F 'buffered to a temporary file' "${CERT_DIR}/rt-stderr" || true)" \
    && fail "runtime: the P4K import was buffered in the edge instead of streamed to the frontend"

  echo "==> runtime: error lines reach stderr with their query values masked"
  rt_refused_with_query "https://${frontend}/members/api/search?q=${marker}-query" \
    -H "Referer: https://${frontend}/members?q=${marker}-referrer"
  rt_status "https://${frontend}/broken?code=${marker}-upstream" >/dev/null
  rt_status "https://${frontend}/ws/sync?code=${marker}-websocket" >/dev/null
  rt_refused_with_query "https://${frontend}/loadouts/code/${marker}-refused" \
    -H "Referer: https://${frontend}/trade-routes/code/${marker}-shared"
  rt_status -H "Referer: https://${frontend}/loadouts/code/${marker}-shared" \
    "https://${frontend}/trade-routes/code/${marker}-opened" >/dev/null
  sleep 1
  rt_logs
  grep -qF 'request: "POST /members/api/search?*** HTTP/1.1"' "${CERT_DIR}/rt-stderr" \
    || fail "runtime: the refused request's error line is missing or unmasked on stderr"
  grep -qF "referrer: \"https://${frontend}/members?***\"" "${CERT_DIR}/rt-stderr" \
    || fail "runtime: the referrer of an error line is not masked"
  # An HTTP/2 hop names only the upstream's address; an HTTP/1.1 hop names its URL as well.
  grep -qF 'request: "GET /broken?*** HTTP/1.1", upstream: "https://127.0.0.1:18081"' "${CERT_DIR}/rt-stderr" \
    || fail "runtime: the failed HTTP/2 hop left no masked error line: $(grep -F /broken "${CERT_DIR}/rt-stderr")"
  grep -qE 'upstream: "https://127\.0\.0\.1:18081/ws/sync\?\*\*\*"' "${CERT_DIR}/rt-stderr" \
    || fail "runtime: the upstream URL of an error line is missing or unmasked: $(grep -F /ws/sync "${CERT_DIR}/rt-stderr")"
  grep -qF 'client intended to send too large body' "${CERT_DIR}/rt-stdout" \
    && fail "runtime: an error line went to stdout, the access log"
  grep -qF '"POST /members/api/search HTTP/1.1" 413' "${CERT_DIR}/rt-stdout" \
    || fail "runtime: the access log lost the refused request"
  grep -qF "\"GET /trade-routes/code/*** HTTP/1.1\"" "${CERT_DIR}/rt-stdout" \
    || fail "runtime: the access log lost a share link or its masked form"
  grep -qF "\"https://${frontend}/loadouts/code/***\"" "${CERT_DIR}/rt-stdout" \
    || fail "runtime: the access log lost the masked referrer of a share link"
  grep -qF 'request: "POST /loadouts/code/*** HTTP/1.1"' "${CERT_DIR}/rt-stderr" \
    || fail "runtime: the error line of a share link is missing or unmasked"
  grep -qF "${marker}" "${CERT_DIR}/rt-stdout" "${CERT_DIR}/rt-stderr" \
    && fail "runtime: a query value or a share code reached the container's output"

  echo "==> runtime: an access line ends with the negotiated key-exchange group, or '-' without TLS"
  local kex spec tag transport proto
  local -a kex_specs=('h2 --http2 HTTP/2.0' 'h3 --http3-only HTTP/3.0')
  for kex in X25519MLKEM768 X25519; do
    for spec in "${kex_specs[@]}"; do
      read -r tag transport proto <<<"${spec}"
      docker exec "${RT_H3_CLIENT}" curl -sk "${transport}" --curves "${kex}" --max-time 30 \
        --connect-to "::${RT_EDGE}:8443" -o /dev/null "https://${frontend}/kex-${kex}-${tag}" || true
    done
  done
  docker exec "${RT_CLIENT}" curl -s --max-time 30 -o /dev/null -H "Host: ${frontend}" \
    "http://${RT_EDGE}:8080/kex-plain" || true
  sleep 1
  rt_logs
  for kex in X25519MLKEM768 X25519; do
    for spec in "${kex_specs[@]}"; do
      read -r tag transport proto <<<"${spec}"
      grep -qE "\"GET /kex-${kex}-${tag} ${proto}\" 200 [0-9]+ \"[^\"]*\" \"[^\"]*\" - ${frontend} ${kex}\$" \
        "${CERT_DIR}/rt-stdout" \
        || fail "runtime: a ${proto} request over ${kex} did not end its access line with ${kex}: $(grep -F "/kex-${kex}-${tag}" "${CERT_DIR}/rt-stdout")"
    done
  done
  grep -qE "\"GET /kex-plain HTTP/1\.1\" [0-9]{3} [0-9]+ \"[^\"]*\" \"[^\"]*\" - ${frontend} -\$" "${CERT_DIR}/rt-stdout" \
    || fail "runtime: a plain-HTTP access line does not end with '-': $(grep -F /kex-plain "${CERT_DIR}/rt-stdout")"

  echo "==> runtime: an upstream leaf from another CA is refused"
  write_echo_conf upstream-stranger
  docker exec "${RT_ECHO}" nginx -s reload -c /check/rt-echo.conf >/dev/null 2>&1 \
    || fail "runtime: the echo upstream did not take the stranger leaf"
  sleep 1
  got="$(rt_curl -D - -o /dev/null "https://${frontend}/missions" | tr -d '\r')"
  if ! grep -qE '^HTTP/1\.1 503' <<<"${got}" || ! grep -qixF 'x-basetool-maintenance: 1' <<<"${got}"; then
    fail "runtime: the edge passed a request to an upstream it cannot verify: ${got}"
  fi
  grep -qixF 'alt-svc: h3=":443"; ma=86400' <<<"${got}" \
    || fail "runtime: the maintenance page does not announce HTTP/3: ${got}"
  rt_logs
  grep -qF 'upstream SSL certificate verify error' "${CERT_DIR}/rt-stderr" \
    || fail "runtime: the refused upstream leaf left no verify error in the log"
  write_echo_conf upstream
  docker exec "${RT_ECHO}" nginx -s reload -c /check/rt-echo.conf >/dev/null 2>&1 \
    || fail "runtime: the echo upstream did not return to the internal leaf"
  sleep 1
  [[ "$(rt_status "https://${frontend}/missions")" == 200 ]] || fail "runtime: the edge did not recover"

  echo "==> runtime: a filter that dies is started again"
  docker exec "${RT_EDGE}" pkill -f redact-error-log.awk || fail "runtime: no redaction filter runs"
  sleep 2
  rt_refused_with_query "https://${frontend}/restarted?q=${marker}-restart"
  echo "==> runtime: reload.sh keeps the error log on the filter"
  docker exec "${RT_EDGE}" sh /etc/nginx/edge/reload.sh >/dev/null 2>&1 \
    || fail "runtime: reload.sh failed on the running edge"
  sleep 1
  rt_refused_with_query "https://${frontend}/reloaded?q=${marker}-reload"
  sleep 1
  rt_logs
  grep -qF 'the error-log filter exited' "${CERT_DIR}/rt-stderr" \
    || fail "runtime: the filter's exit was not logged"
  for v in restarted reloaded; do
    grep -qF "request: \"POST /${v}?*** HTTP/1.1\"" "${CERT_DIR}/rt-stderr" \
      || fail "runtime: no masked error line for /${v}"
  done
  grep -qF "${marker}" "${CERT_DIR}/rt-stdout" "${CERT_DIR}/rt-stderr" \
    && fail "runtime: a query value reached the container's output after a restart or reload"

  echo "==> runtime: without any filter the edge keeps serving and turns unhealthy"
  docker exec "${RT_EDGE}" pkill -f error-log-filter.sh || fail "runtime: no filter loop runs"
  docker exec "${RT_EDGE}" pkill -f redact-error-log.awk || fail "runtime: no redaction filter runs"
  sleep 1
  docker exec "${RT_EDGE}" sh /etc/nginx/edge/healthcheck.sh >/dev/null 2>&1 \
    && fail "runtime: the healthcheck passes while no filter reads the error log"
  [[ "$(docker exec "${RT_EDGE}" wget -q -O - http://127.0.0.1:8081/healthz)" == ok ]] \
    || fail "runtime: the health listener stopped answering when the filter died"
  got="$(rt_status "https://${frontend}/missions")"
  [[ "${got}" == 200 ]] || fail "runtime: the edge answered ${got} once the filter died"
  rt_refused_with_query "https://${frontend}/unread?q=${marker}-unread"
  (($(rt_zombies) == 0)) || fail "runtime: a zombie is left in the edge - its PID 1 does not reap"

  echo "==> runtime: a start that fails on the configuration says why on stderr"
  local -a broken_env=()
  for v in "${EDGE_VARS[@]}"; do
    if [[ "${v}" == EDGE_HOST_GRAFANA ]]; then
      broken_env+=(-e "${v}=missing.check.invalid")
    else
      broken_env+=(-e "${v}=${RENDER[${v}]}")
    fi
  done
  local failed rc=0
  failed="$(docker run --rm "${rt_run[@]}" "${broken_env[@]}" "${IMAGE}" \
    sh -c 'exec sh /etc/nginx/edge/render-and-run.sh' 2>&1)" || rc=$?
  ((rc != 0)) || fail "runtime: the edge started without a vhost certificate"
  if ! grep -qF '[emerg]' <<<"${failed}" || ! grep -qF 'missing.check.invalid' <<<"${failed}"; then
    fail "runtime: the failed start did not say why: ${failed}"
  fi

  echo "==> runtime: transport, forwarding, the catalogue route, body limits, redaction, filter restart, reload and failure all hold"
}

check_redaction_filter

check_mode plain ''
check_mode admin-extra '10.0.0.7 2001:db8::7'

check_runtime

refuses_admin 'a prefix' '10.0.0.0/8'
refuses_admin 'an IPv4 wildcard' '0.0.0.0'
refuses_admin 'an IPv6 wildcard' '::'
refuses_admin 'one good and one bad address' '10.0.0.7 192.168.0.0/16'

echo "==> edge configuration is valid in both shapes and holds at runtime"
