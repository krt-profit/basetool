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

package de.greluc.krt.profit.basetool.frontend.refinery.web;

import static de.greluc.krt.profit.basetool.frontend.support.ResponseTypeMatchers.anyTypeRef;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.model.LocationReferenceDto;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryOrderCountsDto;
import de.greluc.krt.profit.basetool.frontend.refinery.model.RefineryOrderListDto;
import de.greluc.krt.profit.basetool.frontend.support.LocationFilterMarkup;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * The location filter of the refinery list (REQ-REFINERY-031): the backend filters the list and its
 * counters in every segment, the choice stays in the links, and the control offers the places of
 * the listed orders.
 */
@SpringBootTest
class RefineryLocationFilterMvcTest {

  private static final UUID ARC_L1 = UUID.fromString("5a1c1f5e-0d3a-4a34-9d6e-3f1f0a4d2b11");
  private static final UUID CRU_L1 = UUID.fromString("7c0e4f0a-2f6b-4c55-8f0e-9f2f4b1a6c22");
  private static final String COUNTS =
      "/api/v1/refinery-orders/counts?onlyMine={onlyMine}&locationId={locationId}";

  @Autowired private WebApplicationContext context;

  private MockMvc mockMvc;

  @MockitoBean private BackendApiClient backendApiClient;
  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    when(backendApiClient.get(contains("&sort="), anyTypeRef(), any(Object[].class)))
        .thenReturn(new PageResponse<RefineryOrderListDto>(List.of(), 1, 50, 300, 6, List.of()));
    when(backendApiClient.get(
            eq("/api/v1/refinery-orders/locations?onlyMine={onlyMine}"),
            anyTypeRef(),
            any(Object[].class)))
        .thenReturn(
            List.of(
                new LocationReferenceDto(ARC_L1, "ARC-L1"),
                new LocationReferenceDto(CRU_L1, "CRU-L1")));
  }

  @ParameterizedTest
  @ValueSource(strings = {"RUNNING", "READY", "COMPLETED", "ALL"})
  void theChosenPlaceFiltersTheListAndItsCountersAndStaysInTheLinks(String view) throws Exception {
    when(backendApiClient.get(COUNTS, RefineryOrderCountsDto.class, false, ARC_L1))
        .thenReturn(new RefineryOrderCountsDto(7, 5, 11, 23));

    String page = page("view", view, "locationId", ARC_L1.toString());

    verify(backendApiClient)
        .get(contains("&locationId={locationId}"), anyTypeRef(), eq(0), eq(50), eq(ARC_L1));
    assertThat(page)
        .contains("data-running=\"7\" data-ready=\"5\" data-completed=\"11\" data-all=\"23\"")
        .contains("view=" + view + "&amp;locationId=" + ARC_L1 + "&amp;page=2&amp;size=50")
        .contains("view=" + view + "&amp;locationId=" + ARC_L1 + "&amp;page=0&amp;size=10");
    assertThat(LocationFilterMarkup.control(page).chosen())
        .containsExactly(new LocationFilterMarkup.Option(ARC_L1.toString(), "ARC-L1", true));
  }

  @Test
  void theControlAndTheSwappedListOfferThePlacesOfTheListedOrders() throws Exception {
    LocationFilterMarkup control = LocationFilterMarkup.control(page("onlyMine", "true"));

    assertThat(control.labels()).containsExactly("Alle Orte", "ARC-L1", "CRU-L1");
    assertThat(control.chosen()).isEmpty();
    assertThat(LocationFilterMarkup.offer(page("onlyMine", "true", "fragment", "results")))
        .isEqualTo(control);
  }

  @Test
  void aMalformedPlaceFiltersNothing() throws Exception {
    page("locationId", "ARC-L1");

    verify(backendApiClient)
        .get(
            eq(
                "/api/v1/refinery-orders/all?page={page}&size={size}&sort=endsAt,asc"
                    + "&status=OPEN,IN_PROGRESS"),
            anyTypeRef(),
            eq(0),
            eq(50));
  }

  private String page(String... params) throws Exception {
    var request = get("/refinery-orders").locale(Locale.GERMAN).with(oauth2Login());
    for (int i = 0; i < params.length; i += 2) {
      request.param(params[i], params[i + 1]);
    }
    return mockMvc
        .perform(request)
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }
}
