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

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data repository for the append-only {@link BankPosting} account-ledger legs (ADR-0039).
 * Insert-and-read only, with no {@code @Modifying} method (REQ-BANK-004); account balances are
 * computed here as grouped sums (REQ-BANK-020).
 */
@Repository
public interface BankPostingRepository extends JpaRepository<BankPosting, UUID> {

  /**
   * The account balance: signed sum of all posting amounts (ADR-0010). Zero for an account without
   * postings.
   *
   * @param accountId the account
   * @return the current balance, never {@code null}
   */
  @Query("SELECT COALESCE(SUM(p.amount), 0) FROM BankPosting p WHERE p.account.id = :accountId")
  BigDecimal accountBalance(@Param("accountId") UUID accountId);

  /**
   * Balances of many accounts in ONE grouped statement — the dashboard and the management list
   * (REQ-BANK-016, REQ-DATA-003: no per-account N+1). Accounts without postings produce no row.
   *
   * @param accountIds the accounts to sum
   * @return one balance row per account that has postings
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.bank.internal.BankAccountBalance(p.account.id, SUM(p.amount))
      FROM BankPosting p WHERE p.account.id IN :accountIds GROUP BY p.account.id
      """)
  List<BankAccountBalance> accountBalances(@Param("accountIds") Collection<UUID> accountIds);

  /**
   * Returns the dashboard-relevant columns of all postings of the given accounts since a cutoff in
   * one statement (REQ-BANK-016).
   *
   * @param accountIds the visible accounts
   * @param cutoff window start (inclusive)
   * @return the posting slices inside the window
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.bank.internal.BankPostingSlice(p.account.id, p.createdAt, p.amount)
      FROM BankPosting p WHERE p.account.id IN :accountIds AND p.createdAt >= :cutoff
      """)
  List<BankPostingSlice> postingSlicesSince(
      @Param("accountIds") Collection<UUID> accountIds, @Param("cutoff") Instant cutoff);

  /**
   * Returns one account's (createdAt, amount) posting slices inside a closed period, for the
   * balance-over-time chart (REQ-BANK-049).
   *
   * @param accountId the account
   * @param from inclusive period start
   * @param to inclusive period end
   * @return the account's posting slices inside {@code [from, to]}
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.bank.internal.BankPostingSlice(p.account.id, p.createdAt, p.amount)
      FROM BankPosting p
      WHERE p.account.id = :accountId AND p.createdAt >= :from AND p.createdAt <= :to
      """)
  List<BankPostingSlice> postingSlicesInRange(
      @Param("accountId") UUID accountId, @Param("from") Instant from, @Param("to") Instant to);

  /**
   * Returns one page of an account's booking history, each posting joined with its transaction
   * header and the reversal that corrects it, if any, newest first by default (REQ-BANK-018).
   *
   * <p>Both period bounds are optional and inclusive; {@code null} drops that side of the filter
   * (REQ-BANK-051).
   *
   * @param accountId the account
   * @param from inclusive lower bound on the booking instant, or {@code null} for no lower bound
   * @param to inclusive upper bound on the booking instant, or {@code null} for no upper bound
   * @param pageable page, size and whitelisted sort
   * @return one page of booking rows inside the (optionally bounded) period
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.bank.internal.BankBookingRow(p.id, t.id, t.type, p.amount, t.note, t.justification, t.staffNote, p.createdAt, rt.id,
      rv.id, t.transferFee, t.counterpartyHandle, t.counterpartyOrgUnitName, t.counterpartyUserId)
      FROM BankPosting p JOIN p.transaction t
      LEFT JOIN t.reversedTransaction rt
      LEFT JOIN BankTransaction rv ON rv.reversedTransaction = t
      WHERE p.account.id = :accountId
      AND (CAST(:from AS timestamp) IS NULL OR p.createdAt >= :from)
      AND (CAST(:to AS timestamp) IS NULL OR p.createdAt <= :to)
      """)
  Page<BankBookingRow> findBookings(
      @Param("accountId") UUID accountId,
      @Param("from") @Nullable Instant from,
      @Param("to") @Nullable Instant to,
      Pageable pageable);

  /**
   * One keyset page of an account's booking history, newest first by booking instant and then by
   * posting id (REQ-BANK-018, REQ-BXCH-002). Every bound is optional; {@code afterAt} and {@code
   * afterId} together continue after that booking.
   *
   * @param accountId the account
   * @param from inclusive lower bound on the booking instant, or {@code null}
   * @param to inclusive upper bound on the booking instant, or {@code null}
   * @param afterAt the booking instant of the last row delivered, or {@code null} for the start
   * @param afterId the posting id of the last row delivered; ignored without {@code afterAt}
   * @param limit the page size, as {@code Pageable.ofSize(n)}
   * @return the rows of the page
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.bank.internal.BankBookingRow(p.id, t.id, t.type, p.amount, t.note, t.justification, t.staffNote, p.createdAt, rt.id,
      rv.id, t.transferFee, t.counterpartyHandle, t.counterpartyOrgUnitName, t.counterpartyUserId)
      FROM BankPosting p JOIN p.transaction t
      LEFT JOIN t.reversedTransaction rt
      LEFT JOIN BankTransaction rv ON rv.reversedTransaction = t
      WHERE p.account.id = :accountId
      AND (CAST(:from AS timestamp) IS NULL OR p.createdAt >= :from)
      AND (CAST(:to AS timestamp) IS NULL OR p.createdAt <= :to)
      AND (CAST(:afterAt AS timestamp) IS NULL OR p.createdAt < :afterAt
           OR (p.createdAt = :afterAt AND p.id < :afterId))
      ORDER BY p.createdAt DESC, p.id DESC
      """)
  List<BankBookingRow> findBookingsAfter(
      @Param("accountId") UUID accountId,
      @Param("from") @Nullable Instant from,
      @Param("to") @Nullable Instant to,
      @Param("afterAt") @Nullable Instant afterAt,
      @Param("afterId") @Nullable UUID afterId,
      Pageable limit);

  /**
   * An account's booking rows inside a period, oldest first — the statement body (REQ-BANK-014). A
   * row names its reversal only when that reversal is booked by the period end.
   *
   * @param accountId the account
   * @param from period start (inclusive)
   * @param to period end (inclusive)
   * @return the period's booking rows in chronological order
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.bank.internal.BankBookingRow(p.id, t.id, t.type, p.amount, t.note, t.justification, t.staffNote, p.createdAt, rt.id,
      rv.id, t.transferFee, t.counterpartyHandle, t.counterpartyOrgUnitName, t.counterpartyUserId)
      FROM BankPosting p JOIN p.transaction t
      LEFT JOIN t.reversedTransaction rt
      LEFT JOIN BankTransaction rv ON rv.reversedTransaction = t AND rv.createdAt <= :to
      WHERE p.account.id = :accountId AND p.createdAt >= :from AND p.createdAt <= :to
      ORDER BY p.createdAt ASC, p.id ASC
      """)
  List<BankBookingRow> findBookingsInPeriod(
      @Param("accountId") UUID accountId, @Param("from") Instant from, @Param("to") Instant to);

  /**
   * Reads a chronological keyset chunk of a statement within a fixed transaction snapshot. A row
   * names its reversal only when that reversal is booked by the period end, so a statement of a
   * closed period reads the same on every export (REQ-BANK-014).
   *
   * @param accountId the account
   * @param from inclusive period start
   * @param to inclusive period end
   * @param afterAt previous chunk's final instant, or absent for the first chunk
   * @param afterId previous chunk's final posting identifier
   * @param limit the bounded chunk size
   * @return the next chronological posting chunk
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.bank.internal.BankBookingRow(
      p.id, t.id, t.type, p.amount, t.note, t.justification, t.staffNote, p.createdAt, rt.id,
      rv.id, t.transferFee, t.counterpartyHandle, t.counterpartyOrgUnitName, t.counterpartyUserId)
      FROM BankPosting p JOIN p.transaction t LEFT JOIN t.reversedTransaction rt
      LEFT JOIN BankTransaction rv ON rv.reversedTransaction = t AND rv.createdAt <= :to
      WHERE p.account.id = :accountId AND p.createdAt >= :from AND p.createdAt <= :to
        AND (CAST(:afterAt AS timestamp) IS NULL OR p.createdAt > :afterAt
          OR (p.createdAt = :afterAt AND p.id > :afterId))
      ORDER BY p.createdAt ASC, p.id ASC
      """)
  List<BankBookingRow> findStatementChunk(
      @Param("accountId") UUID accountId,
      @Param("from") Instant from,
      @Param("to") Instant to,
      @Param("afterAt") @Nullable Instant afterAt,
      @Param("afterId") @Nullable UUID afterId,
      Pageable limit);

  /**
   * The account balance immediately before an instant — the statement's opening balance
   * (REQ-BANK-014).
   *
   * @param accountId the account
   * @param before exclusive upper bound
   * @return the balance built from all postings strictly before {@code before}, never {@code null}
   */
  @Query(
      """
      SELECT COALESCE(SUM(p.amount), 0) FROM BankPosting p
      WHERE p.account.id = :accountId AND p.createdAt < :before
      """)
  BigDecimal accountBalanceBefore(
      @Param("accountId") UUID accountId, @Param("before") Instant before);

