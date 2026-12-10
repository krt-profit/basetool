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

package de.greluc.krt.profit.basetool.frontend.bank.web;

import static de.greluc.krt.profit.basetool.frontend.support.ResponseTypeMatchers.anyTypeRef;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import de.greluc.krt.profit.basetool.frontend.bank.model.BankAccountDetailDto;
import de.greluc.krt.profit.basetool.frontend.bank.model.BankAccountDto;
import de.greluc.krt.profit.basetool.frontend.bank.model.BankAccountRefDto;
import de.greluc.krt.profit.basetool.frontend.bank.model.BankBookingDto;
import de.greluc.krt.profit.basetool.frontend.bank.model.BankBookingRequestDto;
import de.greluc.krt.profit.basetool.frontend.bank.model.BankCapabilitiesDto;
import de.greluc.krt.profit.basetool.frontend.bank.model.OrgUnitBankAccountDetailDto;
import de.greluc.krt.profit.basetool.frontend.bank.model.OrgUnitBankAccountSettingsDto;
import de.greluc.krt.profit.basetool.frontend.bank.model.OrgUnitBankBalanceDto;
import de.greluc.krt.profit.basetool.frontend.bank.model.OrgUnitBankViewUserDto;
import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendApiClient;
import de.greluc.krt.profit.basetool.frontend.kernel.model.PageResponse;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Renders the org-unit bank page for officers and leads: balance card, request form modal and own
 * request list with cancel render without error, the page is gated to leadership roles, and the
 * {@code orgUnitBank} fragment resolves.
 */
@SpringBootTest
class OrgUnitBankPageControllerMvcTest {

  private static final String BALANCES_URI = "/api/v1/bank/org-units/balances";
  private static final String REQUESTS_URI = "/api/v1/bank/org-units/requests";
  private static final String FOREIGN_REQUESTS_URI = "/api/v1/bank/org-units/requests/foreign";
  private static final String TRANSFER_TARGETS_URI = "/api/v1/bank/org-units/transfer-targets";

  @Autowired private WebApplicationContext context;
  private MockMvc mockMvc;

  @MockitoBean private BackendApiClient backendApiClient;

  @MockitoBean
  private org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
      clientRegistrationRepository;

