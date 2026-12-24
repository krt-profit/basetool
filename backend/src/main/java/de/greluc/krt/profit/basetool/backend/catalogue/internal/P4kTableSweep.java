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
import org.jetbrains.annotations.Nullable;

/**
 * Decides whether a run removes the rows of a kind's table the catalogue no longer supports, and
 * reports the decision, a preview's like an APPLY's (REQ-P4K-012): never while the catalogue does
 * not state the table completely, and more than the mass guard allows only on the admin's override.
 * A run that keeps the rows of the owners the catalogue does not list reports the table as skipped
 * as well, so a hold of the guard stands.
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
   * Tells why the rows of an owner the catalogue does not list stay.
   *
   * @param owners the catalogue field that lists the owners
   * @param listsAny whether the catalogue lists an owner at all
   * @return the reason, or {@code null} when an unlisted owner is gone
   */
  @Nullable
  P4kSweepOutcome keepsUnlisted(@NotNull String owners, boolean listsAny) {
    if (!listsAny || head.isEmpty(owners)) {
      return P4kSweepOutcome.SKIPPED_EMPTY;
    }
    return head.isComplete(owners) ? null : P4kSweepOutcome.SKIPPED_PARTIAL;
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
    P4kSweepOutcome reason = keepsUnlisted(completeness, true);
    if (reason != null) {
      return keeps(table, reason, known);
    }
    return removesListed(table, null, known, toRemove);
  }

  /**
   * Decides on a table whose rows the catalogue states for each owner it lists.
   *
   * @param table the table's name in the report
   * @param unlistedKept why the rows of the unlisted owners stay, from {@link #keepsUnlisted}
   * @param known the table's rows
   * @param toRemove the rows the catalogue no longer supports
   * @return {@code true} when the run removes them
   */
  boolean removesListed(
      @NotNull String table, @Nullable P4kSweepOutcome unlistedKept, int known, int toRemove) {
    P4kMassGuard.Base base = context.getMassGuard().base(kind, table, known);
    if (base.isExceededBy(toRemove) && !context.isOverrideMassGuard()) {
      context
          .getReport()
          .sweepTable(kind, table, P4kSweepOutcome.SKIPPED_MASS_GUARD, base, toRemove);
      return false;
    }
    if (unlistedKept == null || toRemove > 0) {
      context.getReport().sweepTable(kind, table, P4kSweepOutcome.SWEPT, base, toRemove);
    }
    if (unlistedKept != null) {
      keeps(table, unlistedKept, known);
    }
    return true;
  }

  /**
   * Reports that rows of a table stay whatever the mass guard allows.
   *
   * @param table the table's name in the report
   * @param reason why they stay
   * @param known the table's rows
   * @return {@code false}, as the run removes nothing
   */
  boolean keeps(@NotNull String table, @NotNull P4kSweepOutcome reason, int known) {
    context.getReport().sweepTable(kind, table, reason, P4kMassGuard.Base.of(known), 0);
    return false;
  }
}
