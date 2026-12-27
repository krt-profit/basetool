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
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * Removes the price runs a test recorded, whose game version would count as the live one in every
 * later test of the database.
 */
final class RecordedPriceRuns implements BeforeEachCallback, AfterEachCallback {

  private Instant startedAt = Instant.EPOCH;

  /** Returns when the test started, to the millisecond. */
  @NotNull
  Instant startedAt() {
    return startedAt;
  }

  @Override
  public void beforeEach(@NotNull ExtensionContext context) {
    startedAt = Instant.now().truncatedTo(ChronoUnit.MILLIS);
  }

  @Override
  public void afterEach(@NotNull ExtensionContext context) {
    JdbcTemplate jdbc = SpringExtension.getApplicationContext(context).getBean(JdbcTemplate.class);
    List<UUID> recorded =
        jdbc.queryForList(
            "SELECT id FROM external_sync_run"
                + " WHERE aggregate = 'COMMODITY_PRICE' AND started_at >= ?::timestamptz",
            UUID.class,
            startedAt.toString());
    for (UUID run : recorded) {
      jdbc.update("DELETE FROM audit_event WHERE subject_id = ?", run);
      jdbc.update("DELETE FROM external_sync_run WHERE id = ?", run);
    }
  }
}
