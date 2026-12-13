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
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.ConceptOverride;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ConceptOverrideDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixRevisionDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixWaitingDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerWaitingReason;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ManufacturerDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.RsiProductionStatus;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeStatus;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Render test for {@code /ship-data}: the {@code ship-data.js} module tag after the inline
 * bootstrap is present and the response ends with {@code </html>}, guarding against inline-script
 * truncation, and the page follows the list pattern (REQ-UI-027).
 */
@SpringBootTest
class ShipDataPageControllerMvcTest {

  private MockMvc mockMvc;

  private static final String LIST_TEMPLATE =
      "/api/v1/ship-types?includeHidden=true&sort=name,asc&page={page}&size={size}";

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean
  private org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
      clientRegistrationRepository;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  /**
   * Stubs one manufacturer and one ship type, or none of either.
   *
   * @param empty whether both catalogues come back empty
   */
  private void stubCatalogue(boolean empty) {
    stubCatalogue(empty, null, null, "English ship description");
  }

  /**
   * Stubs optional catalogue names and a ship description with the API's German fallback.
   *
   * @param empty whether both catalogues come back empty
   * @param manufacturerNameDe the manufacturer's German name, or {@code null}
   * @param shipTypeNameDe the ship type's German name, or {@code null}
   * @param shipTypeDescriptionEn the ship type's English description, or {@code null}
   */
  private void stubCatalogue(
      boolean empty,
      @Nullable String manufacturerNameDe,
      @Nullable String shipTypeNameDe,
      @Nullable String shipTypeDescriptionEn) {
    stubCatalogue(
        empty,
        manufacturerNameDe,
        shipTypeNameDe,
        shipTypeDescriptionEn,
        ShipTypeStatus.FLIGHT_READY,
        ConceptOverrideDto.AUTOMATIC);
  }

  /**
   * Stubs one ship type with a status and a concept-ship override (REQ-P4K-081).
   *
   * @param status the ship type's status
   * @param override the ship type's override
   */
  private void stubConceptShipType(ShipTypeStatus status, ConceptOverrideDto override) {
    stubCatalogue(false, null, null, "English ship description", status, override);
  }

  /**
   * Stubs the catalogues with every variable part of the ship type.
   *
   * @param empty whether both catalogues come back empty
   * @param manufacturerNameDe the manufacturer's German name, or {@code null}
   * @param shipTypeNameDe the ship type's German name, or {@code null}
   * @param shipTypeDescriptionEn the ship type's English description, or {@code null}
   * @param status the ship type's status
   * @param override the ship type's concept-ship override
   */
  private void stubCatalogue(
      boolean empty,
      @Nullable String manufacturerNameDe,
      @Nullable String shipTypeNameDe,
      @Nullable String shipTypeDescriptionEn,
      ShipTypeStatus status,
      ConceptOverrideDto override) {
    ManufacturerDto manufacturer =
        new ManufacturerDto(
            UUID.randomUUID(),
            "Aegis Dynamics",
            "AEGS",
            "Aegis",
            "https://example/aegis",
            "Mil-style",
            false,
            manufacturerNameDe,
            UUID.randomUUID());
    ShipTypeDto shipType =
        new ShipTypeDto(
            UUID.randomUUID(),
            "Avenger Titan",
            manufacturer,
            shipTypeDescriptionEn == null
                ? "Nur deutsche Schiffsbeschreibung"
                : shipTypeDescriptionEn,
            new BigDecimal("8"),
            true,
            null,
            false,
            shipTypeNameDe,
            shipTypeDescriptionEn != null,
            status == ShipTypeStatus.NOT_IN_GAME,
            status,
            override);
    List<ManufacturerDto> manufacturers = empty ? List.of() : List.of(manufacturer);
    List<ShipTypeDto> shipTypes = empty ? List.of() : List.of(shipType);
    PageResponse<ManufacturerDto> manufacturersPage =
        new PageResponse<>(
            manufacturers, 0, 1000, manufacturers.size(), 1, Collections.emptyList());
    PageResponse<ShipTypeDto> shipTypesPage =
        new PageResponse<>(shipTypes, 0, 1000, shipTypes.size(), 1, Collections.emptyList());

    when(backendApiClient.get(
            eq("/api/v1/manufacturers?size=1000&sort=name,asc&includeHidden=true&page={page}"),
            anyTypeRef(),
            eq(0)))
        .thenReturn(manufacturersPage);
    when(backendApiClient.get(
            eq("/api/v1/ship-types?size=1000&sort=name,asc&includeHidden=true&page={page}"),
            anyTypeRef(),
            eq(0)))
        .thenReturn(shipTypesPage);
    when(backendApiClient.get(eq(LIST_TEMPLATE), anyTypeRef(), eq(0), eq(25)))
        .thenReturn(
            new PageResponse<>(
                shipTypes, 0, 25, shipTypes.size(), shipTypes.isEmpty() ? 0 : 1, List.of()));
  }

