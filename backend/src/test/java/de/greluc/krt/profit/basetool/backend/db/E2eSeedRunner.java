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

package de.greluc.krt.profit.basetool.backend.db;

import de.greluc.krt.profit.basetool.testsupport.e2e.E2eSeedScript;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;

/**
 * Applies an E2E SQL seed to a database the way the stack's seeder does (REQ-OPS-067): on one
 * connection of the database superuser, in autocommit, one statement of {@link
 * E2eSeedScript#statements} after another.
 */
final class E2eSeedRunner {

  /** A statement that writes rows it selects or targets: an {@code INSERT} or an {@code UPDATE}. */
  private static final Pattern WRITE =
      Pattern.compile("^(INSERT|UPDATE)\\b", Pattern.CASE_INSENSITIVE);

  private static final String NO_ROW =
      ", changed no row on a fresh stack: a row it reads or updates is missing from what the E2E"
          + " stack seeds before it (the accounts and scripts of E2eStackSeed, then the script it"
          + " follows), or every row it inserts is already there.";

  private E2eSeedRunner() {}

  /**
   * Applies a seed to a database that does not hold it yet.
   *
   * <p>Beyond what the stack checks, an {@code INSERT} or {@code UPDATE} that changes no row fails:
   * on a fresh stack such a statement misses a row it reads, or finds every row it writes already
   * there, and the test class that relies on it would fail later and less clearly.
   *
   * @param superuser an autocommit connection of the database superuser
   * @param name the seed's file name, named in a failure
   * @param script the seed's text
   * @throws AssertionError naming the seed, the statement and its position when a statement fails
   *     or a write changes no row
   * @throws SQLException when the connection cannot create a statement
   */
  static void applyFirst(
      @NotNull Connection superuser, @NotNull String name, @NotNull String script)
      throws SQLException {
    apply(superuser, name, script, true);
  }

  /**
   * Applies a seed again, as every further test class that needs it does on the same stack; a
   * statement may change no row.
   *
   * @param superuser an autocommit connection of the database superuser
   * @param name the seed's file name, named in a failure
   * @param script the seed's text
   * @throws AssertionError naming the seed, the statement and its position when a statement fails
   * @throws SQLException when the connection cannot create a statement
   */
  static void applyAgain(
      @NotNull Connection superuser, @NotNull String name, @NotNull String script)
      throws SQLException {
    apply(superuser, name, script, false);
  }

  private static void apply(
      Connection superuser, String name, String script, boolean everyWriteChangesARow)
      throws SQLException {
    List<String> statements = E2eSeedScript.statements(script);
    try (Statement statement = superuser.createStatement()) {
      for (int index = 0; index < statements.size(); index++) {
        String sql = statements.get(index);
        String position = name + ", statement " + (index + 1) + " of " + statements.size();
        boolean returnedRows;
        try {
          returnedRows = statement.execute(sql);
        } catch (SQLException failure) {
          throw new AssertionError(
              position + ", fails on the migrated schema: " + failure.getMessage() + "\n" + sql,
              failure);
        }
        if (everyWriteChangesARow
            && !returnedRows
            && WRITE.matcher(sql).find()
            && statement.getUpdateCount() == 0) {
          throw new AssertionError(position + NO_ROW + "\n" + sql);
        }
      }
    }
  }
}
