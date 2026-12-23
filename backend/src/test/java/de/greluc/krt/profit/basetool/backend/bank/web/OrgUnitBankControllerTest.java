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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.bank.api.BankBookingRequestType;
import de.greluc.krt.profit.basetool.backend.bank.internal.BankAccountStatus;
import de.greluc.krt.profit.basetool.backend.bank.internal.BankAccountType;
import de.greluc.krt.profit.basetool.backend.bank.internal.BankBookingRequestDto;
import de.greluc.krt.profit.basetool.backend.bank.internal.BankBookingRequestStatus;
import de.greluc.krt.profit.basetool.backend.bank.internal.CancelBankBookingRequest;
import de.greluc.krt.profit.basetool.backend.bank.internal.CreateBankBookingRequest;
import de.greluc.krt.profit.basetool.backend.bank.internal.GrantOwnerApprovalRequest;
import de.greluc.krt.profit.basetool.backend.bank.internal.OrgUnitBankAccessService;
import de.greluc.krt.profit.basetool.backend.bank.internal.OrgUnitBankAccountSettingsDto;
import de.greluc.krt.profit.basetool.backend.bank.internal.OrgUnitBankBalanceDto;
import de.greluc.krt.profit.basetool.backend.bank.internal.OrgUnitBankRequestService;
import de.greluc.krt.profit.basetool.backend.bank.internal.OrgUnitBankSettingsService;
import de.greluc.krt.profit.basetool.backend.bank.internal.OrgUnitBankVisibleAccountDto;
import de.greluc.krt.profit.basetool.backend.bank.internal.OrgUnitBankVisibleAccountsQuery;
import de.greluc.krt.profit.basetool.backend.bank.internal.RejectBankBookingRequest;
import de.greluc.krt.profit.basetool.backend.bank.internal.SetBankApprovalLimitRequest;
import de.greluc.krt.profit.basetool.backend.kernel.OrgUnitKind;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Thin delegation tests for {@link OrgUnitBankController}. The scope / balance behaviour is pinned
 * by {@link de.greluc.krt.profit.basetool.backend.bank.internal.OrgUnitBankAccessServiceTest}; this
 * class only verifies the handler wiring and that the balance-only response shape is relayed
 * unaltered.
 */
@ExtendWith(MockitoExtension.class)
class OrgUnitBankControllerTest {

  @Mock private OrgUnitBankAccessService orgUnitBankAccessService;
  @Mock private OrgUnitBankSettingsService orgUnitBankSettingsService;
  @Mock private OrgUnitBankRequestService orgUnitBankRequestService;
  @Mock private OrgUnitBankVisibleAccountsQuery orgUnitBankVisibleAccountsQuery;

  @InjectMocks private OrgUnitBankController controller;

  @Test
  void listVisibleAccounts_routeBindsPageAndSizeIgnoresSortAndBeatsTheAccountIdRoute()
      throws Exception {
    OrgUnitBankVisibleAccountDto dto =
        new OrgUnitBankVisibleAccountDto(
            UUID.randomUUID(),
            "KB-0001",
            "KRT",
            BankAccountType.CARTEL,
            UUID.randomUUID(),
            "Organisationsleitung",
            "OL",
            OrgUnitKind.ORGANISATIONSLEITUNG,
            new BigDecimal("4200"),
            null,
            new BigDecimal("300"),
            List.of(new BigDecimal("3900"), new BigDecimal("4200")));
    Pageable expected = PageRequest.of(1, 3);
    when(orgUnitBankVisibleAccountsQuery.listVisibleAccounts(expected))
        .thenReturn(new PageImpl<>(List.of(dto), expected, 7));
    MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller).build();

