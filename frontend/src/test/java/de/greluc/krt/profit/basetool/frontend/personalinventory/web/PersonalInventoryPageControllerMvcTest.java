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

package de.greluc.krt.profit.basetool.frontend.personalinventory.web;

import static de.greluc.krt.profit.basetool.frontend.support.ResponseTypeMatchers.anyTypeRef;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.model.LocationReferenceDto;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.personalinventory.model.PersonalInventoryItemDto;
import de.greluc.krt.profit.basetool.frontend.personalinventory.model.PersonalInventoryLocationType;
import de.greluc.krt.profit.basetool.frontend.support.LocationFilterMarkup;
import de.greluc.krt.profit.basetool.frontend.support.StarmapPlaces;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * MVC-level test for {@link PersonalInventoryPageController}: verifies that the user-area personal
 * inventory page renders for an authenticated user with model attributes filled from the (mocked)
 * backend.
 */
@SpringBootTest
class PersonalInventoryPageControllerMvcTest {

  private MockMvc mockMvc;

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean
  private org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
      clientRegistrationRepository;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @Test
  @WithMockUser
  void view_shouldRenderPersonalInventoryView_whenAuthenticated() throws Exception {
    PageResponse<PersonalInventoryItemDto> empty =
        new PageResponse<>(List.of(), 0, 50, 0, 0, List.of());
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(empty);
    when(backendApiClient.get(anyString(), anyTypeRef(), any(Object[].class))).thenReturn(empty);

    mockMvc
        .perform(get("/personal-inventory"))
        .andExpect(status().isOk())
        .andExpect(view().name("personalinventory/personal-inventory"))
        .andExpect(model().attributeExists("personalInventoryForm"))
        .andExpect(model().attributeExists("items"));
  }

  @Test
  @WithMockUser
  void view_fragmentResults_rendersOnlyResultsFragment() throws Exception {
    PageResponse<PersonalInventoryItemDto> empty =
        new PageResponse<>(List.of(), 0, 50, 0, 0, List.of());
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(empty);
    when(backendApiClient.get(anyString(), anyTypeRef(), any(Object[].class))).thenReturn(empty);

    mockMvc
        .perform(get("/personal-inventory").param("fragment", "results"))
        .andExpect(status().isOk())
        .andExpect(view().name("personalinventory/personal-inventory :: results"))
        .andExpect(content().string(containsString("id=\"pi-total-meta\"")))
        .andExpect(content().string(containsString("empty-state")))
        .andExpect(content().string(not(containsString("id=\"pi-results\""))))
        .andExpect(content().string(not(containsString("krt-pi-filter"))))
        .andExpect(content().string(not(containsString("id=\"krt-pi-modal\""))));
  }

  /**
   * A sort with a direction travels as the {@code {sort}} URI variable, so the backend client
   * encodes the comma exactly once instead of receiving a pre-encoded {@code %2C} it encodes again.
   */
  @Test
  @WithMockUser
  void view_relaysASortWithADirectionAsAUriVariable() throws Exception {
    PageResponse<PersonalInventoryItemDto> empty =
        new PageResponse<>(List.of(), 0, 50, 0, 0, List.of());
    when(backendApiClient.get(anyString(), anyTypeRef(), any(Object[].class))).thenReturn(empty);

    mockMvc
        .perform(get("/personal-inventory").param("sort", "productName,desc"))
        .andExpect(status().isOk());

    ArgumentCaptor<String> uriCaptor = ArgumentCaptor.captor();
    ArgumentCaptor<Object> variables = ArgumentCaptor.captor();
    verify(backendApiClient).get(uriCaptor.capture(), anyTypeRef(), eq(50), variables.capture());
    assertEquals("/api/v1/personal-inventory?size={size}&sort={sort}", uriCaptor.getValue());
    assertEquals("productName,desc", variables.getValue());
  }

  /** A sort that is not a well-formed specification is dropped, never relayed. */
  @Test
  @WithMockUser
  void view_dropsAMalformedSort() throws Exception {
    PageResponse<PersonalInventoryItemDto> empty =
        new PageResponse<>(List.of(), 0, 50, 0, 0, List.of());
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(empty);
    when(backendApiClient.get(anyString(), anyTypeRef(), any(Object[].class))).thenReturn(empty);

    mockMvc
        .perform(get("/personal-inventory").param("sort", "a&admin=true,asc"))
        .andExpect(status().isOk());

    ArgumentCaptor<String> uriCaptor = ArgumentCaptor.captor();
    verify(backendApiClient, atLeastOnce()).get(uriCaptor.capture(), anyTypeRef(), eq(50));
    assertEquals("/api/v1/personal-inventory?size={size}", uriCaptor.getAllValues().getFirst());
  }

