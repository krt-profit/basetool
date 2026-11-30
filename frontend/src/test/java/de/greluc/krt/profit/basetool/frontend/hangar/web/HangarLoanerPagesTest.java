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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.ConceptOverrideDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LocationDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ManufacturerDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeNameDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeStatus;
import de.greluc.krt.profit.basetool.frontend.hangar.model.LoanerRequestDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipLoanerLinksDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipOriginDto;
import de.greluc.krt.profit.basetool.frontend.hangar.model.ShipTypeLoanersDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.CachedCatalog;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * The loaners on „Meine Schiffe" and the admin member hangar (REQ-HANGAR-042): the loaner row with
 * its tag, chip and edit action, the granting ship's line, the filter „Alle · Schiffe · Loaner"
 * with its counts, the dialog „Loaner bearbeiten", the type picker naming a concept type's loaners,
 * and the loaner edits sent to the member's and the admin's backend paths.
 */
@SpringBootTest
class HangarLoanerPagesTest {

  private static final String MY_SHIPS = "/api/v1/hangar/my-ships";
  private static final String OVERVIEW = "/api/v1/hangar/squadron-overview";
  private static final UUID MEMBER = UUID.fromString("4e5f6a7b-8c9d-4e0f-8a1b-3c4d5e6f7a8b");
  private static final String MEMBER_SHIPS =
      "/api/v1/hangar/admin/users/{userId}/ships?page=0&size=50";

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @Test
  @WithMockUser
  void myShipsShowsTheLoanerWithItsTagChipAndDialog_andTheGrantingShipNamesItsLoaners()
      throws Exception {
    ShipDto loaner = loaner(List.of(name("Hull D"), name("Hull E"), name("Kraken")));
    ShipDto granting =
        ship(
            type("Kraken", true),
            new ShipLoanerLinksDto(List.of(), List.of(name("Idris-P"), name("MPUV Cargo"))));
    when(backendApiClient.get(startsWith(MY_SHIPS), anyTypeRef()))
        .thenReturn(page(List.of(granting, loaner), 2L));
    when(backendApiClient.get(eq(MY_SHIPS + "?page=0&size=1&kind=SHIP"), anyTypeRef()))
        .thenReturn(page(List.of(), 1L));
    when(backendApiClient.get(eq(MY_SHIPS + "?page=0&size=1&kind=LOANER"), anyTypeRef()))
        .thenReturn(page(List.of(), 1L));
    when(backendApiClient.get(startsWith(OVERVIEW), anyTypeRef())).thenReturn(page(List.of(), 0L));

    String html = render("/hangar");

    assertThat(html)
        .containsPattern(
            "data-testid=\"hangar-loaner-for\"\\s+title=\"Loaner für Hull D, Hull E, Kraken\">"
                + "Loaner für Hull D, Hull E \\+1<")
        .containsPattern("class=\"chip chip--info\"[^>]*data-origin=\"LOANER\">Loaner<")
        .contains("data-testid=\"hangar-loaner-insurance\"")
        .containsPattern(
            "data-trigger=\"hangar-edit-loaner\"[^>]*data-action=\"/hangar/loaners/"
                + loaner.id()
                + "/update\"")
        .contains("data-granted-by=\"Hull D, Hull E, Kraken\"")
        .containsPattern("data-testid=\"hangar-ship-grants\"[\\s\\S]*Loaner: Idris-P · MPUV Cargo<")
        .containsPattern("class=\"hangar-ship-check\"[^>]*data-loaner=\"true\"")
        .containsPattern("class=\"hangar-ship-check\"[^>]*data-grants=\"true\"")
        .contains("id=\"hangar-loaner-modal\"")
        .contains("data-testid=\"hangar-unit-loaner-hint\"")
        .containsPattern(
            "data-testid=\"segment-kind-ship\"[\\s\\S]*?krt-segmented__count\">1<[\\s\\S]*?"
                + "data-testid=\"segment-kind-loaner\"[\\s\\S]*?krt-segmented__count\">1<");
  }

  @Test
  @WithMockUser
  void theKindFilterReachesTheBackend_whileTheTabCountReadsEveryEntry() throws Exception {
    when(backendApiClient.get(startsWith(MY_SHIPS), anyTypeRef()))
        .thenReturn(page(List.of(loaner(List.of(name("Kraken")))), 1L));
    when(backendApiClient.get(startsWith(OVERVIEW), anyTypeRef())).thenReturn(page(List.of(), 0L));

    String html = render("/hangar?kind=LOANER");

    verify(backendApiClient).get(eq(MY_SHIPS + "?page=0&size=50&kind=LOANER"), anyTypeRef());
    verify(backendApiClient).get(eq(MY_SHIPS + "?page=0&size=1"), anyTypeRef());
    verify(backendApiClient).get(eq(MY_SHIPS + "?page=0&size=1&kind=SHIP"), anyTypeRef());
    assertThat(html).containsPattern("name=\"kind\" value=\"LOANER\" checked=\"checked\"");
  }

