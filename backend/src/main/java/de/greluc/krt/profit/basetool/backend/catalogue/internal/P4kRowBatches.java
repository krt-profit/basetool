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
import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * Persists the many new rows of a P4K link table in flushes of a bounded size, so the run's
 * persistence context does not grow with them.
 */
final class P4kRowBatches {

  /** The most new rows one flush writes before they leave the persistence context. */
  private static final int WRITE_BATCH = 500;

  private P4kRowBatches() {}

  /**
   * Persists new rows in flushes of at most {@value #WRITE_BATCH}, each detached afterwards.
   *
   * @param entityManager the run's entity manager
   * @param rows the new entities
   */
  static void persist(@NotNull EntityManager entityManager, @NotNull List<?> rows) {
    for (int from = 0; from < rows.size(); from += WRITE_BATCH) {
      List<?> batch = rows.subList(from, Math.min(rows.size(), from + WRITE_BATCH));
      batch.forEach(entityManager::persist);
      entityManager.flush();
      batch.forEach(entityManager::detach);
    }
  }
}