  /**
   * The location filter combines with the search, offers the places of the items on the page and in
   * the swapped list, and stays in the pagination links (REQ-INV-076).
   */
  @Test
  @WithMockUser
  void view_filtersByThePlaceBesideTheSearch() throws Exception {
    UUID orison = UUID.randomUUID();
    when(backendApiClient.get(
            startsWith("/api/v1/personal-inventory?"), anyTypeRef(), any(Object[].class)))
        .thenReturn(new PageResponse<PersonalInventoryItemDto>(List.of(), 0, 50, 51, 2, List.of()));
    when(backendApiClient.get(eq("/api/v1/personal-inventory/item-locations"), anyTypeRef()))
        .thenReturn(List.of(new LocationReferenceDto(orison, "Orison")));

    String page = html("q", "Med Pen", "locationId", orison.toString());

    verify(backendApiClient)
        .get(
            eq("/api/v1/personal-inventory?size={size}&q={q}&locationId={locationId}"),
            anyTypeRef(),
            eq(50),
            eq("Med Pen"),
            eq(orison));
    LocationFilterMarkup control = LocationFilterMarkup.control(page);
    assertEquals(List.of("Alle Orte", "Orison"), control.labels());
    assertEquals(
        List.of(new LocationFilterMarkup.Option(orison.toString(), "Orison", true)),
        control.chosen());
    assertTrue(
        page.contains("/personal-inventory?q=Med%20Pen&amp;locationId=" + orison + "&amp;page=1"),
        page);
    assertTrue(page.contains("data-testid=\"empty-state-action\""), page);
    assertEquals(
        control,
        LocationFilterMarkup.offer(
            html("q", "Med Pen", "locationId", orison.toString(), "fragment", "results")));
  }

  /** A term with characters that a query reserves survives the page and size links. */
  @Test
  @WithMockUser
  void view_keepsAReservedCharacterOfTheSearchInTheLinks() throws Exception {
    when(backendApiClient.get(
            startsWith("/api/v1/personal-inventory?"), anyTypeRef(), any(Object[].class)))
        .thenReturn(new PageResponse<PersonalInventoryItemDto>(List.of(), 0, 50, 51, 2, List.of()));

    String page = html("q", "A+B & 50% #1");

    assertTrue(
        page.contains("/personal-inventory?q=A%2BB%20%26%2050%25%20%231&amp;page=1&amp;size=50"),
        page);
  }

  /** A crafted place filters nothing instead of failing the page. */
  @Test
  @WithMockUser
  void view_dropsAMalformedPlace() throws Exception {
    when(backendApiClient.get(anyString(), anyTypeRef(), any(Object[].class)))
        .thenReturn(new PageResponse<PersonalInventoryItemDto>(List.of(), 0, 50, 0, 0, List.of()));

    String page = html("locationId", "Orison");

    verify(backendApiClient)
        .get(eq("/api/v1/personal-inventory?size={size}"), anyTypeRef(), eq(50));
    assertFalse(page.contains("data-testid=\"empty-state-action\""), page);
  }

