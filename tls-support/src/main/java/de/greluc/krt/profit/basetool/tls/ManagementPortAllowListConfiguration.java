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

import org.jetbrains.annotations.NotNull;
import org.springframework.boot.actuate.autoconfigure.web.ManagementContextConfiguration;
import org.springframework.boot.actuate.autoconfigure.web.ManagementContextType;
import org.springframework.boot.tomcat.ConfigurableTomcatWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;

/**
 * Installs the application's {@link ManagementPortAllowList} on the Tomcat of a separate management
 * port (REQ-SEC-093).
 *
 * <p>Registered for the management child context alone, so the main server never sees it, and kept
 * outside every application's component scan for the same reason.
 */
@ManagementContextConfiguration(value = ManagementContextType.CHILD, proxyBeanMethods = false)
public class ManagementPortAllowListConfiguration {

  /**
   * Builds the customizer that installs the allow-list on the management connector.
   *
   * <p>Its bean name differs from any name an application gives its {@link
   * ManagementPortAllowList}, because a child bean of the same name hides the parent's bean from
   * this lookup.
   *
   * @param allowList the allow-list the application declares in its main context
   * @return the customizer of the management server
   */
  @Bean
  public @NotNull WebServerFactoryCustomizer<ConfigurableTomcatWebServerFactory>
      managementPortAllowListInstaller(@NotNull ManagementPortAllowList allowList) {
    return ServiceAllowListSslImplementation.installing(allowList.implementation());
  }
}
