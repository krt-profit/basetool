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
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.ConceptOverrideDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LocationDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ManufacturerDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipCatalogueFacts;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeStatus;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.SquadronShipOverviewDto;
import de.greluc.krt.profit.basetool.frontend.identity.model.MyHomeLocationResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CachedCatalog;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
class HangarPageControllerMvcTest {

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void shipCatalogueFacts_showNormalizedCapacitiesAndSourceBuild() throws Exception {
    String html =
        hangarWith(
            new ShipCatalogueFacts(
                0.71,
                12.0,
                2,
                1000.0,
                500.0,
                7.8,
                4.6,
                new BigDecimal("2.000"),
                new BigDecimal("32.000"),
                List.of(1.0, 2.0, 32.0),
                "4.10.2-LIVE"),
            "en");

    assertThat(html)
        .contains(
            "hangar-catalogue-facts",
            "Inventory: 0.71 SCU",
            "Ore capacity: 12 SCU",
            "Workbench: 2 SCU",
            "Mining storage: 32 SCU",
            "Medical: T2",
            "Hull: 1,000",
            "Shields: 500",
            "Hydrogen: 7.8 SCU",
            "Quantum fuel: 4.6 SCU",
            "Containers: 1–32 SCU",
            "4.10.2-LIVE");
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void aShipWhoseGridsTakeOneContainerSize_namesThatSize() throws Exception {
    String html =
        hangarWith(
            new ShipCatalogueFacts(
                null, null, null, null, null, null, null, null, null, List.of(32.0), null),
            "de");

    assertThat(html).contains("hangar-cargo-containers", "Container: 32 SCU");
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void aShipWithoutContainerGrids_orWithUnknownSizes_showsNoContainerChip() throws Exception {
    assertThat(
            hangarWith(
                new ShipCatalogueFacts(
                    null, null, null, null, null, null, null, null, null, List.of(), null),
                "en"))
        .doesNotContain("hangar-cargo-containers");
    assertThat(
            hangarWith(
                new ShipCatalogueFacts(
                    null, null, null, null, null, null, null, null, null, null, null),
                "en"))
        .doesNotContain("hangar-cargo-containers");
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void aShipWithoutWorkbenchOrMiningStorage_showsNeitherChip() throws Exception {
    String html =
        hangarWith(
            new ShipCatalogueFacts(
                null, null, null, null, null, null, null, BigDecimal.ZERO, null, null, null),
            "de");

    assertThat(html).doesNotContain("hangar-cargo-crafting", "hangar-cargo-mining");
  }

  /**
   * Renders the hangar with one ship of a type with the given catalogue facts.
   *
   * @param facts the type's catalogue facts
   * @param lang the page language
   * @return the page's HTML
   * @throws Exception when the request fails
   */
  private String hangarWith(ShipCatalogueFacts facts, String lang) throws Exception {
    ShipTypeDto type =
        new ShipTypeDto(
            UUID.randomUUID(), "Avenger Stalker", null, null, BigDecimal.ZERO, false, facts, false);
    ShipDto ship =
        new ShipDto(
            UUID.randomUUID(),
            "Stalker",
            type,
            "LTI",
            null,
            true,
            null,
            null,
            0L,
            0L,
            null,
            null,
            false,
            false);
    when(backendApiClient.get(eq("/api/v1/hangar/my-ships?page=0&size=50"), anyTypeRef()))
        .thenReturn(new PageResponse<>(List.of(ship), 0, 50, 1, 1, List.of()));

    return mockMvc
        .perform(get("/hangar").param("lang", lang))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void aShipOfATypeTheGameFilesDoNotList_showsTheNoticeAndItsTypeForTheEditDialog()
      throws Exception {
    UUID typeId = UUID.randomUUID();
    ShipTypeDto concept =
        new ShipTypeDto(
            typeId,
            "Kraken",
            null,
            null,
            BigDecimal.ZERO,
            false,
            null,
            false,
            null,
            false,
            true,
            ShipTypeStatus.NOT_IN_GAME,
            ConceptOverrideDto.AUTOMATIC);
    ShipDto ship =
        new ShipDto(
            UUID.randomUUID(),
            "Pledged Kraken",
            concept,
            "LTI",
            null,
            false,
            null,
            null,
            0L,
            0L,
            null,
            null,
            false,
            false);
    when(backendApiClient.get(eq("/api/v1/hangar/my-ships?page=0&size=50"), anyTypeRef()))
        .thenReturn(new PageResponse<>(List.of(ship), 0, 50, 1, 1, List.of()));

    String html =
        mockMvc
            .perform(get("/hangar").header("Accept-Language", "de"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("data-testid=\"type-status-not-in-game\"", "Nicht im Spiel")
        .contains("data-type=\"" + typeId + "\"", "data-type-name=\"Kraken\"")
        .doesNotContain("data-testid=\"no-longer-in-game\"");
  }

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
  void viewHangar_ShouldRenderHangarView() throws Exception {
    PageResponse<ShipDto> ships = new PageResponse<>(List.of(), 0, 10, 0, 1, List.of());

    ShipTypeDto shipType =
        new ShipTypeDto(
            UUID.randomUUID(), "Avenger Titan", null, "Titan", new BigDecimal("0"), false);
    PageResponse<ShipTypeDto> shipTypes =
        new PageResponse<>(List.of(shipType), 0, 10, 1, 1, List.of());

    LocationDto location = new LocationDto(UUID.randomUUID(), "Area18", "City", false, false, null);
    PageResponse<LocationDto> locations =
        new PageResponse<>(List.of(location), 0, 10, 1, 1, List.of());

    when(backendApiClient.get(eq("/api/v1/hangar/my-ships?page=0&size=50"), anyTypeRef()))
        .thenReturn(ships);
    when(backendApiClient.getCached(eq(CachedCatalog.SHIP_TYPES_HOLDABLE), anyTypeRef()))
        .thenReturn(shipTypes);
    when(backendApiClient.getCached(eq(CachedCatalog.LOCATIONS), anyTypeRef()))
        .thenReturn(locations);

    mockMvc
        .perform(get("/hangar"))
        .andExpect(status().isOk())
        .andExpect(view().name("hangar/hangar"));
  }

  /**
   * The ship dialog's manufacturer filter offers only makers of holdable ships (REQ-HANGAR-020).
   */
  @Test
  @WithMockUser
  void theShipDialogOffersOnlyManufacturersOfHoldableShipTypes() throws Exception {
    ManufacturerDto drake =
        new ManufacturerDto(
            UUID.randomUUID(), "Drake Interplanetary", "DRAK", null, null, null, false);
    ManufacturerDto weaponsOnly =
        new ManufacturerDto(UUID.randomUUID(), "Behring", "BEHR", null, null, null, false);
    ShipTypeDto cutlass =
        new ShipTypeDto(UUID.randomUUID(), "Cutlass Black", drake, null, BigDecimal.ZERO, false);
    when(backendApiClient.get(eq("/api/v1/hangar/my-ships?page=0&size=50"), anyTypeRef()))
        .thenReturn(new PageResponse<>(List.of(), 0, 50, 0, 1, List.of()));
    when(backendApiClient.getCached(eq(CachedCatalog.SHIP_TYPES_HOLDABLE), anyTypeRef()))
        .thenReturn(new PageResponse<>(List.of(cutlass), 0, 1000, 1, 1, List.of()));
    when(backendApiClient.getCached(eq(CachedCatalog.MANUFACTURERS), anyTypeRef()))
        .thenReturn(new PageResponse<>(List.of(weaponsOnly, drake), 0, 1000, 2, 1, List.of()));

    String html =
        mockMvc
            .perform(get("/hangar"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .containsPattern(
            "(?s)<select id=\"ship-manufacturer\".*?<option value=\""
                + drake.id()
                + "\">Drake Interplanetary</option>")
        .doesNotContain(weaponsOnly.id().toString());
  }

  /** The add-ship dialog starts at the member's home location (REQ-PATCH-033). */
  @Test
  @WithMockUser
  void theShipDialogCarriesTheHomeLocationAsItsDefault() throws Exception {
    UUID home = UUID.fromString("5a1e0000-0000-4000-8000-00000000d001");
    when(backendApiClient.get(eq("/api/v1/hangar/my-ships?page=0&size=50"), anyTypeRef()))
        .thenReturn(new PageResponse<>(List.of(), 0, 50, 0, 1, List.of()));
    when(backendApiClient.get("/api/v1/users/me/home-location", MyHomeLocationResponse.class))
        .thenReturn(new MyHomeLocationResponse(home, 1L));

    String html =
        mockMvc
            .perform(get("/hangar"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .containsPattern("id=\"ship-location\"[^>]*data-default-location=\"" + home + "\"");
  }

  @Test
  @WithMockUser
  void viewHangar_ShouldExcludeCheckboxesFromFormGroupInputRule() throws Exception {
    PageResponse<ShipDto> ships = new PageResponse<>(List.of(), 0, 10, 0, 1, List.of());
    when(backendApiClient.get(eq("/api/v1/hangar/my-ships?page=0&size=50"), anyTypeRef()))
        .thenReturn(ships);

    mockMvc
        .perform(get("/hangar"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("/css/hangar/hangar-ships")));
    String shipsCss;
    try (InputStream in = getClass().getResourceAsStream("/static/css/hangar/hangar-ships.css")) {
      shipsCss = new String(Objects.requireNonNull(in).readAllBytes(), StandardCharsets.UTF_8);
    }
    assertThat(shipsCss)
        .contains(".form-group input:where(:not([type='checkbox'], [type='radio']))")
        .doesNotContain(".form-group input[type=");
  }

  @Test
  @WithMockUser
  void viewHangar_ShouldRenderServerSideSearchFormWhenHangarHasShips() throws Exception {
    ManufacturerDto manufacturer =
        new ManufacturerDto(UUID.randomUUID(), "Aegis Dynamics", "AEGS", null, null, null, false);
    ShipTypeDto shipType =
        new ShipTypeDto(
            UUID.randomUUID(), "Avenger Titan", manufacturer, "Titan", new BigDecimal("0"), false);
    ShipDto ship =
        new ShipDto(
            UUID.randomUUID(),
            "My Titan",
            shipType,
            "LTI",
            null,
            true,
            null,
            null,
            0L,
            0L,
            null,
            null,
            false,
            false);
    PageResponse<ShipDto> ships = new PageResponse<>(List.of(ship), 0, 50, 1, 1, List.of());

    when(backendApiClient.get(eq("/api/v1/hangar/my-ships?page=0&size=50"), anyTypeRef()))
        .thenReturn(ships);

    mockMvc
        .perform(get("/hangar"))
        .andExpect(status().isOk())
        .andExpect(view().name("hangar/hangar"))
        .andExpect(content().string(containsString("id=\"hangar-filter-form\"")))
        .andExpect(content().string(containsString("id=\"hangar-ship-filter\"")))
        .andExpect(content().string(containsString("name=\"search\"")))
        .andExpect(content().string(containsString("Avenger Titan")))
        .andExpect(content().string(containsString("data-testid=\"manufacturer-badge\"")))
        .andExpect(content().string(containsString("data-testid=\"ship-type-mark\"")));
  }

  @Test
  @WithMockUser
  void viewHangar_ShouldRenderHomeLocationButtonAndCuratedOptions() throws Exception {
    ManufacturerDto manufacturer =
        new ManufacturerDto(UUID.randomUUID(), "Aegis Dynamics", "AEGS", null, null, null, false);
    ShipTypeDto shipType =
        new ShipTypeDto(
            UUID.randomUUID(), "Avenger Titan", manufacturer, "Titan", new BigDecimal("0"), false);
    ShipDto ship =
        new ShipDto(
            UUID.randomUUID(),
            "My Titan",
            shipType,
            "LTI",
            null,
            true,
            null,
            null,
            0L,
            0L,
            null,
            null,
            false,
            false);
    PageResponse<ShipDto> ships = new PageResponse<>(List.of(ship), 0, 1000, 1, 1, List.of());

    LocationDto homeLoc = new LocationDto(UUID.randomUUID(), "Orison", null, false, true, 1L);

    when(backendApiClient.get(eq("/api/v1/hangar/my-ships?page=0&size=50"), anyTypeRef()))
        .thenReturn(ships);
    when(backendApiClient.getCached(eq(CachedCatalog.LOCATIONS_HOME), anyTypeRef()))
        .thenReturn(List.of(homeLoc));

    mockMvc
        .perform(get("/hangar"))
        .andExpect(status().isOk())
        .andExpect(view().name("hangar/hangar"))
        .andExpect(content().string(containsString("id=\"set-home-location-btn\"")))
        .andExpect(content().string(containsString("id=\"home-location-modal\"")))
        .andExpect(content().string(containsString("Orison")));
  }

  @Test
  @WithMockUser
  void viewHangar_FragmentResults_RendersOnlyTheShipTableFragment() throws Exception {
    ManufacturerDto manufacturer =
        new ManufacturerDto(UUID.randomUUID(), "Aegis Dynamics", "AEGS", null, null, null, false);
    ShipTypeDto shipType =
        new ShipTypeDto(
            UUID.randomUUID(), "Avenger Titan", manufacturer, "Titan", new BigDecimal("0"), false);
    ShipDto ship =
        new ShipDto(
            UUID.randomUUID(),
            "My Titan",
            shipType,
            "LTI",
            null,
            true,
            null,
            null,
            0L,
            0L,
            null,
            null,
            false,
            false);
    PageResponse<ShipDto> ships = new PageResponse<>(List.of(ship), 0, 50, 1, 1, List.of());

    when(backendApiClient.get(eq("/api/v1/hangar/my-ships?page=0&size=50"), anyTypeRef()))
        .thenReturn(ships);

    mockMvc
        .perform(get("/hangar").param("fragment", "results"))
        .andExpect(status().isOk())
        .andExpect(view().name("hangar/hangar :: hangarResults"))
        .andExpect(content().string(containsString("data-testid=\"hangar-ship-row\"")))
        .andExpect(content().string(containsString("id=\"hangar-stats\"")))
        .andExpect(
            content()
                .string(
                    org.hamcrest.Matchers.not(containsString("data-testid=\"hangar-add-ship\""))))
        .andExpect(
            content()
                .string(org.hamcrest.Matchers.not(containsString("id=\"hangar-ship-filter\""))))
        .andExpect(content().string(org.hamcrest.Matchers.not(containsString("id=\"ship-modal\""))))
        .andExpect(
            content()
                .string(org.hamcrest.Matchers.not(containsString("id=\"fleetview-import-btn\""))));
  }

  @Test
  @WithMockUser
  void viewSquadron_ShouldRenderSearchFormAndPageSizePicker() throws Exception {
    ManufacturerDto manufacturer =
        new ManufacturerDto(
            UUID.randomUUID(), "Drake Interplanetary", "DRAK", null, null, null, false);
    ShipTypeDto shipType =
        new ShipTypeDto(
            UUID.randomUUID(), "Cutlass Black", manufacturer, null, new BigDecimal("0"), false);
    SquadronShipOverviewDto overview = new SquadronShipOverviewDto(shipType, 3L, 1L, 0L, List.of());
    PageResponse<SquadronShipOverviewDto> page =
        new PageResponse<>(List.of(overview), 0, 50, 12, 1, List.of());

    when(backendApiClient.get(eq("/api/v1/hangar/squadron-overview?page=0&size=50"), anyTypeRef()))
        .thenReturn(page);

    mockMvc
        .perform(get("/hangar/squadron"))
        .andExpect(status().isOk())
        .andExpect(view().name("hangar/hangar"))
        .andExpect(content().string(containsString("id=\"squadron-filter-form\"")))
        .andExpect(content().string(containsString("id=\"squadron-ship-filter\"")))
        .andExpect(content().string(containsString("page-size-picker")))
        .andExpect(content().string(containsString("/hangar/squadron?page=0&amp;size=10")))
        .andExpect(content().string(containsString("/hangar/squadron?page=0&amp;size=100")))
        .andExpect(content().string(containsString("Cutlass Black")))
        .andExpect(content().string(containsString("data-live-sync-topic=\"hangar-units\"")));
  }

  /** The org-unit tab listens to the pinned unit's room, or to the all-units room without a pin. */
  @Test
  void unitLiveSyncTopic_namesThePinnedUnitsRoomOrTheAllUnitsRoom() {
    UUID pin = UUID.fromString("3c9e1d2a-4b5f-4a6e-8d7c-9b0a1f2e3d4c");

    org.assertj.core.api.Assertions.assertThat(HangarPageController.unitLiveSyncTopic(pin))
        .isEqualTo("hangar-unit:" + pin);
    org.assertj.core.api.Assertions.assertThat(HangarPageController.unitLiveSyncTopic(null))
        .isEqualTo("hangar-units");
  }

  /** The org-unit tab's swap returns only the tree fragment, without the tabs or the toolbar. */
  @Test
  @WithMockUser
  void viewSquadron_FragmentResults_RendersOnlyTheTreeFragment() throws Exception {
    ShipTypeDto shipType =
        new ShipTypeDto(UUID.randomUUID(), "Cutlass Black", null, null, new BigDecimal("0"), false);
    SquadronShipOverviewDto overview = new SquadronShipOverviewDto(shipType, 3L, 1L, 0L, List.of());
    PageResponse<SquadronShipOverviewDto> page =
        new PageResponse<>(List.of(overview), 0, 50, 1, 1, List.of());
    when(backendApiClient.get(eq("/api/v1/hangar/squadron-overview?page=0&size=50"), anyTypeRef()))
        .thenReturn(page);

    mockMvc
        .perform(get("/hangar/squadron").param("fragment", "results"))
        .andExpect(status().isOk())
        .andExpect(view().name("hangar/hangar :: squadronResults"))
        .andExpect(content().string(containsString("data-testid=\"squadron-type-row\"")))
        .andExpect(
            content()
                .string(org.hamcrest.Matchers.not(containsString("data-testid=\"hangar-tabs\""))))
        .andExpect(
            content()
                .string(org.hamcrest.Matchers.not(containsString("id=\"squadron-filter-form\""))));
  }

  @Test
  @WithMockUser
  void viewSquadron_ShouldSnapUnsupportedPageSizeToDefault() throws Exception {
    PageResponse<SquadronShipOverviewDto> page =
        new PageResponse<>(List.of(), 0, 50, 0, 1, List.of());
    when(backendApiClient.get(eq("/api/v1/hangar/squadron-overview?page=0&size=50"), anyTypeRef()))
        .thenReturn(page);

    mockMvc
        .perform(get("/hangar/squadron").param("size", "5000"))
        .andExpect(status().isOk())
        .andExpect(view().name("hangar/hangar"));
  }

  @Test
  @WithMockUser
  void viewSquadron_ShouldForwardSearchAndKeepItInPaginationLinks() throws Exception {
    PageResponse<SquadronShipOverviewDto> page =
        new PageResponse<>(List.of(), 0, 50, 12, 1, List.of());
    when(backendApiClient.get(
            eq("/api/v1/hangar/squadron-overview?page=0&size=50&search={search}"),
            anyTypeRef(),
            eq("Cutlass")))
        .thenReturn(page);

    mockMvc
        .perform(get("/hangar/squadron").param("search", "Cutlass"))
        .andExpect(status().isOk())
        .andExpect(view().name("hangar/hangar"))
        .andExpect(
            content()
                .string(containsString("/hangar/squadron?search=Cutlass&amp;page=0&amp;size=10")))
        .andExpect(content().string(containsString("href=\"/hangar/squadron?size=50\"")));
  }

  @Test
  @WithMockUser
  void viewSquadron_passesMultiWordSearchAsUriVariable() throws Exception {
    PageResponse<SquadronShipOverviewDto> page =
        new PageResponse<>(List.of(), 0, 50, 0, 1, List.of());
    when(backendApiClient.get(
            eq("/api/v1/hangar/squadron-overview?page=0&size=50&search={search}"),
            anyTypeRef(),
            eq("Cutlass Black")))
        .thenReturn(page);

    mockMvc
        .perform(get("/hangar/squadron").param("search", "Cutlass Black"))
        .andExpect(status().isOk());

    verify(backendApiClient)
        .get(
            eq("/api/v1/hangar/squadron-overview?page=0&size=50&search={search}"),
            anyTypeRef(),
            eq("Cutlass Black"));
  }
}
