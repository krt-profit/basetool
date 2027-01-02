#!/usr/bin/env bash
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2027 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only

set -euo pipefail

ulimit -c 0
alloy="${1:-alloy}"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
mkdir "$work/journal"
marker="alloy-journal-$(printf '%01024d' 0)-end"
printf '__REALTIME_TIMESTAMP=%s\n_BOOT_ID=0123456789abcdef0123456789abcdef\nMESSAGE=%s\n\n' \
  "$(date +%s%6N)" "$marker" \
  | /usr/lib/systemd/systemd-journal-remote --compress=yes --output="$work/journal/test.journal" -
file="$work/journal/test.journal"
journalctl --file="$file" -o cat --no-pager | grep -Fx "$marker" >/dev/null
search_status=0
grep -aFq "$marker" "$file" || search_status=$?
if [[ "$search_status" != 1 ]]; then
  echo 'Could not verify journal compression' >&2
  exit 1
fi

cat >"$work/config.alloy" <<CONFIG
loki.source.journal "test" {
  path = "$work/journal"
  forward_to = [loki.echo.test.receiver]
}

loki.echo "test" {}
CONFIG

status=0
timeout --kill-after=5s 15s "$alloy" run --server.http.listen-addr=127.0.0.1:12399 \
  --storage.path="$work/data" "$work/config.alloy" >"$work/result" 2>&1 || status=$?
if [[ "$status" != 124 ]] || ! grep -Fq "$marker" "$work/result"; then
  head -n 40 "$work/result" >&2
  echo "Alloy failed to stay up and emit the compressed journal field (status $status)" >&2
  exit 1
fi
echo 'Alloy delivered the complete compressed journal field'