  @Test
  @WithMockUser
  void theTypePickerNamesTheLoanersAConceptTypeGrants() throws Exception {
    ShipTypeDto kraken = type("Kraken", true);
    when(backendApiClient.get(startsWith(MY_SHIPS), anyTypeRef())).thenReturn(page(List.of(), 0L));
    when(backendApiClient.get(startsWith(OVERVIEW), anyTypeRef())).thenReturn(page(List.of(), 0L));
    when(backendApiClient.getCached(eq(CachedCatalog.SHIP_TYPES_HOLDABLE), anyTypeRef()))
        .thenReturn(new PageResponse<>(List.of(kraken), 0, 1000, 1, 1, List.of()));
    when(backendApiClient.get(eq("/api/v1/hangar/loaner-grants"), anyTypeRef()))
        .thenReturn(
            List.of(new ShipTypeLoanersDto(kraken.id(), List.of(name("Polaris"), name("Mole")))));

    String html = render("/hangar");

    assertThat(html)
        .containsPattern("value=\"" + kraken.id() + "\"[^>]*data-loaners=\"Polaris · Mole\"")
        .contains("data-testid=\"ship-concept-grants\"")
        .contains("data-template=\"Gewährt Loaner: {0}.\"");
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void theAdminMemberHangarShowsTheLoanerWithItsOwnEditPathAndDialog() throws Exception {
    ShipDto loaner = loaner(List.of(name("Kraken")));
    when(backendApiClient.get(eq(MEMBER_SHIPS), anyTypeRef(), eq(MEMBER)))
        .thenReturn(page(List.of(loaner), 1L));

    String html = render("/admin/members/" + MEMBER + "/hangar");

    assertThat(html)
        .containsPattern(
            "data-trigger=\"member-hangar-edit-loaner\"[^>]*data-action=\"/admin/members/"
                + MEMBER
                + "/hangar/loaners/"
                + loaner.id()
                + "/update\"")
        .contains("id=\"member-loaner-modal\"")
        .contains("solange das Mitglied ein gewährendes Schiff hält")
        .contains("data-member-told=\"Das Mitglied wird benachrichtigt.\"");
  }

  @Test
  @WithMockUser
  void theMembersLoanerEditGoesToTheLoanerPath_andAMissingVersionStaysInTheFrontend()
      throws Exception {
    UUID id = UUID.randomUUID();
    UUID location = UUID.randomUUID();

    postJson(
            "/hangar/loaners/" + id + "/update",
            "{\"locationId\":\"" + location + "\"," + "\"fitted\":true,\"version\":4}")
        .andExpect(status().isNoContent());
    postJson("/hangar/loaners/" + id + "/update", "{\"fitted\":true}").andExpect(status().is(422));

    verify(backendApiClient)
        .put(
            eq("/api/v1/hangar/loaners/{id}"),
            eq(new LoanerRequestDto(location, true, 4L)),
            eq(ShipDto.class),
            eq(id));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void theAdminsLoanerEditGoesToTheMembersAdminPath() throws Exception {
    UUID id = UUID.randomUUID();

    postJson(
            "/admin/members/" + MEMBER + "/hangar/loaners/" + id + "/update",
            "{\"locationId\":null,\"fitted\":false,\"version\":2}")
        .andExpect(status().isNoContent());
    postJson("/admin/members/" + MEMBER + "/hangar/loaners/" + id + "/update", "{}")
        .andExpect(status().is(422));

    verify(backendApiClient)
        .put(
            eq("/api/v1/hangar/admin/users/{userId}/loaners/{loanerId}"),
            eq(new LoanerRequestDto(null, false, 2L)),
            eq(ShipDto.class),
            eq(MEMBER),
            eq(id));
  }

  @Test
  @WithMockUser
  void aMemberCannotSendTheAdminsLoanerEdit() throws Exception {
    postJson(
            "/admin/members/" + MEMBER + "/hangar/loaners/" + UUID.randomUUID() + "/update",
            "{\"fitted\":false,\"version\":2}")
        .andExpect(status().isForbidden());

    verify(backendApiClient, never()).put(anyString(), any(), eq(ShipDto.class), any(), any());
  }

  private org.springframework.test.web.servlet.ResultActions postJson(
      @NotNull String path, @NotNull String body) throws Exception {
    return mockMvc.perform(
        post(path)
            .header("X-Requested-With", "XMLHttpRequest")
            .with(csrf())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private @NotNull String render(@NotNull String path) throws Exception {
    return mockMvc
        .perform(get(path).locale(Locale.GERMAN))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  private static @NotNull ShipTypeNameDto name(@NotNull String name) {
    return new ShipTypeNameDto(UUID.randomUUID(), name, null);
  }

  private static @NotNull ShipTypeDto type(@NotNull String name, boolean concept) {
    ManufacturerDto maker =
        new ManufacturerDto(UUID.randomUUID(), "RSI", "RSI", null, null, null, false);
    return new ShipTypeDto(
        UUID.randomUUID(),
        name,
        maker,
        name,
        BigDecimal.ZERO,
        false,
        null,
        false,
        null,
        false,
        concept,
        concept ? ShipTypeStatus.CONCEPT_SHIP : ShipTypeStatus.FLIGHT_READY,
        ConceptOverrideDto.AUTOMATIC);
  }

  private static @NotNull ShipDto loaner(@NotNull List<ShipTypeNameDto> grantedBy) {
    return new ShipDto(
        UUID.randomUUID(),
        null,
        type("Polaris", false),
        null,
        new LocationDto(UUID.randomUUID(), "Area18", "City", false, false, null),
        false,
        null,
        null,
        5L,
        0L,
        null,
        new ShipOriginDto("LOANER", false),
        false,
        true,
        new ShipLoanerLinksDto(grantedBy, List.of()));
  }

  private static @NotNull ShipDto ship(@NotNull ShipTypeDto type, ShipLoanerLinksDto links) {
    return new ShipDto(
        UUID.randomUUID(),
        "Ada's Kraken",
        type,
        "LTI",
        null,
        false,
        null,
        null,
        1L,
        0L,
        null,
        new ShipOriginDto("PLEDGE", false),
        false,
        false,
        links);
  }

  private static <T> @NotNull PageResponse<T> page(@NotNull List<T> rows, long total) {
    return new PageResponse<>(rows, 0, 50, total, 1, List.of());
  }
}
