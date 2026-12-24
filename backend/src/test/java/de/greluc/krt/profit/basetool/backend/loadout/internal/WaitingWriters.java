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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import java.time.Duration;
import org.awaitility.Awaitility;
import org.jetbrains.annotations.NotNull;
import org.springframework.jdbc.core.JdbcTemplate;

/** Lets a transaction of a test go on only once another writer waits for one of its locks. */
final class WaitingWriters {

  /** How long a test waits for a concurrent step. */
  static final int TIMEOUT_SECONDS = 30;

  private WaitingWriters() {}

  /**
   * Waits until some other session waits for a lock of the caller's transaction.
   *
   * @param jdbc runs in the caller's transaction
   */
  static void awaitOne(@NotNull JdbcTemplate jdbc) {
    Integer self = jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class);
    Awaitility.await("another writer waits for this transaction")
        .pollInSameThread()
        .pollInterval(Duration.ofMillis(20))
        .atMost(Duration.ofSeconds(TIMEOUT_SECONDS))
        .until(() ->
            Boolean.TRUE.equals(
                jdbc.queryForObject(
                    "SELECT EXISTS (SELECT 1 FROM pg_locks WHERE NOT granted"
                        + " AND ? = ANY(pg_blocking_pids(pid)))",
                    Boolean.class,
                    self)));
  }
}