    mockMvc
        .perform(
            get("/api/v1/bank/org-units/accounts/visible")
                .param("page", "1")
                .param("size", "3")
                .param("sort", "accountNo,desc"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[0].accountNo").value("KB-0001"))
        .andExpect(jsonPath("$.totalElements").value(7))
        .andExpect(jsonPath("$.sort").isEmpty());

    verify(orgUnitBankVisibleAccountsQuery).listVisibleAccounts(expected);
    verify(orgUnitBankAccessService, never()).getViewableAccountDetail(any());
  }

  @Test
  void pageOwnBookingRequests_pagesTheStatesNewestFirstAndReportsTheTotal() throws Exception {
    when(orgUnitBankRequestService.pageOwnBookingRequests(any(), any()))
        .thenAnswer(
            call -> new PageImpl<>(List.of(requestDto()), call.<Pageable>getArgument(1), 7));
    MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller).build();

    mockMvc
        .perform(
            get("/api/v1/bank/org-units/requests/page")
                .param("status", "CONFIRMED", "REJECTED")
                .param("size", "3"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(7))
        .andExpect(jsonPath("$.size").value(3))
        .andExpect(jsonPath("$.sort[0]").value("createdAt,desc"));

    ArgumentCaptor<Set<BankBookingRequestStatus>> statuses = ArgumentCaptor.captor();
    verify(orgUnitBankRequestService).pageOwnBookingRequests(statuses.capture(), any());
    assertEquals(
        Set.of(BankBookingRequestStatus.CONFIRMED, BankBookingRequestStatus.REJECTED),
        statuses.getValue());
  }

  @Test
  void pageOwnBookingRequests_withoutStatusAsksForEveryState() throws Exception {
    when(orgUnitBankRequestService.pageOwnBookingRequests(any(), any()))
        .thenAnswer(call -> new PageImpl<BankBookingRequestDto>(List.of(), call.getArgument(1), 0));
    MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller).build();

    mockMvc.perform(get("/api/v1/bank/org-units/requests/page")).andExpect(status().isOk());

    verify(orgUnitBankRequestService).pageOwnBookingRequests(eq(Set.of()), any());
  }

  @Test
  void listVisibleAccounts_isOpenToAuthenticatedMembersOutsideTheBankRoleSpace()
      throws NoSuchMethodException {
    PreAuthorize gate =
        OrgUnitBankController.class
            .getMethod("listVisibleAccounts", Integer.class, Integer.class)
            .getAnnotation(PreAuthorize.class);

    assertEquals("isAuthenticated()", gate.value());
  }

  @Test
  void listOverseenBalances_delegatesToService() {
    OrgUnitBankBalanceDto dto =
        new OrgUnitBankBalanceDto(
            UUID.randomUUID(),
            "KB-0001",
            "ALPHA",
            BankAccountStatus.ACTIVE,
            BankAccountType.ORG_UNIT,
            UUID.randomUUID(),
            "ALPHA",
            "ALP",
            OrgUnitKind.SQUADRON,
            new BigDecimal("4200"),
            true,
            new BigDecimal("300"),
            List.of(new BigDecimal("3900"), new BigDecimal("4200")),
            new BigDecimal("10000"),
            true,
            null,
            false);
    when(orgUnitBankAccessService.listOverseenOrgUnitBalances()).thenReturn(List.of(dto));

    List<OrgUnitBankBalanceDto> result = controller.listOverseenBalances();

    assertEquals(1, result.size());
    assertSame(dto, result.getFirst());
    verify(orgUnitBankAccessService).listOverseenOrgUnitBalances();
  }

  @Test
  void listOverseenBalances_emptyService_returnsEmptyList() {
    when(orgUnitBankAccessService.listOverseenOrgUnitBalances()).thenReturn(List.of());

    assertTrue(controller.listOverseenBalances().isEmpty());
  }

  @Test
  void createBookingRequest_delegatesToService() {
    CreateBankBookingRequest request =
        new CreateBankBookingRequest(
            UUID.randomUUID(), BankBookingRequestType.DEPOSIT, null, new BigDecimal("500"), "note");
    BankBookingRequestDto dto = requestDto();
    when(orgUnitBankRequestService.createBookingRequest(request)).thenReturn(dto);

    assertSame(dto, controller.createBookingRequest(request));
    verify(orgUnitBankRequestService).createBookingRequest(request);
  }

