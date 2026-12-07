/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2026 Lucas Greuloch
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package de.greluc.krt.profit.basetool.tls;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/**
 * The services the internal CA issues an HTTPS client certificate to, each named by the common name
 * of its leaf (REQ-SEC-093).
 */
@RequiredArgsConstructor
public enum InternalService {

  /** The backend: its own readiness probe on the management port. */
  BACKEND("backend"),

  /** The frontend: the backend API, the backend's readiness and its own readiness probe. */
  FRONTEND("frontend"),

  /** The ingest gateway: the backend API and its own readiness probe. */
  INGEST("ingest"),

  /** Keycloak: the backend's membership gate. */
  KEYCLOAK("keycloak"),

  /** The public edge: the frontend, ingest and Keycloak ports it proxies. */
  EDGE("edge"),

  /** Prometheus: the management ports it scrapes. */
  PROMETHEUS("prometheus"),

  /** The blackbox exporter: the application ports it probes. */
  BLACKBOX_EXPORTER("blackbox-exporter");

  /** The common name the internal CA writes into the service's leaf. */
  @Getter private final @NotNull String commonName;
}