  /**
   * Asserts the extracted {@code ship-data.js} module tag (emitted AFTER both datalists and the
   * interpolated bootstrap) appears in the rendered HTML — proof that the Thymeleaf inline
   * truncation does not strike again.
   */
  @Test
  @WithMockUser(roles = "ADMIN")
  void listData_ShouldRenderModuleTag_AfterBothDatalists() throws Exception {
    stubCatalogue(false);

    mockMvc
        .perform(get("/ship-data"))
        .andExpect(status().isOk())
        .andExpect(view().name("catalogue/ship-data"))
        .andExpect(content().string(containsString("id=\"shipTypeNames-data\"")))
        .andExpect(content().string(containsString("id=\"mfgNames-data\"")))
        .andExpect(content().string(containsString("value=\"Avenger Titan\"")))
        .andExpect(content().string(containsString("value=\"Aegis Dynamics\"")))
        .andExpect(content().string(containsString("src=\"/js/catalogue/ship-data.js\"")))
        .andExpect(content().string(containsString("</html>")));
  }

  /**
   * A German and an English page both show the English names, and a manufacturer without a Fan Kit
   * logo shows its abbreviation badge (REQ-P4K-022, REQ-P4K-023).
   *
   * @throws Exception if a request fails
   */
  @Test
  @WithMockUser(roles = "ADMIN")
  void englishNamesShowOnAGermanPage_andAManufacturerWithoutALogoShowsItsBadge() throws Exception {
    stubCatalogue(false, "Aegis Dynamik", "Avenger Titan DE", "English ship description");

    String german =
        mockMvc
            .perform(get("/ship-data").param("lang", "de"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String english =
        mockMvc
            .perform(get("/ship-data").param("lang", "en"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(german)
        .contains("class=\"cell-title\">Aegis Dynamics</span>")
        .contains("class=\"cell-title\">Avenger Titan</span>")
        .contains("English ship description")
        .doesNotContain("Aegis Dynamik", "Avenger Titan DE")
        .contains("data-testid=\"manufacturer-badge\"")
        .doesNotContain("data-testid=\"manufacturer-logo\"");
    assertThat(english)
        .contains("class=\"cell-title\">Aegis Dynamics</span>")
        .contains("class=\"cell-title\">Avenger Titan</span>")
        .contains("English ship description")
        .doesNotContain("Aegis Dynamik");
  }

  @ParameterizedTest
  @CsvSource({"de, ''", "en, ''", "de, results", "en, results"})
  @WithMockUser(roles = "KRT_MEMBER")
  void shipDescriptionStaysEmptyWhenOnlyGermanExists(String lang, String fragment)
      throws Exception {
    stubCatalogue(false, null, null, null);

    String html =
        mockMvc
            .perform(get("/ship-data").param("lang", lang).param("fragment", fragment))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("class=\"cell-title\">Avenger Titan</span>")
        .doesNotContain("Nur deutsche Schiffsbeschreibung");
  }

  /**
   * A German page shows the name of a row without a German name.
   *
   * @throws Exception if the request fails
   */
  @Test
  @WithMockUser(roles = "ADMIN")
  void aGermanPage_showsTheNameOfARowWithoutAGermanName() throws Exception {
    stubCatalogue(false);

    String german =
        mockMvc
            .perform(get("/ship-data").param("lang", "de"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(german).contains("class=\"cell-title\">Aegis Dynamics</span>");
  }

  /**
   * An admin sees the list pattern: the page head with the master-data eyebrow and the reset in its
   * overflow menu, both catalogues as stacked tables in flush cards, row toggles as quiet buttons,
   * a hidden entry marked by its row class, and no HUD box or greeting banner.
   *
   * @throws Exception if the request fails
   */
  @Test
  @WithMockUser(roles = "ADMIN")
  void anAdminSeesTheListPatternWithTheResetInTheOverflowMenu() throws Exception {
    stubCatalogue(false);

    String html =
        mockMvc
            .perform(get("/ship-data"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("class=\"page-head\"")
        .containsPattern("class=\"page-eyebrow\"[^>]*>Einsatz &amp; Flotte<")
        .contains("data-testid=\"overflow-menu-toggle\"")
        .contains("data-testid=\"ship-data-reset-fitted\"")
        .contains("id=\"shipTypesTable\" class=\"data-table data-table--stack\"")
        .contains("id=\"manufacturersTable\" class=\"data-table data-table--stack\"")
        .contains("class=\"btn btn-ghost btn-xs\"")
        .contains("class=\"is-hidden-entry\"")
        .contains("class=\"chip chip--muted row-hidden-chip\"")
        .doesNotContain("krtm-")
        .doesNotContain("hud-box")
        .doesNotContain("class=\"greeting")
        .doesNotContain("btn--cta");
  }

  /**
   * A member sees the same lists without any admin control: no overflow menu, no visibility toggle,
   * no reset dialog.
   *
   * @throws Exception if the request fails
   */
  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void aMemberSeesNoAdminControls() throws Exception {
    stubCatalogue(false);

    String html =
        mockMvc
            .perform(get("/ship-data"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("class=\"page-head\"")
        .contains("Avenger Titan")
        .doesNotContain("ship-data-reset-fitted")
        .doesNotContain("js-visibility-toggle")
        .doesNotContain("reset-fitted-confirm-modal");
  }

  /**
   * The ship types are paginated server-side: the section count shows every match, the footer the
   * page links with the search kept, while the manufacturers stay one complete list.
   *
   * @throws Exception if the request fails
   */
  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void theShipTypesArePaginatedServerSide() throws Exception {
    stubCatalogue(false);
    ShipTypeDto cutlass =
        new ShipTypeDto(UUID.randomUUID(), "Cutlass Black", null, null, new BigDecimal("3"), false);
    when(backendApiClient.get(
            eq(LIST_TEMPLATE + "&query={query}"), anyTypeRef(), eq(0), eq(25), eq("Cut")))
        .thenReturn(new PageResponse<>(List.of(cutlass), 0, 25, 281, 12, List.of()));

    String html =
        mockMvc
            .perform(get("/ship-data").param("query", "Cut"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .containsPattern(
            "data-testid=\"sd-shiptypes-count\"[^>]*data-list-count-for=\"ship-types-results\""
                + "[^>]*>281<")
        .contains("id=\"ship-types-filter\"")
        .contains("id=\"ship-types-results\"")
        .contains("data-list-total=\"281\"")
        .contains("href=\"/ship-data?query=Cut&amp;page=1&amp;size=25\"")
        .contains("Cutlass Black")
        .contains("data-testid=\"toolbar-search-manufacturers\"")
        .contains("id=\"manufacturers-results\"")
        .contains("data-testid=\"manufacturer-row\"");
  }

  /**
   * The results fragment renders the ship-type list only and reads nothing but its page.
   *
   * @throws Exception if the request fails
   */
  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void theResultsFragmentRendersTheShipTypeListOnly() throws Exception {
    stubCatalogue(false);

    String html =
        mockMvc
            .perform(get("/ship-data").param("fragment", "results"))
            .andExpect(status().isOk())
            .andExpect(view().name("catalogue/ship-data :: shipTypesResults"))
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("data-testid=\"ship-type-row\"")
        .contains("English ship description")
        .doesNotContain("manufacturer-row")
        .doesNotContain("<html");
  }

  /**
   * The manufacturers fragment renders the manufacturer table alone, with each row's hidden mark
   * and visibility toggle, and reads no ship type (REQ-ADMIN-001).
   *
   * @throws Exception if the request fails
   */
  @Test
  @WithMockUser(roles = "ADMIN")
  void theManufacturersFragmentRendersTheManufacturerTableOnly() throws Exception {
    stubCatalogue(false);

    String html =
        mockMvc
            .perform(get("/ship-data").param("fragment", "manufacturers"))
            .andExpect(status().isOk())
            .andExpect(view().name("catalogue/ship-data :: manufacturersResults"))
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("id=\"manufacturersTable\"")
        .contains("data-testid=\"manufacturer-row\"")
        .contains("data-testid=\"manufacturer-hidden\"")
        .contains("action=\"/ship-data/manufacturers/")
        .doesNotContain("ship-type-row")
        .doesNotContain("<html");
    verify(backendApiClient, never()).get(eq(LIST_TEMPLATE), anyTypeRef(), eq(0), eq(25));
    verify(backendApiClient, never())
        .get(
            eq("/api/v1/ship-types?size=1000&sort=name,asc&includeHidden=true&page={page}"),
            anyTypeRef(),
            eq(0));
  }

  /**
   * Empty catalogues show the empty state instead of a headless table.
   *
   * @throws Exception if the request fails
   */
  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void emptyCataloguesShowTheEmptyState() throws Exception {
    stubCatalogue(true);

    String html =
        mockMvc
            .perform(get("/ship-data"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html.split("data-testid=\"empty-state\"", -1)).hasSize(3);
    assertThat(html).doesNotContain(" id=\"shipTypesTable\"").doesNotContain("colspan");
  }

  /**
   * A member sees a concept ship's chip but neither the chevron nor the override row (REQ-P4K-081).
   *
   * @throws Exception if the request fails
   */
  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void aMemberSeesTheConceptChipButNoOverrideRow() throws Exception {
    stubConceptShipType(
        ShipTypeStatus.CONCEPT_SHIP,
        new ConceptOverrideDto(ConceptOverride.CONCEPT_SHIP, 3L, true, false, false, null));

    String html =
        mockMvc
            .perform(get("/ship-data"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("data-testid=\"type-status-concept-ship\"")
        .contains(">Konzeptschiff</span>")
        .doesNotContain("ship-type-concept-toggle")
        .doesNotContain("ship-type-concept-row")
        .doesNotContain("Widerspricht den Quellen");
  }

  /**
   * An administrator sees the chevron and, in the row it opens, the override with its counter, the
   * sources line and the disagreement chip, also in the swapped results fragment (REQ-P4K-081).
   *
   * @throws Exception if a request fails
   */
  @Test
  @WithMockUser(roles = "ADMIN")
  void anAdminSeesTheOverrideRowWithItsSourcesAndTheDisagreement() throws Exception {
    stubConceptShipType(
        ShipTypeStatus.CONCEPT_SHIP,
        new ConceptOverrideDto(ConceptOverride.CONCEPT_SHIP, 3L, true, false, false, null));

    for (String fragment : List.of("", "results")) {
      String html =
          mockMvc
              .perform(get("/ship-data").param("fragment", fragment))
              .andExpect(status().isOk())
              .andReturn()
              .getResponse()
              .getContentAsString();

      assertThat(html)
          .contains("data-testid=\"ship-type-concept-toggle\"")
          .containsPattern(
              "<tr class=\"detail-row"
                  + " sd-concept\"[^>]*hidden[^>]*data-testid=\"ship-type-concept-row\"")
          .containsPattern("(?s)<tbody>.*ship-type-row.*ship-type-concept-row.*</tbody>")
          .doesNotContain("<tbody class=")
          .contains("data-version=\"3\"")
          .containsPattern(
              "class=\"krt-segmented krt-segmented--sm krt-segmented--stack\" role=\"group\"[^>]*"
                  + "aria-label=\"Konzeptschiff: Avenger Titan\"")
          .containsPattern(
              "data-trigger=\"shipdata-concept-setting\" data-value=\"CONCEPT_SHIP\"\\s+"
                  + "aria-pressed=\"true\"")
          .containsPattern(
              "data-trigger=\"shipdata-concept-setting\" data-value=\"AUTOMATIC\"\\s+"
                  + "aria-pressed=\"false\"")
          .doesNotContain("type=\"radio\" name=\"concept-")
          .contains("P4K-GUID: ja")
          .contains("data-testid=\"ship-type-concept-contradicted\"");
    }
  }

  /**
   * An administrator's swap of the results re-renders the list alone and reads no waiting loaner
   * matrix revision, which only the banner shows.
   *
   * @throws Exception if the request fails
   */
  @Test
  @WithMockUser(roles = "ADMIN")
  void anAdminsResultsSwapReadsNoWaitingRevision() throws Exception {
    stubCatalogue(false);

    mockMvc.perform(get("/ship-data").param("fragment", "results")).andExpect(status().isOk());

    verify(backendApiClient, never())
        .get(eq("/api/v1/catalog/admin/loaner-matrix/waiting"), eq(LoanerMatrixWaitingDto.class));
  }

  /**
   * A type the game files do not list carries the "Nicht im Spiel" chip, and its sources line says
   * it holds no GUID; an override agreeing with the sources is not flagged.
   *
   * @throws Exception if the request fails
   */
  @Test
  @WithMockUser(roles = "ADMIN")
  void aTypeWithoutAGuidShowsNotInGame_andAnAgreeingOverrideIsNotFlagged() throws Exception {
    stubConceptShipType(
        ShipTypeStatus.NOT_IN_GAME,
        new ConceptOverrideDto(ConceptOverride.FLIGHT_READY, 1L, false, false, false, null));

    String html =
        mockMvc
            .perform(get("/ship-data"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("data-testid=\"type-status-not-in-game\"")
        .contains("P4K-GUID: nein")
        .contains("Pledge-Datensatz: nicht gelistet")
        .doesNotContain("data-testid=\"type-status-concept-ship\"")
        .doesNotContain("data-testid=\"ship-type-concept-contradicted\"");
  }

  /**
   * A concept ship the pledge dataset lists in production carries the info chip of that stage, and
   * the administrator's sources line says what the dataset lists, also in the swapped results
   * fragment (REQ-P4K-086).
   *
   * @throws Exception if a request fails
   */
  @Test
  @WithMockUser(roles = "ADMIN")
  void anAdminSeesTheInProductionChipAndWhatThePledgeDatasetLists() throws Exception {
    stubConceptShipType(
        ShipTypeStatus.IN_PRODUCTION,
        new ConceptOverrideDto(
            ConceptOverride.AUTOMATIC, 0L, false, false, true, RsiProductionStatus.IN_PRODUCTION));

    for (String fragment : List.of("", "results")) {
      String html =
          mockMvc
              .perform(get("/ship-data").param("fragment", fragment))
              .andExpect(status().isOk())
              .andReturn()
              .getResponse()
              .getContentAsString();

      assertThat(html)
          .containsPattern(
              "class=\"chip chip--info\" data-testid=\"type-status-in-production\"[^>]*>"
                  + "In Produktion</span>")
          .doesNotContain("data-testid=\"type-status-concept-ship\"")
          .contains("data-testid=\"ship-type-concept-source-pledge\"")
          .contains("Pledge-Datensatz: gelistet, in Produktion")
          .contains("P4K-GUID: ja");
    }
  }

  /**
   * A dataset listing without a stage says only that the dataset lists the type (REQ-P4K-086).
   *
   * @throws Exception if the request fails
   */
  @Test
  @WithMockUser(roles = "ADMIN")
  void theSourcesLineNamesAListingWithoutAStage() throws Exception {
    stubConceptShipType(
        ShipTypeStatus.CONCEPT_SHIP,
        new ConceptOverrideDto(ConceptOverride.AUTOMATIC, 0L, false, false, true, null));

    String html =
        mockMvc
            .perform(get("/ship-data"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("Pledge-Datensatz: gelistet")
        .doesNotContain("Pledge-Datensatz: gelistet,")
        .doesNotContain("Pledge-Datensatz: nicht gelistet");
  }

  /**
   * A member sees the warning chip of a concept ship RSI shows as a concept but not what the pledge
   * dataset lists, which only the administrator's row shows (REQ-P4K-086).
   *
   * @throws Exception if the request fails
   */
  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void aMemberSeesTheInConceptChipButNotThePledgeDataset() throws Exception {
    stubConceptShipType(
        ShipTypeStatus.IN_CONCEPT,
        new ConceptOverrideDto(
            ConceptOverride.AUTOMATIC, 0L, false, false, true, RsiProductionStatus.IN_CONCEPT));

    String html =
        mockMvc
            .perform(get("/ship-data"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .containsPattern(
            "class=\"chip chip--warning\" data-testid=\"type-status-in-concept\"[^>]*>"
                + "Im Konzept</span>")
        .doesNotContain("ship-type-concept-source-pledge")
        .doesNotContain("Pledge-Datensatz");
  }

  /**
   * The administrator's sources line names the loaner matrix when the applied revision lists the
   * type as granting loaners (REQ-HANGAR-032).
   *
   * @throws Exception if the request fails
   */
  @Test
  @WithMockUser(roles = "ADMIN")
  void theSourcesLineNamesTheMatrixThatGrantsTheTypeLoaners() throws Exception {
    stubConceptShipType(
        ShipTypeStatus.CONCEPT_SHIP,
        new ConceptOverrideDto(ConceptOverride.AUTOMATIC, 0L, false, true, false, null));

    String html =
        mockMvc
            .perform(get("/ship-data"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("data-testid=\"ship-type-concept-source-matrix\"")
        .contains("Matrix: gew\u00e4hrt Loaner");
  }

  /**
   * An administrator sees the banner of a waiting loaner matrix revision with the link to the
   * matrix page, also alone in its own fragment; a member sees none (REQ-HANGAR-033).
   *
   * @throws Exception if a request fails
   */
  @Test
  @WithMockUser(roles = "ADMIN")
  void anAdminSeesTheBannerOfAWaitingLoanerMatrixRevision() throws Exception {
    stubCatalogue(true);
    Instant read = Instant.parse("2026-11-24T06:00:00Z");
    when(backendApiClient.get(
            eq("/api/v1/catalog/admin/loaner-matrix/waiting"), eq(LoanerMatrixWaitingDto.class)))
        .thenReturn(
            new LoanerMatrixWaitingDto(
                new LoanerMatrixRevisionDto(UUID.randomUUID(), "Stand 20", read, read, read, 53),
                LoanerWaitingReason.OPEN_TEXTS,
                4,
                null));

    String page =
        mockMvc
            .perform(get("/ship-data"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String fragment =
        mockMvc
            .perform(get("/ship-data").param("fragment", "loaner-banner"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(page)
        .contains("id=\"ship-data-loaner-banner\"")
        .contains("data-testid=\"loaner-matrix-banner\"")
        .contains("braucht noch 4 Best\u00e4tigungen")
        .contains("href=\"/admin/loaner-matrix\"");
    assertThat(fragment)
        .contains("data-testid=\"loaner-matrix-banner\"")
        .doesNotContain("shipTypesTable");
  }

  /**
   * A member sees no banner and the page asks the backend for no waiting revision.
   *
   * @throws Exception if the request fails
   */
  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void aMemberSeesNoLoanerMatrixBanner() throws Exception {
    stubCatalogue(true);

    String html =
        mockMvc
            .perform(get("/ship-data"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html).doesNotContain("ship-data-loaner-banner");
    verify(backendApiClient, never())
        .get(eq("/api/v1/catalog/admin/loaner-matrix/waiting"), eq(LoanerMatrixWaitingDto.class));
  }

  /**
   * The override takes the hide toggle's permission: a member's write is refused before it reaches
   * the backend (REQ-P4K-081).
   *
   * @throws Exception if the request fails
   */
  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void aMemberCannotSetTheConceptOverride() throws Exception {
    mockMvc
        .perform(
            post("/ship-data/ship-types/{id}/concept-override", UUID.randomUUID())
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"state\":\"CONCEPT_SHIP\",\"version\":0}"))
        .andExpect(status().isForbidden());

    verifyNoInteractions(backendApiClient);
  }
}
