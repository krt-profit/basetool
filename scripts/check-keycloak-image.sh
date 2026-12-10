#!/usr/bin/env bash
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DOCKERFILE="${REPO_ROOT}/docker/keycloak-server/Dockerfile"
IMAGE="${KEYCLOAK_IMAGE:-basetool-keycloak:check}"
# Fedora's curl links OpenSSL 3.5, which offers X25519MLKEM768 and names the group in its session line.
CLIENT_IMAGE="fedora:45@sha256:a7d72ba2745b100a3351087472e5ee7b2450af7cf331e7673007e3817612839c"
KEYSTORE="${REPO_ROOT}/docker/test-tls/basetool-test-keycloak.p12"
KEYSTORE_PASSWORD="basetool-test"
CA="${REPO_ROOT}/docker/test-tls/basetool-test-ca.crt"
MIN_JDK="25.0.5"
READY_TIMEOUT_SECONDS=240

fail() {
  echo "FAIL: $*"
  exit 1
}

RUN_ID="kc-image-check-$$"
NET="${RUN_ID}-net"
KC="${RUN_ID}-keycloak"
CLIENT="${RUN_ID}-client"

cleanup() {
  docker rm -f "${KC}" "${CLIENT}" >/dev/null 2>&1 || true
  docker network rm "${NET}" >/dev/null 2>&1 || true
}
trap cleanup EXIT

[[ -f "${KEYSTORE}" && -f "${CA}" ]] || fail "the throwaway TLS material under docker/test-tls is missing"

if [[ -z "${KEYCLOAK_IMAGE:-}" ]]; then
  echo "==> building the runtime target of docker/keycloak-server/Dockerfile"
  docker buildx build --target runtime --file "${DOCKERFILE}" --tag "${IMAGE}" --load "${REPO_ROOT}"
fi

echo "==> image: runs kc.sh as uid 1000 and gid 0, sized for its container"
[[ "$(docker image inspect "${IMAGE}" --format '{{.Config.User}}')" == "1000" ]] \
  || fail "the image does not run as user 1000"
[[ "$(docker image inspect "${IMAGE}" --format '{{json .Config.Entrypoint}}')" == '["/opt/keycloak/bin/kc.sh"]' ]] \
  || fail "the entrypoint is not /opt/keycloak/bin/kc.sh"
docker image inspect "${IMAGE}" --format '{{range .Config.Env}}{{println .}}{{end}}' | grep -qx 'KC_RUN_IN_CONTAINER=true' \
  || fail "KC_RUN_IN_CONTAINER=true is not set, so kc.sh sizes the heap for a host"
[[ "$(docker run --rm --entrypoint id "${IMAGE}" -u):$(docker run --rm --entrypoint id "${IMAGE}" -g)" == "1000:0" ]] \
  || fail "the container does not run as 1000:0"

echo "==> image: runs on a JDK of at least ${MIN_JDK}"
jdk="$(docker run --rm --entrypoint java "${IMAGE}" -XshowSettings:properties -version 2>&1 \
  | sed -n 's/^[[:space:]]*java\.version = //p')"
[[ -n "${jdk}" ]] || fail "java reports no java.version"
[[ "$(printf '%s\n%s\n' "${MIN_JDK}" "${jdk}" | sort -V | head -1)" == "${MIN_JDK}" ]] \
  || fail "the image runs java ${jdk}, older than ${MIN_JDK}"
echo "java ${jdk}"

echo "==> image: carries no package manager and no download tool"
present="$(docker run --rm --entrypoint bash "${IMAGE}" -c \
  'for b in microdnf dnf yum rpm curl wget openssl; do command -v "$b" || true; done')"
[[ -z "${present}" ]] || fail "the image carries ${present//$'\n'/, }"

echo "==> runtime: Keycloak serves HTTPS and its management interface over TLS 1.3"
docker network create "${NET}" >/dev/null
docker create --name "${KC}" --network "${NET}" \
  -e KC_HTTPS_KEY_STORE_PASSWORD="${KEYSTORE_PASSWORD}" \
  "${IMAGE}" start --db=dev-file --hostname=https://localhost:8443 --http-enabled=false \
  --https-key-store-file=/opt/keycloak/conf/keystore.p12 --https-protocols=TLSv1.3 \
  --health-enabled=true >/dev/null
docker cp "${KEYSTORE}" "${KC}:/opt/keycloak/conf/keystore.p12"
docker start "${KC}" >/dev/null
docker run -d --name "${CLIENT}" --network "${NET}" --entrypoint sleep "${CLIENT_IMAGE}" infinity >/dev/null
docker cp "${CA}" "${CLIENT}:/tmp/ca.crt"

request() {
  local port="$1" path="$2"
  shift 2
  # The verbose log goes to a file and follows the status line, so the two streams cannot interleave.
  # shellcheck disable=SC2016
  docker exec "${CLIENT}" sh -c 'curl "$@" 2>/tmp/curl.log; rc=$?; cat /tmp/curl.log; exit "${rc}"' curl \
    -sSv --tlsv1.3 --cacert /tmp/ca.crt --max-time 20 \
    --connect-to "localhost:${port}:${KC}:${port}" -o /dev/null -w 'HTTP %{http_code}\n' \
    "$@" "https://localhost:${port}${path}" 2>&1
}

deadline=$((SECONDS + READY_TIMEOUT_SECONDS))
until grep -qx 'HTTP 200' <<<"$(request 9000 /health/ready)"; do
  if ((SECONDS > deadline)) || [[ "$(docker inspect -f '{{.State.Running}}' "${KC}")" != "true" ]]; then
    docker logs "${KC}" 2>&1 | tail -40
    fail "Keycloak did not report ready on its management port within ${READY_TIMEOUT_SECONDS}s"
  fi
  sleep 3
done

echo "==> runtime: a client offering X25519MLKEM768 alone negotiates it on both ports, one offering X25519 alone falls back"
for target in "8443 /realms/master" "9000 /health/ready"; do
  read -r port path <<<"${target}"
  out="$(request "${port}" "${path}" --curves X25519MLKEM768)" \
    || fail "port ${port} refused a client that offers X25519MLKEM768 alone: ${out}"
  grep -qx 'HTTP 200' <<<"${out}" || fail "port ${port} did not answer ${path} with 200 over X25519MLKEM768: ${out}"
  grep -qE 'SSL connection using TLSv1\.3 / [^ ]+ / X25519MLKEM768 / ' <<<"${out}" \
    || fail "port ${port} did not negotiate X25519MLKEM768: $(grep -F 'SSL connection using' <<<"${out}")"
  out="$(request "${port}" "${path}" --curves X25519)" \
    || fail "port ${port} refused a client that offers X25519 alone: ${out}"
  grep -qiE 'SSL connection using TLSv1\.3 / [^ ]+ / x25519 / ' <<<"${out}" \
    || fail "port ${port} did not fall back to X25519: $(grep -F 'SSL connection using' <<<"${out}")"
  echo "port ${port}: X25519MLKEM768, with X25519 as fallback"
done

echo "==> the Keycloak image runs on JDK ${jdk} and negotiates X25519MLKEM768 on HTTPS and management"
