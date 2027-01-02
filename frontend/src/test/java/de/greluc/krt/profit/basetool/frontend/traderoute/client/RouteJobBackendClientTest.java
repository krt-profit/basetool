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
import de.greluc.krt.profit.basetool.frontend.starmap.model.MeasuringDrivesDto;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Pins the ship and drive requests of {@link RouteJobBackendClient}. */
class RouteJobBackendClientTest {

  private static final UUID SHIP_TYPE = UUID.fromString("57a70000-0000-4000-8000-000000000001");

  @Test
  void onlyTheSummaryDefersLoadoutsAndDetailNamesTheSelectedShip() {
    try (BackendClientHarness backend = BackendClientHarness.start()) {
      UUID ship = UUID.randomUUID();
      RouteJobBackendClient jobs = new RouteJobBackendClient(backend.backendApiClient());
      String path = "/api/v1/trade-routes/choices/ships";
      backend.answerJson("{\"own\":[],\"types\":[]}");
      assertThat(jobs.ships(false).own()).isEmpty();
      backend.expect("GET", path);
      backend.answerJson(
          "{\"own\":[{\"loadouts\":[],\"loadoutSummary\":{\"hasRoom\":true}}],\"types\":[]}");
      assertThat(jobs.ships(true).own().getFirst().loadoutSummary().hasRoom()).isTrue();
      backend.expect("GET", path + "?summary=true");
      backend.answerJson("{\"id\":\"" + ship + "\",\"loadouts\":[]}");
      assertThat(jobs.ship(ship).id()).isEqualTo(ship);
      backend.expect("GET", path + "/" + ship);
    }
  }

  @Test
  void theDrivesNameTheShipTypeInTheQueryString() {
    try (BackendClientHarness backend = BackendClientHarness.start()) {
      backend.answerJson("{\"fitKnown\":false,\"drives\":[]}");

      MeasuringDrivesDto drives =
          new RouteJobBackendClient(backend.backendApiClient()).drives(SHIP_TYPE);

      assertThat(drives).isEqualTo(new MeasuringDrivesDto(false, List.of()));
      backend.expect("GET", "/api/v1/starmap/measurements/drives?shipTypeId=" + SHIP_TYPE);
    }
  }
}
