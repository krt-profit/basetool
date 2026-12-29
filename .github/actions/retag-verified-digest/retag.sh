#!/usr/bin/env bash
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only

set -euo pipefail

image=${1:?Expected image}
digest=${2:?Expected digest}
shift 2
[[ "$digest" =~ ^sha256:[0-9a-f]{64}$ && $# -gt 0 ]]

tags=()
for destination in "$@"; do
  [[ "$destination" == "$image:"* && "${destination#"$image:"}" =~ ^[a-zA-Z0-9_][a-zA-Z0-9_.-]{0,127}$ ]]
  tags+=(--tag "$destination")
done

metadata=$(mktemp "$RUNNER_TEMP/retag.XXXXXXXX")
trap 'rm -f "$metadata"' EXIT
for attempt in 1 2 3; do
  if docker buildx imagetools create --metadata-file "$metadata" "${tags[@]}" "$image@$digest"; then
    break
  fi
  ((attempt < 3)) || exit 1
  sleep "$((attempt * 10))"
done

jq -e --arg digest "$digest" '."containerimage.descriptor".digest == $digest' "$metadata" >/dev/null || {
  echo "::error::Buildx did not publish the selected digest for $image" >&2
  exit 1
}

for destination in "$@"; do
  actual=$(docker buildx imagetools inspect "$destination" --format '{{.Manifest.Digest}}')
  if [[ "$actual" != "$digest" ]]; then
    echo "::error::$destination does not point at $digest" >&2
    exit 1
  fi
  echo "Published $destination at $digest"
done
