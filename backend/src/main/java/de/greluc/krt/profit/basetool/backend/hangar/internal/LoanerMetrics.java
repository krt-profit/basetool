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

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Counts every loaner the reconciler adds or removes, by trigger (REQ-HANGAR-036, REQ-OBS-011):
 * {@code basetool_loaner_changes_total{trigger,change}}, and apart from it what the daily repair
 * run repaired: {@code basetool_loaner_repairs_total{change}}. Every label is a bounded
 * enumeration, and every series is registered at zero at start, so the first change is an increase
 * the alerts {@code LoanerMassRemoval} and {@code LoanerDriftRepaired} see.
 */
@Component
class LoanerMetrics {

  /** Counter {@code basetool_loaner_changes_total{trigger,change}}. */
  static final String LOANER_CHANGES = "basetool.loaner.changes";

  /** Counter {@code basetool_loaner_repairs_total{change}}. */
  static final String LOANER_REPAIRS = "basetool.loaner.repairs";

  /** Tag key: the {@link LoanerTrigger} in lower case. */
  static final String TAG_TRIGGER = "trigger";

  /** Tag key: {@code added} or {@code removed}. */
  static final String TAG_CHANGE = "change";

  /** The change label of a loaner the member newly holds. */
  static final String ADDED = "added";

  /** The change label of a loaner the member stopped holding. */
  static final String REMOVED = "removed";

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
      added.put(trigger, counter(meterRegistry, trigger, ADDED));
      removed.put(trigger, counter(meterRegistry, trigger, REMOVED));
    }
    repairsAdded = repairCounter(meterRegistry, ADDED);
    repairsRemoved = repairCounter(meterRegistry, REMOVED);
  }

  /**
   * Counts what one reconcile changed.
   *
   * @param trigger what made it reconcile
   * @param addedCount the loaners it added
   * @param removedCount the loaners it removed
   */
  void count(@NotNull LoanerTrigger trigger, int addedCount, int removedCount) {
    Objects.requireNonNull(added.get(trigger)).increment(addedCount);
    Objects.requireNonNull(removed.get(trigger)).increment(removedCount);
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
   * @param trigger the trigger
   * @param change {@code added} or {@code removed}
   * @return the counter
   */
  private static @NotNull Counter counter(
      @NotNull MeterRegistry meterRegistry,
      @NotNull LoanerTrigger trigger,
      @NotNull String change) {
    return Counter.builder(LOANER_CHANGES)
        .description("Loaners the reconciler added or removed, by trigger (REQ-HANGAR-036)")
        .tag(TAG_TRIGGER, trigger.tag())
        .tag(TAG_CHANGE, change)
        .register(meterRegistry);
  }

  /**
   * Builds one repair series.
   *
   * @param meterRegistry the registry
   * @param change {@code added} or {@code removed}
   * @return the counter
   */
  private static @NotNull Counter repairCounter(
      @NotNull MeterRegistry meterRegistry, @NotNull String change) {
    return Counter.builder(LOANER_REPAIRS)
        .description("Loaners the daily repair run added or removed (REQ-HANGAR-036)")
        .tag(TAG_CHANGE, change)
        .register(meterRegistry);
  }
}
