#!/usr/bin/env bash
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
set -euo pipefail

: "${BACKEND_IMAGE:?}" "${FRONTEND_IMAGE:?}" "${INGEST_IMAGE:?}" "${KEYCLOAK_IMAGE:?}"
: "${CACHE_REPO:?}" "${CACHE_WRITE:?}" "${AOT_TRAINING:?}"

require_boolean() {
  case "$2" in
    true | false) ;;
    *)
      echo "::error::$1 must be true or false (got '$2')"
      exit 1
      ;;
  esac
}

require_boolean CACHE_WRITE "$CACHE_WRITE"
require_boolean AOT_TRAINING "$AOT_TRAINING"

build() {
  local dockerfile="$1" tag="$2" cache="$3" attempt
  shift 3
  local args=(--file "$dockerfile" --load --tag "$tag"
    --cache-from "type=registry,ref=${CACHE_REPO}:${cache}")
  if [ "$CACHE_WRITE" = true ]; then
    args+=(--cache-to "type=registry,ref=${CACHE_REPO}:${cache},mode=max")
  fi
  for attempt in 1 2; do
    if docker buildx build "${args[@]}" "$@" .; then
      return 0
    fi
    echo "::warning::building ${tag} failed (attempt ${attempt}/2)"
    sleep 15
  done
  return 1
}

build_app() {
  build docker/app/Dockerfile "$2" "$1" \
    --build-arg "MODULE=$1" --build-arg "AOT_TRAINING=${AOT_TRAINING}"
}

echo "cache: ${CACHE_REPO} (write: ${CACHE_WRITE}); AOT training: ${AOT_TRAINING}"
(
  build_app ingest "$INGEST_IMAGE"
  build docker/keycloak-server/Dockerfile "$KEYCLOAK_IMAGE" keycloak --target sandbox
) >side-builds.log 2>&1 &
side=$!
status=0
build_app backend "$BACKEND_IMAGE" || status=1
build_app frontend "$FRONTEND_IMAGE" || status=1
wait "$side" || status=1
echo "::group::ingest and sandbox Keycloak build log"
cat side-builds.log
echo "::endgroup::"
[ "$status" -eq 0 ]
docker image ls --format '{{.Repository}}:{{.Tag}} {{.Size}}' | grep ':e2e-local '
