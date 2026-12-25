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

package de.greluc.krt.profit.basetool.frontend.loadout.client;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendClientHarness;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ActiveLoadoutRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutCalculationRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutCopyRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutCreateRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutLabelRequest;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutPreviewRequest;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Pins the requests of {@link LoadoutBackendClient}. */
class LoadoutBackendClientTest {

  private static final UUID SHIP = UUID.fromString("10ad0000-0000-4000-8000-000000000001");
  private static final UUID LOADOUT = UUID.fromString("10ad0000-0000-4000-8000-000000000002");
  private static final String OF_SHIP = "/api/v1/loadouts/ships/" + SHIP;
  private static final String OF_LOADOUT = "/api/v1/loadouts/" + LOADOUT;

  private BackendClientHarness backend;
  private LoadoutBackendClient client;

  @BeforeEach
  void setUp() {
    backend = BackendClientHarness.start();
    client = new LoadoutBackendClient(backend.backendApiClient());
  }

  @AfterEach
  void tearDown() {
    backend.close();
  }

  @Test
  void everyCall_goesToItsEndpoint() {
    for (int call = 0; call < 9; call++) {
      backend.answerJson("null");
    }

    client.ofShip(SHIP);
    client.equipment(LOADOUT);
    client.preview(SHIP, new LoadoutPreviewRequest(List.of(), null, List.of()));
    client.calculate(SHIP, new LoadoutCalculationRequest(List.of(), List.of()));
    client.create(SHIP, new LoadoutCreateRequest("Eskorte", null));
    client.copy(LOADOUT, new LoadoutCopyRequest("Eskorte 2"));
    client.label(LOADOUT, new LoadoutLabelRequest("Eskorte", null, 2L));
    client.activate(SHIP, new ActiveLoadoutRequest(LOADOUT, 4L));
    client.delete(LOADOUT);

    backend.expect("GET", OF_SHIP);
    backend.expect("GET", OF_LOADOUT + "/equipment");
    backend.expect("POST", OF_SHIP + "/preview");
    backend.expect("POST", OF_SHIP + "/calculation");
    backend.expect("POST", OF_SHIP);
    backend.expect("POST", OF_LOADOUT + "/copies");
    backend.expect("PUT", OF_LOADOUT + "/label");
    backend.expect("PUT", OF_SHIP + "/active");
    backend.expect("DELETE", OF_LOADOUT);
  }
}
