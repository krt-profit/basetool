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

import static de.greluc.krt.profit.basetool.frontend.support.ResponseTypeMatchers.anyTypeRef;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.frontend.catalogue.client.CatalogueBackendClient;
import de.greluc.krt.profit.basetool.frontend.catalogue.client.CatalogueListBackendClient;
import de.greluc.krt.profit.basetool.frontend.catalogue.client.ShipTypeAdminBackendClient;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ConceptOverride;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ConceptOverrideDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ConceptOverrideRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ManufacturerDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeStatus;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CacheDomain;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CatalogueCacheEviction;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.ui.ConcurrentModel;
import org.springframework.ui.Model;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

class ShipDataPageControllerTest {

  @Test
  void testListData_Success() {
    BackendApiClient backendApiClient = mock(BackendApiClient.class);
    PageResponse<ManufacturerDto> emptyManufacturerPage =
        new PageResponse<>(Collections.emptyList(), 0, 1000, 0, 1, Collections.emptyList());
    PageResponse<ShipTypeDto> emptyShipTypePage =
        new PageResponse<>(Collections.emptyList(), 0, 1000, 0, 1, Collections.emptyList());

    when(backendApiClient.get(
            anyString(), anyTypeRef(), org.mockito.ArgumentMatchers.any(Object[].class)))
        .thenReturn(emptyManufacturerPage)
        .thenReturn(emptyShipTypePage);

    ShipDataPageController controller =
        new ShipDataPageController(
            new CatalogueBackendClient(backendApiClient),
            new CatalogueListBackendClient(backendApiClient),
            new CatalogueCacheEviction(backendApiClient),
            new ShipTypeAdminBackendClient(backendApiClient));
    Model model = new ConcurrentModel();

    String view = controller.listData(null, null, null, null, model);

    assertEquals("catalogue/ship-data", view);
  }

  @Test
  void listData_resultsFragment_loadsTheSearchedShipTypePageOnly() {
    BackendApiClient backendApiClient = mock(BackendApiClient.class);
    ShipDataPageController controller =
        new ShipDataPageController(
            new CatalogueBackendClient(backendApiClient),
            new CatalogueListBackendClient(backendApiClient),
            new CatalogueCacheEviction(backendApiClient),
            new ShipTypeAdminBackendClient(backendApiClient));
    Model model = new ConcurrentModel();
    ShipTypeDto cutlass = new ShipTypeDto(null, "Cutlass Black", null, null, null, false);
    PageResponse<ShipTypeDto> displayed =
        new PageResponse<>(java.util.List.of(cutlass), 0, 100, 1, 1, null);
    String template =
        "/api/v1/ship-types?includeHidden=true&sort=name,asc&page={page}&size={size}"
            + "&query={query}";
    when(backendApiClient.get(
            org.mockito.ArgumentMatchers.eq(template),
            anyTypeRef(),
            org.mockito.ArgumentMatchers.eq(0),
            org.mockito.ArgumentMatchers.eq(100),
            org.mockito.ArgumentMatchers.eq("Cut")))
        .thenReturn(displayed);

    String view = controller.listData("Cut", 0, 100, "results", model);

    assertEquals("catalogue/ship-data :: shipTypesResults", view);
    assertEquals(java.util.List.of(cutlass), model.getAttribute("shipTypes"));
    assertEquals(displayed, model.getAttribute("shipTypesPage"));
    verify(backendApiClient)
        .get(
            org.mockito.ArgumentMatchers.eq(template),
            anyTypeRef(),
            org.mockito.ArgumentMatchers.eq(0),
            org.mockito.ArgumentMatchers.eq(100),
            org.mockito.ArgumentMatchers.eq("Cut"));
    org.mockito.Mockito.verifyNoMoreInteractions(backendApiClient);
  }

