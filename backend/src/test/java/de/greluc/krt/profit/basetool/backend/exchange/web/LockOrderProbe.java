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

package de.greluc.krt.profit.basetool.backend.exchange.web;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.awaitility.Awaitility.await;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Holds a row against work on another thread, to tell in which order that work locks two rows. The
 * two ids sort one way in PostgreSQL and the other way in {@link UUID#compareTo}, which compares
 * signed.
 */
final class LockOrderProbe {

  /** Locks a ship. */
  static final String SHIP = "SELECT id FROM ship WHERE id = ? FOR UPDATE";

  /** Locks a refinery order. */
  static final String REFINERY_ORDER = "SELECT id FROM refinery_order WHERE id = ? FOR UPDATE";

  /** Locks a row of the Lager. */
  static final String STOCK_ROW = "SELECT id FROM inventory_item WHERE id = ? FOR UPDATE";

  /** Locks the active mark of a ship. */
  static final String MARK = "SELECT ship_id FROM ship_active_loadout WHERE ship_id = ? FOR UPDATE";

  /** Locks an item as a merge does. */
  static final String ITEM = "SELECT id FROM game_item WHERE id = ? FOR UPDATE";

  private static final Duration LOCK_WAIT = Duration.ofSeconds(30);

  private final DataSource dataSource;
  private final JdbcTemplate jdbc;

  /** The id PostgreSQL sorts first. */
  final UUID low = new UUID(0L, ThreadLocalRandom.current().nextLong());

  /** The id PostgreSQL sorts last. */
  final UUID high = new UUID(-1L, ThreadLocalRandom.current().nextLong());

  /**
   * Builds a probe with two new ids.
   *
   * @param context the test's application context
   */
  LockOrderProbe(@NotNull ApplicationContext context) {
    dataSource = context.getBean(DataSource.class);
    jdbc = context.getBean(JdbcTemplate.class);
  }

  /**
   * Tells whether the work locks the lower of two rows of a table first.
   *
   * @param sql locks a row by its id
   * @param work the work, which locks both rows
   * @param <T> what it answers with
   * @return its answer once the lower row is free
   * @throws Exception when the work fails or does not end in time
   */
  <T> T lowerFirst(@NotNull String sql, @NotNull Callable<T> work) throws Exception {
    return inOrder(sql, low, sql, high, work);
  }

  /**
   * Holds the row the work locks first until the work waits for it, and fails when the work holds
   * the other one by then.
   *
   * @param firstSql locks the first row by its id
   * @param first the first row
   * @param secondSql locks the second row by its id
   * @param second the second row
   * @param work the work, which locks both rows
   * @param <T> what it answers with
   * @return its answer once the first row is free
   * @throws Exception when the work fails or does not end in time
   */
  <T> T inOrder(
      @NotNull String firstSql,
      @NotNull UUID first,
      @NotNull String secondSql,
      @NotNull UUID second,
      @NotNull Callable<T> work)
      throws Exception {
    return holding(
        firstSql,
        first,
        work,
        (blocker, _) -> {
          await("the work waits for the first row")
              .pollInterval(Duration.ofMillis(20))
              .atMost(LOCK_WAIT)
              .until(() -> waitsFor(pid(blocker)));
          assertThatCode(() -> lock(blocker, second, secondSql + " NOWAIT"))
              .doesNotThrowAnyException();
        });
  }

  /**
   * Holds a row while the work runs, and fails when the work waits for it.
   *
   * @param sql locks a row by its id
   * @param id the row
   * @param work the work, which leaves the row alone
   * @param <T> what it answers with
   * @return its answer
   * @throws Exception when the work fails or does not end in time
   */
  <T> T untouched(@NotNull String sql, @NotNull UUID id, @NotNull Callable<T> work)
      throws Exception {
    return holding(
        sql, id, work, (_, running) -> running.get(LOCK_WAIT.toSeconds(), TimeUnit.SECONDS));
  }

  /**
   * Tells whether nobody holds a row at the moment.
   *
   * @param sql locks a row by its id
   * @param id the row
   * @return whether it could be locked at once
   * @throws SQLException when the database cannot be asked
   */
  boolean isFree(@NotNull String sql, @NotNull UUID id) throws SQLException {
    try (Connection asker = dataSource.getConnection()) {
      asker.setAutoCommit(false);
      try (PreparedStatement lock = asker.prepareStatement(sql + " SKIP LOCKED")) {
        lock.setObject(1, id);
        try (var row = lock.executeQuery()) {
          return row.next();
        }
      } finally {
        asker.rollback();
        asker.setAutoCommit(true);
      }
    }
  }

  private <T> T holding(
      @NotNull String sql, @NotNull UUID id, @NotNull Callable<T> work, @NotNull Check check)
      throws Exception {
    try (ExecutorService pool = Executors.newSingleThreadExecutor();
        Connection blocker = dataSource.getConnection()) {
      blocker.setAutoCommit(false);
      lock(blocker, id, sql);
      Future<T> running = pool.submit(work);
      try {
        check.run(blocker, running);
      } finally {
        blocker.rollback();
        blocker.setAutoCommit(true);
      }
      return running.get(LOCK_WAIT.toSeconds(), TimeUnit.SECONDS);
    }
  }

  private static void lock(@NotNull Connection holder, @NotNull UUID id, @NotNull String sql)
      throws SQLException {
    try (PreparedStatement lock = holder.prepareStatement(sql)) {
      lock.setObject(1, id);
      lock.executeQuery().close();
    }
  }

  private static int pid(@NotNull Connection holder) throws SQLException {
    try (PreparedStatement query = holder.prepareStatement("SELECT pg_backend_pid()");
        var row = query.executeQuery()) {
      row.next();
      return row.getInt(1);
    }
  }

  private boolean waitsFor(int pid) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM pg_stat_activity WHERE ? = ANY (pg_blocking_pids(pid)))",
            Boolean.class,
            pid));
  }

  /** What is checked while the row is held. */
  @FunctionalInterface
  private interface Check {

    /**
     * Checks the running work.
     *
     * @param blocker holds the row
     * @param running the work
     * @throws Exception when the check fails
     */
    void run(@NotNull Connection blocker, @NotNull Future<?> running) throws Exception;
  }
}
