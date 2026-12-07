#!/usr/bin/env bash
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
set -euo pipefail

usage() {
  cat >&2 <<'EOT'
USAGE
  TLS_STORE_PASSWORD=... mint-internal-tls-local.sh --out DIR [mint-internal-tls.sh options]

  Runs scripts/workstation/mint-internal-tls.sh on the owner's workstation, in the JDK build image that
  docker/app/Dockerfile pins: no network, a read-only root, no capabilities, and the CA key on a
  tmpfs that disappears with the container (REQ-SEC-070). Never run it on a Basetool host.

  Every option but --out and --work goes to mint-internal-tls.sh unchanged; --work is this
  wrapper's own tmpfs. The password comes from the environment only, never an argument.

Exit codes: 0 done, 1 refused or failed, 2 bad invocation.
EOT
  exit 2
}

REPO="$(cd "$(dirname "$0")/../.." && pwd)"
OUT=""
MINT_ARGS=()
while [ $# -gt 0 ]; do
  case "$1" in
    --out)
      [ $# -ge 2 ] || usage
      OUT="$2"
      shift 2
      ;;
    --work)
      echo "mint-internal-tls-local: --work is this wrapper's own tmpfs" >&2
      exit 2
      ;;
    -h | --help) usage ;;
    *)
      MINT_ARGS+=("$1")
      shift
      ;;
  esac
done

[ -n "${OUT}" ] || {
  echo "mint-internal-tls-local: --out is required" >&2
  exit 2
}
[ -d "${OUT}" ] || {
  echo "mint-internal-tls-local: --out ${OUT} is not a directory" >&2
  exit 1
}
[ -n "${TLS_STORE_PASSWORD:-}" ] || {
  echo "mint-internal-tls-local: TLS_STORE_PASSWORD must be set in the environment" >&2
  exit 2
}
command -v docker >/dev/null 2>&1 || {
  echo "mint-internal-tls-local: docker not found" >&2
  exit 1
}

IMAGE="$(sed -n 's/^FROM \(eclipse-temurin:[^ ]*-jdk[^ ]*@sha256:[0-9a-f]\{64\}\) AS build$/\1/p' \
  "${REPO}/docker/app/Dockerfile")"
[ -n "${IMAGE}" ] || {
  echo "mint-internal-tls-local: docker/app/Dockerfile pins no JDK build image by digest" >&2
  exit 1
}

# Docker Desktop on Windows takes a drive path for a bind mount; Git Bash's pwd -W prints one.
host_dir() { (cd "$1" && { pwd -W 2>/dev/null || pwd; }); }

uid="$(id -u)"
gid="$(id -g)"
MSYS_NO_PATHCONV=1 docker run --rm \
  --network none \
  --read-only \
  --cap-drop ALL \
  --security-opt no-new-privileges \
  --user "${uid}:${gid}" \
  --tmpfs "/tmp:rw,noexec,nosuid,nodev,size=16m,mode=0700,uid=${uid},gid=${gid}" \
  --tmpfs "/work:rw,noexec,nosuid,nodev,size=16m,mode=0700,uid=${uid},gid=${gid}" \
  --env TLS_STORE_PASSWORD \
  --volume "$(host_dir "${REPO}/scripts/workstation")/mint-internal-tls.sh:/opt/mint/mint-internal-tls.sh:ro" \
  --volume "$(host_dir "${OUT}"):/out" \
  --entrypoint sh \
  "${IMAGE}" \
  /opt/mint/mint-internal-tls.sh --work /work --out /out "${MINT_ARGS[@]}"
