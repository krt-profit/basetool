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

package de.greluc.krt.profit.basetool.backend.bank.internal;

import static de.greluc.krt.profit.basetool.backend.support.StatementCounter.measured;
import static de.greluc.krt.profit.basetool.backend.support.StatementCounter.preparedBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.greluc.krt.profit.basetool.backend.bank.api.BankBookingRequestType;
import de.greluc.krt.profit.basetool.backend.identity.api.ApprovalStatus;
import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Verifies against real Postgres that the bank dashboard and paged account list issue a fixed
 * number of SQL statements regardless of account count (REQ-BANK-020, REQ-DATA-003).
 */
@SpringBootTest
class BankReadNoNPlusOneTest {

  /** Account fan-out for the seed — comfortably past the REQ-BANK-020 ≥ 100 threshold. */
  private static final int ACCOUNTS = 120;

  /**
   * Upper bound on statements per read. The grouped reads use ~3 statements (list + balances +
   * slices / count); the generous ceiling still catches a per-account N+1 (which would be ≥ {@value
   * #ACCOUNTS}).
   */
  private static final int STATEMENT_BOUND = 10;

  /** Granted accounts, one pending request each, for the queue case. */
  private static final int QUEUE_ACCOUNTS = 40;

  @Autowired private BankBookingRequestService bankBookingRequestService;
  @Autowired private BankAccountGrantRepository grantRepository;
  @Autowired private BankBookingRequestRepository requestRepository;
  @Autowired private UserRepository userRepository;
  @Autowired private RoleRepository roleRepository;
  @Autowired private BankDashboardService bankDashboardService;
  @Autowired private BankAccountService bankAccountService;
  @Autowired private BankLedgerService bankLedgerService;
  @Autowired private BankAccountRepository accountRepository;
  @Autowired private BankHolderRepository holderRepository;

  /** Removes the members, bank accounts, holders and deposits each test commits. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  @Test
  void dashboardAndAccountListStayStatementBounded_independentOfAccountCount() throws Exception {
    BankHolder holder = newHolder("vol-holder-" + UUID.randomUUID());
    UUID managerId = UUID.randomUUID();
    for (int i = 0; i < ACCOUNTS; i++) {
      BankAccount account = newAccount("Vol Konto " + i + " " + UUID.randomUUID());
      committed.bankTransaction(
          bankLedgerService
              .bookDeposit(
                  new BankDepositRequest(
                      account.getId(), holder.getId(), new BigDecimal("100"), null))
              .id());
    }

    long dashboardStatements = preparedBy(() -> bankDashboardService.getDashboard(true, managerId));

    long listStatements =
        preparedBy(() ->
            bankAccountService.getAccounts(
                true,
                managerId,
                null,
                java.util.EnumSet.allOf(BankAccountStatus.class),
                java.util.EnumSet.allOf(BankAccountType.class),
                PageRequest.of(0, 50)));

    assertTrue(dashboardStatements > 0, "the dashboard read issued no statement");
    assertTrue(listStatements > 0, "the account list read issued no statement");
    assertTrue(
        dashboardStatements <= STATEMENT_BOUND,
        () ->
            "dashboard issued "
                + dashboardStatements
                + " statements for "
                + ACCOUNTS
                + " accounts (suspected N+1)");
    assertTrue(
        listStatements <= STATEMENT_BOUND,
        () -> "account list issued " + listStatements + " statements (suspected N+1)");
  }

  /**
   * The staff queue judges every row's confirm action for an employee with one grant read, so its
   * statement count does not grow with the rows, and each row carries the confirm endpoint's answer
   * (REQ-BANK-023).
   */
  @Test
  void requestQueueMarksConfirmCapabilityStatementBounded_independentOfRowCount() throws Exception {
    User employee = newUser("queue-emp-" + UUID.randomUUID());
    employee.setApprovalStatus(ApprovalStatus.ACTIVE);
    employee.getRoles().add(roleRepository.findByCode(Roles.BANK_EMPLOYEE).orElseThrow());
    userRepository.save(employee);
    List<BankAccount> depositOnly = new ArrayList<>();
    for (int i = 0; i < QUEUE_ACCOUNTS; i++) {
      BankAccount account = newAccount("Queue Konto " + i + " " + UUID.randomUUID());
      boolean deposit = i % 2 == 0;
      grant(employee, account, deposit, !deposit);
      if (deposit) {
        depositOnly.add(account);
      }
      newPendingDeposit(account);
    }
    JwtAuthenticationToken authentication =
        new JwtAuthenticationToken(
            Jwt.withTokenValue("queue-test")
                .header("alg", "none")
                .subject(employee.getId().toString())
                .build(),
            List.of(new SimpleGrantedAuthority("ROLE_BANK_EMPLOYEE")));
    SecurityContextHolder.getContext().setAuthentication(authentication);
    try {
      var queue =
          measured(() ->
              bankBookingRequestService.listQueue(
                  Set.of(BankBookingRequestStatus.PENDING), PageRequest.of(0, QUEUE_ACCOUNTS)));
      List<BankBookingRequestDto> rows = queue.result().getContent();

      assertEquals(QUEUE_ACCOUNTS, rows.size());
      Set<UUID> depositAccountIds =
          depositOnly.stream().map(BankAccount::getId).collect(Collectors.toSet());
      for (BankBookingRequestDto row : rows) {
        assertEquals(depositAccountIds.contains(row.accountId()), row.callerMayConfirm());
      }
      assertTrue(queue.statements() > 0, "the request queue read issued no statement");
      assertTrue(
          queue.statements() <= STATEMENT_BOUND,
          () -> "request queue issued " + queue.statements() + " statements (suspected N+1)");
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  /** Persists a minimal user, the grant's {@code @MapsId} half. */
  private User newUser(String username) {
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername(username);
    User saved = userRepository.save(user);
    committed.user(saved.getId());
    return saved;
  }

  /** Grants the user a view row on the account with the given deposit and withdraw flags. */
  private void grant(User user, BankAccount account, boolean deposit, boolean withdraw) {
    BankAccountGrant grant = new BankAccountGrant();
    grant.setId(new BankAccountGrantId(user.getId(), account.getId()));
    grant.setUser(user);
    grant.setAccount(account);
    grant.setCanDeposit(deposit);
    grant.setCanWithdraw(withdraw);
    grantRepository.save(grant);
  }

  /** Persists a pending deposit request on the account. */
  private void newPendingDeposit(BankAccount account) {
    BankBookingRequest request = new BankBookingRequest();
    request.setAccount(account);
    request.setType(BankBookingRequestType.DEPOSIT);
    request.setAmount(new BigDecimal("100"));
    request.setStatus(BankBookingRequestStatus.PENDING);
    request.setRequesterHandle("requester");
    requestRepository.save(request);
  }

  /** Persists a fresh SPECIAL account (no lazy org-unit association to confound the count). */
  private BankAccount newAccount(String name) {
    BankAccount account = new BankAccount();
    account.setAccountNo(String.format("KB-%04d", accountRepository.nextAccountNoValue()));
    account.setName(name);
    account.setType(BankAccountType.SPECIAL);
    account.setStatus(BankAccountStatus.ACTIVE);
    BankAccount saved = accountRepository.save(account);
    committed.bankAccount(saved.getId());
    return saved;
  }

  /** Persists an active holder with the given handle. */
  private BankHolder newHolder(String handle) {
    BankHolder holder = new BankHolder();
    holder.setHandle(handle);
    holder.setActive(true);
    BankHolder saved = holderRepository.save(holder);
    committed.bankHolder(saved.getId());
    return saved;
  }
}
