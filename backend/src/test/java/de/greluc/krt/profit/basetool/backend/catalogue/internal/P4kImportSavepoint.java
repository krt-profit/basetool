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

import jakarta.persistence.EntityManager;
import org.jetbrains.annotations.NotNull;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * A point within the transaction of a test that several imports start from, so that the state
 * before them is built once.
 *
 * @param jdbc sets the savepoint
 * @param entityManager writes and forgets the entities
 */
record P4kImportSavepoint(@NotNull JdbcTemplate jdbc, @NotNull EntityManager entityManager) {

  private static final String NAME = "imported";

  /** Makes what is stored now the state to go back to. */
  void set() {
    entityManager.flush();
    jdbc.execute("SAVEPOINT " + NAME);
  }

  /** Goes back to the state of {@link #set}. */
  void rollBack() {
    jdbc.execute("ROLLBACK TO SAVEPOINT " + NAME);
    entityManager.clear();
  }
}