  /**
   * Renders the page in German.
   *
   * @param params the request parameters as name and value pairs
   * @return the HTML
   * @throws Exception when the request fails
   */
  private String html(String... params) throws Exception {
    MockHttpServletRequestBuilder request = get("/personal-inventory").locale(Locale.GERMAN);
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

  /**
   * The Items tab follows the list pattern: the „Mein Inventar" page head with the „Persönlich"
   * eyebrow and one primary action, both tab counts, one live search without a „Filtern" button,
   * the stacked data table and no HUD box or greeting.
   */
  @Test
  @WithMockUser
  void view_rendersTheListPatternWithBothTabCounts() throws Exception {
    PersonalInventoryItemDto item =
        new PersonalInventoryItemDto(
            UUID.randomUUID(),
            "Medpen",
            "note",
            UUID.randomUUID(),
            PersonalInventoryLocationType.CITY,
            "Lorville",
            3,
            0L,
            null,
            null);
    PageResponse<PersonalInventoryItemDto> items =
        new PageResponse<>(List.of(item), 0, 50, 1, 1, List.of());
    PageResponse<PersonalInventoryItemDto> blueprints =
        new PageResponse<>(List.of(), 0, 1, 42, 42, List.of());
    when(backendApiClient.get(
            startsWith("/api/v1/personal-inventory?"), anyTypeRef(), any(Object[].class)))
        .thenReturn(items);
    when(backendApiClient.get(startsWith("/api/v1/personal-blueprints?"), anyTypeRef()))
        .thenReturn(blueprints);

    String html =
        mockMvc
            .perform(get("/personal-inventory").locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertTrue(html.contains("data-testid=\"page-head\""), html);
    assertTrue(html.contains("data-testid=\"page-eyebrow\""), html);
    assertTrue(html.contains("Mein Inventar"), html);
    assertEquals(1, html.split("btn--cta krt-pi-create", -1).length - 1, "one primary action");
    assertTrue(html.contains("data-testid=\"toolbar-search\""), html);
    assertTrue(html.contains("data-table data-table--stack krt-pi-table"), html);
    assertTrue(html.contains("<span class=\"tab-count\">42</span>"), html);
    assertTrue(html.contains("data-item-id="), html);
    String main = html.substring(html.indexOf("<main"), html.indexOf("</main>"));
    assertFalse(main.contains("hud-box"), "no HUD box");
    assertFalse(main.contains("class=\"greeting"), "no greeting");
    assertFalse(main.contains("krtm-"), "no migrated inline classes");
    assertFalse(main.contains("type=\"submit\""), "the search filters live, without a button");
  }

  @Test
  @WithMockUser
  void locationSearch_passesMultiWordQueryAsUriVariable() throws Exception {
    when(backendApiClient.get(anyString(), anyTypeRef(), any(Object[].class)))
        .thenReturn(List.of());

    mockMvc
        .perform(get("/personal-inventory/location-search").param("q", "Port Olisar"))
        .andExpect(status().isOk());

    ArgumentCaptor<String> uriCaptor = ArgumentCaptor.captor();
    ArgumentCaptor<Object> qCaptor = ArgumentCaptor.captor();
    verify(backendApiClient).get(uriCaptor.capture(), anyTypeRef(), qCaptor.capture(), eq(25));
    assertTrue(uriCaptor.getValue().contains("q={q}"), uriCaptor.getValue());
    assertEquals("Port Olisar", qCaptor.getValue());
  }

  @Test
  @WithMockUser
  void locationSearch_passesUmlautQueryAsUriVariable_notFormEncoded() throws Exception {
    when(backendApiClient.get(anyString(), anyTypeRef(), any(Object[].class)))
        .thenReturn(List.of());

    String term = "Müller Hütte";
    mockMvc
        .perform(get("/personal-inventory/location-search").param("q", term))
        .andExpect(status().isOk());

    ArgumentCaptor<String> uriCaptor = ArgumentCaptor.captor();
    ArgumentCaptor<Object> qCaptor = ArgumentCaptor.captor();
    verify(backendApiClient).get(uriCaptor.capture(), anyTypeRef(), qCaptor.capture(), eq(25));
    assertTrue(uriCaptor.getValue().contains("q={q}"), uriCaptor.getValue());
    assertEquals(term, qCaptor.getValue());
  }

  /** An entry links its place on the starmap, and none the starmap does not show. */
  @Test
  @WithMockUser
  void anEntryLinksItsPlaceOnTheStarmap() throws Exception {
    UUID place = UUID.randomUUID();
    PersonalInventoryItemDto item =
        new PersonalInventoryItemDto(
            UUID.randomUUID(),
            "Medpen",
            "note",
            place,
            PersonalInventoryLocationType.CITY,
            "Lorville",
            3,
            0L,
            null,
            null);
    when(backendApiClient.get(
            startsWith("/api/v1/personal-inventory?"), anyTypeRef(), any(Object[].class)))
        .thenReturn(new PageResponse<>(List.of(item), 0, 50, 1, 1, List.of()));

    mockMvc
        .perform(get("/personal-inventory"))
        .andExpect(content().string(containsString("Lorville")))
        .andExpect(content().string(not(containsString(StarmapPlaces.SYMBOL))));

    StarmapPlaces.show(backendApiClient, place);

    mockMvc
        .perform(get("/personal-inventory"))
        .andExpect(content().string(containsString(StarmapPlaces.link(place, "stock"))));
  }
}
