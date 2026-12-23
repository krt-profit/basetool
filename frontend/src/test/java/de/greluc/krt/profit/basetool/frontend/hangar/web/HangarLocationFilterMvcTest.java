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

package de.greluc.krt.profit.basetool.frontend.hangar.web;

import static de.greluc.krt.profit.basetool.frontend.support.ResponseTypeMatchers.anyTypeRef;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.LocationDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CachedCatalog;
import de.greluc.krt.profit.basetool.frontend.kernel.model.LocationReferenceDto;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.support.LocationFilterMarkup;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * The location filter of „Meine Schiffe" (REQ-HANGAR-045): the backend filters the list and its
 * counters, the choice stays in the links, and the control offers the places of the ships.
 */
@SpringBootTest
class HangarLocationFilterMvcTest {

  private static final UUID ORISON = UUID.fromString("5a1c1f5e-0d3a-4a34-9d6e-3f1f0a4d2b11");
  private static final UUID AREA18 = UUID.fromString("7c0e4f0a-2f6b-4c55-8f0e-9f2f4b1a6c22");

  @Autowired private WebApplicationContext context;

  private MockMvc mockMvc;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean
  private org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
      clientRegistrationRepository;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    when(backendApiClient.get(contains("/api/v1/hangar/my-ships?"), anyTypeRef()))
        .thenReturn(new PageResponse<ShipDto>(List.of(), 1, 50, 300, 6, List.of()));
    when(backendApiClient.get(eq("/api/v1/hangar/my-ships/locations"), anyTypeRef()))
        .thenReturn(
            List.of(
                new LocationReferenceDto(AREA18, "Area18"),
                new LocationReferenceDto(ORISON, "Orison")));
    when(backendApiClient.getCached(eq(CachedCatalog.LOCATIONS_HOME), anyTypeRef()))
        .thenReturn(List.of(new LocationDto(ORISON, "Orison", null, false, true, 0L)));
  }

  @Test
  @WithMockUser
  void theChosenPlaceFiltersTheListAndItsCountersAndStaysInTheLinks() throws Exception {
    String page = page(get("/hangar").param("locationId", ORISON.toString()));

    String place = "&locationId=" + ORISON;
    verify(backendApiClient)
        .get(eq("/api/v1/hangar/my-ships?page=0&size=50" + place), anyTypeRef());
    verify(backendApiClient)
        .get(eq("/api/v1/hangar/my-ships?page=0&size=1&fitted=true" + place), anyTypeRef());
    verify(backendApiClient)
        .get(eq("/api/v1/hangar/my-ships?page=0&size=1&fitted=false" + place), anyTypeRef());
    assertThat(page)
        .contains("/hangar?locationId=" + ORISON + "&amp;page=2&amp;size=50")
        .contains("/hangar?locationId=" + ORISON + "&amp;page=0&amp;size=10");
    assertThat(LocationFilterMarkup.control(page).chosen())
        .containsExactly(new LocationFilterMarkup.Option(ORISON.toString(), "Orison", true));
  }

  /**
   * Moving every ship and emptying the hangar act on the whole fleet, so the dialog, the tab and
   * the two menu entries go by its size, also at a place no ship lies at any more.
   */
  @Test
  @WithMockUser
  void theActionsOnTheWholeHangarGoByTheFleetWhateverIsFiltered() throws Exception {
    when(backendApiClient.get(contains("locationId=" + ORISON), anyTypeRef()))
        .thenReturn(new PageResponse<ShipDto>(List.of(), 0, 50, 0, 0, List.of()));

    String page =
        page(get("/hangar").param("locationId", ORISON.toString()).param("search", "Cutlass"));

    assertThat(page)
        .containsPattern("id=\"hangar-tab-count-mine\">300<")
        .contains("data-ship-count=\"300\"")
        .contains("data-total=\"300\"")
        .contains("Setzt den Ort von 300 Schiff(en)")
        .doesNotContainPattern("id=\"set-home-location-btn\"[^>]* disabled")
        .doesNotContainPattern("id=\"delete-all-ships-btn\"[^>]* disabled");
  }

  /** A fleet whose size could not be read counts as not empty, and the dialog names no number. */
  @Test
  @WithMockUser
  void anUnknownFleetSizeKeepsTheActionsOpen() throws Exception {
    when(backendApiClient.get(eq("/api/v1/hangar/my-ships?page=0&size=1"), anyTypeRef()))
        .thenThrow(new IllegalStateException("no answer"));

    String page = page(get("/hangar").param("locationId", ORISON.toString()));

    assertThat(page)
        .doesNotContain("id=\"hangar-tab-count-mine\"")
        .contains("Setzt den Ort aller deiner Schiffe")
        .doesNotContainPattern("id=\"set-home-location-btn\"[^>]* disabled")
        .doesNotContainPattern("id=\"delete-all-ships-btn\"[^>]* disabled");
  }

  @Test
  @WithMockUser
  void theControlAndTheSwappedListOfferThePlacesOfTheShips() throws Exception {
    LocationFilterMarkup control = LocationFilterMarkup.control(page(get("/hangar")));

    assertThat(control.labels()).containsExactly("Alle Orte", "Area18", "Orison");
    assertThat(control.chosen()).isEmpty();
    assertThat(LocationFilterMarkup.offer(page(get("/hangar").param("fragment", "results"))))
        .isEqualTo(control);
  }

  @Test
  @WithMockUser
  void aChosenPlaceWithoutShipsStaysVisibleInTheControl() throws Exception {
    String elsewhere = UUID.randomUUID().toString();

    String page = page(get("/hangar").param("locationId", elsewhere));

    assertThat(LocationFilterMarkup.control(page).chosen())
        .containsExactly(new LocationFilterMarkup.Option(elsewhere, "Gew\u00e4hlter Ort", true));
  }

  @Test
  @WithMockUser
  void aMalformedPlaceFiltersNothing() throws Exception {
    page(get("/hangar").param("locationId", "Orison"));

    verify(backendApiClient).get(eq("/api/v1/hangar/my-ships?page=0&size=50"), anyTypeRef());
    verify(backendApiClient, never()).get(contains("locationId"), anyTypeRef());
  }

  private String page(MockHttpServletRequestBuilder request) throws Exception {
    return mockMvc
        .perform(request.header("Accept-Language", "de"))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }
}
