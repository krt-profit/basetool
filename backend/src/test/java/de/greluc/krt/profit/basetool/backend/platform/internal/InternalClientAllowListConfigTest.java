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

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.testsupport.profile.ProductionProfile;
import de.greluc.krt.profit.basetool.tls.InternalService;
import org.junit.jupiter.api.Test;

/**
 * Pins which internal services each backend port admits and that the {@code prod} profile makes
 * both ports demand a client certificate (REQ-SEC-093).
 */
class InternalClientAllowListConfigTest {

  @Test
  void theApiPortAdmitsItsCallersAlone() {
    assertThat(new InternalClientAllowListConfig.ApiPort().allowedServices())
        .containsExactlyInAnyOrder(
            InternalService.FRONTEND,
            InternalService.INGEST,
            InternalService.KEYCLOAK,
            InternalService.BLACKBOX_EXPORTER);
  }

  @Test
  void theManagementPortAdmitsItsCallersAlone() {
    assertThat(new InternalClientAllowListConfig.ManagementPort().allowedServices())
        .containsExactlyInAnyOrder(
            InternalService.BACKEND, InternalService.FRONTEND, InternalService.PROMETHEUS);
    assertThat(new InternalClientAllowListConfig().managementPortAllowList().implementation())
        .isEqualTo(InternalClientAllowListConfig.ManagementPort.class);
  }

  @Test
  void theProdProfileDemandsAClientCertificateOnBothPorts() {
    assertThat(ProductionProfile.properties("server.ssl.client-auth"))
        .containsEntry("server.ssl.client-auth", "need");
    assertThat(ProductionProfile.properties("management.server.ssl.client-auth"))
        .containsEntry("management.server.ssl.client-auth", "need");
  }
}
