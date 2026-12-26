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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.ConceptOverrideDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeStatus;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.SquadronShipDetailDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.SquadronShipOverviewDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.LayoutContextLoader.MeLayoutResponse;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import de.greluc.krt.profit.basetool.frontend.loadout.model.LoadoutMarksDto;
import de.greluc.krt.profit.basetool.frontend.loadout.model.ShipLoadoutMark;
import de.greluc.krt.profit.basetool.frontend.support.LayoutResponses;
import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** The ways from the two hangar tabs into the loadouts (REQ-LOADOUT-027, REQ-LOADOUT-033). */
@SpringBootTest
@WithMockUser
class HangarLoadoutWaysMvcTest {

  private static final UUID SHIP = UUID.fromString("10ad0000-0000-4000-8000-000000000001");
  private static final UUID OTHER = UUID.fromString("10ad0000-0000-4000-8000-000000000002");
  private static final String MARKS = "/api/v1/loadouts/marks?ships={ships}";
  private static final String BUTTON = "data-testid=\"hangar-ship-loadouts\"";
  private static final String LINE = "data-testid=\"hangar-ship-loadout\"";

  @Autowired private WebApplicationContext context;
  @MockitoBean private BackendApiClient backendApiClient;
  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  @Test
  void aShip_linksItsActiveLoadout_countsTheOthers_andSaysWhenOneNeedsAttention() throws Exception {
    ships(ship(SHIP, ShipTypeStatus.FLIGHT_READY), ship(OTHER, ShipTypeStatus.FLIGHT_READY));
    when(backendApiClient.get(MARKS, LoadoutMarksDto.class, SHIP + "," + OTHER))
        .thenReturn(
            new LoadoutMarksDto(
                5,
                List.of(
                    new ShipLoadoutMark(SHIP, 3, UUID.randomUUID(), "Escort <1>", true),
                    new ShipLoadoutMark(OTHER, 2, null, null, false))));

    String html = render("/hangar");
    String first = html.substring(html.indexOf(SHIP.toString()), html.indexOf(OTHER.toString()));
    String second = html.substring(html.indexOf(OTHER.toString()));

    assertThat(first)
        .contains("href=\"/hangar/ships/" + SHIP + "/loadouts\"", BUTTON, LINE)
        .contains("Loadout: Escort &lt;1&gt;", "+2 weitere", "Loadout prüfen");
    assertThat(second)
        .contains("href=\"/hangar/ships/" + OTHER + "/loadouts\"", BUTTON, LINE)
        .contains("Kein aktives Loadout", "2 Loadouts")
        .doesNotContain("weitere<", "Loadout prüfen");
  }

  @Test
  void aShipWithoutLoadouts_hasTheButtonAlone_andAConceptShipNeither() throws Exception {
    when(backendApiClient.get(eq(MARKS), eq(LoadoutMarksDto.class), any()))
        .thenReturn(new LoadoutMarksDto(0, List.of()));

    ships(ship(SHIP, ShipTypeStatus.FLIGHT_READY));
    assertThat(render("/hangar")).contains(BUTTON).doesNotContain(LINE);

    ships(ship(SHIP, ShipTypeStatus.CONCEPT_SHIP));
    assertThat(render("/hangar")).contains(SHIP.toString()).doesNotContain(BUTTON, LINE);
  }

  @ParameterizedTest
  @CsvSource({
    "de, 'keines ist mehr aktiv, und Freigaben per Code enden.', "
        + "'was nicht passt, wird markiert, und Freigaben per Code enden.'",
    "en, 'none is active any more, and sharing by code ends.', "
        + "'what does not fit is marked, and sharing by code ends.'"
  })
  void theQuestionBeforeAnotherShipType_saysThatSharesEnd(
      String language, String known, String unknown) throws Exception {
    when(backendApiClient.get(eq(MARKS), eq(LoadoutMarksDto.class), any()))
        .thenReturn(new LoadoutMarksDto(0, List.of()));
    ships(ship(SHIP, ShipTypeStatus.FLIGHT_READY));

    assertThat(render("/hangar?lang=" + language))
        .containsPattern("typeChangeText: +\"[^\"]*" + Pattern.quote(known))
        .containsPattern("typeChangeUnknown: +\"[^\"]*" + Pattern.quote(unknown));
  }