  @Test
  void listData_concatenatesAllShipTypePages() {
    BackendApiClient backendApiClient = mock(BackendApiClient.class);
    ShipDataPageController controller =
        new ShipDataPageController(
            new CatalogueBackendClient(backendApiClient),
            new CatalogueListBackendClient(backendApiClient),
            new CatalogueCacheEviction(backendApiClient),
            new ShipTypeAdminBackendClient(backendApiClient));
    Model model = new ConcurrentModel();

    ManufacturerDto rsi = new ManufacturerDto(null, "RSI", "RSI", null, null, null, false);
    ShipTypeDto aurora = new ShipTypeDto(null, "Aurora", rsi, null, null, false);
    ShipTypeDto zeus = new ShipTypeDto(null, "Zeus", rsi, null, null, false);
    when(backendApiClient.get(
            org.mockito.ArgumentMatchers.eq(
                "/api/v1/manufacturers?size=1000&sort=name,asc&includeHidden=true&page={page}"),
            anyTypeRef(),
            org.mockito.ArgumentMatchers.eq(0)))
        .thenReturn(new PageResponse<>(java.util.List.of(rsi), 0, 1000, 1, 1, null));
    String shipTypesTemplate =
        "/api/v1/ship-types?size=1000&sort=name,asc&includeHidden=true&page={page}";
    when(backendApiClient.get(
            org.mockito.ArgumentMatchers.eq(shipTypesTemplate),
            anyTypeRef(),
            org.mockito.ArgumentMatchers.eq(0)))
        .thenReturn(new PageResponse<>(java.util.List.of(zeus), 0, 1000, 2, 2, null));
    when(backendApiClient.get(
            org.mockito.ArgumentMatchers.eq(shipTypesTemplate),
            anyTypeRef(),
            org.mockito.ArgumentMatchers.eq(1)))
        .thenReturn(new PageResponse<>(java.util.List.of(aurora), 1, 1000, 2, 2, null));

    controller.listData(null, null, null, null, model);

    assertEquals(
        java.util.List.of("Aurora", "Zeus"),
        model.getAttribute("shipTypeNames"),
        "the second backend page must not be dropped from the suggestions");
    assertEquals(java.util.List.of(rsi), model.getAttribute("manufacturers"));
    assertEquals(Boolean.FALSE, model.getAttribute("catalogTruncated"));
  }

  /** A concept-ship override change is relayed and evicts the ship-type caches (REQ-P4K-081). */
  @Test
  void setConceptOverride_relaysTheChange_andEvictsTheShipTypeCaches() {
    BackendApiClient backendApiClient = mock(BackendApiClient.class);
    ShipDataPageController controller =
        new ShipDataPageController(
            new CatalogueBackendClient(backendApiClient),
            new CatalogueListBackendClient(backendApiClient),
            new CatalogueCacheEviction(backendApiClient),
            new ShipTypeAdminBackendClient(backendApiClient));
    java.util.UUID id = java.util.UUID.randomUUID();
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
            new ConceptOverrideDto(ConceptOverride.CONCEPT_SHIP, 5L, true));
    when(backendApiClient.put(
            "/api/v1/ship-types/{id}/concept-override", request, ShipTypeDto.class, id))
        .thenReturn(saved);

    ResponseEntity<Object> response = controller.setConceptOverride(id, request);

    assertEquals(HttpStatus.OK, response.getStatusCode());
    assertEquals(saved, response.getBody());
    verify(backendApiClient).evict(CacheDomain.SHIP_TYPE);
  }

  @Test
  void testResetAllFitted_Success() {
    BackendApiClient backendApiClient = mock(BackendApiClient.class);
    ShipDataPageController controller =
        new ShipDataPageController(
            new CatalogueBackendClient(backendApiClient),
            new CatalogueListBackendClient(backendApiClient),
            new CatalogueCacheEviction(backendApiClient),
            new ShipTypeAdminBackendClient(backendApiClient));
    RedirectAttributes redirectAttributes = mock(RedirectAttributes.class);

    String view = controller.resetAllFitted(redirectAttributes);

    verify(backendApiClient).post("/api/v1/hangar/ships/reset-fitted", null, Void.class);
    verify(redirectAttributes)
        .addFlashAttribute("successToast", "notification.success.ship_unfitted");
    assertEquals("redirect:/ship-data", view);
  }
}
