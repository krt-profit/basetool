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

import de.greluc.krt.profit.basetool.backend.hangar.api.HangarMetricNames;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Counts every loaner the reconciler adds or removes, by trigger (REQ-HANGAR-036, REQ-OBS-011):
 * {@code basetool_loaner_changes_total{trigger,change}}, and apart from it what the daily repair
 * run repaired: {@code basetool_loaner_repairs_total{change}}. Both count only what committed, so a
 * trigger that rolls back never feeds the alerts {@code LoanerMassRemoval} and {@code
 * LoanerDriftRepaired}. Every label is a bounded enumeration, and every series is registered at
 * zero at start, so the first change is an increase the alerts see.
 */
@Component
class LoanerMetrics {

  private final Map<LoanerTrigger, Counter> added = new EnumMap<>(LoanerTrigger.class);
  private final Map<LoanerTrigger, Counter> removed = new EnumMap<>(LoanerTrigger.class);
  private final Counter repairsAdded;
  private final Counter repairsRemoved;

  /**
   * Registers every trigger's two series and the two repair series at zero.
   *
   * @param meterRegistry the registry
   */
  LoanerMetrics(@NotNull MeterRegistry meterRegistry) {
    for (LoanerTrigger trigger : LoanerTrigger.values()) {
      added.put(trigger, counter(meterRegistry, trigger, HangarMetricNames.LOANER_CHANGE_ADDED));
      removed.put(
          trigger, counter(meterRegistry, trigger, HangarMetricNames.LOANER_CHANGE_REMOVED));
    }
    repairsAdded = repairCounter(meterRegistry, HangarMetricNames.LOANER_CHANGE_ADDED);
    repairsRemoved = repairCounter(meterRegistry, HangarMetricNames.LOANER_CHANGE_REMOVED);
  }

  /**
   * Counts what one reconcile changed once the trigger's transaction commits; outside a
   * transaction, at once.
   *
   * @param trigger what made it reconcile
   * @param addedCount the loaners it added
   * @param removedCount the loaners it removed
   */
  void count(@NotNull LoanerTrigger trigger, int addedCount, int removedCount) {
    if (addedCount == 0 && removedCount == 0) {
      return;
    }
    CountOnCommit count =
        new CountOnCommit(
            Objects.requireNonNull(added.get(trigger)),
            addedCount,
            Objects.requireNonNull(removed.get(trigger)),
            removedCount);
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.registerSynchronization(count);
    } else {
      count.afterCommit();
    }
  }

  /**
   * Counts what the repair run repaired on one member, once the repair is committed.
   *
   * @param addedCount the loaners it added
   * @param removedCount the loaners it removed
   */
  void countRepair(int addedCount, int removedCount) {
    repairsAdded.increment(addedCount);
    repairsRemoved.increment(removedCount);
  }

  /**
   * Builds one change series.
   *
   * @param meterRegistry the registry
   * @param trigger the reconcile trigger the series counts
   * @param change the change label
   * @return the counter
   */
  private static @NotNull Counter counter(
      @NotNull MeterRegistry meterRegistry,
      @NotNull LoanerTrigger trigger,
      @NotNull String change) {
    return Counter.builder(HangarMetricNames.LOANER_CHANGES)
        .description("Loaners the reconciler added or removed, by trigger (REQ-HANGAR-036)")
        .tag(HangarMetricNames.TAG_TRIGGER, trigger.tag())
        .tag(HangarMetricNames.TAG_CHANGE, change)
        .register(meterRegistry);
  }

  /**
   * Builds one repair series.
   *
   * @param meterRegistry the registry
   * @param change the change label
   * @return the counter
   */
  private static @NotNull Counter repairCounter(
      @NotNull MeterRegistry meterRegistry, @NotNull String change) {
    return Counter.builder(HangarMetricNames.LOANER_REPAIRS)
        .description("Loaners the daily repair run added or removed (REQ-HANGAR-036)")
        .tag(HangarMetricNames.TAG_CHANGE, change)
        .register(meterRegistry);
  }

  /**
   * One reconcile's changes, counted when its transaction commits and dropped when it rolls back.
   * Compared by identity, since the transaction keeps its synchronizations in a set and two
   * reconciles of one trigger may change the same numbers.
   */
  @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
  static final class CountOnCommit implements TransactionSynchronization {

    /** The trigger's series of added loaners. */
    private final @NotNull Counter added;

    /** The loaners the reconcile added. */
    private final int addedCount;

    /** The trigger's series of removed loaners. */
    private final @NotNull Counter removed;

    /** The loaners the reconcile removed. */
    private final int removedCount;

    @Override
    public void afterCommit() {
      added.increment(addedCount);
      removed.increment(removedCount);
    }
  }
}