  @ParameterizedTest
  @ValueSource(strings = {"1", "500", "500.00", "1000000000000"})
  void createBookingRequest_acceptsAWholeAmount(String amount) throws Exception {
    when(orgUnitBankRequestService.createBookingRequest(any())).thenReturn(requestDto());

    postDepositRequest(amount).andExpect(status().isOk());

    ArgumentCaptor<CreateBankBookingRequest> request = ArgumentCaptor.captor();
    verify(orgUnitBankRequestService).createBookingRequest(request.capture());
    assertEquals(new BigDecimal(amount), request.getValue().amount());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "0",
        "-500",
        "500.50",
        "1000000000001",
        "1E+10000000",
        "-1E+10000000",
        "1E-10000000"
      })
  void createBookingRequest_refusesAnAmountOutsideTheRulesAtOnce(String amount) {
    assertTimeoutPreemptively(
        Duration.ofSeconds(10),
        () -> postDepositRequest(amount).andExpect(status().isBadRequest()));

    verify(orgUnitBankRequestService, never()).createBookingRequest(any());
  }

  private ResultActions postDepositRequest(String amount) throws Exception {
    return MockMvcBuilders.standaloneSetup(controller)
        .build()
        .perform(
            post("/api/v1/bank/org-units/requests")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"sourceAccountId\":\"%s\",\"type\":\"DEPOSIT\",\"splitEnabled\":false,\"amount\":%s}"
                        .formatted(UUID.randomUUID(), amount)));
  }

  @Test
  void listOwnBookingRequests_delegatesToService() {
    BankBookingRequestDto dto = requestDto();
    when(orgUnitBankRequestService.listOwnBookingRequests()).thenReturn(List.of(dto));

    assertSame(dto, controller.listOwnBookingRequests().getFirst());
  }

  @Test
  void cancelOwnBookingRequest_delegatesWithVersion() {
    UUID id = UUID.randomUUID();
    BankBookingRequestDto dto = requestDto();
    when(orgUnitBankRequestService.cancelOwnBookingRequest(id, 3L)).thenReturn(dto);

    assertSame(dto, controller.cancelOwnBookingRequest(id, new CancelBankBookingRequest(3L)));
    verify(orgUnitBankRequestService).cancelOwnBookingRequest(id, 3L);
  }

  @Test
  void setRoleApprovalLimit_delegatesToService() {
    UUID id = UUID.randomUUID();
    OrgUnitBankAccountSettingsDto settings =
        new OrgUnitBankAccountSettingsDto(
            id,
            "KB-0001",
            "ALPHA",
            BankAccountType.ORG_UNIT,
            OrgUnitKind.SQUADRON,
            null,
            0L,
            false,
            false,
            true,
            true,
            false,
            List.of(),
            List.of(),
            false,
            false,
            List.of(),
            true,
            null);
    when(orgUnitBankSettingsService.setRoleApprovalLimit(id, "ENSIGN", new BigDecimal("1000")))
        .thenReturn(settings);

    assertSame(
        settings,
        controller.setRoleApprovalLimit(
            id, "ENSIGN", new SetBankApprovalLimitRequest(new BigDecimal("1000"))));
    verify(orgUnitBankSettingsService).setRoleApprovalLimit(id, "ENSIGN", new BigDecimal("1000"));
  }

  @Test
  void grantOwnerApproval_delegatesToService() {
    UUID id = UUID.randomUUID();
    BankBookingRequestDto dto = requestDto();
    when(orgUnitBankRequestService.grantOwnerApproval(id, 2L)).thenReturn(dto);

    assertSame(dto, controller.grantOwnerApproval(id, new GrantOwnerApprovalRequest(2L)));
    verify(orgUnitBankRequestService).grantOwnerApproval(id, 2L);
  }

  @Test
  void rejectAsApprover_delegatesReasonAndVersionToService() {
    UUID id = UUID.randomUUID();
    BankBookingRequestDto dto = requestDto();
    when(orgUnitBankRequestService.rejectAsApprover(id, "zu hoch", 2L)).thenReturn(dto);

    assertSame(dto, controller.rejectAsApprover(id, new RejectBankBookingRequest("zu hoch", 2L)));
    verify(orgUnitBankRequestService).rejectAsApprover(id, "zu hoch", 2L);
  }

  @Test
  void listForeignRequests_delegatesToService() {
    BankBookingRequestDto dto = requestDto();
    when(orgUnitBankRequestService.listRequestsForResponsibleAccounts()).thenReturn(List.of(dto));

    assertSame(dto, controller.listForeignRequests().getFirst());
    verify(orgUnitBankRequestService).listRequestsForResponsibleAccounts();
  }

  private static BankBookingRequestDto requestDto() {
    return new BankBookingRequestDto(
        UUID.randomUUID(),
        UUID.randomUUID(),
        "KB-0001",
        "Staffel ALPHA",
        UUID.randomUUID(),
        "ALPHA",
        "ALP",
        BankBookingRequestType.DEPOSIT,
        new BigDecimal("500"),
        "note",
        null,
        null,
        BankBookingRequestStatus.PENDING,
        "requester",
        null,
        null,
        null,
        null,
        null,
        null,
        Instant.now(),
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
  }
}
