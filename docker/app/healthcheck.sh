#!/bin/sh
#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
set -eu

if [ "${SPRING_PROFILES_ACTIVE:-}" != dev ] || [ "$#" -ne 1 ]; then
  exit 1
fi
# The server's heap shares and agents do not apply to the development probe.
exec env -u JAVA_TOOL_OPTIONS java -XX:TieredStopAtLevel=1 -XX:+UseSerialGC -Xmx32m -Xss512k \
  -cp /app/tls-support.jar de.greluc.krt.profit.basetool.tls.HealthProbe "$1"
