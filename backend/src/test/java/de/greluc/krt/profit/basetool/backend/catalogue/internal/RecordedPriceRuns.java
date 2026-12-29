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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.IntSupplier;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Removes only the UEX price attempts started by this fixture, including their findings and audit
 * summaries.
 */
final class RecordedPriceRuns implements BeforeEachCallback, AfterEachCallback {

  private final List<UUID> runIds = new ArrayList<>();
  private Instant startedAt = Instant.EPOCH;
  private SyncRunService runs;
  private SyncRunProgress progress;

  /** Returns when the test started, to the millisecond. */
  @NotNull
  Instant startedAt() {
    return startedAt;
  }

  /** Runs a price sync and records its id before any part of the task can fail. */
  @NotNull
  SyncRunService.Result run(@NotNull SyncAggregate aggregate, @NotNull IntSupplier task) {
    return runs.run(
        SyncSourceSystem.UEX,
        aggregate,
        null,
        () -> {
          recordActive();
          return task.getAsInt();
        });
  }

  /** Records the calling thread's active sync, including one started by the scheduler. */
  void recordActive() {
    runIds.add(Objects.requireNonNull(progress.active()).getRunId());
  }

  /** Obtains the attempt recorder and its thread-local progress from the shared test context. */
  @Override
  public void beforeEach(@NotNull ExtensionContext context) {
    ApplicationContext application = SpringExtension.getApplicationContext(context);
    runs = application.getBean(SyncRunService.class);
    progress = application.getBean(SyncRunProgress.class);
    startedAt = Instant.now().truncatedTo(ChronoUnit.MILLIS);
  }

  /** Deletes the recorded attempts and their associated rows in one transaction. */
  @Override
  public void afterEach(@NotNull ExtensionContext context) {
    if (runIds.isEmpty()) {
      return;
    }
    ApplicationContext application = SpringExtension.getApplicationContext(context);
    JdbcTemplate jdbc = application.getBean(JdbcTemplate.class);
    try {
      application
          .getBean(TransactionTemplate.class)
          .executeWithoutResult(_ -> {
            for (UUID id : runIds) {
              jdbc.update("DELETE FROM external_sync_report WHERE run_id = ?", id);
              jdbc.update(
                  "DELETE FROM audit_event WHERE domain = 'CATALOGUE' AND subject_id = ?", id);
              jdbc.update("DELETE FROM external_sync_run WHERE id = ?", id);
            }
          });
    } finally {
      runIds.clear();
    }
  }
}
