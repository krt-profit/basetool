#!/bin/sh
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
set -eu

# Asks an application's readiness URL over TLS 1.3, verifying the server and presenting the
# container's own certificate (REQ-SEC-093). The application's JAVA_TOOL_OPTIONS (heap shares,
# agents) are sized for the server and stay out of this short-lived JVM.
if [ "$#" -ne 1 ]; then
  echo "usage: healthcheck <https readiness URL>" >&2
  exit 1
fi
exec env -u JAVA_TOOL_OPTIONS java -XX:TieredStopAtLevel=1 -XX:+UseSerialGC -Xmx32m -Xss512k \
  -cp /app/tls-support.jar de.greluc.krt.profit.basetool.tls.HealthProbe "$1"
