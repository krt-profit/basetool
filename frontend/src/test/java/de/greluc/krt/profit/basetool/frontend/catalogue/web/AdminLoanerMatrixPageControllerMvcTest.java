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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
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
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerImpactDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixAppliedDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixOverviewDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixPendingDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixReadOutcome;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixReadResultDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixRevisionDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixRowText;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixTextsDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixWaitingDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerRevisionHistoryDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerRevisionState;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerWaitingReason;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.SyncRunDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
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

/**
 * Renders the page „Loaner-Matrix" with its tab „Revisionen" and relays "read now", both for
 * administrators only (REQ-HANGAR-025, REQ-HANGAR-026).
 */
@SpringBootTest
class AdminLoanerMatrixPageControllerMvcTest {

  private static final String OVERVIEW_URI = "/api/v1/catalog/admin/loaner-matrix";
  private static final Instant READ = Instant.parse("2026-11-24T06:00:00Z");
  private static final UUID WAITING_ID = UUID.fromString("7a11e000-0000-4000-8000-000000000001");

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
  void thePageShowsTheHeadTheTabTheReadsAndTheRevisionHistory() throws Exception {
    when(backendApiClient.get(eq(OVERVIEW_URI), eq(LoanerMatrixOverviewDto.class)))
        .thenReturn(overview());

    String html =
        mockMvc
            .perform(get("/admin/loaner-matrix").locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andExpect(view().name("catalogue/admin/loaner-matrix"))
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .containsPattern("class=\"page-eyebrow\"[^>]*>Stammdaten<")
        .contains("<h1>Loaner-Matrix</h1>")
        .contains("class=\"btn btn-ghost\" id=\"loaner-read-now\"")
        .doesNotContain("btn--cta")
        .contains("Jetzt lesen")
        .contains("id=\"loaner-revisions\"")
        .containsPattern("<span>Revisionen</span>\\s*<span class=\"tab-count\"[^>]*>1<")
        .contains("Neue Revision")
        .contains("Last Updated: November 12th, 2026 | 4.10.3-live.13165946")
        .contains(">52<")
        .contains("href=\"/admin/sync-reports/rsi\"")
        .contains("/css/pages/catalogue/admin-loaner-matrix.css")
        .contains("/js/catalogue/loaner-matrix.js")
        .doesNotContain("alert-danger");
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void aRevisionWaitingPastTheThresholdShowsTheBannerItsFrameAndItsRelease() throws Exception {
    when(backendApiClient.get(eq(OVERVIEW_URI), eq(LoanerMatrixOverviewDto.class)))
        .thenReturn(waitingPastTheThreshold());

    String html =
        mockMvc
            .perform(get("/admin/loaner-matrix").locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("data-testid=\"loaner-matrix-banner\"")
        .contains("Loaner-Matrix wartet.")
        .contains("die Revision \u201eLast Updated: November 12th, 2026\u201c")
        .doesNotContain("data-testid=\"loaner-matrix-banner-link\"")
        .contains("data-testid=\"loaner-pending\"")
        .contains("Wartende Revision")
        .contains("class=\"diff-box\" data-testid=\"loaner-pending-diff\"")
        .contains("class=\"text-muted\">keine Zeile<")
        .contains("class=\"diff-box__rows\" data-testid=\"loaner-pending-dropped\"")
        .contains("class=\"diff-box__row\"")
        .contains("Entf\u00e4llt")
        .contains("Hull D, E")
        .contains("Hull C, Arrow")
        .contains("data-testid=\"loaner-pending-impact\"")
        .contains("Stand jetzt: 2 Mitglieder, +1 Loaner,")
        .contains("3 Loaner, davon 1 einer Einsatzeinheit zugeteilt.")
        .contains("data-testid=\"loaner-revision-apply\"")
        .contains("data-revision-id=\"" + WAITING_ID + "\"")
        .contains("data-dropped=\"2\"")
        .contains("Diese Revision anwenden")
        .contains("id=\"loaner-apply-confirm-modal\"")
        .contains("data-testid=\"loaner-applied\"")
        .contains("Angewendete Revision")
        .contains("automatisch")
        .contains(">Wartet<")
        .contains(">Angewendet<");
    assertThat(html.indexOf("data-testid=\"loaner-matrix-banner\""))
        .as("the banner sits below the tabs")
        .isGreaterThan(html.indexOf("data-testid=\"loaner-tab-revisions\""));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void theTextsTabShowsTheBannerOfAWaitingRevision() throws Exception {
    when(backendApiClient.get(eq(OVERVIEW_URI + "/texts"), eq(LoanerMatrixTextsDto.class)))
        .thenReturn(LoanerMatrixTextsDto.EMPTY);
    when(backendApiClient.get(eq(OVERVIEW_URI + "/waiting"), eq(LoanerMatrixWaitingDto.class)))
        .thenReturn(
            new LoanerMatrixWaitingDto(
                new LoanerMatrixRevisionDto(WAITING_ID, null, READ, READ, READ, 53),
                LoanerWaitingReason.OPEN_TEXTS,
                3,
                null));

    String html =
        mockMvc
            .perform(get("/admin/loaner-matrix/texts").locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("data-testid=\"loaner-matrix-banner\"")
        .contains("braucht noch 3 Best\u00e4tigungen")
        .contains("noch keine Revision");
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void applyingARevisionRelaysToTheBackend() throws Exception {
    when(backendApiClient.post(
            eq(OVERVIEW_URI + "/revisions/{id}/apply"),
            isNull(),
            eq(LoanerMatrixRevisionDto.class),
            eq(WAITING_ID)))
        .thenReturn(new LoanerMatrixRevisionDto(WAITING_ID, "stamp", READ, READ, READ, 1));

    mockMvc
        .perform(
            post("/admin/loaner-matrix/revisions/{id}/apply", WAITING_ID)
                .with(csrf())
                .header("X-Requested-With", "XMLHttpRequest"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(WAITING_ID.toString()));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void theRevisionsFragmentRendersOnlyTheTab() throws Exception {
    when(backendApiClient.get(eq(OVERVIEW_URI), eq(LoanerMatrixOverviewDto.class)))
        .thenReturn(overview());

    String html =
        mockMvc
            .perform(get("/admin/loaner-matrix").param("fragment", "revisions"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("data-testid=\"loaner-history\"")
        .doesNotContain("id=\"loaner-read-now\"")
        .doesNotContain("page-eyebrow");
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void anUnreachableBackendShowsTheErrorAndNoRevision() throws Exception {
    when(backendApiClient.get(eq(OVERVIEW_URI), eq(LoanerMatrixOverviewDto.class)))
        .thenThrow(new IllegalStateException("backend down"));

    String html =
        mockMvc
            .perform(get("/admin/loaner-matrix").locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains("Die Loaner-Matrix ist gerade nicht erreichbar.")
        .contains("Noch keine Revision")
        .contains("Noch nicht gelesen");
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void readNowRelaysToTheBackendAndAnswersTheOutcome() throws Exception {
    when(backendApiClient.post(
            eq(OVERVIEW_URI + "/read"), isNull(), eq(LoanerMatrixReadResultDto.class)))
        .thenReturn(
            new LoanerMatrixReadResultDto(
                LoanerMatrixReadOutcome.UNCHANGED, UUID.randomUUID(), "stamp", 52));

    mockMvc
        .perform(
            post("/admin/loaner-matrix/read")
                .with(csrf())
                .header("X-Requested-With", "XMLHttpRequest"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.outcome").value("UNCHANGED"))
        .andExpect(jsonPath("$.rows").value(52));
  }

  @Test
  @WithMockUser(roles = "USER")
  void aMemberGetsNeitherThePageNorTheRead() throws Exception {
    mockMvc.perform(get("/admin/loaner-matrix")).andExpect(status().isForbidden());
    mockMvc
        .perform(
            post("/admin/loaner-matrix/revisions/{id}/apply", WAITING_ID)
                .with(csrf())
                .header("X-Requested-With", "XMLHttpRequest"))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            post("/admin/loaner-matrix/read")
                .with(csrf())
                .header("X-Requested-With", "XMLHttpRequest"))
        .andExpect(status().isForbidden());

    verify(backendApiClient, never())
        .post(eq(OVERVIEW_URI + "/read"), isNull(), eq(LoanerMatrixReadResultDto.class));
  }

  private static LoanerMatrixOverviewDto overview() {
    SyncRunDto lastRead =
        new SyncRunDto(
            UUID.randomUUID(),
            "LOANER_MATRIX",
            "SUCCESS",
            READ,
            READ.plusSeconds(2),
            null,
            52,
            52,
            52,
            0,
            0,
            true,
            "NOT_REQUIRED");
    LoanerMatrixRevisionDto revision =
        new LoanerMatrixRevisionDto(
            UUID.randomUUID(),
            "Last Updated: November 12th, 2026 | 4.10.3-live.13165946",
            Instant.parse("2026-11-12T17:18:59Z"),
            READ,
            READ,
            52);
    return new LoanerMatrixOverviewDto(
        lastRead,
        Instant.parse("2026-12-01T06:00:00Z"),
        null,
        null,
        1,
        List.of(new LoanerRevisionHistoryDto(revision, null, null, false)),
        0,
        0,
        List.of());
  }

  /**
   * Builds a tab whose newest revision waits past the half-rows threshold while the one before it
   * is in force.
   *
   * @return the tab
   */
  private static LoanerMatrixOverviewDto waitingPastTheThreshold() {
    LoanerMatrixRevisionDto inForce =
        new LoanerMatrixRevisionDto(
            UUID.randomUUID(), "Last Updated: November 12th, 2026", READ, READ, READ, 3);
    LoanerMatrixRevisionDto waiting =
        new LoanerMatrixRevisionDto(
            WAITING_ID, "Last Updated: November 20th, 2026", READ, READ, READ, 1);
    LoanerApplicationDto application = new LoanerApplicationDto(READ, LoanerApplyMode.AUTOMATIC);
    return new LoanerMatrixOverviewDto(
        null,
        null,
        new LoanerMatrixPendingDto(
            new LoanerMatrixWaitingDto(waiting, LoanerWaitingReason.ROW_THRESHOLD, 0, inForce),
            List.of(),
            List.of(
                new LoanerMatrixRowText("Hull D, E", List.of("Hull C", "Arrow"), false),
                new LoanerMatrixRowText("Mustang", List.of("Arrow"), false)),
            new LoanerImpactDto(2, 1, 3, 1, READ)),
        new LoanerMatrixAppliedDto(inForce, application),
        2,
        List.of(
            new LoanerRevisionHistoryDto(waiting, LoanerRevisionState.WAITING, null, false),
            new LoanerRevisionHistoryDto(inForce, LoanerRevisionState.APPLIED, application, false)),
        0,
        0,
        List.of());
  }
}
