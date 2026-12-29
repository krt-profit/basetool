#!/usr/bin/env bash
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only

set -euo pipefail

cd "$(dirname "$0")"
image=ghcr.io/example/service
expected="sha256:$(printf 'a%.0s' {1..64})"
other="sha256:$(printf 'b%.0s' {1..64})"
export expected image
export RUNNER_TEMP="${RUNNER_TEMP:-${TMPDIR:-/tmp}}"

docker() {
  [[ "$1 $2" == 'buildx imagetools' ]] || return 1
  case "$3" in
    create)
      [[ "$4" == --metadata-file && "${!#}" == "${7%:*}@$expected" ]] || return 1
      printf '{"containerimage.descriptor":{"digest":"%s"}}\n' "${published:-$expected}" >"$5"
      ;;
    inspect)
      if [[ "$4" == "$image:edge" ]]; then
        echo "${edge:-$expected}"
      else
        echo "$expected"
      fi
      ;;
    *) return 1 ;;
  esac
}
export -f docker

publish() {
  bash retag.sh "$image" "$1" "$image:sha-1234567" "$image:edge"
}

publish "$expected"
if published="$other" publish "$expected" 2>/dev/null; then
  echo "accepted mismatched Buildx metadata" >&2
  exit 1
fi
if edge="$other" publish "$expected" 2>/dev/null; then
  echo "accepted a moved destination tag" >&2
  exit 1
fi
if publish "" 2>/dev/null; then
  echo "accepted an empty digest" >&2
  exit 1
fi
if bash retag.sh "$image" "$expected" 'ghcr.io/example/other:edge'; then
  echo "accepted another image" >&2
  exit 1
fi
export IMAGE_PREFIX="$image"
export GITHUB_STEP_SUMMARY=/dev/null
export TAGS="sha-1234567"
export DIGESTS PLANNED
DIGESTS=$(jq -cn --arg d "$expected" '{backend:$d, config:$d, frontend:$d, ingest:$d, keycloak:$d, "keycloak-spi":$d}')
PLANNED=$(jq -cn --arg d "$expected" '{backend:$d}')
bash publish.sh
if PLANNED=$(jq -cn --arg d "$other" '{backend:$d}') bash publish.sh 2>/dev/null; then
  echo "accepted a changed reuse digest" >&2
  exit 1
fi
if TAGS=stable bash publish.sh; then
  echo "accepted a protected promotion tag in release publication" >&2
  exit 1
fi
if DIGESTS='{}' bash publish.sh 2>/dev/null; then
  echo "accepted an incomplete release" >&2
  exit 1
fi
echo "Retag checks passed"
