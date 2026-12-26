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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kColumnLimits.Excess;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/** Checks the rows a run creates against their columns before it adds them (REQ-P4K-003). */
final class P4kNewRows {

  /** Non-instantiable holder of static helpers. */
  private P4kNewRows() {}

  /**
   * Checks every value of a row the run is about to create, in a preview as in an APPLY. A value
   * its column does not hold is reported as unreadable and left out of the row; one the row cannot
   * do without forbids the row.
   *
   * @param kind the kind of the row
   * @param record the record the row is made of
   * @param row the unsaved row with its values
   * @param context the run
   * @return {@code false} for a row the run must not create
   */
  static boolean admit(
      @NotNull P4kKind kind,
      @NotNull P4kRecord record,
      @NotNull Object row,
      @NotNull P4kImportContext context) {
    List<Excess> excesses = P4kColumnLimits.of(row.getClass()).excesses(row);
    excesses.forEach(excess -> context.getReport().unreadable(kind, record, excess.column()));
    if (excesses.stream().anyMatch(Excess::mandatory)) {
      return false;
    }
    excesses.forEach(Excess::leaveOut);
    return true;
  }
}
