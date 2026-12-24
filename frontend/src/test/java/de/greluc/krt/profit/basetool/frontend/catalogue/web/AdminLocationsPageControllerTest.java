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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.frontend.catalogue.client.CatalogueBackendClient;
import de.greluc.krt.profit.basetool.frontend.catalogue.client.CatalogueListBackendClient;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LocationDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CacheDomain;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CatalogueCacheEviction;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ui.ConcurrentModel;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

/**
 * Pure-Mockito unit tests for {@link AdminLocationsPageController}. Pins that the home-location
 * toggle reads the current record and re-PUTs a full {@link LocationDto} with only the
 * home-location flag changed (the backend expects a full DTO, not a JSON merge patch) — the same
 * shape as the established visibility toggle.
 */
@ExtendWith(MockitoExtension.class)
class AdminLocationsPageControllerTest {

  private static final String LIST_TEMPLATE =
      "/api/v1/locations?includeHidden=true&sort=name,asc&page={page}&size={size}";

  @Mock private BackendApiClient backendApiClient;

  private AdminLocationsPageController controller;

  @BeforeEach
  void setUp() {
    controller =
        new AdminLocationsPageController(
            new CatalogueBackendClient(backendApiClient),
            new CatalogueCacheEviction(backendApiClient),
            new CatalogueListBackendClient(backendApiClient));
  }

  @Test
  void toggleHomeLocation_readsCurrentAndPutsFlippedFlag_preservingOtherFields() {
    UUID id = UUID.randomUUID();
    LocationDto current = new LocationDto(id, "Lorville", "Hurston city", false, false, 2L);
    when(backendApiClient.get("/api/v1/locations/{id}", LocationDto.class, id)).thenReturn(current);

    String view = controller.toggleHomeLocation(id, true, new RedirectAttributesModelMap());

    ArgumentCaptor<LocationDto> body = ArgumentCaptor.forClass(LocationDto.class);
    verify(backendApiClient)
        .put(eq("/api/v1/locations/{id}"), body.capture(), eq(Void.class), eq(id));
    assertTrue(body.getValue().homeLocation(), "the new home-location flag must be persisted");
    assertEquals("Lorville", body.getValue().name(), "name must be preserved");
    assertEquals("Hurston city", body.getValue().description(), "description must be preserved");
    assertEquals(false, body.getValue().hidden(), "hidden flag must be preserved");
    assertEquals(2L, body.getValue().version(), "version must be echoed for optimistic locking");
    assertEquals("redirect:/admin/locations", view);
    verify(backendApiClient).evict(CacheDomain.LOCATION, CacheDomain.STARMAP);
  }

  @Test
  void listData_rendersOnePage_andSuggestsEveryNameAcrossBackendPages() {
    LocationDto portOlisar =
        new LocationDto(UUID.randomUUID(), "Port Olisar", "Crusader station", false, false, 0L);
    LocationDto area18 =
        new LocationDto(UUID.randomUUID(), "Area18", "ArcCorp city", false, true, 0L);
    String template = "/api/v1/locations?size=1000&sort=name,asc&includeHidden=true&page={page}";
    when(backendApiClient.get(eq(template), anyTypeRef(), eq(0)))
        .thenReturn(new PageResponse<>(List.of(portOlisar), 0, 1000, 2, 2, List.of("name,asc")));
    when(backendApiClient.get(eq(template), anyTypeRef(), eq(1)))
        .thenReturn(new PageResponse<>(List.of(area18), 1, 1000, 2, 2, List.of("name,asc")));
    PageResponse<LocationDto> displayed =
        new PageResponse<>(List.of(area18), 1, 50, 66, 2, List.of("name,asc"));
    when(backendApiClient.get(eq(LIST_TEMPLATE), anyTypeRef(), eq(1), eq(50)))
        .thenReturn(displayed);
    ConcurrentModel model = new ConcurrentModel();

    String view = controller.listData(null, 1, 50, null, model);

    assertEquals("catalogue/admin/locations", view);
    assertEquals(List.of(area18), model.getAttribute("locations"));
    assertEquals(displayed, model.getAttribute("locationsPage"));
    assertEquals(
        List.of("Area18", "Port Olisar"),
        model.getAttribute("locationNames"),
        "the second backend page must not be dropped from the suggestions");
    assertEquals(Boolean.FALSE, model.getAttribute("catalogTruncated"));
  }

  @Test
  void listData_forwardsTheSearch_andRendersTheResultsFragment() {
    when(backendApiClient.get(
            eq(LIST_TEMPLATE + "&query={query}"), anyTypeRef(), eq(0), eq(25), eq("Lor")))
        .thenReturn(new PageResponse<>(List.of(), 0, 25, 0, 0, List.of()));
    ConcurrentModel model = new ConcurrentModel();

    String view = controller.listData(" Lor ", null, 7, "results", model);

    assertEquals("catalogue/admin/locations :: locationsResults", view);
    assertEquals("/admin/locations?query=Lor", model.getAttribute("paginationBaseUrl"));
  }

  @Test
  void toggleLocationVisibilityAjax_evictsLocationDomainAfterWrite() {
    UUID id = UUID.randomUUID();
    LocationDto current = new LocationDto(id, "Area18", "ArcCorp city", false, false, 4L);
    when(backendApiClient.get("/api/v1/locations/{id}", LocationDto.class, id)).thenReturn(current);

    controller.toggleLocationVisibilityAjax(id);

    verify(backendApiClient)
        .put(eq("/api/v1/locations/{id}"), any(LocationDto.class), eq(Void.class), eq(id));
    verify(backendApiClient).evict(CacheDomain.LOCATION, CacheDomain.STARMAP);
  }
}
