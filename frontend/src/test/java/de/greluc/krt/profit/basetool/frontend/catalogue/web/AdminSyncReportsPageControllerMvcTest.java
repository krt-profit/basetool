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
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.ManufacturerWikiDuplicateDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ManufacturerWikiIdentityDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.ManufacturerWikiPrimaryRequest;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.SyncReportDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.SyncReportPurgeResultDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.SyncRunDto;
import de.greluc.krt.profit.basetool.frontend.catalogue.model.SyncRunSummaryDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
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
 * MVC-level render test for {@link AdminSyncReportsPageController}: pins the AJAX pager fragment
 * (REQ-FE-002). The full page renders the swap-target wrapper + tabs; {@code fragment=results}
 * renders only the inner table + list foot (tabs, page head and purge form live outside it), and
 * the pager links keep the active tab's base path. Fails if the shared fragment selector breaks.
 */
@SpringBootTest
class AdminSyncReportsPageControllerMvcTest {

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

  /**
   * Stubs the backend with a two-page sync-report envelope so the table row and the pager both
   * render.
   *
   * @return a one-row, two-page envelope
   */
  private PageResponse<SyncReportDto> twoPages() {
    SyncReportDto ev =
        new SyncReportDto(
            UUID.randomUUID(),
            UUID.randomUUID(),
            Instant.parse("2026-05-28T00:00:00Z"),
            "SCWIKI",
            "CREATED_WIKI_ONLY",
            "commodity",
            null,
            null,
            "FragmentEvent",
            "detail");
    return new PageResponse<>(List.of(ev), 0, 50, 60L, 2, List.of());
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void combined_fullPage_rendersSwapWrapperAndTabs() throws Exception {
    when(backendApiClient.get(contains("/api/v1/catalog/admin/sync-reports"), anyTypeRef()))
        .thenReturn(twoPages());

    mockMvc
        .perform(get("/admin/sync-reports"))
        .andExpect(status().isOk())
        .andExpect(view().name("catalogue/admin/sync-reports"))
        .andExpect(content().string(containsString("id=\"sync-results\"")))
        .andExpect(content().string(containsString("class=\"tab-nav sync-tabs\"")));
  }

  /**
   * The page follows the list pattern (REQ-UI-027): page head with the admin eyebrow and count, the
   * purge in the overflow menu, translated event types and the list foot instead of a bare pager.
   */
  @Test
  @WithMockUser(roles = "ADMIN")
  void combined_fullPage_rendersTheListPattern() throws Exception {
    when(backendApiClient.get(contains("/api/v1/catalog/admin/sync-reports"), anyTypeRef()))
        .thenReturn(twoPages());

    String html =
        mockMvc
            .perform(get("/admin/sync-reports").locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .containsPattern("class=\"page-eyebrow\"[^>]*>Stammdaten<")
        .containsPattern("data-testid=\"page-head-count\"[^>]*>60<")
        .contains("data-list-count-for=\"sync-results\"")
        .containsPattern(
            "id=\"purge-trigger\" class=\"overflow-menu__item overflow-menu__item--danger\"")
        .contains("id=\"purge-form\"")
        .contains("class=\"data-table data-table--stack\"")
        .contains("Nur aus dem Wiki angelegt")
        .doesNotContain(">CREATED_WIKI_ONLY<")
        .doesNotContain(">SCWIKI<")
        .contains("class=\"utc-time\"")
        .contains("data-list-total=\"60\"")
        .doesNotContain("class=\"greeting")
        .doesNotContain("hud-box")
        .doesNotContain("colspan")
        .doesNotContain("btn--cta");
  }

  /** An empty result renders the empty state instead of a colspan row. */
  @Test
  @WithMockUser(roles = "ADMIN")
  void emptyResult_rendersTheEmptyState() throws Exception {
    when(backendApiClient.get(contains("/api/v1/catalog/admin/sync-reports"), anyTypeRef()))
        .thenReturn(new PageResponse<>(List.of(), 0, 50, 0L, 0, List.of()));

    mockMvc
        .perform(get("/admin/sync-reports").param("fragment", "results"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("data-testid=\"empty-state\"")))
        .andExpect(content().string(not(containsString("data-table--stack"))));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void eventFreeAttempt_rendersActualOutcomeCountersAndCompleteApplyTime() throws Exception {
    Instant started = Instant.parse("2026-11-06T12:00:00Z");
    Instant finished = started.plusSeconds(5);
    when(backendApiClient.get(contains("/api/v1/catalog/admin/sync-reports"), anyTypeRef()))
        .thenReturn(new PageResponse<>(List.of(), 0, 100, 0, 0, List.of()));
    SyncRunDto attempt =
        new SyncRunDto(
            UUID.randomUUID(),
            "GAME_ITEM",
            "PARTIAL",
            started,
            finished,
            "4.10.2-LIVE",
            12,
            12,
            11,
            0,
            1,
            true,
            "SKIPPED");
    when(backendApiClient.get(
            eq("/api/v1/catalog/admin/sync-reports/runs?days={days}"), anyTypeRef(), eq(30)))
        .thenReturn(
            List.of(
                new SyncRunSummaryDto(
                    "UEX", 1, started, started.minusSeconds(86_400), "PARTIAL", List.of(attempt))));

    String html =
        mockMvc
            .perform(get("/admin/sync-reports").param("lang", "en"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains(
            "sync-attempts-UEX",
            "Partially applied",
            "Applied: 11",
            "Failed: 1",
            "Deferred",
            "4.10.2-LIVE",
            "Last complete apply",
            "No sync events yet.");
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void uex_fragmentResults_rendersOnlyInnerFragment_withTabBasePath() throws Exception {
    when(backendApiClient.get(contains("/api/v1/catalog/admin/sync-reports"), anyTypeRef()))
        .thenReturn(twoPages());

    mockMvc
        .perform(get("/admin/sync-reports/uex").param("fragment", "results"))
        .andExpect(status().isOk())
        .andExpect(view().name("catalogue/admin/sync-reports :: results"))
        .andExpect(content().string(containsString("FragmentEvent")))
        .andExpect(content().string(containsString("class=\"pagination\"")))
        .andExpect(content().string(containsString("/admin/sync-reports/uex?page=1")))
        .andExpect(content().string(not(containsString("id=\"sync-results\""))))
        .andExpect(content().string(not(containsString("tab-nav"))))
        .andExpect(content().string(not(containsString("id=\"purge-form\""))));
  }

  /** The RSI tab lists the loaner article's reads only (REQ-HANGAR-023). */
  @Test
  @WithMockUser(roles = "ADMIN")
  void rsi_fullPage_marksTheRsiTabAndAsksForTheRsiSourceOnly() throws Exception {
    when(backendApiClient.get(contains("/api/v1/catalog/admin/sync-reports"), anyTypeRef()))
        .thenReturn(twoPages());

    mockMvc
        .perform(get("/admin/sync-reports/rsi"))
        .andExpect(status().isOk())
        .andExpect(view().name("catalogue/admin/sync-reports"))
        .andExpect(
            content()
                .string(
                    org.hamcrest.Matchers.matchesPattern(
                        "(?s).*href=\"/admin/sync-reports/rsi\" class=\"tab active\""
                            + " aria-current=\"page\".*")));

    verify(backendApiClient).get(contains("source=RSI"), anyTypeRef());
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void deleteOldAjax_withHeader_returns200WithDeletedCount() throws Exception {
    when(backendApiClient.delete(contains("/sync-reports"), eq(SyncReportPurgeResultDto.class)))
        .thenReturn(new SyncReportPurgeResultDto(5));

    mockMvc
        .perform(
            post("/admin/sync-reports/delete-old")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .param("days", "30")
                .param("source", ""))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("deleted")));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void deleteOldAjax_withHeaderDaysZero_returns400() throws Exception {
    mockMvc
        .perform(
            post("/admin/sync-reports/delete-old")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .param("days", "0"))
        .andExpect(status().isBadRequest());
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void scwikiTab_listsTheWikiDuplicatesWithAChoiceForEachAlias() throws Exception {
    UUID manufacturerId = UUID.randomUUID();
    UUID primary = UUID.randomUUID();
    UUID alias = UUID.randomUUID();
    when(backendApiClient.get(contains("/api/v1/catalog/admin/sync-reports"), anyTypeRef()))
        .thenReturn(new PageResponse<>(List.of(), 0, 100, 0L, 0, List.of()));
    when(backendApiClient.get(
            eq("/api/v1/catalog/admin/manufacturer-wiki-duplicates"), anyTypeRef()))
        .thenReturn(
            List.of(
                new ManufacturerWikiDuplicateDto(
                    manufacturerId,
                    "Banu",
                    "BANU",
                    7L,
                    List.of(
                        new ManufacturerWikiIdentityDto(primary, "Banu", null, true, Instant.EPOCH),
                        new ManufacturerWikiIdentityDto(
                            alias, "Banu Souli", "BANU", false, Instant.EPOCH)))));

    String html =
        mockMvc
            .perform(
                get("/admin/sync-reports/scwiki")
                    .param("fragment", "results")
                    .locale(Locale.GERMAN))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(html)
        .contains(
            "data-testid=\"sync-wiki-duplicates\"", "Hersteller doppelt im Wiki", "Banu Souli")
        .contains("data-scwiki-uuid=\"" + alias + "\"")
        .doesNotContain("data-scwiki-uuid=\"" + primary + "\"")
        .contains("data-version=\"7\"")
        .contains("Hauptverknüpfung");
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void otherTabs_doNotShowTheWikiDuplicates() throws Exception {
    when(backendApiClient.get(contains("/api/v1/catalog/admin/sync-reports"), anyTypeRef()))
        .thenReturn(new PageResponse<>(List.of(), 0, 100, 0L, 0, List.of()));

    mockMvc
        .perform(get("/admin/sync-reports/uex").param("fragment", "results"))
        .andExpect(status().isOk())
        .andExpect(content().string(not(containsString("sync-wiki-duplicates"))));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void chooseWikiPrimary_relaysTheChoiceAndAnswers204() throws Exception {
    UUID manufacturerId = UUID.randomUUID();
    UUID alias = UUID.randomUUID();

    mockMvc
        .perform(
            post("/admin/sync-reports/manufacturer-wiki-primary")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .param("manufacturerId", manufacturerId.toString())
                .param("scwikiUuid", alias.toString())
                .param("version", "7"))
        .andExpect(status().isNoContent());

    verify(backendApiClient)
        .put(
            eq("/api/v1/catalog/admin/manufacturer-wiki-duplicates/{manufacturerId}/primary"),
            eq(new ManufacturerWikiPrimaryRequest(alias, 7L)),
            eq(ManufacturerWikiDuplicateDto.class),
            eq(manufacturerId));
  }

  @Test
  @WithMockUser(roles = "USER")
  void chooseWikiPrimary_isAdminOnly() throws Exception {
    mockMvc
        .perform(
            post("/admin/sync-reports/manufacturer-wiki-primary")
                .header("X-Requested-With", "XMLHttpRequest")
                .with(csrf())
                .param("manufacturerId", UUID.randomUUID().toString())
                .param("scwikiUuid", UUID.randomUUID().toString())
                .param("version", "1"))
        .andExpect(status().isForbidden());
    verify(backendApiClient, never()).put(any(String.class), any(), any(), any(Object[].class));
  }

  @Test
  @WithMockUser(roles = "ADMIN")
  void deleteOld_withoutHeader_redirects() throws Exception {
    when(backendApiClient.delete(contains("/sync-reports"), eq(SyncReportPurgeResultDto.class)))
        .thenReturn(new SyncReportPurgeResultDto(5));

    mockMvc
        .perform(post("/admin/sync-reports/delete-old").with(csrf()).param("days", "30"))
        .andExpect(status().is3xxRedirection());
  }
}
