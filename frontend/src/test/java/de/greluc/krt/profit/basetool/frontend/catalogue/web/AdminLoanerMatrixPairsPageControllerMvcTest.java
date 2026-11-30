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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerApplicationDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerApplyMode;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerEffectDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerGrantingTypeDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerImpactDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixOverviewDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixRevisionDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerPairDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerPairFlag;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerPairOverrideRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerPairSetting;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerPairSource;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerPairWriteResultDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerPairsDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerRevisionHistoryDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerRevisionState;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerRollbackResultDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerTypeDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ShipTypeStatus;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Renders the tab „Paare" with its granting types, their pairs, settings and flags and the picker
 * of „Loaner gewähren", offers „Diese Revision anwenden" only on a revision that may be put in
 * force again, and relays the pair writes, the rollback and its dry run, for administrators only
 * (REQ-HANGAR-038…040).
 */
@SpringBootTest
class AdminLoanerMatrixPairsPageControllerMvcTest {

  private static final String BASE_URI = "/api/v1/catalog/admin/loaner-matrix";
  private static final UUID KRAKEN = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
  private static final UUID JAVELIN = UUID.fromString("00000000-0000-0000-0000-0000000000b2");
  private static final UUID POLARIS = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
  private static final UUID CARRACK = UUID.fromString("00000000-0000-0000-0000-0000000000c2");
  private static final UUID MOLE = UUID.fromString("00000000-0000-0000-0000-0000000000c3");
  private static final UUID EARLIER = UUID.fromString("00000000-0000-0000-0000-0000000000d1");
  private static final Instant READ = Instant.parse("2026-11-13T06:00:00Z");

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
  @WithMockUser(roles = "ADMIN")
  void thePairsTabListsTheGrantingTypesBesideTheFirstTypesPairs() throws Exception {
    when(backendApiClient.get(eq(BASE_URI + "/pairs"), eq(LoanerPairsDto.class)))
        .thenReturn(pairs());

    String html =
        mockMvc
            .perform(get("/admin/loaner-matrix/pairs").locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andExpect(view().name("catalogue/admin/loaner-matrix"))
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("id=\"loaner-pairs\"")
        .doesNotContain("id=\"loaner-revisions\"")
        .containsPattern("<span>Revisionen</span>\\s*<span class=\"tab-count\"[^>]*>4<")
        .containsPattern("<span>Texte</span>\\s*<span class=\"tab-count\"[^>]*>9<")
        .containsPattern("<span>Paare</span>\\s*<span class=\"tab-count\"[^>]*>2<")
        .contains("2 Loaner wirksam")
        .contains("data-testid=\"loaner-pairs-type-flagged\"")
        .contains("id=\"loaner-pairs-detail-" + JAVELIN + "\"")
        .contains("Der Artikel nennt f\u00fcr diesen Typ keinen Loaner")
        .contains("class=\"master-detail master-detail--panes card card--flush loaner-pairs__md\"")
        .containsPattern("id=\"loaner-pairs-tab-" + KRAKEN + "\"[^>]*tabindex=\"0\"")
        .containsPattern("id=\"loaner-pairs-tab-" + JAVELIN + "\"[^>]*tabindex=\"-1\"")
        .contains("data-loaner-pairs-types")
        .doesNotContain("type=\"radio\" name=\"loaner-pair-");
    String kraken = detail(html, KRAKEN);
    assertThat(openingTag(kraken)).doesNotContain("hidden");
    assertThat(kraken)
        .contains("data-pair-label=\"Kraken \u2192 Carrack\"")
        .contains("data-version=\"3\"")
        .contains("Eigener Eintrag")
        .contains("Abgeschaltet")
        .contains("Artikel deckt ab \u00b7 Eintrag kann weg")
        .contains("Ruht \u00b7 Typ nicht flugbereit")
        .contains("data-loaner-grant-pick")
        .contains("Loaner gew\u00e4hren")
        .containsPattern(
            "data-segmented=\"loaner-pair-"
                + KRAKEN
                + "-"
                + CARRACK
                + "\" aria-label=\"Einstellung für Kraken → Carrack\">[\\s\\S]*?"
                + "data-trigger=\"loaner-pair-setting\" data-value=\"GRANT\"\\s+"
                + "aria-pressed=\"true\"");
    assertThat(kraken.substring(kraken.indexOf("data-loaner-type-id=\"" + POLARIS + "\"")))
        .startsWith("data-loaner-type-id=\"" + POLARIS + "\" data-setting=\"AUTOMATIC\"");
    assertThat(openingTag(detail(html, JAVELIN))).startsWith("<section").contains("hidden");
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void thePairsFragmentRendersOnlyTheTab() throws Exception {
    when(backendApiClient.get(eq(BASE_URI + "/pairs"), eq(LoanerPairsDto.class)))
        .thenReturn(pairs());

    String html =
        mockMvc
            .perform(get("/admin/loaner-matrix/pairs").param("fragment", "pairs"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html).contains("data-loaner-pairs-panel").doesNotContain("<html");
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void theHistoryOffersTheRollbackOnlyWhereItApplies() throws Exception {
    LoanerMatrixRevisionDto inForce =
        new LoanerMatrixRevisionDto(UUID.randomUUID(), "Last Updated: today", READ, READ, READ, 3);
    LoanerMatrixRevisionDto earlier =
        new LoanerMatrixRevisionDto(EARLIER, "Last Updated: before", READ, READ, READ, 2);
    LoanerApplicationDto application = new LoanerApplicationDto(READ, LoanerApplyMode.ROLLBACK);
    when(backendApiClient.get(eq(BASE_URI), eq(LoanerMatrixOverviewDto.class)))
        .thenReturn(
            new LoanerMatrixOverviewDto(
                null,
                null,
                null,
                null,
                2,
                List.of(
                    new LoanerRevisionHistoryDto(
                        inForce, LoanerRevisionState.APPLIED, application, false),
                    new LoanerRevisionHistoryDto(
                        earlier, LoanerRevisionState.PREVIOUSLY_APPLIED, null, true)),
                0,
                5,
                List.of()));

    String html =
        mockMvc
            .perform(get("/admin/loaner-matrix").locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html.split("data-testid=\"loaner-revision-rollback\"", -1)).hasSize(2);
    assertThat(html)
        .contains(
            "data-revision-id=\"" + EARLIER + "\" data-revision-stamp=\"Last Updated: before\"")
        .contains("von einem Admin erneut angewendet")
        .contains("id=\"loaner-rollback-confirm-modal\"")
        .containsPattern("<span>Paare</span>\\s*<span class=\"tab-count\"[^>]*>5<");
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void thePairWriteTheRollbackAndItsDryRunAreRelayed() throws Exception {
    LoanerEffectDto effect = new LoanerEffectDto(2, 1, 0, 0);
    when(backendApiClient.put(
            eq(BASE_URI + "/pairs"),
            any(LoanerPairOverrideRequest.class),
            eq(LoanerPairWriteResultDto.class)))
        .thenReturn(
            new LoanerPairWriteResultDto(KRAKEN, CARRACK, LoanerPairSetting.GRANT, 0L, effect));
    when(backendApiClient.get(
            eq(BASE_URI + "/revisions/{id}/impact"), eq(LoanerImpactDto.class), eq(EARLIER)))
        .thenReturn(new LoanerImpactDto(3, 1, 2, 1, READ));
    when(backendApiClient.post(
            eq(BASE_URI + "/revisions/{id}/rollback"),
            any(),
            eq(LoanerRollbackResultDto.class),
            eq(EARLIER)))
        .thenReturn(
            new LoanerRollbackResultDto(
                new LoanerMatrixRevisionDto(EARLIER, null, READ, READ, READ, 2), effect));

    mockMvc
        .perform(
            post("/admin/loaner-matrix/pairs")
                .with(csrf())
                .header("X-Requested-With", "XMLHttpRequest")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"shipTypeId\":\""
                        + KRAKEN
                        + "\",\"loanerTypeId\":\""
                        + CARRACK
                        + "\",\"setting\":\"GRANT\",\"version\":null}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.setting").value("GRANT"))
        .andExpect(jsonPath("$.effect.members").value(2));
    mockMvc
        .perform(
            get("/admin/loaner-matrix/revisions/{id}/impact", EARLIER)
                .header("X-Requested-With", "XMLHttpRequest"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.removedAssigned").value(1));
    mockMvc
        .perform(
            post("/admin/loaner-matrix/revisions/{id}/rollback", EARLIER)
                .with(csrf())
                .header("X-Requested-With", "XMLHttpRequest"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.revision.id").value(EARLIER.toString()));

    verify(backendApiClient)
        .put(
            eq(BASE_URI + "/pairs"),
            argThat((LoanerPairOverrideRequest request) ->
                request.version() == null && request.setting() == LoanerPairSetting.GRANT),
            eq(LoanerPairWriteResultDto.class));
  }

  @Test
  @WithMockUser(roles = "USER")
  void aMemberGetsNeitherTheTabNorAWriteNorTheRollback() throws Exception {
    mockMvc.perform(get("/admin/loaner-matrix/pairs")).andExpect(status().isForbidden());
    mockMvc
        .perform(
            post("/admin/loaner-matrix/pairs")
                .with(csrf())
                .header("X-Requested-With", "XMLHttpRequest")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"shipTypeId\":\""
                        + KRAKEN
                        + "\",\"loanerTypeId\":\""
                        + CARRACK
                        + "\",\"setting\":\"GRANT\",\"version\":null}"))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            post("/admin/loaner-matrix/revisions/{id}/rollback", EARLIER)
                .with(csrf())
                .header("X-Requested-With", "XMLHttpRequest"))
        .andExpect(status().isForbidden());

    verify(backendApiClient, never()).get(eq(BASE_URI + "/pairs"), eq(LoanerPairsDto.class));
    verify(backendApiClient, never())
        .put(startsWith(BASE_URI), any(), eq(LoanerPairWriteResultDto.class));
    verify(backendApiClient, never())
        .post(startsWith(BASE_URI), any(), eq(LoanerRollbackResultDto.class), any(Object[].class));
  }

  /**
   * Cuts one granting type's detail pane out of the page.
   *
   * @param html the page
   * @param id the granting type
   * @return the pane's markup
   */
  private static String detail(String html, UUID id) {
    int anchor = html.indexOf("id=\"loaner-pairs-detail-" + id + "\"");
    String start = html.substring(html.lastIndexOf("<section", anchor));
    return start.substring(0, start.indexOf("</section>"));
  }

  /**
   * Cuts the opening tag out of an element's markup.
   *
   * @param element the element's markup
   * @return its opening tag
   */
  private static String openingTag(String element) {
    return element.substring(0, element.indexOf('>') + 1);
  }

  /**
   * Builds a tab with a Kraken holding an article pair, a covered own entry, a switched-off pair
   * whose loaner rests, and a Javelin without pairs.
   *
   * @return the tab
   */
  private static LoanerPairsDto pairs() {
    LoanerTypeDto kraken = new LoanerTypeDto(KRAKEN, "Kraken", ShipTypeStatus.CONCEPT_SHIP);
    LoanerTypeDto javelin = new LoanerTypeDto(JAVELIN, "Javelin", ShipTypeStatus.CONCEPT_SHIP);
    return new LoanerPairsDto(
        4,
        9,
        List.of(
            new LoanerGrantingTypeDto(
                kraken,
                2,
                true,
                List.of(
                    new LoanerPairDto(
                        new LoanerTypeDto(CARRACK, "Carrack", ShipTypeStatus.FLIGHT_READY),
                        LoanerPairSource.OWN_ENTRY,
                        LoanerPairSetting.GRANT,
                        3L,
                        true,
                        List.of(LoanerPairFlag.COVERED_BY_ARTICLE)),
                    new LoanerPairDto(
                        new LoanerTypeDto(MOLE, "Mole", ShipTypeStatus.CONCEPT_SHIP),
                        LoanerPairSource.SWITCHED_OFF,
                        LoanerPairSetting.DO_NOT_GRANT,
                        1L,
                        false,
                        List.of()),
                    new LoanerPairDto(
                        new LoanerTypeDto(POLARIS, "Polaris", ShipTypeStatus.FLIGHT_READY),
                        LoanerPairSource.ARTICLE,
                        LoanerPairSetting.AUTOMATIC,
                        null,
                        true,
                        List.of(LoanerPairFlag.LOANER_NOT_FLIGHT_READY)))),
            new LoanerGrantingTypeDto(javelin, 0, false, List.of())));
  }
}
