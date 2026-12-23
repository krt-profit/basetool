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

package de.greluc.krt.profit.basetool.backend.bank.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.bank.internal.BankAccountService;
import de.greluc.krt.profit.basetool.backend.bank.internal.BankAuditReportService;
import de.greluc.krt.profit.basetool.backend.bank.internal.BankAuditService;
import de.greluc.krt.profit.basetool.backend.bank.internal.BankBalanceSeriesDto;
import de.greluc.krt.profit.basetool.backend.bank.internal.BankDashboardService;
import de.greluc.krt.profit.basetool.backend.bank.internal.BankExportTestSupport;
import de.greluc.krt.profit.basetool.backend.bank.internal.BankGrantService;
import de.greluc.krt.profit.basetool.backend.bank.internal.BankHolderService;
import de.greluc.krt.profit.basetool.backend.bank.internal.BankLedgerService;
import de.greluc.krt.profit.basetool.backend.bank.internal.BankManagementReportService;
import de.greluc.krt.profit.basetool.backend.bank.internal.BankSecurityService;
import de.greluc.krt.profit.basetool.backend.bank.internal.BankStatementReportService;
import de.greluc.krt.profit.basetool.backend.bank.internal.BankWipeResetResultDto;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * MockMvc gate matrix for the bank surface (REQ-BANK-010): URL and {@code @PreAuthorize} role
 * checks, including that members see nothing and bank management does not pass the admin-only
 * {@code /api/v1/bank/admin/**} gate. Capability checks use a mocked {@code BankSecurityService}.
 */
@SpringBootTest
class BankControllerSecurityTest {

  /**
   * A path under {@code /api/v1/bank/admin/**} that no handler maps, so no {@code @PreAuthorize}
   * can decide it and only the URL gate answers.
   */
  private static final String UNMAPPED_BANK_ADMIN_PATH = "/api/v1/bank/admin/no-such-route";

  @Autowired private WebApplicationContext context;
  private MockMvc mockMvc;

  @MockitoBean private BankAccountService bankAccountService;
  @MockitoBean private BankLedgerService bankLedgerService;
  @MockitoBean private BankHolderService bankHolderService;
  @MockitoBean private BankGrantService bankGrantService;
  @MockitoBean private BankDashboardService bankDashboardService;
  @MockitoBean private BankAuditService bankAuditService;
  @MockitoBean private BankAuditReportService bankAuditReportService;
  @MockitoBean private BankSecurityService bankSecurityService;
  @MockitoBean private BankStatementReportService bankStatementReportService;
  @MockitoBean private BankManagementReportService bankManagementReportService;

  @BeforeEach
  void setUp() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
  }

  @Test
  void accountsList_member_isForbidden() throws Exception {
    mockMvc
        .perform(
            get("/api/v1/bank/accounts")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_KRT_MEMBER"))))
        .andExpect(status().isForbidden());
  }

  @Test
  void accountsList_bankEmployee_isAllowed() throws Exception {
    when(bankAccountService.getAccounts(
            org.mockito.ArgumentMatchers.anyBoolean(), any(), any(), any(), any(), any()))
        .thenReturn(org.springframework.data.domain.Page.empty());
    mockMvc
        .perform(
            get("/api/v1/bank/accounts")
                .with(
                    jwt()
                        .jwt(j -> j.subject(UUID.randomUUID().toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_BANK_EMPLOYEE"))))
        .andExpect(status().isOk());
  }

  @Test
  void accountsList_admin_passesViaHierarchy() throws Exception {
    when(bankAccountService.getAccounts(
            org.mockito.ArgumentMatchers.anyBoolean(), any(), any(), any(), any(), any()))
        .thenReturn(org.springframework.data.domain.Page.empty());
    mockMvc
        .perform(
            get("/api/v1/bank/accounts")
                .with(
                    jwt()
                        .jwt(j -> j.subject(UUID.randomUUID().toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
        .andExpect(status().isOk());
  }

  @Test
  void bankGates_ignoreTheActiveOrgUnitPinHeader() throws Exception {
    String pinnedOrgUnit = UUID.randomUUID().toString();

    mockMvc
        .perform(
            get("/api/v1/bank/accounts")
                .header("X-Active-Org-Unit-Id", pinnedOrgUnit)
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_KRT_MEMBER"))))
        .andExpect(status().isForbidden());

    when(bankAccountService.getAccounts(
            org.mockito.ArgumentMatchers.anyBoolean(), any(), any(), any(), any(), any()))
        .thenReturn(org.springframework.data.domain.Page.empty());
    mockMvc
        .perform(
            get("/api/v1/bank/accounts")
                .header("X-Active-Org-Unit-Id", pinnedOrgUnit)
                .with(
                    jwt()
                        .jwt(j -> j.subject(UUID.randomUUID().toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_BANK_EMPLOYEE"))))
        .andExpect(status().isOk());
  }

  @Test
  void accountsList_forwardsSearchAndFilterParams_toTheService() throws Exception {
    org.mockito.ArgumentCaptor<String> queryCaptor =
        org.mockito.ArgumentCaptor.forClass(String.class);
    @SuppressWarnings("unchecked")
    org.mockito.ArgumentCaptor<
            java.util.Set<de.greluc.krt.profit.basetool.backend.bank.internal.BankAccountStatus>>
        statusCaptor = org.mockito.ArgumentCaptor.forClass(java.util.Set.class);
    @SuppressWarnings("unchecked")
    org.mockito.ArgumentCaptor<
            java.util.Set<de.greluc.krt.profit.basetool.backend.bank.internal.BankAccountType>>
        typeCaptor = org.mockito.ArgumentCaptor.forClass(java.util.Set.class);
    when(bankAccountService.getAccounts(
            org.mockito.ArgumentMatchers.anyBoolean(),
            any(),
            queryCaptor.capture(),
            statusCaptor.capture(),
            typeCaptor.capture(),
            any()))
        .thenReturn(org.springframework.data.domain.Page.empty());

    mockMvc
        .perform(
            get("/api/v1/bank/accounts")
                .param("query", "phoenix")
                .param("status", "ACTIVE")
                .param("type", "CARTEL")
                .with(
                    jwt()
                        .jwt(j -> j.subject(UUID.randomUUID().toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_BANK_EMPLOYEE"))))
        .andExpect(status().isOk());

    org.junit.jupiter.api.Assertions.assertEquals("phoenix", queryCaptor.getValue());
    org.junit.jupiter.api.Assertions.assertEquals(
        java.util.EnumSet.of(
            de.greluc.krt.profit.basetool.backend.bank.internal.BankAccountStatus.ACTIVE),
        statusCaptor.getValue());
    org.junit.jupiter.api.Assertions.assertEquals(
        java.util.EnumSet.of(
            de.greluc.krt.profit.basetool.backend.bank.internal.BankAccountType.CARTEL),
        typeCaptor.getValue());
  }

  @Test
  void accountsList_absentFilters_forwardTheFullEnumSets() throws Exception {
    @SuppressWarnings("unchecked")
    org.mockito.ArgumentCaptor<
            java.util.Set<de.greluc.krt.profit.basetool.backend.bank.internal.BankAccountStatus>>
        statusCaptor = org.mockito.ArgumentCaptor.forClass(java.util.Set.class);
    @SuppressWarnings("unchecked")
    org.mockito.ArgumentCaptor<
            java.util.Set<de.greluc.krt.profit.basetool.backend.bank.internal.BankAccountType>>
        typeCaptor = org.mockito.ArgumentCaptor.forClass(java.util.Set.class);
    when(bankAccountService.getAccounts(
            org.mockito.ArgumentMatchers.anyBoolean(),
            any(),
            any(),
            statusCaptor.capture(),
            typeCaptor.capture(),
            any()))
        .thenReturn(org.springframework.data.domain.Page.empty());

    mockMvc
        .perform(
            get("/api/v1/bank/accounts")
                .with(
                    jwt()
                        .jwt(j -> j.subject(UUID.randomUUID().toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_BANK_EMPLOYEE"))))
        .andExpect(status().isOk());

    org.junit.jupiter.api.Assertions.assertEquals(
        java.util.EnumSet.allOf(
            de.greluc.krt.profit.basetool.backend.bank.internal.BankAccountStatus.class),
        statusCaptor.getValue());
    org.junit.jupiter.api.Assertions.assertEquals(
        java.util.EnumSet.allOf(
            de.greluc.krt.profit.basetool.backend.bank.internal.BankAccountType.class),
        typeCaptor.getValue());
  }

  @Test
  void accountCreate_member_isForbidden() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/bank/accounts")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"X\",\"type\":\"SPECIAL\"}")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_KRT_MEMBER"))))
        .andExpect(status().isForbidden());
  }

  @Test
  void accountCreate_employee_reachesEndpoint() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/bank/accounts")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"X\",\"type\":\"SPECIAL\"}")
                .with(
                    jwt()
                        .jwt(j -> j.subject(UUID.randomUUID().toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_BANK_EMPLOYEE"))))
        .andExpect(status().isCreated());
  }

  @Test
  void accountCreate_management_isAllowed() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/bank/accounts")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"X\",\"type\":\"SPECIAL\"}")
                .with(
                    jwt()
                        .jwt(j -> j.subject(UUID.randomUUID().toString()))
                        .authorities(new SimpleGrantedAuthority("ROLE_BANK_MANAGEMENT"))))
        .andExpect(status().isCreated());
  }

  @Test
  void balanceSeries_withoutAccess_isForbidden() throws Exception {
    when(bankSecurityService.canSee(any(UUID.class))).thenReturn(false);
    mockMvc
        .perform(
            get("/api/v1/bank/accounts/{id}/balance-series", UUID.randomUUID())
                .param("from", "2026-06-01T00:00:00Z")
                .param("to", "2026-07-01T00:00:00Z")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_BANK_EMPLOYEE"))))
        .andExpect(status().isForbidden());
  }

  @Test
  void balanceSeries_withAccess_isAllowed() throws Exception {
    when(bankSecurityService.canSee(any(UUID.class))).thenReturn(true);
    when(bankAccountService.getBalanceSeries(any(UUID.class), any(), any()))
        .thenReturn(new BankBalanceSeriesDto(List.of(), null));
    mockMvc
        .perform(
            get("/api/v1/bank/accounts/{id}/balance-series", UUID.randomUUID())
                .param("from", "2026-06-01T00:00:00Z")
                .param("to", "2026-07-01T00:00:00Z")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_BANK_EMPLOYEE"))))
        .andExpect(status().isOk());
  }

  @Test
  void deposit_withoutCapability_isForbidden() throws Exception {
    when(bankSecurityService.canDeposit(any(UUID.class))).thenReturn(false);
    mockMvc
        .perform(
            post("/api/v1/bank/deposits")
                .contentType(MediaType.APPLICATION_JSON)
                .content(depositBody())
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_BANK_EMPLOYEE"))))
        .andExpect(status().isForbidden());
  }

  @Test
  void deposit_withCapability_isAllowed() throws Exception {
    when(bankSecurityService.canDeposit(any(UUID.class))).thenReturn(true);
    mockMvc
        .perform(
            post("/api/v1/bank/deposits")
                .contentType(MediaType.APPLICATION_JSON)
                .content(depositBody())
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_BANK_EMPLOYEE"))))
        .andExpect(status().isCreated());
  }

  @Test
  void deposit_fractionalAmount_isRejectedWith400() throws Exception {
    when(bankSecurityService.canDeposit(any(UUID.class))).thenReturn(true);
    String body =
        "{\"accountId\":\""
            + UUID.randomUUID()
            + "\",\"holderId\":\""
            + UUID.randomUUID()
            + "\",\"amount\":500.5}";
    mockMvc
        .perform(
            post("/api/v1/bank/deposits")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_BANK_EMPLOYEE"))))
        .andExpect(status().isBadRequest());
  }

  @Test
  void deposit_amountBeyondTheNumberLimit_isRefusedAsAnUnreadableBody() throws Exception {
    when(bankSecurityService.canDeposit(any(UUID.class))).thenReturn(true);
    String body =
        "{\"accountId\":\""
            + UUID.randomUUID()
            + "\",\"holderId\":\""
            + UUID.randomUUID()
            + "\",\"amount\":1E+326}";
    mockMvc
        .perform(
            post("/api/v1/bank/deposits")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_BANK_EMPLOYEE"))))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
  }

  @Test
  void reversal_employee_isForbidden() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/bank/transactions/{id}/reversal", UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_BANK_EMPLOYEE"))))
        .andExpect(status().isForbidden());
  }

  @Test
  void grants_employee_isForbidden_management_isAllowed() throws Exception {
    mockMvc
        .perform(
            get("/api/v1/bank/grants")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_BANK_EMPLOYEE"))))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            get("/api/v1/bank/grants")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_BANK_MANAGEMENT"))))
        .andExpect(status().isOk());
  }

  @Test
  void adminSurface_management_isForbidden_admin_isAllowed() throws Exception {
    mockMvc
        .perform(
            get("/api/v1/bank/admin/audit")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_BANK_MANAGEMENT"))))
        .andExpect(status().isForbidden());
    when(bankAuditService.getEvents(any(), any(), any(), any(), any(), any(), any()))
        .thenReturn(org.springframework.data.domain.Page.empty());
    mockMvc
        .perform(
            get("/api/v1/bank/admin/audit")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
        .andExpect(status().isOk());
  }

  @Test
  void adminUrlGate_rejectsManagementOnAPathWithoutHandler() throws Exception {
    mockMvc
        .perform(
            get(UNMAPPED_BANK_ADMIN_PATH)
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_BANK_MANAGEMENT"))))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            get(UNMAPPED_BANK_ADMIN_PATH)
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
        .andExpect(status().isNotFound());
  }

  @Test
  void wipeReset_management_isForbidden_admin_isAllowed() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/bank/admin/wipe-reset")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_BANK_MANAGEMENT"))))
        .andExpect(status().isForbidden());
    when(bankLedgerService.resetAllBalances())
        .thenReturn(new BankWipeResetResultDto(0, 0, BigDecimal.ZERO));
    mockMvc
        .perform(
            post("/api/v1/bank/admin/wipe-reset")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
        .andExpect(status().isOk());
  }

  @Test
  void bankAuditPurge_management_isForbidden_admin_isAllowed() throws Exception {
    mockMvc
        .perform(
            delete("/api/v1/bank/admin/audit")
                .param("before", "2026-01-01T00:00:00Z")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_BANK_MANAGEMENT"))))
        .andExpect(status().isForbidden());
    when(bankAuditService.purgeBefore(any())).thenReturn(0);
    mockMvc
        .perform(
            delete("/api/v1/bank/admin/audit")
                .param("before", "2026-01-01T00:00:00Z")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
        .andExpect(status().isOk());
  }

  @Test
  void bankAuditExportJson_management_isForbidden_admin_isAllowed() throws Exception {
    mockMvc
        .perform(
            get("/api/v1/bank/admin/audit/export.json")
                .param("from", "2026-01-01T00:00:00Z")
                .param("to", "2026-02-01T00:00:00Z")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_BANK_MANAGEMENT"))))
        .andExpect(status().isForbidden());
    when(bankAuditReportService.generateAuditLogJson(any(), any())).thenReturn(java.util.List.of());
    mockMvc
        .perform(
            get("/api/v1/bank/admin/audit/export.json")
                .param("from", "2026-01-01T00:00:00Z")
                .param("to", "2026-02-01T00:00:00Z")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
        .andExpect(status().isOk());
  }

  @Test
  void dashboard_guestWithoutRoles_isForbidden() throws Exception {
    mockMvc.perform(get("/api/v1/bank/dashboard").with(jwt())).andExpect(status().isForbidden());
  }

  @Test
  void statement_withoutVisibility_isForbidden() throws Exception {
    when(bankSecurityService.canSee(any(UUID.class))).thenReturn(false);
    mockMvc
        .perform(
            get("/api/v1/bank/accounts/{id}/statement", UUID.randomUUID())
                .param("from", "2026-01-01T00:00:00Z")
                .param("to", "2026-02-01T00:00:00Z")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_BANK_EMPLOYEE"))))
        .andExpect(status().isForbidden());
  }

  @Test
  void statement_withVisibility_isAllowed() throws Exception {
    when(bankSecurityService.canSee(any(UUID.class))).thenReturn(true);
    var report = BankExportTestSupport.resource(new byte[] {1, 2, 3});
    when(bankStatementReportService.generateStatement(any(), any(), any(), any()))
        .thenReturn(report);
    mockMvc
        .perform(
            get("/api/v1/bank/accounts/{id}/statement", UUID.randomUUID())
                .param("from", "2026-01-01T00:00:00Z")
                .param("to", "2026-02-01T00:00:00Z")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_BANK_EMPLOYEE"))))
        .andExpect(status().isOk());
  }

  @Test
  void holderHistory_withoutVisibility_isForbidden() throws Exception {
    when(bankSecurityService.canSeeHolder(any(UUID.class))).thenReturn(false);
    mockMvc
        .perform(
            get("/api/v1/bank/holders/{id}/transactions", UUID.randomUUID())
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_BANK_EMPLOYEE"))))
        .andExpect(status().isForbidden());
  }

  @Test
  void holderHistory_withVisibility_isAllowed() throws Exception {
    when(bankSecurityService.canSeeHolder(any(UUID.class))).thenReturn(true);
    when(bankHolderService.getHolderBookings(any(), any()))
        .thenReturn(org.springframework.data.domain.Page.empty());
    mockMvc
        .perform(
            get("/api/v1/bank/holders/{id}/transactions", UUID.randomUUID())
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_BANK_EMPLOYEE"))))
        .andExpect(status().isOk());
  }

  @Test
  void threeMonthReport_employee_isForbidden_management_isAllowed() throws Exception {
    mockMvc
        .perform(
            get("/api/v1/bank/export/three-month-report")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_BANK_EMPLOYEE"))))
        .andExpect(status().isForbidden());
    var report = BankExportTestSupport.resource(new byte[] {1, 2, 3});
    when(bankManagementReportService.generateThreeMonthReport(any())).thenReturn(report);
    mockMvc
        .perform(
            get("/api/v1/bank/export/three-month-report")
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_BANK_MANAGEMENT"))))
        .andExpect(status().isOk());
  }

  /** A syntactically valid deposit body with random ids. */
  private static String depositBody() {
    return "{\"accountId\":\""
        + UUID.randomUUID()
        + "\",\"holderId\":\""
        + UUID.randomUUID()
        + "\",\"amount\":100,\"note\":\"x\"}";
  }
}