  @Test
  void ownShips_offerToOpenACode_andTheUnitsShipsDoNot() throws Exception {
    when(backendApiClient.get(eq(MARKS), eq(LoadoutMarksDto.class), any()))
        .thenReturn(new LoadoutMarksDto(0, List.of()));
    ships(ship(SHIP, ShipTypeStatus.FLIGHT_READY));

    assertThat(render("/hangar"))
        .contains("data-testid=\"share-code-open\"", "id=\"share-code-modal\"")
        .contains("data-testid=\"share-code-form\"", "/js/sharing/open-code.js")
        .contains("Code öffnen", "Zum Beispiel R7KQ-2M9X-PD.")
        .doesNotContain("??");

    when(backendApiClient.get(startsWith("/api/v1/hangar/squadron-overview"), anyTypeRef()))
        .thenReturn(page(List.of()));
    assertThat(render("/hangar/squadron"))
        .doesNotContain("data-testid=\"share-code", "id=\"share-code");
  }

  @Test
  void marksThatCannotBeRead_leaveTheListAndTheButton() throws Exception {
    ships(ship(SHIP, ShipTypeStatus.FLIGHT_READY));
    when(backendApiClient.get(eq(MARKS), eq(LoadoutMarksDto.class), any()))
        .thenThrow(new BackendServiceException("down", null, 503));

    assertThat(render("/hangar")).contains(BUTTON).doesNotContain(LINE);
  }

  @Test
  void theOwnerRows_haveAPlaceForTheLine_forOfficersOnly() throws Exception {
    ShipTypeDto type = type(ShipTypeStatus.FLIGHT_READY);
    SquadronShipDetailDto owner =
        new SquadronShipDetailDto(SHIP, "Pilot Eins", null, "Area18", true, false, false);
    when(backendApiClient.get(startsWith("/api/v1/hangar/squadron-overview"), anyTypeRef()))
        .thenReturn(page(List.of(new SquadronShipOverviewDto(type, 1L, 1L, 0L, List.of(owner)))));
    String place = "data-loadout-place=\"" + SHIP + "\"";
    String address = "data-loadouts-url=\"/hangar/squadron/loadouts?type=" + type.id() + "\"";

    when(backendApiClient.get(LayoutResponses.PATH, MeLayoutResponse.class))
        .thenReturn(LayoutResponses.officerReach(true));
    assertThat(render("/hangar/squadron"))
        .contains(place, address, "id=\"loadout-window\"", "/js/loadout/loadout-lines.js");

    when(backendApiClient.get(LayoutResponses.PATH, MeLayoutResponse.class))
        .thenReturn(LayoutResponses.officerReach(false));
    assertThat(render("/hangar/squadron")).doesNotContain(place, address);
  }

  private void ships(ShipDto... ships) {
    when(backendApiClient.get(startsWith("/api/v1/hangar/my-ships"), anyTypeRef()))
        .thenReturn(page(List.of(ships)));
  }

  private static ShipDto ship(UUID id, ShipTypeStatus status) {
    return new ShipDto(
        id,
        "Iron Mule",
        type(status),
        "LTI",
        null,
        true,
        null,
        null,
        3L,
        0L,
        null,
        null,
        false,
        false);
  }

  private static ShipTypeDto type(ShipTypeStatus status) {
    boolean concept = status == ShipTypeStatus.CONCEPT_SHIP;
    return new ShipTypeDto(
        UUID.randomUUID(),
        "Arrow",
        null,
        "Arrow",
        BigDecimal.ZERO,
        false,
        null,
        false,
        null,
        false,
        concept,
        status,
        ConceptOverrideDto.AUTOMATIC);
  }

  private static <T> PageResponse<T> page(List<T> rows) {
    return new PageResponse<>(rows, 0, 50, rows.size(), 1, List.of());
  }

  private String render(String path) throws Exception {
    return MockMvcBuilders.webAppContextSetup(context)
        .apply(springSecurity())
        .build()
        .perform(get(path).locale(Locale.GERMAN))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }
}
