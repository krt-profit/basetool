#!/bin/sh
set -eu

EDGE_DIR=/etc/nginx/edge
NGINX_CONF="${EDGE_DIR}/nginx.conf"
CONF_SRC="${EDGE_DIR}/conf.d"
CONF_OUT=/tmp/edge-conf.d
ERROR_FIFO=/tmp/edge-error.fifo

EDGE_VARS='EDGE_HOST_FRONTEND EDGE_HOST_INGEST EDGE_HOST_GRAFANA'

missing=''
for v in ${EDGE_VARS}; do
  eval "value=\${${v}:-}"
  [ -n "${value}" ] || missing="${missing} ${v}"
done
if [ -n "${missing}" ]; then
  echo "edge: refusing to start — unset host variable(s):${missing}" >&2
  echo "edge: set them in the host .env (see docs/deployment.md)" >&2
  exit 1
fi

EDGE_ADMIN_ALLOW_EXTRA=''
for a in ${EDGE_ADMIN_ALLOW:-}; do
  case "${a}" in
    */* | 0.0.0.0 | ::)
      echo "edge: refusing to start - EDGE_ADMIN_ALLOW=${a}" >&2
      echo "edge: the Keycloak admin console is not handed a range. Name each" >&2
      echo "edge: address on its own." >&2
      exit 1
      ;;
  esac
  EDGE_ADMIN_ALLOW_EXTRA="${EDGE_ADMIN_ALLOW_EXTRA}
    allow ${a};"
done
export EDGE_ADMIN_ALLOW_EXTRA

# shellcheck disable=SC2016
SHELL_FORMAT='${EDGE_ADMIN_ALLOW_EXTRA}'
for v in ${EDGE_VARS}; do
  SHELL_FORMAT="${SHELL_FORMAT}\${${v}}"
done

mkdir -p "${CONF_OUT}"
rm -f "${CONF_OUT}"/*.conf

for f in "${CONF_SRC}"/*.conf; do
  [ -e "${f}" ] || continue
  cp "${f}" "${CONF_OUT}/"
done

rendered=0
for t in "${CONF_SRC}"/*.conf.template; do
  [ -e "${t}" ] || continue
  out="${CONF_OUT}/$(basename "${t}" .template)"
  envsubst "${SHELL_FORMAT}" <"${t}" >"${out}"
  rendered=$((rendered + 1))
done
[ "${rendered}" -gt 0 ] || {
  echo "edge: no vhost templates found under ${CONF_SRC}" >&2
  exit 1
}

echo "edge: rendered ${rendered} vhost(s) into ${CONF_OUT}"

if [ -n "${EDGE_RENDER_ONLY:-}" ]; then
  echo "edge: EDGE_RENDER_ONLY is set — rendered, not starting nginx"
  exit 0
fi

# Tested while stderr is still the container's: nginx's own stderr runs through the filter below,
# and a filter killed together with a failed nginx could lose the line that says why.
nginx -t -q -c "${NGINX_CONF}"

# nginx's stderr, and with it the error log, reaches the container's stderr only through
# redact-error-log.awk, so no query value reaches the journal (REQ-OBS-010).
rm -f "${ERROR_FIFO}"
mkfifo -m 600 "${ERROR_FIFO}"
sh "${EDGE_DIR}/error-log-filter.sh" "${ERROR_FIFO}" &
echo "edge: the error log runs through the redaction filter"

# An ignored signal stays ignored across exec: without a reader a write to the FIFO fails with
# EPIPE, and nginx keeps serving.
trap '' PIPE
exec nginx -g 'daemon off;' -c "${NGINX_CONF}" 2>"${ERROR_FIFO}"