  /**
   * Every account's balance immediately before an instant in one grouped statement, the basis of a
   * currency wipe's reset (REQ-PATCH-041). An earlier wipe's reset counts at its patch change's
   * live time, every other posting at its booking instant. Accounts without an earlier posting
   * produce no row.
   *
   * @param before exclusive upper bound
   * @return one balance row per account with a posting that took effect strictly before {@code
   *     before}
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.bank.internal.BankAccountBalance(p.account.id, SUM(p.amount))
      FROM BankPosting p JOIN p.transaction t
      WHERE COALESCE(t.effectiveAt, p.createdAt) < :before GROUP BY p.account.id
      """)
  List<BankAccountBalance> accountBalancesBefore(@Param("before") Instant before);

  /**
   * Sums one transaction's account legs per account.
   *
   * @param transactionId the transaction
   * @return one sum per account the transaction books on
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.bank.internal.BankAccountBalance(p.account.id, SUM(p.amount))
      FROM BankPosting p WHERE p.transaction.id = :transactionId GROUP BY p.account.id
      """)
  List<BankAccountBalance> accountAmountsIn(@Param("transactionId") UUID transactionId);

  /**
   * Returns the account legs of the given transactions with their account labels in one IN-query.
   *
   * @param transactionIds the batch of transaction ids
   * @return every account leg of the given transactions
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.bank.internal.BankCounterLeg(t.id, p.id, a.id, a.accountNo, a.name, p.amount)
      FROM BankPosting p JOIN p.transaction t JOIN p.account a
      WHERE t.id IN :transactionIds
      """)
  List<BankCounterLeg> findLegsByTransactionIds(
      @Param("transactionIds") Collection<UUID> transactionIds);

  /**
   * Number of postings on one account — the detail page's facts strip ("Buchungen").
   *
   * @param accountId the account
   * @return the posting count
   */
  long countByAccountId(UUID accountId);

  /**
   * Integrity check (REQ-BANK-020): ids of accounts whose total balance is negative — an invariant
   * the no-overdraft guard (REQ-BANK-006) should make impossible. The holder dimension is
   * deliberately allowed to be negative (ADR-0039) and is therefore not checked.
   *
   * @return the violating account ids (empty when sound)
   */
  @Query("SELECT p.account.id FROM BankPosting p GROUP BY p.account.id HAVING SUM(p.amount) < 0")
  List<UUID> findAccountIdsWithNegativeBalance();
}
