#!/bin/sh
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
set -eu

src=/run/secrets/tls

if [ "$(id -u)" -eq 0 ]; then
  # Booted as root (Docker), redis-server drops to redis, which cannot read the root-owned mounts,
  # so it gets its own copy of the material.
  dst=/run/redis-tls
  install -d -o redis -g redis -m 0700 "${dst}"
  install -o redis -g redis -m 0600 "${src}/server.key" "${dst}/server.key"
  install -o redis -g redis -m 0644 "${src}/server.crt" "${dst}/server.crt"
  install -o redis -g redis -m 0644 "${src}/ca.crt" "${dst}/ca.crt"
else
  # Run as its own uid (Quadlet), redis-server reads the mounts; the key is root-owned 0640 with
  # the server's group.
  dst="${src}"
fi

exec docker-entrypoint.sh "$@" \
  --port 0 \
  --tls-port 6379 \
  --tls-cert-file "${dst}/server.crt" \
  --tls-key-file "${dst}/server.key" \
  --tls-ca-cert-file "${dst}/ca.crt" \
  --tls-auth-clients yes \
  --tls-protocols TLSv1.3
