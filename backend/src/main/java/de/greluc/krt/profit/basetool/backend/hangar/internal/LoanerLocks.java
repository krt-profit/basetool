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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.HangarMetricNames;
import de.greluc.krt.profit.basetool.backend.hangar.api.LoanerGrantsBusyException;
import de.greluc.krt.profit.basetool.backend.platform.api.LockWaitBound;
import de.greluc.krt.profit.basetool.backend.platform.api.MetricNames;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.Collection;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.jetbrains.annotations.NotNull;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Component;

/**
 * The two advisory lock levels of the loaners (REQ-HANGAR-036, ADR-0421), taken before any ship
 * row: the global loaner-grants lock in shared mode, which a catalogue trigger holds exclusively,
 * then the per-member loaner locks. A write that can change a member's loaners takes both at its
 * start; an edit of a loaner's location, fitted mark or unit takes neither.
 *
 * <p>A write its sender waits for waits for both together at most {@link
 * LockWaitBound#MEMBER_WRITE} and is then refused with {@link LoanerGrantsBusyException}. A patch
 * change, an account merge or deletion and an administrator's bulk undo have the bound for the
 * grants lock alone. Every wait without it, the daily repair run's included, ends with the
 * transaction's own {@code lock_timeout} or the general query timeout (REQ-DATA-009). Every bounded
 * wait is timed in {@code basetool_loaner_grants_wait_seconds{outcome}}.
 *
 * <p>The member locks are taken in ascending key order. A key is the member's id hashed, so the
 * order is the same for every writer, whatever members it names, and no two writers deadlock.
 */
@Component
class LoanerLocks {

  private final ShipTypeRepository shipTypes;
  private final LoanerRowRepository rows;
  private final LockWaitBound waitBound;
  private final Timer acquired;
  private final Timer refused;

  /**
   * Wires the lock statements and registers both outcomes of the wait timer at zero.
   *
   * @param shipTypes the repository holding the loaner-grants lock
   * @param rows the repository holding the member locks
   * @param waitBound the bound of the waits
   * @param meterRegistry the registry of the wait timer
   */
  LoanerLocks(
      @NotNull ShipTypeRepository shipTypes,
      @NotNull LoanerRowRepository rows,
      @NotNull LockWaitBound waitBound,
      @NotNull MeterRegistry meterRegistry) {
    this.shipTypes = shipTypes;
    this.rows = rows;
    this.waitBound = waitBound;
    this.acquired = waitTimer(meterRegistry, HangarMetricNames.GRANTS_WAIT_ACQUIRED);
    this.refused = waitTimer(meterRegistry, HangarMetricNames.GRANTS_WAIT_REFUSED);
  }

  /**
   * Takes the shared loaner-grants lock and the member's loaner lock for a write its sender waits
   * for, and waits for both together at most {@link LockWaitBound#MEMBER_WRITE}.
   *
   * @param member the member whose ships or loaners the write changes
   * @throws LoanerGrantsBusyException when a catalogue trigger, a patch change or another write of
   *     the member held one of them past the bound; the transaction can only roll back
   */
  void forOwnWrite(@NotNull UUID member) {
    takeWithinBound(shipTypes::shareLoanerGrants, () -> rows.lockMemberLoaners(member.hashCode()));
  }

  /**
   * Takes the shared loaner-grants lock, waiting at most {@link LockWaitBound#MEMBER_WRITE}, then
   * the given members' loaner locks for the transaction, waiting for another write of the same
   * members up to the transaction's own {@code lock_timeout} or the general query timeout.
   *
   * @param members the members whose loaners the write can change
   * @throws LoanerGrantsBusyException when a catalogue trigger held the grants lock past the bound;
   *     the transaction can only roll back
   */
  void forMembers(@NotNull Collection<UUID> members) {
    takeWithinBound(shipTypes::shareLoanerGrants);
    lockMembers(members);
  }

  /**
   * Takes the locks of {@link #forMembers} for a transaction that already holds other members'
   * locks or ships. It never waits for a member's lock, since its key can lie below one the
   * transaction holds.
   *
   * @param members the members, those whose locks the transaction holds included
   * @throws LoanerGrantsBusyException when a catalogue trigger held the grants lock past the bound
   * @throws CannotAcquireLockException when another write holds the lock of one of the members; the
   *     transaction can only roll back
   */
  void forFurtherMembers(@NotNull Collection<UUID> members) {
    takeWithinBound(shipTypes::shareLoanerGrants);
    if (!keysOf(members).allMatch(rows::tryLockMemberLoaners)) {
      throw new CannotAcquireLockException("Another write holds a member's loaner lock");
    }
  }

  /**
   * Takes the shared loaner-grants lock and the given members' loaner locks for the transaction,
   * waiting for a catalogue trigger up to the general query timeout.
   *
   * @param members the members whose loaners the write can change
   */
  void forMembersWaiting(@NotNull Collection<UUID> members) {
    shipTypes.shareLoanerGrants();
    lockMembers(members);
  }

  /**
   * Takes locks within {@link LockWaitBound#MEMBER_WRITE} and times the wait by its outcome.
   *
   * @param locks the locks
   * @throws LoanerGrantsBusyException when the bound ran out
   */
  private void takeWithinBound(@NotNull Runnable... locks) {
    long start = System.nanoTime();
    try {
      waitBound.within(LockWaitBound.MEMBER_WRITE, locks);
    } catch (PessimisticLockingFailureException e) {
      refused.record(System.nanoTime() - start, TimeUnit.NANOSECONDS);
      throw new LoanerGrantsBusyException(e);
    }
    acquired.record(System.nanoTime() - start, TimeUnit.NANOSECONDS);
  }

  /**
   * Takes the members' loaner locks in ascending key order.
   *
   * @param members the members
   */
  private void lockMembers(@NotNull Collection<UUID> members) {
    keysOf(members).forEach(rows::lockMemberLoaners);
  }

  /**
   * Turns members into the keys of their loaner locks.
   *
   * @param members the members
   * @return the distinct keys in ascending order
   */
  private static @NotNull IntStream keysOf(@NotNull Collection<UUID> members) {
    return members.stream().mapToInt(UUID::hashCode).distinct().sorted();
  }

  /**
   * Builds one outcome series of the wait timer.
   *
   * @param meterRegistry the registry
   * @param outcome the outcome label
   * @return the timer
   */
  private static @NotNull Timer waitTimer(
      @NotNull MeterRegistry meterRegistry, @NotNull String outcome) {
    return Timer.builder(HangarMetricNames.LOANER_GRANTS_WAIT)
        .description("Bounded waits of hangar writes for the loaner locks (REQ-HANGAR-036)")
        .tag(MetricNames.TAG_OUTCOME, outcome)
        .register(meterRegistry);
  }
}
