#!/usr/bin/env bash
set -euo pipefail

export MSYS2_ARG_CONV_EXCL='/CN='

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
EDGE_DIR="${REPO_ROOT}/docker/edge"
IMAGE="$(sed -n 's/^[[:space:]]*image:[[:space:]]*\(nginx\/nginx-unprivileged:[^[:space:]]*\).*/\1/p' "${REPO_ROOT}/docker-compose.yml" | head -1)"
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

mapfile -t EDGE_VARS < <(
  # shellcheck disable=SC2016
  grep -rhoE '\$\{EDGE_HOST_[A-Z_]+\}' "${EDGE_DIR}" | tr -d '${}' | sort -u
)
((${#EDGE_VARS[@]} > 0)) || {
  echo "FAIL: no \${EDGE_HOST_*} reference under ${EDGE_DIR} — are the vhost templates still templates?"
  exit 1
}

missing=()
for v in "${EDGE_VARS[@]}"; do
  grep -qE "^[[:space:]]+${v}:" "${REPO_ROOT}/docker-compose.yml" || missing+=("${v}")
done
if ((${#missing[@]} > 0)); then
  echo "FAIL: the edge templates use variables docker-compose.yml does not pass: ${missing[*]}"
  exit 1
fi

grep -qE '^[[:space:]]+ACME_HOSTS:' "${REPO_ROOT}/docker-compose.yml" || {
  echo "FAIL: docker-compose.yml no longer passes ACME_HOSTS to the acme service"
  exit 1
}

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

echo "==> minting throwaway certificates for ${#HOSTS[@]} hosts"
for h in "${HOSTS[@]}"; do
  mkdir -p "${CERT_DIR}/${h}"
  openssl req -x509 -newkey rsa:2048 -nodes -days 1 \
    -subj "/CN=${h}" \
    -keyout "${CERT_DIR}/${h}/privkey.pem" \
    -out "${CERT_DIR}/${h}/fullchain.pem" >/dev/null 2>&1
done

cp "${CERT_DIR}/${HOSTS[0]}/fullchain.pem" "${CERT_DIR}/upstream-ca.crt"

openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj "/CN=grafana" \
  -addext "subjectAltName=DNS:grafana" \
  -keyout "${CERT_DIR}/grafana-upstream.key" -out "${CERT_DIR}/grafana-upstream.crt" >/dev/null 2>&1
rm -f "${CERT_DIR}/grafana-upstream.key"

openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj "/CN=frontend" \
  -addext "subjectAltName=DNS:frontend,DNS:keycloak,DNS:ingest,DNS:grafana" \
  -keyout "${CERT_DIR}/rt-upstream.key" -out "${CERT_DIR}/rt-upstream.crt" >/dev/null 2>&1
# The runtime check's containers run as the edge's uid 101, not as the user that minted the files.
chmod -R a+rX "${CERT_DIR}"

echo "==> validating ${EDGE_DIR} with ${IMAGE}"

to_native() { if command -v cygpath >/dev/null 2>&1; then cygpath -m "$1"; else printf '%s' "$1"; fi; }

NOFILE="$(awk '
  /^  [a-z0-9-]+:$/ { in_edge = ($0 == "  edge:") }
  in_edge && /^ *soft:/ { print $2; exit }
' "${REPO_ROOT}/docker-compose.yml")"
[[ -n "${NOFILE}" ]] \
  || {
    echo "FAIL: the edge service declares no ulimits.nofile.soft"
    exit 1
  }

mapfile -t EDGE_TMPFS < <(awk '
  /^  [a-z0-9-]+:$/ { in_edge = ($0 == "  edge:") }
  in_edge && /^    tmpfs:$/ { in_tmpfs = 1; next }
  in_edge && in_tmpfs && /^      - / { sub(/^      - /, ""); print; next }
  in_tmpfs && !/^      #/ { in_tmpfs = 0 }
' "${REPO_ROOT}/docker-compose.yml")
((${#EDGE_TMPFS[@]} > 0)) \
  || {
    echo "FAIL: the edge service declares no tmpfs"
    exit 1
  }

ENV_ARGS=()
for v in "${EDGE_VARS[@]}"; do ENV_ARGS+=(-e "${v}=${RENDER[${v}]}"); done

fail() {
  echo "FAIL: $*"
  exit 1
}

# The non-comment lines of one file's section in an `nginx -T` dump.
config_section() {
  local file="$1" dump_file="$2"
  awk -v want="# configuration file ${file}:" '
    /^# configuration file / { in_file = ($0 == want); next }
    in_file && !/^[[:space:]]*(#|$)/ { print }
  ' "${dump_file}"
}

check_mode() {
  local mode="$1" trusted="$2" grafana_verify="${3:-off}"
  local out="${CERT_DIR}/${mode}-nginx-t.out"
  echo "==> validating the '${mode}' shape"

  docker run --rm --user 0:0 --network none \
    "${ENV_ARGS[@]}" -e EDGE_RENDER_ONLY=1 -e EDGE_TRUSTED_PROXY="${trusted}" --ulimit "nofile=${NOFILE}:${NOFILE}" \
    -e EDGE_GRAFANA_UPSTREAM_VERIFY="${grafana_verify}" \
    -v "$(to_native "${EDGE_DIR}"):/edge:ro" \
    -v "$(to_native "${CERT_DIR}"):/certs:ro" \
    --entrypoint sh \
    "${IMAGE}" -c '
  set -eu
  cp -r /edge /etc/nginx/edge
  cp -r /certs /etc/nginx/certs
  mv /etc/nginx/certs/upstream-ca.crt /etc/nginx/upstream-ca.crt
  mv /etc/nginx/certs/grafana-upstream.crt /etc/nginx/grafana-upstream.crt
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
  if grep -q '\[warn\]' "${CERT_DIR}/${mode}-warnings"; then
    echo "FAIL: nginx -t emitted a warning (shown above). Fix it or state why it is acceptable."
    exit 1
  fi

  for h in "${HOSTS[@]}"; do
    grep -qF "server_name ${h};" "${out}" \
      || {
        echo "FAIL: ${h} is missing from the assembled configuration"
        exit 1
      }
  done

  sed -n '/@@@RUNTIME@@@/,$p' "${out}" >"${CERT_DIR}/${mode}-runtime.out"
  if grep -qE '\[(warn|alert|emerg)\]' "${CERT_DIR}/${mode}-runtime.out"; then
    echo "FAIL: the edge logged a warning or worse when it actually started:"
    grep -E '\[(warn|alert|emerg)\]' "${CERT_DIR}/${mode}-runtime.out" | sed 's/^/  /'
    exit 1
  fi
  grep -qF '@@@RELOAD-OK@@@' "${CERT_DIR}/${mode}-runtime.out" \
    || {
      echo "FAIL: ${mode}: reload.sh did not reload the running edge in place"
      exit 1
    }

  local dump="${CERT_DIR}/${mode}-directives"
  grep -vE '^[[:space:]]*#' "${out}" >"${dump}"

  if [[ -n "${trusted}" ]]; then
    grep -qE 'listen .*proxy_protocol' "${dump}" \
      || {
        echo "FAIL: ${mode}: no listener speaks proxy_protocol"
        exit 1
      }
    local _tp
    for _tp in ${trusted}; do
      grep -qF "set_real_ip_from ${_tp};" "${dump}" \
        || {
          echo "FAIL: ${mode}: ${_tp} is not trusted - the client address is not restored from the header"
          exit 1
        }
    done
    [[ "$(grep -cF 'set_real_ip_from ' "${dump}")" == "$(wc -w <<<"${trusted}")" ]] \
      || {
        echo "FAIL: ${mode}: the rendered set_real_ip_from count does not match EDGE_TRUSTED_PROXY"
        exit 1
      }
    grep -qF 'real_ip_header proxy_protocol;' "${dump}" \
      || {
        echo "FAIL: ${mode}: real_ip_header is not set to proxy_protocol"
        exit 1
      }
  else
    grep -qE 'listen .*proxy_protocol' "${dump}" \
      && {
        echo "FAIL: ${mode}: a listener speaks proxy_protocol with no front end configured"
        exit 1
      }
    grep -qF 'set_real_ip_from' "${dump}" \
      && {
        echo "FAIL: ${mode}: a header is trusted with nothing in front of the edge"
        exit 1
      }
  fi

  local gz
  gz="$(grep -E '^[[:space:]]*gzip_types ' "${dump}" || true)"
  [[ -n "${gz}" ]] || {
    echo "FAIL: ${mode}: no gzip_types - the edge compresses text/html only"
    exit 1
  }
  local gz_list t
  gz_list="$(tr -s ' ;\t' '\n' <<<"${gz}")"
  for t in text/css text/javascript application/javascript application/json image/svg+xml; do
    grep -qxF "${t}" <<<"${gz_list}" \
      || {
        echo "FAIL: ${mode}: gzip_types does not list ${t}"
        exit 1
      }
  done
  grep -qxF 'text/event-stream' <<<"${gz_list}" \
    && {
      echo "FAIL: ${mode}: gzip_types lists text/event-stream - gzip would buffer the SSE streams"
      exit 1
    }
  grep -qE '^[[:space:]]*gzip_vary on;' "${dump}" \
    || {
      echo "FAIL: ${mode}: gzip_vary is not on"
      exit 1
    }

  grep -qE '^[[:space:]]*access_log /dev/stdout krt_no_query;' "${dump}" \
    || {
      echo "FAIL: ${mode}: the access log does not use the query-free krt_no_query format"
      exit 1
    }
  grep -E '^[[:space:]]*access_log ' "${dump}" | grep -vqE 'access_log (off|/dev/stdout krt_no_query);' \
    && {
      echo "FAIL: ${mode}: an access_log uses another format - it would log query strings"
      exit 1
    }
  local fmt
  fmt="$(awk '/log_format krt_no_query/,/;$/' "${dump}")"
  [[ -n "${fmt}" ]] || {
    echo "FAIL: ${mode}: the krt_no_query log format is missing"
    exit 1
  }
  # shellcheck disable=SC2016
  grep -qE '\$(request|request_uri|args|query_string|http_referer)([^_a-z]|$)' <<<"${fmt}" \
    && {
      echo "FAIL: ${mode}: the krt_no_query format logs the query string or the raw referrer"
      exit 1
    }

  local config_dump="${CERT_DIR}/${mode}-config-dump"
  sed -n '/@@@CONFIG-DUMP@@@/,/@@@RUNTIME@@@/p' "${out}" >"${config_dump}"

  grep -qE '^[[:space:]]*error_log stderr warn;' "${dump}" \
    || fail "${mode}: the error log does not go to stderr, the redaction filter's FIFO"
  [[ "$(grep -cE '^[[:space:]]*error_log ' "${dump}")" == 1 ]] \
    || fail "${mode}: a second error_log would write past the redaction filter"

  config_section /etc/nginx/edge/nginx.conf "${config_dump}" \
    | grep -qE '^[[:space:]]*client_max_body_size 1m;' \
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
      !(file == "/etc/nginx/edge/nginx.conf:" && /Accept-Encoding/) { print file " " $0 }
  ' "${config_dump}")"
  [[ -z "${stray}" ]] \
    || fail "${mode}: a proxy_set_header outside proxy-common.conf drops the forwarding set there: ${stray}"
  local unprotected
  unprotected="$(awk '
    function report() { if (file != "" && pass && !common) print file }
    /^# configuration file / { report(); file = $4; pass = 0; common = 0; next }
    /^[[:space:]]*#/ { next }
    /proxy_pass / { pass = 1 }
    /include \/etc\/nginx\/edge\/include\/proxy-common\.conf;/ { common = 1 }
    END { report() }
  ' "${config_dump}")"
  [[ -z "${unprotected}" ]] \
    || fail "${mode}: ${unprotected} proxies without the forwarding headers of proxy-common.conf"

  awk '/listen 127.0.0.1:8081/,/^}/' "${dump}" | grep -q 'proxy_protocol' \
    && {
      echo "FAIL: ${mode}: the health listener speaks proxy_protocol"
      exit 1
    }
  grep -qE 'listen (127\.0\.0\.1|\[::1\]):8081;' "${dump}" \
    || {
      echo "FAIL: ${mode}: the loopback health listener is missing"
      exit 1
    }

  local allow_list
  allow_list="$(awk '
    /^# configuration file / { in_file = ($4 == "/etc/nginx/edge/include/admin-allow.conf:"); next }
    in_file && !/^[[:space:]]*(#|$)/ { sub(/^[[:space:]]+/, ""); print }
  ' "${out}")"
  grep -qxF 'allow 172.28.15.1;' <<<"${allow_list}" \
    || {
      echo "FAIL: ${mode}: the ingress-gateway grant is missing from include/admin-allow.conf"
      exit 1
    }
  [[ "$(tail -n 1 <<<"${allow_list}")" == 'deny all;' ]] \
    || {
      echo "FAIL: ${mode}: include/admin-allow.conf lost its load-bearing closing 'deny all'"
      exit 1
    }

  local admin_location admin
  for admin_location in '/auth/admin' '/auth/realms/master'; do
    admin="$(awk -v start="location ^~ ${admin_location} {" '
      index($0, start) { found = 1 }
      found { print }
      found && /^[[:space:]]*}/ { exit }
    ' "${dump}")"
    [[ -n "${admin}" ]] \
      || {
        echo "FAIL: ${mode}: there is no location ^~ ${admin_location} - the Keycloak admin surface is open"
        exit 1
      }
    grep -qF 'include /etc/nginx/edge/include/admin-allow.conf;' <<<"${admin}" \
      || {
        echo "FAIL: ${mode}: ${admin_location} does not include the admin allow-list"
        exit 1
      }
    if [[ -n "${trusted}" ]]; then
      grep -q 'allow 127.0.0.1;' <<<"${admin}" \
        || {
          echo "FAIL: ${mode}: ${admin_location} does not admit the tunnel's loopback address - this is the #1885 lockout, reintroduced"
          exit 1
        }
      grep -q 'allow ::1;' <<<"${admin}" \
        || {
          echo "FAIL: ${mode}: ${admin_location} admits 127.0.0.1 but not ::1 - one word of the ssh command would decide whether the console opens"
          exit 1
        }
    else
      grep -q 'allow 127.0.0.1;' <<<"${admin}" \
        && {
          echo "FAIL: ${mode}: ${admin_location} grants loopback on a listener where it is not the tunnel"
          exit 1
        }
    fi
  done

  grep -qE '^[[:space:]]*proxy_hide_header Strict-Transport-Security;' "${dump}" \
    || {
      echo "FAIL: ${mode}: the edge passes an upstream's HSTS header through beside its own"
      exit 1
    }
  [[ "$(grep -cF 'include /etc/nginx/edge/include/error-pages.conf;' "${dump}")" == "$((${#HOSTS[@]} + 1))" ]] \
    || {
      echo "FAIL: ${mode}: not every vhost and the plain-HTTP listener include the neutral error pages"
      exit 1
    }
  local grafana_path
  for grafana_path in /metrics /api/health /swagger; do
    grep -qE "location = ${grafana_path}[[:space:]]+\{ return 404; \}" "${dump}" \
      || {
        echo "FAIL: ${mode}: Grafana's ${grafana_path} is no longer denied at the edge"
        exit 1
      }
  done

  local fonts
  fonts="$(awk '/location \^~ \/maintenance\/fonts\/ \{/,/\}/' "${dump}")"
  grep -qE '^[[:space:]]*root[[:space:]]+/usr/share/nginx/html;' <<<"${fonts}" \
    || {
      echo "FAIL: ${mode}: the maintenance page's fonts are not served from disk"
      exit 1
    }
  grep -q 'proxy_pass' <<<"${fonts}" \
    && {
      echo "FAIL: ${mode}: the maintenance page's fonts are proxied, so they fail while the applications are down"
      exit 1
    }

  local gtls='include /etc/nginx/edge/include/upstream-grafana-tls.conf;'
  if [[ "${grafana_verify}" == "on" ]]; then
    grep -qF "${gtls}" "${dump}" \
      || {
        echo "FAIL: ${mode}: EDGE_GRAFANA_UPSTREAM_VERIFY=on but the Grafana location does not include its TLS block"
        exit 1
      }
    grep -qE '^[[:space:]]*proxy_ssl_trusted_certificate /etc/nginx/grafana-upstream.crt;' "${dump}" \
      || {
        echo "FAIL: ${mode}: the Grafana upstream is not anchored on Grafana's own certificate"
        exit 1
      }
    grep -qE '^[[:space:]]*proxy_ssl_name[[:space:]]+grafana;' "${dump}" \
      || {
        echo "FAIL: ${mode}: the Grafana upstream does not check the name grafana"
        exit 1
      }
  else
    grep -qF "${gtls}" "${dump}" \
      && {
        echo "FAIL: ${mode}: the Grafana upstream is verified although EDGE_GRAFANA_UPSTREAM_VERIFY is off"
        exit 1
      }
  fi
  [[ "$(grep -cE '^[[:space:]]*proxy_ssl_trusted_certificate /etc/nginx/grafana-upstream.crt;' "${dump}")" -le 1 ]] \
    || {
      echo "FAIL: ${mode}: Grafana's certificate is an anchor in more than one place"
      exit 1
    }

  echo "==> '${mode}' is valid, ${#HOSTS[@]} vhosts rendered and present, and starts clean"
}

refuses() {
  local label="$1" value="$2"
  if docker run --rm --user 0:0 --network none "${ENV_ARGS[@]}" -e EDGE_RENDER_ONLY=1 -e EDGE_TRUSTED_PROXY="${value}" -v "$(to_native "${EDGE_DIR}"):/edge:ro" --entrypoint sh "${IMAGE}" -c '
         set -eu; cp -r /edge /etc/nginx/edge; sh /etc/nginx/edge/render-and-run.sh
       ' >/dev/null 2>&1; then
    echo "FAIL: EDGE_TRUSTED_PROXY='${value}' (${label}) was ACCEPTED - it must be refused"
    exit 1
  fi
  echo "==> refused ${label}: ${value}"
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
RT_CLIENT=""
RT_CLIENT_IP=""
# Request bodies the runtime check sends, in bytes: just under or just over each edge limit.
RT_SIZES=(524288 1048577 1572864 2097153 2621440 3145729 3670016 4194305 8912896 9437185 68157441)

rt_curl() {
  docker exec "${RT_CLIENT}" curl -sk --http1.1 --max-time 30 --connect-to "::${RT_EDGE}:8443" "$@" || true
}

rt_status() {
  rt_curl -o /dev/null -w '%{http_code}' "$@"
}

rt_logs() {
  docker logs "${RT_EDGE}" >"${CERT_DIR}/rt-stdout" 2>"${CERT_DIR}/rt-stderr"
}

rt_zombies() {
  docker exec "${RT_EDGE}" sh -c 'cat /proc/[0-9]*/stat 2>/dev/null' | awk '$3 == "Z"' | wc -l
}

# A client sends every forwarding header it can; the echo upstream reports what reached it.
rt_forwarding() {
  local label="$1" host="$2" seen want
  shift 2
  seen="$(rt_curl -H 'X-Forwarded-Host: evil.check.invalid' -H 'X-Forwarded-Port: 1234' \
    -H 'X-Forwarded-For: 203.0.113.66' -H 'X-Forwarded-Prefix: /evil' -H 'X-Forwarded-Ssl: on' \
    -H 'Forwarded: for=203.0.113.66;host=evil.check.invalid' "$@")"
  for want in "host=[${host}]" "xfh=[${host}]" 'xfport=[]' 'xfproto=[https]' \
    "xff=[${RT_CLIENT_IP}]" "xrealip=[${RT_CLIENT_IP}]" 'xfprefix=[]' 'xfssl=[]' 'fwd=[]'; do
    grep -qF "${want}" <<<"${seen}" \
      || fail "runtime: ${label}: the upstream did not get ${want}; it got: ${seen}"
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

check_runtime() {
  echo "==> running the edge as production does (uid 101, read-only, tmpfs) behind an echo upstream"
  local tag="edge-check-$$-${RANDOM}"
  local frontend="${RENDER[EDGE_HOST_FRONTEND]}" ingest="${RENDER[EDGE_HOST_INGEST]}"
  local grafana="${RENDER[EDGE_HOST_GRAFANA]}" marker="EDGECHECK-SECRET"
  local echo_box="${tag}-echo" tries got v
  RT_NET="${tag}"
  RT_EDGE="${tag}-edge"
  RT_CLIENT="${tag}-client"
  RT_CONTAINERS=("${RT_EDGE}" "${echo_box}" "${RT_CLIENT}")
  docker network create "${RT_NET}" >/dev/null

  # shellcheck disable=SC2016
  printf '%s\n' \
    'pid /tmp/echo.pid;' \
    'error_log stderr warn;' \
    'events {}' \
    'http {' \
    '  access_log off;' \
    '  client_max_body_size 0;' \
    '  server {' \
    '    listen 18081 ssl;' \
    '    listen 18443 ssl;' \
    '    listen 11262 ssl;' \
    '    listen 3000 ssl;' \
    '    ssl_certificate     /check/rt-upstream.crt;' \
    '    ssl_certificate_key /check/rt-upstream.key;' \
    '    location = /broken { return 444; }' \
    '    location / {' \
    '      default_type text/plain;' \
    '      return 200 "host=[$http_host] xfh=[$http_x_forwarded_host] xfport=[$http_x_forwarded_port] xfproto=[$http_x_forwarded_proto] xff=[$http_x_forwarded_for] xrealip=[$http_x_real_ip] xfprefix=[$http_x_forwarded_prefix] xfssl=[$http_x_forwarded_ssl] fwd=[$http_forwarded]\n";' \
    '    }' \
    '  }' \
    '}' >"${CERT_DIR}/rt-echo.conf"

  docker run -d --name "${echo_box}" --network "${RT_NET}" \
    --network-alias frontend --network-alias keycloak --network-alias ingest --network-alias grafana \
    -v "$(to_native "${CERT_DIR}"):/check:ro" --entrypoint sh "${IMAGE}" \
    -c 'exec nginx -g "daemon off;" -c /check/rt-echo.conf' >/dev/null
  docker run -d --name "${RT_CLIENT}" --network "${RT_NET}" --entrypoint sh "${IMAGE}" \
    -c 'exec sleep 900' >/dev/null
  docker exec "${RT_CLIENT}" sh -c 'for n in "$@"; do head -c "$n" /dev/zero >"/tmp/body-$n"; done' \
    _ "${RT_SIZES[@]}"
  RT_CLIENT_IP="$(docker inspect -f "{{(index .NetworkSettings.Networks \"${RT_NET}\").IPAddress}}" "${RT_CLIENT}")"

  local -a rt_run=(--network "${RT_NET}" --user 101:101 --read-only --cap-drop ALL
    --security-opt no-new-privileges:true
    --tmpfs "/var/www/acme:rw,noexec,nosuid,size=1m" --ulimit "nofile=${NOFILE}:${NOFILE}"
    -e EDGE_TRUSTED_PROXY= -e EDGE_GRAFANA_UPSTREAM_VERIFY=off
    -v "$(to_native "${EDGE_DIR}"):/etc/nginx/edge:ro"
    -v "$(to_native "${CERT_DIR}"):/etc/nginx/certs:ro"
    -v "$(to_native "${CERT_DIR}/rt-upstream.crt"):/etc/nginx/upstream-ca.crt:ro"
    -v "$(to_native "${CERT_DIR}/grafana-upstream.crt"):/etc/nginx/grafana-upstream.crt:ro"
    -v "$(to_native "${REPO_ROOT}/docker/maintenance/static"):/usr/share/nginx/html/maintenance:ro")
  for v in "${EDGE_TMPFS[@]}"; do rt_run+=(--tmpfs "${v}"); done
  docker run -d --name "${RT_EDGE}" "${rt_run[@]}" "${ENV_ARGS[@]}" "${IMAGE}" \
    sh -c 'exec sh /etc/nginx/edge/render-and-run.sh' >/dev/null

  tries=0
  until docker exec "${RT_EDGE}" sh /etc/nginx/edge/healthcheck.sh >/dev/null 2>&1 \
    && [[ "$(rt_status "https://${frontend}/missions")" == 200 ]]; do
    tries=$((tries + 1))
    if ((tries > 40)); then
      docker logs "${RT_EDGE}" 2>&1 | sed 's/^/  /'
      fail "runtime: the edge did not become healthy behind the echo upstream"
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

  echo "==> runtime: every upstream gets the edge's forwarding headers, never the client's"
  rt_forwarding 'frontend pages' "${frontend}" "https://${frontend}/missions"
  rt_forwarding 'frontend static assets' "${frontend}" "https://${frontend}/js/app.js"
  rt_forwarding 'the P4K import' "${frontend}" "https://${frontend}/admin/p4k-import/jobs"
  rt_forwarding 'the ship import' "${frontend}" "https://${frontend}/hangar/import/ships"
  rt_forwarding 'Keycloak' "${frontend}" "https://${frontend}/auth/realms/basetool/account"
  rt_forwarding 'the token endpoint' "${frontend}" -d 'grant_type=x' \
    "https://${frontend}/auth/realms/basetool/protocol/openid-connect/token"
  rt_forwarding 'ingest' "${ingest}" "https://${ingest}/exchange"
  rt_forwarding 'Grafana' "${grafana}" "https://${grafana}/d/x"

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
  grep -F 'buffered to a temporary file' "${CERT_DIR}/rt-stderr" | grep -qF '/admin/p4k-import/jobs' \
    && fail "runtime: the P4K import was buffered in the edge instead of streamed to the frontend"

  echo "==> runtime: error lines reach stderr with their query values masked"
  rt_refused_with_query "https://${frontend}/members/api/search?q=${marker}-query" \
    -H "Referer: https://${frontend}/members?q=${marker}-referrer"
  rt_status "https://${frontend}/broken?code=${marker}-upstream" >/dev/null
  sleep 1
  rt_logs
  grep -qF 'request: "POST /members/api/search?*** HTTP/1.1"' "${CERT_DIR}/rt-stderr" \
    || fail "runtime: the refused request's error line is missing or unmasked on stderr"
  grep -qF "referrer: \"https://${frontend}/members?***\"" "${CERT_DIR}/rt-stderr" \
    || fail "runtime: the referrer of an error line is not masked"
  grep -qE 'upstream: "https://[^"]*:18081/broken\?\*\*\*"' "${CERT_DIR}/rt-stderr" \
    || fail "runtime: the upstream URL of an error line is missing or unmasked"
  grep -qF 'client intended to send too large body' "${CERT_DIR}/rt-stdout" \
    && fail "runtime: an error line went to stdout, the access log"
  grep -qF '"POST /members/api/search HTTP/1.1" 413' "${CERT_DIR}/rt-stdout" \
    || fail "runtime: the access log lost the refused request"
  grep -qF "${marker}" "${CERT_DIR}/rt-stdout" "${CERT_DIR}/rt-stderr" \
    && fail "runtime: a query value reached the container's output"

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

  echo "==> runtime: forwarding, body limits, redaction, filter restart, reload and failure all hold"
}

check_redaction_filter

check_mode plain ''
check_mode frontend '172.28.15.10'
check_mode frontend-rootless '172.28.15.10 172.28.3.250 172.28.4.250 172.28.7.250 172.28.11.250'
check_mode grafana-verified '' on

check_runtime

refuses 'an IPv4 wildcard' '0.0.0.0/0'
refuses 'an IPv6 wildcard' '::/0'
refuses 'a prefix' '172.28.15.0/24'
refuses 'a bare IPv4 wildcard' '0.0.0.0'
refuses 'a bare IPv6 wildcard' '::'
refuses 'a prefix in a list' '172.28.3.250 172.28.15.0/24'
refuses 'a wildcard in a list' '172.28.3.250 0.0.0.0'

refuses_admin() {
  local label="$1" value="$2"
  if docker run --rm --user 0:0 --network none "${ENV_ARGS[@]}" \
    -e EDGE_RENDER_ONLY=1 -e EDGE_TRUSTED_PROXY='172.28.15.10' -e EDGE_ADMIN_ALLOW="${value}" \
    -v "$(to_native "${EDGE_DIR}"):/edge:ro" --entrypoint sh "${IMAGE}" -c '
         set -eu; cp -r /edge /etc/nginx/edge; sh /etc/nginx/edge/render-and-run.sh
       ' >/dev/null 2>&1; then
    echo "FAIL: EDGE_ADMIN_ALLOW='${value}' (${label}) was ACCEPTED - it must be refused"
    exit 1
  fi
  echo "==> refused admin ${label}: ${value}"
}

refuses_admin 'a prefix' '10.0.0.0/8'
refuses_admin 'an IPv4 wildcard' '0.0.0.0'
refuses_admin 'one good and one bad address' '10.9.0.7 192.168.0.0/16'

refuses_grafana() {
  local label="$1" value="$2" with_cert="$3"
  if docker run --rm --user 0:0 --network none "${ENV_ARGS[@]}" \
    -e EDGE_RENDER_ONLY=1 -e EDGE_GRAFANA_UPSTREAM_VERIFY="${value}" -e WITH_CERT="${with_cert}" \
    -v "$(to_native "${EDGE_DIR}"):/edge:ro" -v "$(to_native "${CERT_DIR}"):/certs:ro" \
    --entrypoint sh "${IMAGE}" -c '
         set -eu; cp -r /edge /etc/nginx/edge
         [ "${WITH_CERT}" = yes ] && cp /certs/grafana-upstream.crt /etc/nginx/grafana-upstream.crt
         sh /etc/nginx/edge/render-and-run.sh
       ' >/dev/null 2>&1; then
    echo "FAIL: EDGE_GRAFANA_UPSTREAM_VERIFY='${value}' (${label}) was ACCEPTED - it must be refused"
    exit 1
  fi
  echo "==> refused grafana ${label}: ${value}"
}

refuses_grafana 'on without the certificate' 'on' no
refuses_grafana 'an unknown value' 'yes' yes

echo "==> edge configuration is valid in ALL FOUR shapes and holds at runtime"
