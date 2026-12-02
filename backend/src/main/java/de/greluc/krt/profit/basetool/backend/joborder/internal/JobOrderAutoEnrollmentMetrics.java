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

import de.greluc.krt.profit.basetool.backend.joborder.api.JobOrderMetricNames;
import de.greluc.krt.profit.basetool.backend.joborder.api.events.JobOrderNotices.AssignmentCause;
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
 * Counts the automatic enrollments of REQ-ORDERS-080 as {@code
 * basetool_job_order_auto_enrollments_total{kind}} (REQ-OBS-011). Only a committed enrollment
 * counts, and every series is registered at zero at start.
 */
@Component
class JobOrderAutoEnrollmentMetrics {

  private final Map<AssignmentCause, Counter> assignees = new EnumMap<>(AssignmentCause.class);
  private final Counter staffeln;

  /**
   * Registers the series of every assignment cause and of the Staffel enrollment at zero.
   *
   * @param registry the registry
   */
  JobOrderAutoEnrollmentMetrics(@NotNull MeterRegistry registry) {
    for (AssignmentCause cause : AssignmentCause.values()) {
      assignees.put(cause, counter(registry, kind(cause)));
    }
    staffeln = counter(registry, JobOrderMetricNames.KIND_STAFFEL);
  }

  /**
   * Counts an automatic assignee once the transaction commits.
   *
   * @param cause the money fact that assigned them
   */
  void assigneeAdded(@NotNull AssignmentCause cause) {
    countOnCommit(Objects.requireNonNull(assignees.get(cause)));
  }

  /** Counts an automatic Staffel enrollment once the transaction commits. */
  void staffelEnrolled() {
    countOnCommit(staffeln);
  }

  private static void countOnCommit(@NotNull Counter counter) {
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.registerSynchronization(new CountOnCommit(counter));
    } else {
      counter.increment();
    }
  }

  private static @NotNull String kind(@NotNull AssignmentCause cause) {
    return switch (cause) {
      case BANK_DEPOSIT -> JobOrderMetricNames.KIND_ASSIGNEE_BANK_DEPOSIT;
      case MONEY_COMMITMENT -> JobOrderMetricNames.KIND_ASSIGNEE_MONEY_COMMITMENT;
    };
  }

  private static @NotNull Counter counter(@NotNull MeterRegistry registry, @NotNull String kind) {
    return Counter.builder(JobOrderMetricNames.AUTO_ENROLLMENTS)
        .description("Automatic assignees and Staffel enrollments of job orders (REQ-ORDERS-080)")
        .tag(JobOrderMetricNames.TAG_KIND, kind)
        .register(registry);
  }

  /**
   * One enrollment, counted when its transaction commits and dropped when it rolls back; compared
   * by identity, so two enrollments of one transaction count twice.
   */
  @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
  private static final class CountOnCommit implements TransactionSynchronization {

    /** The series of the enrollment's kind. */
    private final @NotNull Counter counter;

    @Override
    public void afterCommit() {
      counter.increment();
    }
  }
}
