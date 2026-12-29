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

package de.greluc.krt.profit.basetool.ingest.store;

import java.time.Duration;
import java.time.Instant;
import org.jetbrains.annotations.NotNull;

/** Determines when Redis stops counting one entry against the Exchange byte budget. */
@FunctionalInterface
public interface BudgetExpiry {
  /**
   * Returns the expiry to use for this budget transaction.
   *
   * @param now transaction time
   * @return the entry's deadline
   */
  @NotNull
  Instant from(@NotNull Instant now);

  /**
   * Starts the entry's lifetime with the transaction.
   *
   * @param ttl the lifetime of the value
   * @return the relative expiry
   */
  static @NotNull BudgetExpiry after(@NotNull Duration ttl) {
    return now -> now.plus(ttl);
  }

  /**
   * Keeps a staged value's original deadline across reservation and settlement.
   *
   * @param deadline when the staged value expires
   * @return the absolute expiry
   */
  static @NotNull BudgetExpiry at(@NotNull Instant deadline) {
    return _ -> deadline;
  }
}
