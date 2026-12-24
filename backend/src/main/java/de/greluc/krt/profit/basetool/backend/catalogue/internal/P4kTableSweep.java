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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import org.jetbrains.annotations.NotNull;

/**
 * Decides whether a run removes the rows of a kind's table the catalogue no longer supports, and
 * reports the decision, a preview's like an APPLY's (REQ-P4K-012): never while the catalogue does
 * not state the table completely, and more than the mass guard allows only on the admin's override.
 */
final class P4kTableSweep {

  /** The kind the tables belong to. */
  private final P4kKind kind;

  /** The run. */
  private final P4kImportContext context;

  /** The catalogue's head, for its completeness. */
  private final P4kCatalogueHead head;

  /**
   * Binds the decisions to a run.
   *
   * @param kind the kind the tables belong to
   * @param head the catalogue's head
   * @param context the run
   */
  P4kTableSweep(
      @NotNull P4kKind kind, @NotNull P4kCatalogueHead head, @NotNull P4kImportContext context) {
    this.kind = kind;
    this.head = head;
    this.context = context;
  }

  /**
   * Decides on a table a completeness key covers.
   *
   * @param table the table's name in the report
   * @param completeness the catalogue field whose completeness makes a missing value a fact
   * @param known the table's rows
   * @param toRemove the rows the catalogue no longer supports
   * @return {@code true} when the run removes them
   */
  boolean removes(@NotNull String table, @NotNull String completeness, int known, int toRemove) {
    if (!head.isComplete(completeness)) {
      return keeps(
          table,
          head.isEmpty(completeness)
              ? P4kSweepOutcome.SKIPPED_EMPTY
              : P4kSweepOutcome.SKIPPED_PARTIAL,
          known);
    }
    return removes(table, known, toRemove);
  }

  /**
   * Decides on a table the catalogue states completely.
   *
   * @param table the table's name in the report
   * @param known the table's rows
   * @param toRemove the rows the catalogue no longer supports
   * @return {@code true} when the run removes them
   */
  boolean removes(@NotNull String table, int known, int toRemove) {
    P4kMassGuard.Base base = context.getMassGuard().base(kind, table, known);
    boolean held = base.isExceededBy(toRemove) && !context.isOverrideMassGuard();
    context
        .getReport()
        .sweepTable(
            kind,
            table,
            held ? P4kSweepOutcome.SKIPPED_MASS_GUARD : P4kSweepOutcome.SWEPT,
            base,
            toRemove);
    return !held;
  }

  /**
   * Reports a table whose rows all stay.
   *
   * @param table the table's name in the report
   * @param reason why the run removes none
   * @param known the table's rows
   * @return {@code false}, as the run removes nothing
   */
  boolean keeps(@NotNull String table, @NotNull P4kSweepOutcome reason, int known) {
    context.getReport().sweepTable(kind, table, reason, P4kMassGuard.Base.of(known), 0);
    return false;
  }
}
