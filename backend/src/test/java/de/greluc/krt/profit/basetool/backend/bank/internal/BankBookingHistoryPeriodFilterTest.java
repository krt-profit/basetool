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

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

/**
 * Integration test for the period-filtered booking-history query against real Postgres
 * (REQ-BANK-051), verifying the cast temporal bounds plan with non-null values.
 */
@SpringBootTest
class BankBookingHistoryPeriodFilterTest {

  @Autowired private BankAccountService bankAccountService;
  @Autowired private BankLedgerService bankLedgerService;
  @Autowired private BankAccountRepository accountRepository;
  @Autowired private BankHolderRepository holderRepository;

  /** Removes the bank account, holder and deposit the test commits. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  @Test
  void periodFilteredHistoryRunsOnPostgresAndFiltersByWindow() {
    BankHolder holder = newHolder("period-holder-" + UUID.randomUUID());
    BankAccount account = newAccount("Period Konto " + UUID.randomUUID());
    committed.bankTransaction(
        bankLedgerService
            .bookDeposit(
                new BankDepositRequest(
                    account.getId(), holder.getId(), new BigDecimal("4242"), null))
            .id());
    Instant now = Instant.now();
    Instant ninetyDaysAgo = now.minus(Duration.ofDays(90));

    Page<BankBookingDto> windowed =
        bankAccountService.getBookings(
            account.getId(), PageRequest.of(0, 50), ninetyDaysAgo, now.plusSeconds(60));
    assertEquals(
        1,
        windowed.getTotalElements(),
        "the last-90-days window includes a deposit booked moments ago");

    Page<BankBookingDto> pastWindow =
        bankAccountService.getBookings(
            account.getId(),
            PageRequest.of(0, 50),
            now.minus(Duration.ofDays(90)),
            now.minus(Duration.ofDays(30)));
    assertEquals(
        0, pastWindow.getTotalElements(), "a bygone window excludes the just-booked deposit");

    Page<BankBookingDto> unbounded =
        bankAccountService.getBookings(account.getId(), PageRequest.of(0, 50), null, null);
    assertEquals(
        1, unbounded.getTotalElements(), "the unbounded history returns the account's postings");
  }

  /** Persists a fresh SPECIAL account with the next free account number. */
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
