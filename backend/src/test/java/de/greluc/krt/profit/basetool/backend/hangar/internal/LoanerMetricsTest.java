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

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.hangar.api.HangarMetricNames;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * The loaner change counter counts a trigger's changes once its transaction commits, as the repair
 * counter does (REQ-HANGAR-036, REQ-OBS-011): a trigger that rolls back counts nothing, so it never
 * feeds {@code LoanerMassRemoval}.
 */
class LoanerMetricsTest {

  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
  private final LoanerMetrics metrics = new LoanerMetrics(registry);

  @BeforeEach
  void openTransaction() {
    TransactionSynchronizationManager.initSynchronization();
  }

  @AfterEach
  void closeTransaction() {
    TransactionSynchronizationManager.clearSynchronization();
  }

  @Test
  void aTriggerThatCommitsIsCountedAtItsCommit() {
    metrics.count(LoanerTrigger.REVISION, 2, 1);

    assertThat(count(HangarMetricNames.LOANER_CHANGE_ADDED)).as("before the commit").isZero();
    complete().forEach(TransactionSynchronization::afterCommit);

    assertThat(count(HangarMetricNames.LOANER_CHANGE_ADDED)).isEqualTo(2.0);
    assertThat(count(HangarMetricNames.LOANER_CHANGE_REMOVED)).isEqualTo(1.0);
  }

  @Test
  void aTriggerThatRollsBackCountsNothing() {
    metrics.count(LoanerTrigger.REVISION, 2, 1);

    complete()
        .forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

    assertThat(count(HangarMetricNames.LOANER_CHANGE_ADDED)).isZero();
    assertThat(count(HangarMetricNames.LOANER_CHANGE_REMOVED)).isZero();
  }

  /**
   * Reads the synchronizations the transaction registered.
   *
   * @return them, in registration order
   */
  private static @NotNull List<TransactionSynchronization> complete() {
    return TransactionSynchronizationManager.getSynchronizations();
  }

  /**
   * Reads one change series of the revision trigger.
   *
   * @param change the change label
   * @return its count
   */
  private double count(@NotNull String change) {
    return registry
        .get(HangarMetricNames.LOANER_CHANGES)
        .tag(HangarMetricNames.TAG_TRIGGER, LoanerTrigger.REVISION.tag())
        .tag(HangarMetricNames.TAG_CHANGE, change)
        .counter()
        .count();
  }
}
