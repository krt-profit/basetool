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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.ConceptOverrideDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LocationDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ManufacturerDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeStatus;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipOriginDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipPledgeDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.SquadronConceptShipDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.SquadronShipDetailDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.SquadronShipOverviewDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CachedCatalog;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.LayoutContextLoader.MeLayoutResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.model.SquadronReferenceDto;
import de.greluc.krt.profit.basetool.frontend.orgunit.model.OrgUnitMembershipOptionDto;
import de.greluc.krt.profit.basetool.frontend.support.LayoutResponses;
import de.greluc.krt.profit.basetool.frontend.support.StarmapPlaces;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Renders the hangar page on the list pattern (REQ-UI-027, REQ-HANGAR-001/002): one page with the
 * tabs „Meine Schiffe" and „Org-Einheit", the head actions with one primary action and the ⋯ menu,
 * the readiness segment and counter, the ship table with insurance chips and translated status, and
 * the org-unit tree with role-gated owner rows.
 */
@SpringBootTest
class HangarPagePatternRenderTest {

  private static final UUID AREA18 = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
  private static final String MY_SHIPS = "/api/v1/hangar/my-ships";
  private static final String OVERVIEW = "/api/v1/hangar/squadron-overview";
  private static final String CONCEPT_SHIPS = "/api/v1/hangar/squadron-concept-ships";

