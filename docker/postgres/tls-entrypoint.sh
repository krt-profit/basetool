#!/bin/sh
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
set -eu

src=/run/secrets/tls

if [ "$(id -u)" -eq 0 ]; then
  # Booted as root (Docker), the server drops to postgres and gets its own copy of the material:
  # PostgreSQL refuses a key it does not own unless root owns it at 0640 or tighter.
  dst=/run/postgresql-tls
  install -d -o postgres -g postgres -m 0700 "${dst}"
  install -o postgres -g postgres -m 0600 "${src}/server.key" "${dst}/server.key"
  install -o postgres -g postgres -m 0644 "${src}/server.crt" "${dst}/server.crt"
  install -o postgres -g postgres -m 0644 "${src}/ca.crt" "${dst}/ca.crt"
else
  # Run as its own uid (Quadlet), the server reads the mounts; the key is root-owned 0640 with the
  # server's group.
  dst="${src}"
fi

exec docker-entrypoint.sh "$@" \
  -c ssl=on \
  -c "ssl_cert_file=${dst}/server.crt" \
  -c "ssl_key_file=${dst}/server.key" \
  -c "ssl_ca_file=${dst}/ca.crt" \
  -c ssl_min_protocol_version=TLSv1.3 \
  -c ssl_groups=X25519MLKEM768:X25519:prime256v1 \
  -c hba_file=/etc/postgresql/pg_hba.conf