  @BeforeEach
  void setup() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  private void stubData(UUID orgUnitId) {
    UUID accountId = UUID.randomUUID();
    OrgUnitBankBalanceDto balance =
        new OrgUnitBankBalanceDto(
            accountId,
            "KB-0001",
            "Staffel ALPHA",
            "ACTIVE",
            "ORG_UNIT",
            orgUnitId,
            "ALPHA",
            "ALP",
            "SQUADRON",
            new BigDecimal("1850000"),
            true,
            new BigDecimal("420000"),
            List.of(new BigDecimal("1430000"), new BigDecimal("1850000")),
            new BigDecimal("2000000"),
            true,
            null,
            false);
    BankBookingRequestDto request =
        new BankBookingRequestDto(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "KB-0001",
            "Staffel ALPHA",
            orgUnitId,
            "ALPHA",
            "ALP",
            "DEPOSIT",
            new BigDecimal("5000"),
            "from sale",
            null,
            null,
            "PENDING",
            "officerX",
            null,
            null,
            null,
            null,
            null,
            null,
            Instant.parse("2026-06-17T14:02:00Z"),
            null,
            null,
            null,
            false,
            null,
            null,
            false,
            null,
            false,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            0L,
            null,
            null,
            null);
    BankAccountRefDto target =
        new BankAccountRefDto(accountId, "KB-0001", "Staffel ALPHA", "ORG_UNIT");
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(null);
    when(backendApiClient.get(eq(BALANCES_URI), anyTypeRef())).thenReturn(List.of(balance));
    when(backendApiClient.get(eq(REQUESTS_URI), anyTypeRef())).thenReturn(List.of(request));
    when(backendApiClient.get(eq(TRANSFER_TARGETS_URI), anyTypeRef())).thenReturn(List.of(target));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void orgUnitBank_rendersBalanceCardRequestModalAndOwnRequests() throws Exception {
    UUID orgUnitId = UUID.randomUUID();
    stubData(orgUnitId);

    mockMvc
        .perform(get("/org-unit-bank"))
        .andExpect(status().isOk())
        .andExpect(view().name("bank/org-unit-bank"))
        .andExpect(content().string(Matchers.containsString("Staffel ALPHA")))
        .andExpect(content().string(Matchers.containsString("kpi-delta")))
        .andExpect(content().string(Matchers.containsString("kpi-sparkline")))
        .andExpect(content().string(Matchers.containsString("org-unit-bank-request-btn")))
        .andExpect(content().string(Matchers.containsString("org-unit-request-modal")))
        .andExpect(content().string(Matchers.containsString("name=\"sourceAccountId\"")))
        .andExpect(content().string(Matchers.containsString("org-unit-request-account")))
        .andExpect(content().string(Matchers.containsString("data-can-debit=\"true\"")))
        .andExpect(content().string(Matchers.containsString("name=\"type\"")))
        .andExpect(content().string(Matchers.containsString("name=\"targetAccountId\"")))
        .andExpect(content().string(Matchers.containsString("org-unit-bank-cancel-btn")));
  }

  /**
   * Own requests do not follow the active unit, so every row names its account and the account's
   * unit (REQ-ORG-032).
   */
  @Test
  @WithMockUser(roles = {"KRT_MEMBER"})
  void orgUnitBank_ownRequestNamesItsAccountAndUnit() throws Exception {
    stubData(UUID.randomUUID());

    mockMvc
        .perform(get("/org-unit-bank"))
        .andExpect(status().isOk())
        .andExpect(
            content()
                .string(
                    Matchers.matchesPattern(
                        "(?s).*data-testid=\"org-unit-bank-request-account\">\\s*"
                            + "<span>Staffel ALPHA</span>\\s*"
                            + "<span class=\"squadron-badge\"\\s+title=\"ALPHA\">ALP</span>.*")));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void orgUnitBank_rendersAccountNameFilterOverKontenList() throws Exception {
    stubData(UUID.randomUUID());

    mockMvc
        .perform(get("/org-unit-bank"))
        .andExpect(status().isOk())
        .andExpect(content().string(Matchers.containsString("id=\"ou-acc-filter\"")))
        .andExpect(content().string(Matchers.containsString("data-bank-acc-filter")))
        .andExpect(
            content().string(Matchers.containsString("data-filter-scope=\"#ou-acc-results\"")))
        .andExpect(
            content().string(Matchers.containsString("data-filter-empty=\"#ou-acc-filter-empty\"")))
        .andExpect(content().string(Matchers.containsString("data-filter-name=\"Staffel ALPHA\"")))
        .andExpect(content().string(Matchers.containsString("id=\"ou-acc-filter-empty\"")));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void orgUnitBank_fragmentViewResolves() throws Exception {
    stubData(UUID.randomUUID());

    mockMvc
        .perform(get("/org-unit-bank").param("fragment", "orgUnitBank"))
        .andExpect(status().isOk())
        .andExpect(view().name("bank/org-unit-bank :: orgUnitBank"));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void orgUnitBank_defaultLayoutRendersCardGridAndViewToggle() throws Exception {
    stubData(UUID.randomUUID());

    mockMvc
        .perform(get("/org-unit-bank"))
        .andExpect(status().isOk())
        .andExpect(content().string(Matchers.containsString("id=\"ou-acc-results\"")))
        .andExpect(content().string(Matchers.containsString("data-ou-layout=\"card\"")))
        .andExpect(content().string(Matchers.containsString("ou-acc-grid")))
        .andExpect(content().string(Matchers.not(Matchers.containsString("ou-rowhead"))))
        .andExpect(content().string(Matchers.containsString("data-ou-view-toggles")))
        .andExpect(content().string(Matchers.containsString("data-ou-view-layout")));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void orgUnitBank_rendersTheImportMapBeforeItsModuleScripts() throws Exception {
    stubData(UUID.randomUUID());

    String html =
        mockMvc
            .perform(get("/org-unit-bank"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    int map = html.indexOf("<script type=\"importmap\"");
    int firstModule = html.indexOf("<script type=\"module\"");
    assertTrue(map > 0 && firstModule > map, "the import map precedes every module script");
    Matcher imports =
        Pattern.compile(
                "\"/js/bank/bank-livesync\\.js\":\"(/js/bank/bank-livesync-[0-9a-f]{32}\\.js)\"")
            .matcher(html);
    assertTrue(imports.find(), "the page maps the bank modules to their content-hashed URLs");
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void orgUnitBank_tableLayoutRendersDenseTable() throws Exception {
    stubData(UUID.randomUUID());

    mockMvc
        .perform(get("/org-unit-bank").param("layout", "table"))
        .andExpect(status().isOk())
        .andExpect(content().string(Matchers.containsString("data-ou-layout=\"table\"")))
        .andExpect(content().string(Matchers.containsString("ou-rowhead")))
        .andExpect(content().string(Matchers.not(Matchers.containsString("ou-acc-grid"))));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void orgUnitBank_accountsFragmentViewResolves() throws Exception {
    stubData(UUID.randomUUID());

    mockMvc
        .perform(get("/org-unit-bank").param("fragment", "orgUnitBankAccounts"))
        .andExpect(status().isOk())
        .andExpect(view().name("bank/org-unit-bank :: orgUnitBankAccounts"))
        .andExpect(content().string(Matchers.containsString("Staffel ALPHA")));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER"})
  void orgUnitBank_memberIsPermitted() throws Exception {
    mockMvc.perform(get("/org-unit-bank")).andExpect(status().isOk());
  }

  @Test
  @WithMockUser(roles = {"NO_ROLE"})
  void orgUnitBank_roleLessCallerIsForbidden() throws Exception {
    mockMvc.perform(get("/org-unit-bank")).andExpect(status().isForbidden());
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void orgUnitBank_failingFetchDegradesToEmptyAndStillRenders() throws Exception {
    BankBookingRequestDto request =
        new BankBookingRequestDto(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "KB-0001",
            "Staffel ALPHA",
            UUID.randomUUID(),
            "ALPHA",
            "ALP",
            "DEPOSIT",
            new BigDecimal("5000"),
            "from sale",
            null,
            null,
            "PENDING",
            "officerX",
            null,
            null,
            null,
            null,
            null,
            null,
            Instant.parse("2026-06-17T14:02:00Z"),
            null,
            null,
            null,
            false,
            null,
            null,
            false,
            null,
            false,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            0L,
            null,
            null,
            null);
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(null);
    when(backendApiClient.get(eq(BALANCES_URI), anyTypeRef()))
        .thenThrow(new RuntimeException("backend down"));
    when(backendApiClient.get(eq(REQUESTS_URI), anyTypeRef())).thenReturn(List.of(request));

    mockMvc
        .perform(get("/org-unit-bank"))
        .andExpect(status().isOk())
        .andExpect(view().name("bank/org-unit-bank"))
        .andExpect(model().attributeExists("balances", "ownRequests", "foreignRequests"))
        .andExpect(model().attributeExists("requestTransferTargets", "anyCanRequest", "sparks"))
        .andExpect(
            content().string(Matchers.not(Matchers.containsString("org-unit-bank-request-btn"))));
  }

  @Test
  @WithMockUser(roles = {"LOGISTICIAN"})
  void orgUnitBank_specialAccountIsDepositTargetWithCta() throws Exception {
    UUID specialId = UUID.randomUUID();
    OrgUnitBankBalanceDto special =
        new OrgUnitBankBalanceDto(
            specialId,
            "KB-0042",
            "Event Sonderkonto",
            "ACTIVE",
            "SPECIAL",
            null,
            null,
            null,
            null,
            new BigDecimal("250000"),
            false,
            BigDecimal.ZERO,
            List.of(),
            null,
            false,
            null,
            false);
    BankAccountRefDto target =
        new BankAccountRefDto(specialId, "KB-0042", "Event Sonderkonto", "SPECIAL");
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(null);
    when(backendApiClient.get(eq(BALANCES_URI), anyTypeRef())).thenReturn(List.of(special));
    when(backendApiClient.get(eq(REQUESTS_URI), anyTypeRef())).thenReturn(List.of());
    when(backendApiClient.get(eq(TRANSFER_TARGETS_URI), anyTypeRef())).thenReturn(List.of(target));

    mockMvc
        .perform(get("/org-unit-bank"))
        .andExpect(status().isOk())
        .andExpect(content().string(Matchers.containsString("Event Sonderkonto")))
        .andExpect(content().string(Matchers.containsString("org-unit-bank-card")))
        .andExpect(content().string(Matchers.containsString("org-unit-bank-request-btn")))
        .andExpect(content().string(Matchers.containsString("org-unit-request-modal")))
        .andExpect(content().string(Matchers.containsString("data-can-debit=\"false\"")));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER"})
  void orgUnitBank_noViewableAccountsStillOffersDepositCta() throws Exception {
    BankAccountRefDto target = new BankAccountRefDto(UUID.randomUUID(), "KB-0001", "KRT", "CARTEL");
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(null);
    when(backendApiClient.get(eq(BALANCES_URI), anyTypeRef())).thenReturn(List.of());
    when(backendApiClient.get(eq(REQUESTS_URI), anyTypeRef())).thenReturn(List.of());
    when(backendApiClient.get(eq(TRANSFER_TARGETS_URI), anyTypeRef())).thenReturn(List.of(target));

    mockMvc
        .perform(get("/org-unit-bank"))
        .andExpect(status().isOk())
        .andExpect(content().string(Matchers.containsString("org-unit-bank-request-btn")))
        .andExpect(content().string(Matchers.containsString("org-unit-request-modal")));
  }

  /**
   * Stubs the read-only account drill-in (REQ-BANK-038) and the settings region: an ORG_UNIT
   * account with a balance target, one booking, one granted role bucket and one granted user.
   *
   * @param accountId the account id used in every backend URI
   */
  private void stubDetail(UUID accountId) {
    BankAccountDto account =
        new BankAccountDto(
            accountId,
            "KB-0001",
            "Staffel ALPHA",
            "ORG_UNIT",
            "ACTIVE",
            null,
            null,
            new BigDecimal("1850000"),
            new BigDecimal("2000000"),
            null,
            null,
            3L,
            Instant.parse("2026-01-01T00:00:00Z"));
    BankAccountDetailDto inner =
        new BankAccountDetailDto(
            account,
            new BigDecimal("420000"),
            128L,
            new BankCapabilitiesDto(false, false, false, false),
            new de.greluc.krt.profit.basetool.frontend.bank.model.BankApprovalLimitsDto(
                false,
                false,
                false,
                false,
                java.util.List.of(),
                java.util.Map.of(),
                null,
                null,
                java.util.List.of()));
    OrgUnitBankAccountDetailDto detail =
        new OrgUnitBankAccountDetailDto(inner, true, true, true, true, true, null, false);
    OrgUnitBankAccountSettingsDto settings =
        new OrgUnitBankAccountSettingsDto(
            accountId,
            "KB-0001",
            "Staffel ALPHA",
            "ORG_UNIT",
            "SQUADRON",
            new BigDecimal("2000000"),
            3L,
            true,
            true,
            true,
            true,
            false,
            List.of("ENSIGN", "KOMMANDOLEITER"),
            List.of("ENSIGN"),
            false,
            false,
            List.of(new OrgUnitBankViewUserDto(UUID.randomUUID(), "greluc")),
            true,
            new de.greluc.krt.profit.basetool.frontend.bank.model.BankApprovalLimitsDto(
                false,
                false,
                false,
                false,
                java.util.List.of(),
                java.util.Map.of(),
                null,
                null,
                java.util.List.of()));
    BankBookingDto booking =
        new BankBookingDto(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "DEPOSIT",
            new BigDecimal("250000"),
            "someHolder",
            "Missionsertrag",
            null,
            null,
            Instant.parse("2026-06-10T18:30:00Z"),
            null,
            null,
            null,
            null,
            null,
            false,
            BigDecimal.ZERO,
            null,
            null);
    PageResponse<BankBookingDto> bookings =
        new PageResponse<>(List.of(booking), 0, 20, 1L, 1, List.of());

    String detailUri = "/api/v1/bank/org-units/accounts/{id}";
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(null);
    when(backendApiClient.get(eq(detailUri), eq(OrgUnitBankAccountDetailDto.class), eq(accountId)))
        .thenReturn(detail);
    when(backendApiClient.get(
            eq(detailUri + "/settings"), eq(OrgUnitBankAccountSettingsDto.class), eq(accountId)))
        .thenReturn(settings);
    when(backendApiClient.get(contains(detailUri + "/transactions"), anyTypeRef(), eq(accountId)))
        .thenReturn(bookings);
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void orgUnitBankAccount_rendersDetailWithSettingsAndVisibilityToggles() throws Exception {
    UUID accountId = UUID.randomUUID();
    stubDetail(accountId);

    mockMvc
        .perform(get("/org-unit-bank/accounts/" + accountId))
        .andExpect(status().isOk())
        .andExpect(view().name("bank/org-unit-bank-account-detail"))
        .andExpect(content().string(Matchers.containsString("Staffel ALPHA")))
        .andExpect(content().string(Matchers.containsString("bank-kpis")))
        .andExpect(content().string(Matchers.containsString("org-unit-bank-detail-target")))
        .andExpect(content().string(Matchers.containsString("org-unit-bank-detail-tab-history")))
        .andExpect(content().string(Matchers.containsString("org-unit-bank-detail-tab-settings")))
        .andExpect(content().string(Matchers.containsString("data-tabpanel=\"settings\"")))
        .andExpect(content().string(Matchers.containsString("data-tabpanel=\"history\"")))
        .andExpect(content().string(Matchers.containsString("org-unit-bank-settings")))
        .andExpect(content().string(Matchers.containsString("vis-row")))
        .andExpect(content().string(Matchers.containsString("org-unit-vis-role-ENSIGN")))
        .andExpect(content().string(Matchers.containsString("org-unit-bank-bookings-panel")))
        .andExpect(content().string(Matchers.not(Matchers.containsString("status-pill"))));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER"})
  void orgUnitBankAccount_plainViewerNoLimits_rendersHistoryAndInfoTabsWithoutSettings()
      throws Exception {
    UUID accountId = UUID.randomUUID();
    BankAccountDto account =
        new BankAccountDto(
            accountId,
            "KB-0007",
            "KRT",
            "CARTEL",
            "ACTIVE",
            null,
            null,
            new BigDecimal("50000"),
            null,
            null,
            null,
            1L,
            Instant.parse("2026-01-01T00:00:00Z"));
    BankAccountDetailDto inner =
        new BankAccountDetailDto(
            account,
            BigDecimal.ZERO,
            3L,
            new BankCapabilitiesDto(false, false, false, false),
            new de.greluc.krt.profit.basetool.frontend.bank.model.BankApprovalLimitsDto(
                false,
                false,
                false,
                false,
                java.util.List.of(),
                java.util.Map.of(),
                null,
                null,
                java.util.List.of()));
    OrgUnitBankAccountDetailDto detail =
        new OrgUnitBankAccountDetailDto(inner, true, false, false, true, false, null, false);
    String detailUri = "/api/v1/bank/org-units/accounts/{id}";
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(null);
    when(backendApiClient.get(eq(detailUri), eq(OrgUnitBankAccountDetailDto.class), eq(accountId)))
        .thenReturn(detail);
    when(backendApiClient.get(contains(detailUri + "/transactions"), anyTypeRef(), eq(accountId)))
        .thenReturn(new PageResponse<>(List.of(), 0, 20, 0L, 0, List.of()));

    mockMvc
        .perform(get("/org-unit-bank/accounts/" + accountId))
        .andExpect(status().isOk())
        .andExpect(content().string(Matchers.containsString("bank-kpis")))
        .andExpect(content().string(Matchers.containsString("org-unit-bank-bookings-panel")))
        .andExpect(
            content()
                .string(Matchers.not(Matchers.containsString("org-unit-bank-detail-tab-settings"))))
        .andExpect(content().string(Matchers.containsString("org-unit-bank-detail-tab-history")))
        .andExpect(content().string(Matchers.containsString("org-unit-bank-detail-tab-info")))
        .andExpect(content().string(Matchers.containsString("data-testid=\"bank-info-panel\"")))
        .andExpect(content().string(Matchers.containsString("org-unit-bank-cartel-ladder")))
        .andExpect(
            content()
                .string(
                    Matchers.not(
                        Matchers.containsString("data-testid=\"org-unit-bank-settings\""))));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER"})
  void orgUnitBankAccount_viewerWithLimits_seesInlineLimitsButNoResponsibilityTab()
      throws Exception {
    UUID accountId = UUID.randomUUID();
    BankAccountDto account =
        new BankAccountDto(
            accountId,
            "KB-0003",
            "Staffel ALPHA",
            "ORG_UNIT",
            "ACTIVE",
            null,
            null,
            new BigDecimal("100000"),
            null,
            null,
            null,
            1L,
            Instant.parse("2026-01-01T00:00:00Z"));
    BankAccountDetailDto inner =
        new BankAccountDetailDto(
            account,
            BigDecimal.ZERO,
            5L,
            new BankCapabilitiesDto(false, false, false, false),
            new de.greluc.krt.profit.basetool.frontend.bank.model.BankApprovalLimitsDto(
                false,
                true,
                true,
                false,
                java.util.List.of("KOMMANDOLEITER"),
                java.util.Map.of("KOMMANDOLEITER", new BigDecimal("1000000")),
                null,
                null,
                java.util.List.of()));
    OrgUnitBankAccountDetailDto detail =
        new OrgUnitBankAccountDetailDto(
            inner, true, false, false, true, false, new BigDecimal("1000000"), false);
    String detailUri = "/api/v1/bank/org-units/accounts/{id}";
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(null);
    when(backendApiClient.get(eq(detailUri), eq(OrgUnitBankAccountDetailDto.class), eq(accountId)))
        .thenReturn(detail);
    when(backendApiClient.get(contains(detailUri + "/transactions"), anyTypeRef(), eq(accountId)))
        .thenReturn(new PageResponse<>(List.of(), 0, 20, 0L, 0, List.of()));

    mockMvc
        .perform(get("/org-unit-bank/accounts/" + accountId))
        .andExpect(status().isOk())
        .andExpect(content().string(Matchers.containsString("bank-approval-limits-display")))
        .andExpect(content().string(Matchers.containsString("org-unit-bank-detail-tab-info")))
        .andExpect(
            content()
                .string(Matchers.not(Matchers.containsString("org-unit-bank-detail-tab-settings"))))
        .andExpect(
            content()
                .string(
                    Matchers.not(
                        Matchers.containsString("data-testid=\"org-unit-bank-settings\""))));
  }

  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void orgUnitBankAccount_settingsFragmentViewResolves() throws Exception {
    UUID accountId = UUID.randomUUID();
    stubDetail(accountId);

    mockMvc
        .perform(
            get("/org-unit-bank/accounts/" + accountId).param("fragment", "orgUnitBankSettings"))
        .andExpect(status().isOk())
        .andExpect(view().name("bank/org-unit-bank-account-detail :: orgUnitBankSettings"));
  }

  /**
   * Verifies that the pre-filled Empfaenger option carries the caller's JWT subject, not their
   * username (REQ-BANK-055).
   *
   * @throws Exception if the MockMvc exchange fails
   */
  @Test
  void orgUnitBank_empfaengerSeedIsTheSubjectNotTheUsername() throws Exception {
    String sub = "11111111-2222-3333-4444-555555555555";
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(null);
    when(backendApiClient.get(eq(TRANSFER_TARGETS_URI), anyTypeRef()))
        .thenReturn(
            List.of(
                new BankAccountRefDto(UUID.randomUUID(), "KB-0001", "Staffel ALPHA", "ORG_UNIT")));

    String html =
        mockMvc
            .perform(get("/org-unit-bank").with(oidcLogin().oidcUser(officerPrincipal(sub))))
            .andExpect(status().isOk())
            .andExpect(content().string(Matchers.containsString("org-unit-request-cp-user")))
            .andReturn()
            .getResponse()
            .getContentAsString();

    Matcher seeded =
        Pattern.compile(
                "counterpartyUserId.*?<option[^>]*value=\"([^\"]+)\"[^>]*selected", Pattern.DOTALL)
            .matcher(html);
    assertNotEquals(
        sub,
        officerPrincipal(sub).getName(),
        "precondition: the principal's name must be the USERNAME, mirroring user-name-attribute;"
            + " otherwise this test cannot distinguish the id from the name");
    assertTrue(seeded.find(), "the Empfaenger picker renders a pre-selected option");
    assertEquals(
        sub,
        seeded.group(1),
        "the seeded Empfaenger value must be the JWT subject, not the username (user-name-attribute"
            + " is preferred_username, so #authentication.name is NOT the id)");
  }

  /**
   * Builds an officer principal with {@code preferred_username} as the name attribute, as the
   * client is configured, so {@code #authentication.name} is the username rather than the subject.
   *
   * @param sub the JWT subject (the real user id)
   * @return an OIDC principal whose {@code getName()} is the username
   */
  private static DefaultOidcUser officerPrincipal(String sub) {
    OidcIdToken idToken =
        OidcIdToken.withTokenValue("token")
            .subject(sub)
            .claim("preferred_username", "officer-username")
            .claim("displayName", "Officer X")
            .build();
    return new DefaultOidcUser(
        List.of(new SimpleGrantedAuthority("ROLE_KRT_MEMBER")), idToken, "preferred_username");
  }

  /**
   * Verifies that a pending, unapproved own request offers an edit action with a per-row modal that
   * PUTs to the request's endpoint (REQ-BANK-056).
   *
   * @throws Exception if the MockMvc exchange fails
   */
  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void orgUnitBank_pendingOwnRequestOffersTheEditModal() throws Exception {
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(null);
    when(backendApiClient.get(eq(REQUESTS_URI), anyTypeRef()))
        .thenReturn(List.of(bookingRequest("Missionsertrag", "Missionsfreigabe", null)));

    mockMvc
        .perform(get("/org-unit-bank"))
        .andExpect(status().isOk())
        .andExpect(content().string(Matchers.containsString("org-unit-bank-edit-btn")))
        .andExpect(content().string(Matchers.containsString("ou-req-edit-")))
        .andExpect(content().string(Matchers.containsString("data-method=\"PUT\"")))
        .andExpect(content().string(Matchers.containsString("org-unit-bank-edit-amount")))
        .andExpect(content().string(Matchers.containsString("org-unit-bank-edit-cp-user")))
        .andExpect(content().string(Matchers.containsString("org-unit-bank-edit-justification")))
        .andExpect(
            content()
                .string(
                    Matchers.matchesPattern(
                        Pattern.compile(".*</table>.*ou-req-edit-.*", Pattern.DOTALL))));
  }

  /**
   * Verifies that an own request with a granted over-limit approval offers no edit action or modal,
   * while cancel stays available (REQ-BANK-056).
   *
   * @throws Exception if the MockMvc exchange fails
   */
  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void orgUnitBank_approvedOwnRequestOffersNoEditAction() throws Exception {
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(null);
    when(backendApiClient.get(eq(REQUESTS_URI), anyTypeRef()))
        .thenReturn(List.of(approvedRequest()));

    mockMvc
        .perform(get("/org-unit-bank"))
        .andExpect(status().isOk())
        .andExpect(content().string(Matchers.containsString("org-unit-bank-request-row")))
        .andExpect(content().string(Matchers.containsString("org-unit-bank-cancel-btn")))
        .andExpect(
            content().string(Matchers.not(Matchers.containsString("org-unit-bank-edit-btn"))))
        .andExpect(content().string(Matchers.not(Matchers.containsString("ou-req-edit-"))));
  }

  /**
   * Builds a PENDING withdrawal request whose over-limit approval has already been granted — the
   * one state in which REQ-BANK-056 withholds the edit action.
   *
   * @return the approved request DTO
   */
  private static BankBookingRequestDto approvedRequest() {
    return new BankBookingRequestDto(
        UUID.randomUUID(),
        UUID.randomUUID(),
        "KB-0001",
        "Staffel ALPHA",
        UUID.randomUUID(),
        "ALPHA",
        "ALP",
        "WITHDRAWAL",
        new BigDecimal("5000"),
        null,
        "Missionsfreigabe",
        null,
        "PENDING",
        "officerX",
        null,
        null,
        null,
        null,
        null,
        null,
        Instant.parse("2026-06-17T14:02:00Z"),
        null,
        null,
        null,
        true,
        new BigDecimal("1000"),
        "RESPONSIBLE_HOLDER",
        true,
        "holderX",
        false,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        0L,
        null,
        null,
        null);
  }

  /**
   * Builds a booking request, varying only the fields that decide whether the row is expandable.
   *
   * @param note the requester's note, or {@code null}
   * @param justification the requester's Begruendung, or {@code null}
   * @param staffNote the confirming employee's note (REQ-BANK-054), or {@code null}
   * @return the request DTO
   */
  private static BankBookingRequestDto bookingRequest(
      String note, String justification, String staffNote) {
    return new BankBookingRequestDto(
        UUID.randomUUID(),
        UUID.randomUUID(),
        "KB-0001",
        "Staffel ALPHA",
        UUID.randomUUID(),
        "ALPHA",
        "ALP",
        "WITHDRAWAL",
        new BigDecimal("5000"),
        note,
        justification,
        staffNote,
        "PENDING",
        "officerX",
        null,
        null,
        null,
        null,
        null,
        null,
        Instant.parse("2026-06-17T14:02:00Z"),
        null,
        null,
        null,
        true,
        new BigDecimal("1000"),
        "RESPONSIBLE_HOLDER",
        false,
        null,
        false,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        0L,
        null,
        null,
        null);
  }

  /**
   * REQ-BANK-041/-045: the approval tab's rows expand to reveal Begruendung + Notiz, exactly like
   * the bank-staff queue. The approver decides on the Begruendung, so hiding it here would mean
   * signing off blind on a mandating account.
   */
  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void orgUnitBank_foreignRequestWithJustificationRendersExpandableDetailRow() throws Exception {
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(null);
    when(backendApiClient.get(eq(FOREIGN_REQUESTS_URI), anyTypeRef()))
        .thenReturn(List.of(bookingRequest("Missionsertrag", "Missionsfreigabe", null)));

    mockMvc
        .perform(get("/org-unit-bank"))
        .andExpect(status().isOk())
        .andExpect(content().string(Matchers.containsString("org-unit-bank-foreign-expand")))
        .andExpect(content().string(Matchers.containsString("org-unit-bank-foreign-detail")))
        .andExpect(content().string(Matchers.containsString("Missionsfreigabe")))
        .andExpect(content().string(Matchers.containsString("Missionsertrag")))
        .andExpect(content().string(Matchers.containsString("colspan=\"8\"")))
        .andExpect(content().string(Matchers.containsString("ou-foreign-req-")));
  }

  /**
   * REQ-BANK-054: the confirming employee's note reaches the approval tab too, and on its own is
   * enough to make the row expandable — a confirmed request may carry only a staff note.
   */
  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void orgUnitBank_foreignRequestStaffNoteRendersInTheDetailRow() throws Exception {
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(null);
    when(backendApiClient.get(eq(FOREIGN_REQUESTS_URI), anyTypeRef()))
        .thenReturn(List.of(bookingRequest(null, null, "Bar uebergeben, Zeuge greluc")));

    mockMvc
        .perform(get("/org-unit-bank"))
        .andExpect(status().isOk())
        .andExpect(content().string(Matchers.containsString("org-unit-bank-foreign-expand")))
        .andExpect(content().string(Matchers.containsString("org-unit-bank-foreign-staff-note")))
        .andExpect(content().string(Matchers.containsString("Bar uebergeben, Zeuge greluc")));
  }

  /**
   * Verifies that the requester's own "Meine Antraege" rows expand to show their Begruendung and
   * Notiz (REQ-BANK-022/-045).
   *
   * @throws Exception if the MockMvc exchange fails
   */
  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void orgUnitBank_ownRequestWithJustificationRendersExpandableDetailRow() throws Exception {
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(null);
    when(backendApiClient.get(eq(REQUESTS_URI), anyTypeRef()))
        .thenReturn(List.of(bookingRequest("Missionsertrag", "Missionsfreigabe", null)));

    mockMvc
        .perform(get("/org-unit-bank"))
        .andExpect(status().isOk())
        .andExpect(content().string(Matchers.containsString("id=\"ou-requests-heading\"")))
        .andExpect(
            content().string(Matchers.not(Matchers.containsString("id=\"ou-tab-antraege\""))))
        .andExpect(content().string(Matchers.containsString("org-unit-bank-request-expand")))
        .andExpect(content().string(Matchers.containsString("org-unit-bank-request-detail")))
        .andExpect(content().string(Matchers.containsString("Missionsfreigabe")))
        .andExpect(content().string(Matchers.containsString("Missionsertrag")))
        .andExpect(content().string(Matchers.containsString("colspan=\"8\"")))
        .andExpect(content().string(Matchers.containsString("ou-own-req-")));
  }

  /**
   * REQ-BANK-054: the "Notiz Bankmitarbeiter" is bank-internal and must not surface in the
   * requester's own list, even though the same DTO type carries it for the approval tab. The seam
   * blanks it, so a staff note alone must leave the row flat — no chevron, no sub-row, no text.
   *
   * @throws Exception if the MockMvc exchange fails
   */
  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void orgUnitBank_ownRequestNeverRendersTheStaffNote() throws Exception {
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(null);
    when(backendApiClient.get(eq(REQUESTS_URI), anyTypeRef()))
        .thenReturn(List.of(bookingRequest(null, null, "Bar uebergeben, Zeuge greluc")));

    mockMvc
        .perform(get("/org-unit-bank"))
        .andExpect(status().isOk())
        .andExpect(content().string(Matchers.containsString("org-unit-bank-request-row")))
        .andExpect(
            content().string(Matchers.not(Matchers.containsString("Bar uebergeben, Zeuge greluc"))))
        .andExpect(
            content().string(Matchers.not(Matchers.containsString("org-unit-bank-request-expand"))))
        .andExpect(
            content()
                .string(Matchers.not(Matchers.containsString("org-unit-bank-request-detail"))));
  }

  /**
   * REQ-BANK-041: an open approval offers the approver both decisions, and the rejection dialog
   * posts to the approver's own reject endpoint, not to the bank staff's.
   *
   * @throws Exception if the MockMvc exchange fails
   */
  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void orgUnitBank_openApprovalOffersGrantAndReject() throws Exception {
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(null);
    when(backendApiClient.get(eq(FOREIGN_REQUESTS_URI), anyTypeRef()))
        .thenReturn(List.of(bookingRequest(null, null, null)));

    mockMvc
        .perform(get("/org-unit-bank"))
        .andExpect(status().isOk())
        .andExpect(content().string(Matchers.containsString("org-unit-bank-grant-approval-btn")))
        .andExpect(content().string(Matchers.containsString("org-unit-bank-reject-approval-btn")))
        .andExpect(content().string(Matchers.containsString("id=\"bank-reject-request-modal\"")))
        .andExpect(
            content()
                .string(
                    Matchers.containsString(
                        "data-endpoint=\"/api/proxy/org-units/bank/requests/{id}/reject\"")));
  }

  /**
   * REQ-BANK-041: a granted approval is settled, so its row offers neither the grant nor the
   * rejection.
   *
   * @throws Exception if the MockMvc exchange fails
   */
  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void orgUnitBank_grantedApprovalOffersNoRejection() throws Exception {
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(null);
    when(backendApiClient.get(eq(FOREIGN_REQUESTS_URI), anyTypeRef()))
        .thenReturn(List.of(approvedRequest()));

    mockMvc
        .perform(get("/org-unit-bank"))
        .andExpect(status().isOk())
        .andExpect(content().string(Matchers.containsString("org-unit-bank-foreign-granted")))
        .andExpect(
            content()
                .string(
                    Matchers.not(Matchers.containsString("org-unit-bank-reject-approval-btn"))));
  }

  /** A row carrying neither Begruendung nor Notiz stays flat: no chevron, no empty sub-row. */
  @Test
  @WithMockUser(roles = {"KRT_MEMBER", "LOGISTICIAN", "MISSION_MANAGER"})
  void orgUnitBank_foreignRequestWithoutDetailRendersNoChevron() throws Exception {
    when(backendApiClient.get(anyString(), anyTypeRef())).thenReturn(null);
    when(backendApiClient.get(eq(FOREIGN_REQUESTS_URI), anyTypeRef()))
        .thenReturn(List.of(bookingRequest(null, null, null)));

    mockMvc
        .perform(get("/org-unit-bank"))
        .andExpect(status().isOk())
        .andExpect(content().string(Matchers.containsString("org-unit-bank-foreign-row")))
        .andExpect(
            content().string(Matchers.not(Matchers.containsString("org-unit-bank-foreign-expand"))))
        .andExpect(
            content()
                .string(Matchers.not(Matchers.containsString("org-unit-bank-foreign-detail"))));
  }
}
