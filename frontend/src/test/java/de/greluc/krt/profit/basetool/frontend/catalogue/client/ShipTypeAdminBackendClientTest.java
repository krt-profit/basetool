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

package de.greluc.krt.profit.basetool.frontend.catalogue.client;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.ConceptOverride;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ConceptOverrideRequest;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendClientHarness;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Pins the request {@link ShipTypeAdminBackendClient} sends for a ship type's concept-ship override
 * (REQ-P4K-081), and a stale counter's refusal.
 */
class ShipTypeAdminBackendClientTest {

  private static final UUID SHIP_TYPE = UUID.fromString("5e6f7a8b-9c0d-4e1f-8a2b-4c5d6e7f8a9b");

  private BackendClientHarness backend;
  private ShipTypeAdminBackendClient client;

  @BeforeEach
  void setUp() {
    backend = BackendClientHarness.start();
    client = new ShipTypeAdminBackendClient(backend.backendApiClient());
  }

  @AfterEach
  void tearDown() {
    backend.close();
  }

  @Test
  void theOverridePutsTheStateAndTheCounterToTheShipTypesPath() {
    backend.answerJson("{}");

    client.setConceptOverride(
        SHIP_TYPE, new ConceptOverrideRequest(ConceptOverride.CONCEPT_SHIP, 3L));

    backend.expect(
        "PUT",
        "/api/v1/ship-types/" + SHIP_TYPE + "/concept-override",
        "{\"state\":\"CONCEPT_SHIP\",\"version\":3}");
  }

  @Test
  void aStaleCounterFails() {
    backend.answerProblem(409, "OPTIMISTIC_LOCK");

    assertThatThrownBy(
            () ->
                client.setConceptOverride(
                    SHIP_TYPE, new ConceptOverrideRequest(ConceptOverride.AUTOMATIC, 1L)))
        .isInstanceOf(BackendServiceException.class);
  }
}
