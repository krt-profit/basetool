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

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.jetbrains.annotations.NotNull;

/**
 * Records every statement Hibernate prepares, so a test can read the one a query sent. A test turns
 * it on with {@link #PROPERTY}.
 */
public final class RecordingInspector implements StatementInspector {

  /** The property that puts the inspector into a test's context. */
  public static final String PROPERTY =
      "spring.jpa.properties.hibernate.session_factory.statement_inspector="
          + "de.greluc.krt.profit.basetool.backend.support.RecordingInspector";

  private static final List<String> STATEMENTS = new CopyOnWriteArrayList<>();

  /**
   * Runs work and returns the statements Hibernate prepared for it.
   *
   * @param work the work
   * @return the statements in their order, with parameters as {@code ?}
   */
  public static @NotNull List<String> during(@NotNull Runnable work) {
    STATEMENTS.clear();
    work.run();
    return List.copyOf(STATEMENTS);
  }

  /**
   * Records a statement and passes it on unchanged.
   *
   * @param sql the statement
   * @return the same statement
   */
  @Override
  public String inspect(String sql) {
    STATEMENTS.add(sql);
    return sql;
  }
}
