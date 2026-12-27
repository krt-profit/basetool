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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import java.util.HashSet;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The numbers the records of one dataset are joined by. One that several records state names none
 * of them (REQ-P4K-003).
 *
 * @param <T> what a number is read as
 */
final class P4kReducedRecordNumbers<T> {

  private final Set<T> stated = new HashSet<>();
  private final Set<T> repeated = new HashSet<>();

  /**
   * Takes the number of one record.
   *
   * @param number the number, or {@code null} for one that cannot be read
   */
  void accept(@Nullable T number) {
    if (number != null && !stated.add(number)) {
      repeated.add(number);
    }
  }

  /**
   * Whether several records state a number.
   *
   * @param number the number
   * @return {@code true} when it names no record; only final once every record is taken
   */
  boolean isRepeated(@NotNull T number) {
    return repeated.contains(number);
  }
}
