#!/bin/sh
set -u

# Runs inside the edge: copies nginx's error log from the FIFO named in $1 to the container's
# stderr through redact-error-log.awk, and starts the filter again whenever it exits.
FIFO="$1"
FILTER=/etc/nginx/edge/redact-error-log.awk

while :; do
  status=0
  awk -f "${FILTER}" <"${FIFO}" >&2 || status=$?
  echo "edge: the error-log filter exited with status ${status} - restarting it" >&2
  sleep 1
done
