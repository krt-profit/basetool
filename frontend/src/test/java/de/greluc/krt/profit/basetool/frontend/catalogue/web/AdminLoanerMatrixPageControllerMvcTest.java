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

import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixOverviewDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixReadResultDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.LoanerMatrixRevisionDto;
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
        .contains("id=\"loaner-read-now\"")
        .contains("btn--cta")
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
        .thenReturn(new LoanerMatrixReadResultDto("UNCHANGED", UUID.randomUUID(), "stamp", 52));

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
        lastRead, Instant.parse("2026-12-01T06:00:00Z"), 1, List.of(revision), 0, List.of());
  }
}