  /** The middle dot between two parts of a sub line, as the template writes it. */
  private static final String SEPARATOR = " &middot; ";

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  /**
   * Renders a hangar route in German.
   *
   * @param path the route with its query string
   * @return the rendered HTML
   * @throws Exception if the request fails
   */
  private @NotNull String render(@NotNull String path) throws Exception {
    return MockMvcBuilders.webAppContextSetup(context)
        .apply(springSecurity())
        .build()
        .perform(get(path).locale(Locale.GERMAN))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  /**
   * A ship type of the given manufacturer.
   *
   * @param name the type name
   * @param maker the manufacturer name
   * @return the ship type
   */
  private static @NotNull ShipTypeDto type(@NotNull String name, @NotNull String maker) {
    ManufacturerDto manufacturer =
        new ManufacturerDto(UUID.randomUUID(), maker, "MK", null, null, null, false);
    return new ShipTypeDto(UUID.randomUUID(), name, manufacturer, name, new BigDecimal("0"), false);
  }

  /**
   * A concept ship type of the given manufacturer, without a P4K GUID.
   *
   * @param name the type name
   * @param maker the manufacturer name
   * @return the ship type
   */
  private static @NotNull ShipTypeDto conceptType(@NotNull String name, @NotNull String maker) {
    ManufacturerDto manufacturer =
        new ManufacturerDto(UUID.randomUUID(), maker, "MK", null, null, null, false);
    return new ShipTypeDto(
        UUID.randomUUID(),
        name,
        manufacturer,
        name,
        BigDecimal.ZERO,
        false,
        null,
        false,
        null,
        false,
        true,
        ShipTypeStatus.CONCEPT_SHIP,
        ConceptOverrideDto.AUTOMATIC);
  }

  /**
   * An own ship as {@code /my-ships} returns it.
   *
   * @param name the ship's own name, or {@code null}
   * @param insurance the stored insurance value
   * @param fitted whether the ship is fitted
   * @return the ship
   */
  private static @NotNull ShipDto ship(
      @Nullable String name, @NotNull String insurance, boolean fitted) {
    LocationDto area18 = new LocationDto(AREA18, "Area18", "City", false, false, null);
    return new ShipDto(
        UUID.randomUUID(),
        name,
        type("Cutlass Black", "Drake"),
        insurance,
        area18,
        fitted,
        null,
        null,
        3L,
        0L,
        null,
        null,
        false,
        false);
  }

  /**
   * A one-page envelope of the given rows.
   *
   * @param rows the rows
   * @param total the reported total
   * @param <T> the row type
   * @return the page
   */
  private static <T> @NotNull PageResponse<T> page(@NotNull List<T> rows, long total) {
    return new PageResponse<>(rows, 0, 50, total, 1, List.of());
  }

  /**
   * Matches the opening tag of the tab link with the given test id when it carries {@code
   * aria-current="page"}, in either attribute order.
   *
   * @param testid the tab's {@code data-testid}
   * @return the pattern
   */
  private static @NotNull String currentTab(@NotNull String testid) {
    String id = "data-testid=\"" + testid + "\"";
    String current = "aria-current=\"page\"";
    return "<a[^>]*(" + id + "[^>]*" + current + "|" + current + "[^>]*" + id + ")";
  }

  /**
   * Each own ship shows its unit and offers „Einheit ändern", whose dialog lists „Keine Einheit"
   * and the caller's direct units; the create/edit dialog wraps its unit picker in a slot the
   * script hides for an edit (REQ-HANGAR-009).
   */
  @Test
  @WithMockUser
  void rendersTheUnitChangeActionAndDialog() throws Exception {
    UUID unitId = UUID.randomUUID();
    ShipDto assigned =
        new ShipDto(
            UUID.randomUUID(),
            "Iron Mule",
            type("Cutlass Black", "Drake"),
            "LTI",
            null,
            true,
            null,
            new SquadronReferenceDto(unitId, "Owner SK", "OSK"),
            3L,
            4L,
            null,
            null,
            false,
            false);
    when(backendApiClient.get(startsWith(MY_SHIPS), anyTypeRef()))
        .thenReturn(page(List.of(assigned), 1L));
    when(backendApiClient.get(startsWith(OVERVIEW), anyTypeRef())).thenReturn(page(List.of(), 0L));
    when(backendApiClient.get(
            eq("/api/v1/org-units/me/memberships?allKinds=true&ownerPicker=true"), anyTypeRef()))
        .thenReturn(
            List.of(
                new OrgUnitMembershipOptionDto(unitId, "Owner SK", "OSK", "SPECIAL_COMMAND"),
                new OrgUnitMembershipOptionDto(UUID.randomUUID(), "Alpha", "ALP", "SQUADRON")));

    String html = render("/hangar");

    assertThat(html)
        .containsPattern("data-testid=\"hangar-ship-unit\"[^>]*>\\s*<span[^>]*>OSK<")
        .containsPattern(
            "data-trigger=\"hangar-change-unit\"[^>]*data-action=\"/hangar/[0-9a-f-]+/org-unit\"")
        .contains("data-org-unit-id=\"" + unitId + "\"")
        .contains("data-org-unit-version=\"4\"")
        .contains("id=\"ship-unit-modal\"")
        .containsPattern("<option value=\"\">Keine Einheit</option>")
        .contains("Owner SK (OSK)")
        .contains("Alpha (ALP)")
        .contains("id=\"ship-owner-picker-slot\"");
  }

  /**
   * An imported ship shows its pledge id, date, price and the melt and gift flags under its name,
   * and a ship without imported data shows none; an imported concept ship carries only its type's
   * chip, no status of its own (REQ-HANGAR-015, REQ-P4K-081).
   */
  @Test
  @WithMockUser
  void rendersTheImportedPledgeAndOnlyTheTypeChip() throws Exception {
    ShipDto imported =
        new ShipDto(
            UUID.randomUUID(),
            null,
            conceptType("Arrastra", "RSI"),
            "LTI",
            null,
            false,
            null,
            null,
            3L,
            0L,
            new ShipPledgeDto(
                "113735507",
                LocalDate.of(2026, 10, 14),
                new BigDecimal("1275.00"),
                "USD",
                true,
                false),
            null,
            false,
            false);
    when(backendApiClient.get(startsWith(MY_SHIPS), anyTypeRef()))
        .thenReturn(page(List.of(imported, ship("Plain", "0", false)), 2L));
    when(backendApiClient.get(startsWith(OVERVIEW), anyTypeRef())).thenReturn(page(List.of(), 0L));

    String html = render("/hangar");

    assertThat(html)
        .containsPattern("data-testid=\"type-status-concept-ship\"[^>]*>Konzeptschiff<")
        .doesNotContain("hangar-ship-production")
        .contains("Pledge #113735507")
        .contains(" · 14.10.2026")
        .contains(" · 1.275,00 USD")
        .contains(" · schmelzbar")
        .contains(" · nicht verschenkbar");
    assertThat(html.split("data-testid=\"hangar-ship-pledge\"", -1)).hasSize(2);
  }

  /**
   * Each own ship carries a selection checkbox with its id and unit, the list head a select-all
   * box, and the page a hidden selection bar outside the swapped list whose „Einheit ändern" opens
   * the unit dialog with its bulk message slot (REQ-HANGAR-010).
   */
  @Test
  @WithMockUser
  void rendersTheSelectionBar() throws Exception {
    UUID unitId = UUID.randomUUID();
    UUID shipId = UUID.randomUUID();
    ShipDto assigned =
        new ShipDto(
            shipId,
            "Iron Mule",
            type("Cutlass Black", "Drake"),
            "LTI",
            null,
            true,
            null,
            new SquadronReferenceDto(unitId, "Owner SK", "OSK"),
            3L,
            4L,
            null,
            null,
            false,
            false);
    when(backendApiClient.get(startsWith(MY_SHIPS), anyTypeRef()))
        .thenReturn(page(List.of(assigned), 1L));
    when(backendApiClient.get(startsWith(OVERVIEW), anyTypeRef())).thenReturn(page(List.of(), 0L));

    String html = render("/hangar");

    assertThat(html)
        .contains("id=\"hangar-select-all\"")
        .containsPattern(
            "class=\"hangar-ship-check\"[^>]*value=\""
                + shipId
                + "\"[^>]*data-org-unit-id=\""
                + unitId
                + "\"")
        .contains("aria-label=\"Auswählen: Iron Mule\"")
        .containsPattern(
            "id=\"hangar-selection-bar\"[^>]*class=\"form-actions--sticky hangar-selection-bar\"")
        .containsPattern("data-testid=\"hangar-selection-bar\" hidden")
        .contains("data-trigger=\"hangar-open-bulk-unit\"")
        .contains("data-trigger=\"hangar-clear-selection\"")
        .contains("id=\"ship-unit-bulk-message\"");
    assertThat(html.indexOf("id=\"hangar-selection-bar\""))
        .isGreaterThan(html.indexOf("id=\"hangar-results\""));
  }

  /** The own-ships tab renders head, tabs, toolbar, chips, status and the readiness counter. */
  @Test
  @WithMockUser
  void rendersTheImportDialogWithTheExportSettings_andTheLoanerPartsOfTheResult() throws Exception {
    when(backendApiClient.get(startsWith(MY_SHIPS), anyTypeRef()))
        .thenReturn(page(List.of(ship("Iron Mule", "LTI", true)), 1L));
    when(backendApiClient.get(startsWith(OVERVIEW), anyTypeRef())).thenReturn(page(List.of(), 1L));

    String html = render("/hangar");

    String start =
        html.substring(
            html.indexOf("id=\"import-start-modal\""), html.indexOf("id=\"import-result-modal\""));
    assertThat(start)
        .contains("class=\"card card--inset help-card\" data-testid=\"hangar-import-help\"")
        .contains("class=\"help-card__title\"")
        .contains("class=\"help-card__list\"")
        .contains(">Exporteinstellungen<")
        .contains("„Apply: Saved CCU Chains“ ausschalten")
        .contains("„Loaner: Ausblenden“")
        .contains("CCU Game führt Loaner wie eigene Schiffe auf.")
        .containsPattern("id=\"import-choose-file\" class=\"btn btn--cta\"");
    assertThat(html)
        .containsPattern("id=\"import-res-possible-loaners-row\" hidden")
        .contains("Mögliche Loaner (nicht importiert)")
        .containsPattern(
            "id=\"import-loaners-added\"[^>]*data-testid=\"hangar-import-loaners-added\" hidden")
        .contains("data-template=\"Neue Loaner durch diesen Import: {0}\"")
        .contains(
            "id=\"import-possible-loaners-section\" data-testid=\"hangar-import-possible-loaners\""
                + " hidden")
        .contains("id=\"import-possible-loaners-list\" class=\"choice-list\"")
        .contains("class=\"choice-tile\" data-testid=\"hangar-import-possible-loaner\"")
        .contains("id=\"import-former-loaners-list\" class=\"choice-list\"")
        .contains("class=\"choice-tile\" data-testid=\"hangar-import-former-loaner\"")
        .containsPattern("class=\"btn btn-quiet-danger btn-xs\" data-tile-delete")
        .contains("data-granted-by=\"Laut Matrix Loaner für {0}\"")
        .contains(">Als Loaner überspringen<")
        .contains(">Als eigenes Schiff importieren<")
        .contains(
            "id=\"import-former-loaners-section\" data-testid=\"hangar-import-former-loaners\""
                + " hidden")
        .contains(">Im Hangar, vermutlich frühere Loaner<");
  }

  @Test
  @WithMockUser
  void rendersTheOwnShipsTab() throws Exception {
    when(backendApiClient.get(startsWith(MY_SHIPS), anyTypeRef()))
        .thenReturn(
            page(
                List.of(
                    ship("Iron Mule", "LTI", true),
                    ship(null, "0", false),
                    ship("Funke", "3", true)),
                3L));
    when(backendApiClient.get(eq(MY_SHIPS + "?page=0&size=1&fitted=true"), anyTypeRef()))
        .thenReturn(page(List.of(), 2L));
    when(backendApiClient.get(eq(MY_SHIPS + "?page=0&size=1&fitted=false"), anyTypeRef()))
        .thenReturn(page(List.of(), 1L));
    when(backendApiClient.get(startsWith(OVERVIEW), anyTypeRef())).thenReturn(page(List.of(), 6L));

    String html = render("/hangar");

    assertThat(html)
        .contains("class=\"page-head\"")
        .containsPattern("class=\"page-eyebrow\"[^>]*>Einsatz &amp; Flotte<")
        .contains("data-testid=\"hangar-import\"")
        .containsPattern(
            "id=\"import-ambiguous-section\" data-testid=\"hangar-import-ambiguous\" hidden")
        .containsPattern(
            "id=\"import-apply-choices\"[^>]*data-testid=\"hangar-import-apply\" hidden disabled")
        .contains("data-choice-none=\"Nicht importieren\"")
        .contains("data-testid=\"hangar-add-ship\"")
        .contains("data-testid=\"overflow-menu-toggle\"")
        .containsPattern(
            "id=\"delete-all-ships-btn\" class=\"overflow-menu__item"
                + " overflow-menu__item--danger\"")
        .doesNotContain("class=\"greeting")
        .doesNotContain("hud-box")
        .doesNotContain("hangar-filter\"")
        .doesNotContain("import-section");
    String head =
        html.substring(
            html.indexOf("class=\"page-head\""), html.indexOf("data-testid=\"hangar-tabs\""));
    assertThat(head.split("btn--cta", -1)).hasSize(2);
    assertThat(html)
        .containsPattern(currentTab("hangar-tab-mine"))
        .containsPattern("id=\"hangar-tab-count-mine\">3<")
        .containsPattern("id=\"hangar-tab-count-unit\">6<")
        .contains("data-testid=\"segment-fitted-all\"")
        .contains("data-testid=\"segment-fitted-true\"")
        .contains("data-testid=\"segment-fitted-false\"")
        .containsPattern("name=\"fitted\" value=\"\" checked=\"checked\"")
        .containsPattern("id=\"hangar-fit-summary\"[^>]*>2 von 3 einsatzbereit<");
    assertThat(html)
        .contains("class=\"data-table data-table--stack data-table--wrap-actions hangar-table\"")
        .containsPattern("class=\"cell-title\">Iron Mule<")
        .contains("Drake Cutlass Black")
        .containsPattern("class=\"cell-title\">Drake Cutlass Black<")
        .contains(">ohne Namen<")
        .containsPattern("class=\"chip chip--primary\">LTI<")
        .containsPattern("class=\"chip chip--muted\">Keine<")
        .containsPattern("class=\"chip\">3 Mon\\.<")
        .contains("status-dot status-dot--on")
        .contains(">Einsatzbereit<")
        .contains(">Nicht bereit<")
        .doesNotContain(">Ja<")
        .contains("data-list-total=\"3\"");
  }

  /**
   * Each own ship shows its origin as a chip, the edit button carries it for the dialog, the page
   * counts the ships of unknown origin in a hint and offers the filter, the dialog the origin
   * choice and the selection bar the two bulk marks (REQ-HANGAR-017, -018).
   */
  @Test
  @WithMockUser
  void rendersTheOriginChipHintFilterDialogAndBulkMarks() throws Exception {
    ShipDto bought = withOrigin(ship("Funke", "3", true), new ShipOriginDto("IN_GAME", false));
    ShipDto imported =
        withOrigin(ship("Iron Mule", "LTI", true), new ShipOriginDto("PLEDGE", true));
    when(backendApiClient.get(startsWith(MY_SHIPS), anyTypeRef()))
        .thenReturn(page(List.of(bought, imported), 2L));
    when(backendApiClient.get(eq(MY_SHIPS + "?page=0&size=1&origin=UNKNOWN"), anyTypeRef()))
        .thenReturn(page(List.of(), 4L));
    when(backendApiClient.get(startsWith(OVERVIEW), anyTypeRef())).thenReturn(page(List.of(), 0L));

    String html = render("/hangar");

    assertThat(html)
        .containsPattern("class=\"chip chip--warning\" data-testid=\"hangar-ship-origin\"")
        .contains(">Ingame gekauft<")
        .containsPattern("class=\"chip chip--primary\" data-testid=\"hangar-ship-origin\"")
        .contains("title=\"Aus einem Import – fest als gepledged.\"")
        .containsPattern("data-origin=\"IN_GAME\"\\s+data-origin-locked=\"false\"")
        .containsPattern("data-origin=\"PLEDGE\"\\s+data-origin-locked=\"true\"")
        .containsPattern("id=\"hangar-origin-hint\"[^>]*>Bei 4 Schiff\\(en\\) ist die Herkunft")
        .contains("data-unknown-origin=\"4\"")
        .contains("data-testid=\"hangar-origin-unknown-filter\"")
        .contains("data-testid=\"ship-origin\"")
        .contains("data-testid=\"segment-origin-pledge\"")
        .contains("data-testid=\"segment-origin-in_game\"")
        .contains("data-testid=\"hangar-bulk-origin-pledge\"")
        .contains("data-testid=\"hangar-bulk-origin-in-game\"");
  }

  /** The origin filter reaches the backend, stays checked and survives paging. */
  @Test
  @WithMockUser
  void forwardsTheOriginFilter() throws Exception {
    when(backendApiClient.get(startsWith(MY_SHIPS), anyTypeRef()))
        .thenReturn(page(List.of(ship(null, "0", false)), 1L));

    String html = render("/hangar?origin=UNKNOWN");

    verify(backendApiClient).get(eq(MY_SHIPS + "?page=0&size=50&origin=UNKNOWN"), anyTypeRef());
    assertThat(html).containsPattern("name=\"origin\" value=\"UNKNOWN\"[^>]*checked=\"checked\"");
  }

  /**
   * The ship with its origin replaced.
   *
   * @param ship the ship
   * @param origin the origin
   * @return the ship with that origin
   */
  private static @NotNull ShipDto withOrigin(@NotNull ShipDto ship, @NotNull ShipOriginDto origin) {
    return new ShipDto(
        ship.id(),
        ship.name(),
        ship.shipType(),
        ship.insurance(),
        ship.location(),
        ship.fitted(),
        ship.owner(),
        ship.owningSquadron(),
        ship.version(),
        ship.owningOrgUnitVersion(),
        ship.pledge(),
        origin,
        false,
        false);
  }

  /** The fitted segment reaches the backend and keeps the counter on the unfiltered total. */
  @Test
  @WithMockUser
  void forwardsTheFittedFilterAndDerivesTheCounter() throws Exception {
    when(backendApiClient.get(startsWith(MY_SHIPS), anyTypeRef()))
        .thenReturn(page(List.of(ship(null, "0", false)), 1L));
    when(backendApiClient.get(eq(MY_SHIPS + "?page=0&size=1"), anyTypeRef()))
        .thenReturn(page(List.of(), 4L));
    when(backendApiClient.get(eq(MY_SHIPS + "?page=0&size=1&fitted=true"), anyTypeRef()))
        .thenReturn(page(List.of(), 3L));

    String html = render("/hangar?fitted=false");

    verify(backendApiClient).get(eq(MY_SHIPS + "?page=0&size=50&fitted=false"), anyTypeRef());
    assertThat(html)
        .containsPattern("name=\"fitted\" value=\"false\" checked=\"checked\"")
        .containsPattern("id=\"hangar-fit-summary\"[^>]*>3 von 4 einsatzbereit<")
        .containsPattern("id=\"hangar-tab-count-mine\">4<");
  }

  /**
   * „n von m einsatzbereit" counts the ready and the not-ready ships, which leave concept ships and
   * hidden loaners out, while the tab count holds every listed ship (REQ-HANGAR-002, -044).
   */
  @Test
  @WithMockUser
  void theReadinessCounterLeavesConceptShipsOut() throws Exception {
    ShipDto concept = withType(ship("Pledged Kraken", "LTI", false), conceptType("Kraken"));
    when(backendApiClient.get(startsWith(MY_SHIPS), anyTypeRef()))
        .thenReturn(
            page(List.of(ship("Iron Mule", "LTI", true), ship(null, "0", false), concept), 3L));
    when(backendApiClient.get(eq(MY_SHIPS + "?page=0&size=1&fitted=true"), anyTypeRef()))
        .thenReturn(page(List.of(), 1L));
    when(backendApiClient.get(eq(MY_SHIPS + "?page=0&size=1&fitted=false"), anyTypeRef()))
        .thenReturn(page(List.of(), 1L));
    when(backendApiClient.get(startsWith(OVERVIEW), anyTypeRef())).thenReturn(page(List.of(), 0L));

    String html = render("/hangar");

    assertThat(html)
        .containsPattern("id=\"hangar-fit-summary\"[^>]*>1 von 2 einsatzbereit<")
        .contains("title=\"Konzeptschiffe und ausgeblendete Loaner zählen nicht mit.\"")
        .contains("data-readiness-total=\"2\"")
        .containsPattern("id=\"hangar-tab-count-mine\">3<");
  }

  /**
   * The ship dialog offers the flight-ready types and the concept ships in two groups, a concept
   * ship with its status; the dialog carries the concept hint and the fixed-origin hint, and a
   * concept ship's row shows its type chip and „–" for its status (REQ-HANGAR-002, -017).
   */
  @Test
  @WithMockUser
  void rendersConceptShipsInTheirPickerGroupWithTheirChipAndNoReadiness() throws Exception {
    ShipTypeDto cutlass = type("Cutlass Black", "Drake");
    ShipTypeDto kraken = conceptType("Kraken");
    when(backendApiClient.getCached(eq(CachedCatalog.SHIP_TYPES_HOLDABLE), anyTypeRef()))
        .thenReturn(page(List.of(kraken, cutlass), 2L));
    when(backendApiClient.get(startsWith(MY_SHIPS), anyTypeRef()))
        .thenReturn(page(List.of(withType(ship("Pledged Kraken", "LTI", false), kraken)), 1L));
    when(backendApiClient.get(startsWith(OVERVIEW), anyTypeRef())).thenReturn(page(List.of(), 0L));

    String html = render("/hangar");

    assertThat(html)
        .containsPattern(
            "(?s)<optgroup label=\"Flugbereit\" data-testid=\"ship-type-group-flight-ready\">"
                + "\\s*<option value=\""
                + cutlass.id()
                + "\"")
        .containsPattern(
            "(?s)<optgroup label=\"Nicht flugbereit \\(immer gepledged\\)\""
                + " data-testid=\"ship-type-group-concept\">\\s*<option value=\""
                + kraken.id()
                + "\"[^>]*data-concept-ship=\"true\" data-type-status=\"CONCEPT_SHIP\">"
                + "Kraken · Konzeptschiff</option>")
        .containsPattern(
            "class=\"form-hint form-hint--status\"[^>]*data-testid=\"ship-concept-hint\" hidden")
        .contains("Nicht flugbereit: zählt nirgends mit und kann keinem Einsatz zugeteilt werden.")
        .contains("id=\"ship-fitted-row\"")
        .containsPattern("data-testid=\"ship-origin-concept-hint\" hidden>Ein Konzeptschiff ist")
        .contains("data-testid=\"type-status-concept-ship\"")
        .containsPattern(
            "data-testid=\"hangar-ship-no-readiness\"\\s+title=\"Ein Konzeptschiff hat keinen"
                + " Einsatzstatus.\"")
        .doesNotContain("class=\"hangar-fit__label\">Nicht bereit<")
        .containsPattern("data-concept-ship=\"true\"\\s+data-type-status=\"CONCEPT_SHIP\"");
  }

  /**
   * A concept ship type without a manufacturer.
   *
   * @param name the type name
   * @return the ship type
   */
  private static @NotNull ShipTypeDto conceptType(@NotNull String name) {
    return new ShipTypeDto(
        UUID.randomUUID(),
        name,
        null,
        null,
        BigDecimal.ZERO,
        false,
        null,
        false,
        null,
        false,
        true,
        ShipTypeStatus.CONCEPT_SHIP,
        ConceptOverrideDto.AUTOMATIC);
  }

  /**
   * The ship with its type replaced.
   *
   * @param ship the ship
   * @param shipType the type
   * @return the ship of that type
   */
  private static @NotNull ShipDto withType(@NotNull ShipDto ship, @NotNull ShipTypeDto shipType) {
    return new ShipDto(
        ship.id(),
        ship.name(),
        shipType,
        ship.insurance(),
        ship.location(),
        ship.fitted(),
        ship.owner(),
        ship.owningSquadron(),
        ship.version(),
        ship.owningOrgUnitVersion(),
        ship.pledge(),
        new ShipOriginDto("PLEDGE", false),
        false,
        false);
  }

  /** An empty hangar renders the empty state and disables the hangar-wide menu entries. */
  @Test
  @WithMockUser
  void rendersTheEmptyHangar() throws Exception {
    when(backendApiClient.get(startsWith(MY_SHIPS), anyTypeRef()))
        .thenReturn(page(List.<ShipDto>of(), 0L));

    String html = render("/hangar");

    assertThat(html)
        .contains("data-testid=\"empty-state\"")
        .contains("Keine Schiffe im Hangar.")
        .doesNotContain("data-table--stack")
        .containsPattern("id=\"set-home-location-btn\"[^>]*disabled=\"disabled\"")
        .containsPattern("id=\"hangar-fit-summary\"[^>]*hidden=\"hidden\"");
  }

  /**
   * An empty list under the switch „Ausgeblendete Loaner zeigen" offers to clear the filter, as the
   * admin member hangar does (REQ-HANGAR-044).
   */
  @Test
  @WithMockUser
  void rendersTheFilteredEmptyStateUnderTheHiddenLoanerSwitch() throws Exception {
    when(backendApiClient.get(startsWith(MY_SHIPS), anyTypeRef()))
        .thenReturn(page(List.<ShipDto>of(), 0L));

    String html = render("/hangar?hidden=true&fragment=results");

    assertThat(html)
        .contains("data-testid=\"empty-state-action\"", "href=\"/hangar?size=50\"")
        .doesNotContain("Keine Schiffe im Hangar.");
  }

  /** The org-unit tab renders the tree rows and, for an officer, the hidden owner rows. */
  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void rendersTheOrgUnitTreeWithOwnerRowsForOfficers() throws Exception {
    when(backendApiClient.get(LayoutResponses.PATH, MeLayoutResponse.class))
        .thenReturn(LayoutResponses.officerReach(true));
    SquadronShipOverviewDto cutlass =
        new SquadronShipOverviewDto(
            type("Cutlass Black", "Drake"),
            4L,
            3L,
            0L,
            List.of(
                new SquadronShipDetailDto(null, "Pilot Eins", AREA18, "Area18", true, false, false),
                new SquadronShipDetailDto(null, "Pilot Zwei", null, null, false, false, false)));
    when(backendApiClient.get(startsWith(OVERVIEW), anyTypeRef()))
        .thenReturn(page(List.of(cutlass), 1L));
    when(backendApiClient.get(startsWith(MY_SHIPS), anyTypeRef())).thenReturn(page(List.of(), 7L));

    String html = render("/hangar/squadron");

    assertThat(html)
        .containsPattern(currentTab("hangar-tab-unit"))
        .containsPattern("id=\"hangar-tab-count-mine\">7<")
        .contains("data-list-count-for=\"squadron-results\"")
        .doesNotContain("data-testid=\"hangar-add-ship\"")
        .doesNotContain("id=\"ship-modal\"")
        .doesNotContain("btn--cta\"")
        .contains("class=\"data-table data-table--stack hangar-tree\"")
        .containsPattern("class=\"cell-title\">Cutlass Black<")
        .containsPattern("class=\"num hangar-tree__count\">4<")
        .contains("data-krtm-width=\"75\"")
        .contains(">3 von 4<")
        .contains("data-testid=\"squadron-owners-toggle\"")
        .containsPattern("class=\"hangar-tree__owners\" id=\"sq-owners-0\" hidden")
        .contains("Pilot Eins")
        .contains("Pilot Zwei")
        .doesNotContain("<thead><tr><th>Besitzer");
  }

  /** An owner row whose ship a pending relocation locks carries the „Umzug ausstehend" chip. */
  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void marksTheOwnerRowOfAShipAPendingRelocationLocks() throws Exception {
    when(backendApiClient.get(LayoutResponses.PATH, MeLayoutResponse.class))
        .thenReturn(LayoutResponses.officerReach(true));
    SquadronShipOverviewDto cutlass =
        new SquadronShipOverviewDto(
            type("Cutlass Black", "Drake"),
            2L,
            1L,
            0L,
            List.of(
                new SquadronShipDetailDto(null, "Pilot Eins", AREA18, "Area18", true, false, false),
                new SquadronShipDetailDto(null, "Pilot Zwei", null, null, false, true, false)));
    when(backendApiClient.get(startsWith(OVERVIEW), anyTypeRef()))
        .thenReturn(page(List.of(cutlass), 1L));
    when(backendApiClient.get(startsWith(MY_SHIPS), anyTypeRef())).thenReturn(page(List.of(), 0L));

    String html = render("/hangar/squadron");

    assertThat(html)
        .containsOnlyOnce("data-testid=\"relocation-pending-chip\"")
        .contains(">Umzug ausstehend<");
    assertThat(html.indexOf("relocation-pending-chip")).isGreaterThan(html.indexOf("Pilot Zwei"));
  }

  /**
   * Every member sees the box „Nicht flugbereit" below the type table and its pagination: one row
   * per concept type with its chip, manufacturer and count and no readiness bar, outside the tab
   * count.
   */
  @Test
  @WithMockUser
  void rendersTheBoxNichtFlugbereitBelowTheTypeTable() throws Exception {
    SquadronShipOverviewDto cutlass =
        new SquadronShipOverviewDto(type("Cutlass Black", "Drake"), 2L, 1L, 0L, null);
    when(backendApiClient.get(startsWith(OVERVIEW), anyTypeRef()))
        .thenReturn(page(List.of(cutlass), 1L));
    when(backendApiClient.get(eq(CONCEPT_SHIPS), anyTypeRef()))
        .thenReturn(
            List.of(
                new SquadronConceptShipDto(conceptType("Kraken", "Drake"), 2L, List.of(), null),
                new SquadronConceptShipDto(conceptType("Odin", "Anvil"), 1L, List.of(), null)));

    String html = render("/hangar/squadron");

    assertThat(html)
        .containsPattern("id=\"hangar-tab-count-unit\"[^>]*>1<")
        .contains("data-testid=\"squadron-concepts\"")
        .containsPattern("id=\"squadron-concepts-title\"[^>]*>Nicht flugbereit<")
        .containsPattern("data-testid=\"squadron-concepts-count\">3<")
        .contains("Konzeptschiffe: nicht flugbereit, nicht in den Summen, nicht zuteilbar.")
        .containsPattern("class=\"cell-title\">Kraken<")
        .containsPattern("class=\"cell-title\">Odin<")
        .contains("data-testid=\"type-status-concept-ship\"")
        .containsPattern("data-testid=\"squadron-concept-count\">2<")
        .contains("nicht zur Einsatzbereitschaft")
        .doesNotContain("squadron-owners-toggle");
    assertThat(html.indexOf("data-testid=\"squadron-concepts\""))
        .isGreaterThan(html.indexOf("data-testid=\"squadron-type-row\""));
    String box = html.substring(html.indexOf("data-testid=\"squadron-concepts\""));
    assertThat(box).doesNotContain("meter__fill--success").doesNotContain("data-list-total");
  }

  /** An officer opens the owner rows of a concept type, each without a readiness status. */
  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void opensTheOwnerRowsOfAConceptTypeForOfficers() throws Exception {
    when(backendApiClient.get(LayoutResponses.PATH, MeLayoutResponse.class))
        .thenReturn(LayoutResponses.officerReach(true));
    when(backendApiClient.get(startsWith(OVERVIEW), anyTypeRef()))
        .thenReturn(page(List.<SquadronShipOverviewDto>of(), 0L));
    when(backendApiClient.get(eq(CONCEPT_SHIPS), anyTypeRef()))
        .thenReturn(
            List.of(
                new SquadronConceptShipDto(
                    conceptType("Kraken", "Drake"),
                    1L,
                    List.of(),
                    List.of(
                        new SquadronShipDetailDto(
                            null, "Pilot Eins", AREA18, "Area18", false, false, false)))));

    String html = render("/hangar/squadron");

    String box = html.substring(html.indexOf("data-testid=\"squadron-concepts\""));
    assertThat(box)
        .contains("data-testid=\"squadron-owners-toggle\"")
        .containsPattern("class=\"hangar-tree__owners\" id=\"sq-concept-owners-0\" hidden")
        .contains("Pilot Eins")
        .contains(">kein Einsatzstatus<")
        .doesNotContain("hangar-fit__label");
    assertThat(html)
        .as("concept ships alone are no empty unit")
        .doesNotContain("data-testid=\"empty-state\"");
  }

  /** Without a concept ship in scope the box does not render. */
  @Test
  @WithMockUser
  void leavesTheBoxOutWithoutAConceptShip() throws Exception {
    SquadronShipOverviewDto cutlass =
        new SquadronShipOverviewDto(type("Cutlass Black", "Drake"), 2L, 1L, 0L, null);
    when(backendApiClient.get(startsWith(OVERVIEW), anyTypeRef()))
        .thenReturn(page(List.of(cutlass), 1L));
    when(backendApiClient.get(eq(CONCEPT_SHIPS), anyTypeRef())).thenReturn(List.of());

    assertThat(render("/hangar/squadron")).doesNotContain("squadron-concepts");
  }

  /** A member sees the counts but neither the owner toggle nor the owner rows. */
  @Test
  @WithMockUser
  void hidesTheOwnerRowsFromMembers() throws Exception {
    SquadronShipOverviewDto cutlass =
        new SquadronShipOverviewDto(
            type("Cutlass Black", "Drake"),
            2L,
            1L,
            0L,
            List.of(
                new SquadronShipDetailDto(
                    null, "Pilot Eins", AREA18, "Area18", true, false, false)));
    when(backendApiClient.get(startsWith(OVERVIEW), anyTypeRef()))
        .thenReturn(page(List.of(cutlass), 1L));

    String html = render("/hangar/squadron");

    assertThat(html)
        .contains("data-testid=\"squadron-type-row\"")
        .doesNotContain("squadron-owners-toggle")
        .doesNotContain("Pilot Eins");
  }

  /**
   * A loaner counts as a ship of its type: the type row's sub line says „davon n Loaner" beside the
   * manufacturer, and the owner row carries the chip „Loaner" without naming the type that grants
   * it (REQ-HANGAR-001).
   */
  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void marksTheLoanersOfATypeRowAndItsOwnerRows() throws Exception {
    when(backendApiClient.get(LayoutResponses.PATH, MeLayoutResponse.class))
        .thenReturn(LayoutResponses.officerReach(true));
    SquadronShipOverviewDto arrow =
        new SquadronShipOverviewDto(
            type("Arrow", "Anvil"),
            2L,
            1L,
            1L,
            List.of(
                new SquadronShipDetailDto(
                    null, "Pilot Eins", AREA18, "Area18", false, false, false),
                new SquadronShipDetailDto(
                    null, "Pilot Zwei", AREA18, "Area18", true, false, true)));
    when(backendApiClient.get(startsWith(OVERVIEW), anyTypeRef()))
        .thenReturn(page(List.of(arrow), 1L));

    String html = render("/hangar/squadron");

    assertThat(html)
        .containsPattern("class=\"num hangar-tree__count\">2<")
        .contains(">1 von 2<")
        .containsPattern(
            "class=\"cell-sub\"\\s*><span>Anvil</span\\s*>"
                + SEPARATOR
                + "<span data-testid=\"squadron-loaner-count\">davon 1 Loaner</span></span>")
        .containsOnlyOnce("data-testid=\"squadron-owner-loaner\"")
        .containsPattern("data-testid=\"squadron-owner-loaner\">Loaner<")
        .doesNotContain("Loaner für");
    assertThat(html.indexOf("squadron-owner-loaner")).isGreaterThan(html.indexOf("Pilot Zwei"));
  }

  /** A type row without a loaner says nothing of loaners. */
  @Test
  @WithMockUser
  void aTypeRowWithoutALoanerNamesNone() throws Exception {
    SquadronShipOverviewDto cutlass =
        new SquadronShipOverviewDto(type("Cutlass Black", "Drake"), 2L, 1L, 0L, null);
    when(backendApiClient.get(startsWith(OVERVIEW), anyTypeRef()))
        .thenReturn(page(List.of(cutlass), 1L));

    assertThat(render("/hangar/squadron"))
        .containsPattern("class=\"cell-sub\"\\s*><span>Drake</span\\s*></span>")
        .doesNotContain("squadron-loaner-count");
  }

  /**
   * A row of the box „Nicht flugbereit" names the loaners its concept type grants, „gewährt …"
   * beside the manufacturer; a type granting none says nothing of loaners.
   */
  @Test
  @WithMockUser
  void namesTheLoanersEachConceptTypeGrantsInTheBox() throws Exception {
    when(backendApiClient.get(startsWith(OVERVIEW), anyTypeRef()))
        .thenReturn(page(List.<SquadronShipOverviewDto>of(), 0L));
    when(backendApiClient.get(eq(CONCEPT_SHIPS), anyTypeRef()))
        .thenReturn(
            List.of(
                new SquadronConceptShipDto(
                    conceptType("Kraken", "Drake"),
                    2L,
                    List.of(type("Mole", "Argo"), type("Polaris", "RSI")),
                    null),
                new SquadronConceptShipDto(conceptType("Odin", "Anvil"), 1L, List.of(), null)));

    String html = render("/hangar/squadron");

    String box = html.substring(html.indexOf("data-testid=\"squadron-concepts\""));
    assertThat(box)
        .containsOnlyOnce("data-testid=\"squadron-concept-grants\"")
        .containsPattern(
            "<span>Drake</span\\s*>"
                + SEPARATOR
                + "<span data-testid=\"squadron-concept-grants\">gewährt Mole, Polaris</span>")
        .containsPattern("class=\"cell-sub\"\\s*><span>Anvil</span\\s*></span>");
  }

  /** An own ship's place on the starmap carries the symbol in both places the row shows it. */
  @Test
  @WithMockUser
  void anOwnShipLinksItsPlaceOnTheStarmap() throws Exception {
    when(backendApiClient.get(startsWith(MY_SHIPS), anyTypeRef()))
        .thenReturn(page(List.of(ship("Ada", "LTI", true)), 1L));
    when(backendApiClient.get(startsWith(OVERVIEW), anyTypeRef())).thenReturn(page(List.of(), 0L));

    assertThat(render("/hangar")).contains("Area18").doesNotContain(StarmapPlaces.SYMBOL);

    StarmapPlaces.show(backendApiClient, AREA18);

    assertThat(render("/hangar").split(Pattern.quote(StarmapPlaces.link(AREA18, "stock")), -1))
        .hasSize(3);
  }

  /** The owner rows of the org-unit tab link the places the starmap shows, in both boxes. */
  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void anOwnerRowLinksItsPlaceOnTheStarmap() throws Exception {
    when(backendApiClient.get(LayoutResponses.PATH, MeLayoutResponse.class))
        .thenReturn(LayoutResponses.officerReach(true));
    List<SquadronShipDetailDto> owners =
        List.of(
            new SquadronShipDetailDto(null, "Pilot Eins", AREA18, "Area18", true, false, false),
            new SquadronShipDetailDto(null, "Pilot Zwei", null, null, false, false, false));
    when(backendApiClient.get(startsWith(OVERVIEW), anyTypeRef()))
        .thenReturn(
            page(
                List.of(
                    new SquadronShipOverviewDto(
                        type("Cutlass Black", "Drake"), 2L, 1L, 0L, owners)),
                1L));
    when(backendApiClient.get(eq(CONCEPT_SHIPS), anyTypeRef()))
        .thenReturn(
            List.of(
                new SquadronConceptShipDto(conceptType("Kraken", "Drake"), 2L, List.of(), owners)));

    assertThat(render("/hangar/squadron")).doesNotContain(StarmapPlaces.SYMBOL);

    StarmapPlaces.show(backendApiClient, AREA18);

    assertThat(
            render("/hangar/squadron")
                .split(Pattern.quote(StarmapPlaces.link(AREA18, "stock")), -1))
        .hasSize(3);
  }
}
