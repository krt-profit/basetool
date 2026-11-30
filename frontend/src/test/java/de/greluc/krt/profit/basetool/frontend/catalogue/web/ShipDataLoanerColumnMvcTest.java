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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.ConceptOverrideDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerPairMark;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerTypeDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeLoanerPairDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeStatus;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * The column „Loaner" of {@code /ship-data} (REQ-ADMIN-001, REQ-ADMIN-002): „Gewährt" on a granting
 * type, „Loaner für" on a loaner type, „–" otherwise, hidden types included; the marks of each pair
 * and the head action „Loaner-Matrix" for administrators only; one read of the pairs per page, and
 * a failed read warns instead of claiming no loaners.
 */
@SpringBootTest
class ShipDataLoanerColumnMvcTest {

  private static final String LIST_TEMPLATE =
      "/api/v1/ship-types?includeHidden=true&sort=name,asc&page={page}&size={size}";

  private static final String PAIRS_URI = "/api/v1/ship-types/loaner-pairs";

  private static final ShipTypeDto KRAKEN = shipType("Kraken", ShipTypeStatus.CONCEPT_SHIP, false);
  private static final ShipTypeDto POLARIS = shipType("Polaris", ShipTypeStatus.FLIGHT_READY, true);
  private static final ShipTypeDto CUTLASS =
      shipType("Cutlass", ShipTypeStatus.FLIGHT_READY, false);
  private static final ShipTypeDto HULL_E = shipType("Hull E", ShipTypeStatus.CONCEPT_SHIP, false);

  @Autowired private WebApplicationContext context;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean
  private org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
      clientRegistrationRepository;

