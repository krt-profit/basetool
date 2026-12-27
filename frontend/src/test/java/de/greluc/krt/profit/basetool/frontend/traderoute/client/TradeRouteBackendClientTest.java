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

package de.greluc.krt.profit.basetool.frontend.traderoute.client;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendClientHarness;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.TradeRouteSettingsUpdateRequest;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.TradeRouteStateResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Pins the requests {@link TradeRouteBackendClient} sends (REQ-TRADE-167). */
class TradeRouteBackendClientTest {

  private BackendClientHarness backend;
  private TradeRouteBackendClient client;

  @BeforeEach
  void setUp() {
    backend = BackendClientHarness.start();
    client = new TradeRouteBackendClient(backend.backendApiClient());
  }

  @AfterEach
  void tearDown() {
    backend.close();
  }

  @Test
  void theStateIsReadFromTheMembersEndpoint() {
    backend.answerJson("{\"enabled\":true,\"savedRouteLimit\":50,\"flightHistoryLimit\":100}");

    assertThat(client.state()).isEqualTo(new TradeRouteStateResponse(true, 50, 100));

    backend.expect("GET", "/api/v1/trade-routes/state");
  }

  @Test
  void theAdminSideReadsAndWritesItsOwnEndpoints() {
    backend.answerJson("{\"enabled\":false,\"version\":3}");
    backend.answerJson("{\"enabled\":true,\"version\":4}");
    backend.answerEmpty();

    client.settings();
    client.updateSettings(new TradeRouteSettingsUpdateRequest(true, 3L));
    assertThat(client.dataJobs()).isEmpty();

    backend.expect("GET", "/api/v1/trade-routes/admin/settings");
    backend.expect(
        "PUT", "/api/v1/trade-routes/admin/settings", "{\"enabled\":true,\"version\":3}");
    backend.expect("GET", "/api/v1/trade-routes/admin/jobs");
  }
}
