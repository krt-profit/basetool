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

package de.greluc.krt.profit.basetool.backend.platform.internal;

import de.greluc.krt.profit.basetool.tls.InternalService;
import de.greluc.krt.profit.basetool.tls.ManagementPortAllowList;
import de.greluc.krt.profit.basetool.tls.ServiceAllowListSslImplementation;
import java.util.EnumSet;
import org.jetbrains.annotations.NotNull;
import org.springframework.boot.tomcat.ConfigurableTomcatWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The internal services the backend's two ports admit in the TLS handshake (REQ-SEC-093); a port
 * that verifies no client certificate keeps them unused.
 */
@Configuration(proxyBeanMethods = false)
public class InternalClientAllowListConfig {

  /**
   * Installs {@link ApiPort} on the API server.
   *
   * @return the customizer of the API server
   */
  @Bean
  public @NotNull WebServerFactoryCustomizer<ConfigurableTomcatWebServerFactory>
      apiPortAllowList() {
    return ServiceAllowListSslImplementation.installing(ApiPort.class);
  }

  /**
   * Names {@link ManagementPort} as the allow-list of the separate management server.
   *
   * @return the allow-list of the management port
   */
  @Bean
  public @NotNull ManagementPortAllowList managementPortAllowList() {
    return new ManagementPortAllowList(ManagementPort.class);
  }

  /**
   * The API port admits the frontend, ingest, Keycloak's membership gate and the blackbox probe.
   */
  public static final class ApiPort extends ServiceAllowListSslImplementation {

    /** Admits the API port's callers. */
    public ApiPort() {
      super(
          EnumSet.of(
              InternalService.FRONTEND,
              InternalService.INGEST,
              InternalService.KEYCLOAK,
              InternalService.BLACKBOX_EXPORTER));
    }
  }

  /**
   * The management port admits the backend's own probe, the frontend's readiness and Prometheus.
   */
  public static final class ManagementPort extends ServiceAllowListSslImplementation {

    /** Admits the management port's callers. */
    public ManagementPort() {
      super(
          EnumSet.of(
              InternalService.BACKEND, InternalService.FRONTEND, InternalService.PROMETHEUS));
    }
  }
}
