#!/bin/sh
set -eu

# Healthy while the loopback health listener answers and a filter reads nginx's error log.
wget -q -O /dev/null http://127.0.0.1:8081/healthz
if ! pgrep -f /etc/nginx/edge/redact-error-log.awk >/dev/null; then
  echo "edge: no filter reads the error log (error-log-filter.sh is gone)" >&2
  exit 1
fi
