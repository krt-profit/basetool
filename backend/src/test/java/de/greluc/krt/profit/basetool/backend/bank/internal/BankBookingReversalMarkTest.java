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

import static de.greluc.krt.profit.basetool.backend.support.StatementCounter.preparedBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

/**
 * Verifies against real Postgres that an account's booking history and a holder's custody history
 * name the reversal of each reversed transaction on the original row, read in the history query
 * itself (REQ-BANK-004, REQ-BANK-018, REQ-BANK-032, REQ-DATA-003).
 */
@SpringBootTest
class BankBookingReversalMarkTest {

  /** Reversed deposits on the larger account of the statement-count comparison. */
  private static final int REVERSED_DEPOSITS = 5;

  /** The history page every read asks for, larger than any fixture's row count. */
  private static final PageRequest FIRST_PAGE = PageRequest.of(0, 50);

  @Autowired private BankAccountService bankAccountService;
  @Autowired private BankHolderService bankHolderService;
  @Autowired private BankLedgerService bankLedgerService;
  @Autowired private BankAccountRepository accountRepository;
  @Autowired private BankHolderRepository holderRepository;

  /** Removes the bank accounts, holders and transactions each test commits. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  @Test
  void originalRowNamesItsReversalWhileTheReversalAndAStandingRowNameNone() {
    BankHolder holder = newHolder();
    BankAccount account = newAccount();
    UUID original = deposit(account, holder);
    UUID reversal = reverse(original);
    UUID standing = deposit(account, holder);

    Page<BankBookingDto> history =
        bankAccountService.getBookings(account.getId(), FIRST_PAGE, null, null);

    assertEquals(3, history.getTotalElements(), "the reversal join adds no history row");
    Map<UUID, BankBookingDto> byTransaction =
        history.getContent().stream()
            .collect(Collectors.toMap(BankBookingDto::transactionId, Function.identity()));
    assertEquals(
        reversal,
        byTransaction.get(original).reversedByTransactionId(),
        "the reversed deposit names the reversal that corrects it");
    assertNull(
        byTransaction.get(reversal).reversedByTransactionId(),
        "a reversal is itself never reversed");
    assertEquals(
        original,
        byTransaction.get(reversal).reversedTransactionId(),
        "the reversal still names the transaction it corrects");
    assertNull(
        byTransaction.get(standing).reversedByTransactionId(),
        "a deposit nobody reversed carries no reversal");
  }

  @Test
  void holderHistoryNamesTheReversalOnTheReversedLegOnly() {
    BankHolder holder = newHolder();
    BankAccount account = newAccount();
    UUID original = deposit(account, holder);
    UUID reversal = reverse(original);
    UUID standing = deposit(account, holder);

    Page<BankHolderBookingDto> history =
        bankHolderService.getHolderBookings(holder.getId(), FIRST_PAGE);

    assertEquals(3, history.getTotalElements(), "the reversal join adds no custody row");
    Map<UUID, BankHolderBookingDto> byTransaction =
        history.getContent().stream()
            .collect(Collectors.toMap(BankHolderBookingDto::transactionId, Function.identity()));
    assertEquals(
        reversal,
        byTransaction.get(original).reversedByTransactionId(),
        "the reversed deposit's custody leg names the reversal that corrects it");
    assertNull(
        byTransaction.get(reversal).reversedByTransactionId(),
        "a reversal's custody leg is itself never reversed");
    assertNull(
        byTransaction.get(standing).reversedByTransactionId(),
        "a deposit nobody reversed carries no reversal on its custody leg");
  }

  @Test
  void reversalMarkCostsNoStatementPerReversedRow() throws Exception {
    BankHolder holder = newHolder();
    BankAccount single = newAccount();
    reverse(deposit(single, holder));
    BankAccount several = newAccount();
    for (int i = 0; i < REVERSED_DEPOSITS; i++) {
      reverse(deposit(several, holder));
    }

    long singleStatements =
        preparedBy(() -> bankAccountService.getBookings(single.getId(), FIRST_PAGE, null, null));
    long severalStatements =
        preparedBy(() -> bankAccountService.getBookings(several.getId(), FIRST_PAGE, null, null));

    assertTrue(singleStatements > 0, "the history read issued no statement");
    assertEquals(
        singleStatements,
        severalStatements,
        () ->
            REVERSED_DEPOSITS
                + " reversed deposits cost "
                + severalStatements
                + " statements against "
                + singleStatements
                + " for one (suspected N+1)");
  }

  @Test
  void holderReversalMarkCostsNoStatementPerReversedRow() throws Exception {
    BankAccount account = newAccount();
    BankHolder single = newHolder();
    reverse(deposit(account, single));
    BankHolder several = newHolder();
    for (int i = 0; i < REVERSED_DEPOSITS; i++) {
      reverse(deposit(account, several));
    }

    long singleStatements =
        preparedBy(() -> bankHolderService.getHolderBookings(single.getId(), FIRST_PAGE));
    long severalStatements =
        preparedBy(() -> bankHolderService.getHolderBookings(several.getId(), FIRST_PAGE));

    assertTrue(singleStatements > 0, "the custody history read issued no statement");
    assertEquals(
        singleStatements,
        severalStatements,
        () ->
            REVERSED_DEPOSITS
                + " reversed deposits cost "
                + severalStatements
                + " custody statements against "
                + singleStatements
                + " for one (suspected N+1)");
  }

  /**
   * Books and records a deposit of 100 aUEC.
   *
   * @param account the credited account
   * @param holder the receiving holder
   * @return the deposit's transaction id
   */
  private UUID deposit(BankAccount account, BankHolder holder) {
    return committed.bankTransaction(
        bankLedgerService
            .bookDeposit(
                new BankDepositRequest(
                    account.getId(), holder.getId(), new BigDecimal("100"), null))
            .id());
  }

  /**
   * Reverses a transaction and records the reversal.
   *
   * @param transactionId the transaction to reverse
   * @return the reversal's transaction id
   */
  private UUID reverse(UUID transactionId) {
    return committed.bankTransaction(
        bankLedgerService.reverseTransaction(transactionId, null).id());
  }

  /** Persists a fresh SPECIAL account with the next free account number. */
  private BankAccount newAccount() {
    BankAccount account = new BankAccount();
    account.setAccountNo(String.format("KB-%04d", accountRepository.nextAccountNoValue()));
    account.setName("Storno Konto " + UUID.randomUUID());
    account.setType(BankAccountType.SPECIAL);
    account.setStatus(BankAccountStatus.ACTIVE);
    BankAccount saved = accountRepository.save(account);
    committed.bankAccount(saved.getId());
    return saved;
  }

  /** Persists an active holder with a unique handle. */
  private BankHolder newHolder() {
    BankHolder holder = new BankHolder();
    holder.setHandle("storno-holder-" + UUID.randomUUID());
    holder.setActive(true);
    BankHolder saved = holderRepository.save(holder);
    committed.bankHolder(saved.getId());
    return saved;
  }
}