  private MockMvc mockMvc;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    when(backendApiClient.get(eq(LIST_TEMPLATE), anyTypeRef(), eq(0), eq(25)))
        .thenReturn(
            new PageResponse<>(List.of(KRAKEN, POLARIS, CUTLASS, HULL_E), 0, 25, 4, 1, List.of()));
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void aMemberSeesWhatAGrantingTypeGrants_andWhatALoanerTypeIsALoanerFor_withoutMarks()
      throws Exception {
    stubPairs(
        pair(KRAKEN, POLARIS, null),
        pair(KRAKEN, type("Carrack", ShipTypeStatus.FLIGHT_READY), null),
        pair(HULL_E, POLARIS, null));

    String html = results();

    assertThat(row(html, KRAKEN))
        .contains("class=\"chip-line\" data-testid=\"ship-type-loaners-grants\"")
        .containsPattern("class=\"chip-line__key\">Gew\u00e4hrt<")
        .containsSubsequence("<strong>Carrack</strong>", "<strong>Polaris</strong>")
        .doesNotContain("ship-type-loaners-for", "ship-type-loaners-none");
    assertThat(row(html, POLARIS))
        .contains("is-hidden-entry", "data-testid=\"ship-type-loaners-for\"", ">Loaner f\u00fcr<")
        .containsSubsequence("<strong>Hull E</strong>", "<strong>Kraken</strong>")
        .doesNotContain("ship-type-loaners-grants");
    assertThat(row(html, CUTLASS)).contains("data-testid=\"ship-type-loaners-none\"");
    assertThat(html)
        .doesNotContain("data-mark=", "ship-type-loaner-mark", "Artikel")
        .doesNotContain("shipdata.loaners");
    verify(backendApiClient).get(eq(PAIRS_URI), anyTypeRef());
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void anAdministratorSeesTheMarkOfEveryPair_theSwitchedOffOneStruckThrough() throws Exception {
    ShipTypeDto mole = shipType("Mole", ShipTypeStatus.FLIGHT_READY, false);
    stubPairs(
        pair(KRAKEN, POLARIS, LoanerPairMark.ARTICLE),
        pair(KRAKEN, type("Carrack", ShipTypeStatus.FLIGHT_READY), LoanerPairMark.OWN_ENTRY),
        pair(KRAKEN, type(mole), LoanerPairMark.SWITCHED_OFF),
        pair(HULL_E, type("Arrow", ShipTypeStatus.CONCEPT_SHIP), LoanerPairMark.RESTING));

    String html = results();

    assertThat(row(html, KRAKEN))
        .containsPattern(
            "chip--primary[^>]*data-mark=\"OWN_ENTRY\">\\s*<strong>Carrack</strong>\\s*"
                + "<span[^>]*>eigener Eintrag</span>")
        .containsPattern(
            "class=\"chip chip--data chip--off\"[^>]*data-mark=\"SWITCHED_OFF\">\\s*"
                + "<strong>Mole</strong>\\s*"
                + "<span[^>]*>abgeschaltet</span>")
        .containsPattern(
            "class=\"chip chip--data\"[^>]*data-mark=\"ARTICLE\">\\s*<strong>Polaris</strong>\\s*"
                + "<span[^>]*>Artikel</span>");
    assertThat(row(html, HULL_E))
        .containsPattern(
            "class=\"chip chip--data chip--idle\"[^>]*data-mark=\"RESTING\">\\s*"
                + "<strong>Arrow</strong>\\s*<span[^>]*>ruht</span>");
    assertThat(row(html, POLARIS))
        .contains("data-testid=\"ship-type-loaners-for\"")
        .containsPattern("data-mark=\"ARTICLE\">\\s*<strong>Kraken</strong>");
    assertThat(html).contains("<td colspan=\"4\">");
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void anAdministratorsPageHeadLinksTheLoanerMatrix() throws Exception {
    stubPairs();

    assertThat(page())
        .containsPattern(
            "href=\"/admin/loaner-matrix\"[^>]*data-testid=\"ship-data-loaner-matrix\""
                + "|data-testid=\"ship-data-loaner-matrix\"[^>]*href=\"/admin/loaner-matrix\"");
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void aMembersPageHeadHasNoLinkToTheLoanerMatrix() throws Exception {
    stubPairs();

    assertThat(page()).doesNotContain("ship-data-loaner-matrix", "/admin/loaner-matrix");
  }

  @Test
  @WithMockUser(roles = "KRT_MEMBER")
  void aFailedPairReadWarns_andLeavesTheColumnEmptyInsteadOfClaimingNoLoaners() throws Exception {
    when(backendApiClient.get(eq(PAIRS_URI), anyTypeRef()))
        .thenThrow(new IllegalStateException("backend down"));

    String html = results();

    assertThat(html)
        .contains("Die Loaner konnten gerade nicht geladen werden")
        .contains("data-testid=\"ship-type-loaners\"")
        .doesNotContain("ship-type-loaners-none", "ship-type-loaners-grants");
  }

  private void stubPairs(ShipTypeLoanerPairDto... pairs) {
    when(backendApiClient.get(eq(PAIRS_URI), anyTypeRef())).thenReturn(Arrays.asList(pairs));
  }

  private String results() throws Exception {
    return mockMvc
        .perform(get("/ship-data").param("fragment", "results").param("lang", "de"))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  private String page() throws Exception {
    return mockMvc
        .perform(get("/ship-data").param("lang", "de"))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  /**
   * Cuts one ship type's row out of the list: from its row to the next row or the table's end.
   *
   * @param html the rendered list
   * @param shipType the row's ship type
   * @return the row's markup
   */
  private static String row(@NotNull String html, @NotNull ShipTypeDto shipType) {
    String[] rows = html.split("data-testid=\"ship-type-row\"");
    return Arrays.stream(rows)
        .filter(candidate -> candidate.contains(">" + shipType.name() + "</span>"))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no row of " + shipType.name()));
  }

  private static ShipTypeLoanerPairDto pair(
      @NotNull ShipTypeDto granting, @NotNull ShipTypeDto loaner, @Nullable LoanerPairMark mark) {
    return pair(granting, type(loaner), mark);
  }

  private static ShipTypeLoanerPairDto pair(
      @NotNull ShipTypeDto granting, @NotNull LoanerTypeDto loaner, @Nullable LoanerPairMark mark) {
    return new ShipTypeLoanerPairDto(type(granting), loaner, mark);
  }

  private static LoanerTypeDto type(@NotNull ShipTypeDto shipType) {
    return new LoanerTypeDto(shipType.id(), shipType.name(), shipType.typeStatus());
  }

  private static LoanerTypeDto type(@NotNull String name, @NotNull ShipTypeStatus status) {
    return new LoanerTypeDto(UUID.randomUUID(), name, status);
  }

  private static ShipTypeDto shipType(
      @NotNull String name, @NotNull ShipTypeStatus status, boolean hidden) {
    return new ShipTypeDto(
        UUID.randomUUID(),
        name,
        null,
        null,
        BigDecimal.ONE,
        hidden,
        null,
        false,
        null,
        false,
        status == ShipTypeStatus.NOT_IN_GAME,
        status,
        ConceptOverrideDto.AUTOMATIC);
  }
}
