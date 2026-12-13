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

package de.greluc.krt.profit.basetool.frontend.catalogue.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.frontend.catalogue.client.ShipTypeAdminBackendClient;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ConceptOverride;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ConceptOverrideDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ConceptOverrideRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeStatus;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CacheDomain;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CatalogueCacheEviction;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/** Unit test of the ship-data page's concept-ship override relay (REQ-P4K-081). */
class ShipTypeConceptOverrideRelayControllerTest {

  /** A concept-ship override change is relayed and evicts the ship-type caches. */
  @Test
  void setConceptOverride_relaysTheChange_andEvictsTheShipTypeCaches() {
    BackendApiClient backendApiClient = mock(BackendApiClient.class);
    ShipTypeConceptOverrideRelayController controller =
        new ShipTypeConceptOverrideRelayController(
            new ShipTypeAdminBackendClient(backendApiClient),
            new CatalogueCacheEviction(backendApiClient));
    UUID id = UUID.randomUUID();
    ConceptOverrideRequest request = new ConceptOverrideRequest(ConceptOverride.CONCEPT_SHIP, 4L);
    ShipTypeDto saved =
        new ShipTypeDto(
            id,
            "Javelin",
            null,
            null,
            null,
            false,
            null,
            false,
            null,
            false,
            false,
            ShipTypeStatus.CONCEPT_SHIP,
            new ConceptOverrideDto(ConceptOverride.CONCEPT_SHIP, 5L, true, false, false, null));
    when(backendApiClient.put(
            "/api/v1/ship-types/{id}/concept-override", request, ShipTypeDto.class, id))
        .thenReturn(saved);

    ResponseEntity<Object> response = controller.setConceptOverride(id, request);

    assertEquals(HttpStatus.OK, response.getStatusCode());
    assertEquals(saved, response.getBody());
    verify(backendApiClient).evict(CacheDomain.SHIP_TYPE);
  }
}
