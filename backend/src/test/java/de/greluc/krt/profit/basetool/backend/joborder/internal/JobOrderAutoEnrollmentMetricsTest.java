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

package de.greluc.krt.profit.basetool.backend.joborder.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderMetricNames;
import de.greluc.krt.profit.basetool.backend.joborder.api.events.JobOrderNotices.AssignmentCause;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** The automatic enrollments of REQ-ORDERS-080 count per kind, and only once committed. */
class JobOrderAutoEnrollmentMetricsTest {

  private SimpleMeterRegistry registry;
  private JobOrderAutoEnrollmentMetrics metrics;

  @BeforeEach
  void setUp() {
    registry = new SimpleMeterRegistry();
    metrics = new JobOrderAutoEnrollmentMetrics(registry);
  }

  @AfterEach
  void clearSynchronization() {
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.clearSynchronization();
    }
  }

  @Test
  void everyKindIsRegisteredAtZero() {
    assertThat(count(JobOrderMetricNames.KIND_ASSIGNEE_BANK_DEPOSIT)).isZero();
    assertThat(count(JobOrderMetricNames.KIND_ASSIGNEE_MONEY_COMMITMENT)).isZero();
    assertThat(count(JobOrderMetricNames.KIND_STAFFEL)).isZero();
    assertThat(registry.find(JobOrderMetricNames.AUTO_ENROLLMENTS).counters()).hasSize(3);
  }

  @Test
  void anEnrollmentCountsOnlyWhenItsTransactionCommits() {
    TransactionSynchronizationManager.initSynchronization();

    metrics.assigneeAdded(AssignmentCause.BANK_DEPOSIT);
    metrics.assigneeAdded(AssignmentCause.MONEY_COMMITMENT);
    metrics.staffelEnrolled();
    metrics.staffelEnrolled();

    assertThat(count(JobOrderMetricNames.KIND_STAFFEL)).isZero();
    TransactionSynchronizationManager.getSynchronizations()
        .forEach(TransactionSynchronization::afterCommit);
    assertThat(count(JobOrderMetricNames.KIND_ASSIGNEE_BANK_DEPOSIT)).isEqualTo(1.0);
    assertThat(count(JobOrderMetricNames.KIND_ASSIGNEE_MONEY_COMMITMENT)).isEqualTo(1.0);
    assertThat(count(JobOrderMetricNames.KIND_STAFFEL)).isEqualTo(2.0);
  }

  @Test
  void aRolledBackEnrollmentDoesNotCount() {
    TransactionSynchronizationManager.initSynchronization();

    metrics.staffelEnrolled();
    TransactionSynchronizationManager.getSynchronizations()
        .forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

    assertThat(count(JobOrderMetricNames.KIND_STAFFEL)).isZero();
  }

  @Test
  void anEnrollmentOutsideATransactionCountsAtOnce() {
    metrics.assigneeAdded(AssignmentCause.MONEY_COMMITMENT);

    assertThat(count(JobOrderMetricNames.KIND_ASSIGNEE_MONEY_COMMITMENT)).isEqualTo(1.0);
  }

  private double count(String kind) {
    return registry
        .get(JobOrderMetricNames.AUTO_ENROLLMENTS)
        .tag(JobOrderMetricNames.TAG_KIND, kind)
        .counter()
        .count();
  }
}
