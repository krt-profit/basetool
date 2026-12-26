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

package de.greluc.krt.profit.basetool.backend.support;

import static org.awaitility.Awaitility.await;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.sql.DataSource;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

/** Lets several calls wait for the same locked rows, so that they overlap for certain. */
public final class HeldRows {

  private final DataSource source;
  private final JdbcTemplate jdbc;

  /**
   * Uses the application's database.
   *
   * @param context the application under test
   */
  public HeldRows(@NotNull ApplicationContext context) {
    source = context.getBean(DataSource.class);
    jdbc = new JdbcTemplate(source);
  }

  /**
   * Runs a statement in a transaction, starts each call once those before it wait, and commits once
   * all of them wait.
   *
   * @param calls the calls, each on a thread of its own
   * @param statement what takes the locks
   * @param argument its only argument
   * @param <T> what a call answers
   * @return the answers in the order of the calls
   */
  @NotNull
  public <T> List<T> holding(
      @NotNull List<Callable<T>> calls, @NotNull String statement, @NotNull Object argument) {
    try (ExecutorService threads = Executors.newFixedThreadPool(calls.size());
        Connection holder = source.getConnection()) {
      holder.setAutoCommit(false);
      int before = waiting();
      List<Future<T>> running = new ArrayList<>();
      try (PreparedStatement lock = holder.prepareStatement(statement)) {
        lock.setObject(1, argument);
        lock.execute();
        for (Callable<T> call : calls) {
          running.add(threads.submit(call));
          await().until(() -> waiting() >= before + running.size());
        }
      } finally {
        holder.commit();
        holder.setAutoCommit(true);
      }
      List<T> answers = new ArrayList<>();
      for (Future<T> call : running) {
        answers.add(call.get());
      }
      return answers;
    } catch (SQLException | ExecutionException | InterruptedException e) {
      throw new AssertionError("A call that waited for held rows failed", e);
    }
  }

  private int waiting() {
    Integer count =
        jdbc.queryForObject(
            "SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock'"
                + " AND datname = current_database()",
            Integer.class);
    return count == null ? 0 : count;
  }
}
