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
 * as well. The hold of an earlier run ends only with a run that judged every row of the table.
 */
final class P4kTableSweep {

  /** The kind the tables belong to. */
  private final P4kKind kind;

  /**
   * What a run found out about the stored rows of a table.
   *
   * @param known their number
   * @param gone the rows the catalogue no longer supports
   * @param unjudged the rows that stay because the catalogue does not tell about them: their owner
   *     is not listed, or their list or value cannot be read
   */
  record Rows(int known, int gone, int unjudged) {}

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
   * @param rows the table's rows
   * @return {@code true} when the run removes those the catalogue no longer supports
   */
  boolean removes(@NotNull String table, @NotNull String completeness, @NotNull Rows rows) {
    P4kSweepOutcome reason = keepsUnlisted(completeness, true);
    if (reason != null) {
      return keeps(table, reason, rows.known());
    }
    return removesListed(table, null, rows);
  }

  /**
   * Decides on a table whose rows the catalogue states for each owner it lists.
   *
   * @param table the table's name in the report
   * @param unlistedKept why the rows of the unlisted owners stay, from {@link #keepsUnlisted}
   * @param rows the table's rows
   * @return {@code true} when the run removes those the catalogue no longer supports
   */
  boolean removesListed(
      @NotNull String table, @Nullable P4kSweepOutcome unlistedKept, @NotNull Rows rows) {
    P4kMassGuard guard = context.getMassGuard();
    P4kMassGuard.Base base = guard.base(kind, table, rows.known());
    if (base.isExceededBy(rows.gone()) && !guard.releases(kind, table, rows.gone())) {
      guard.settle(kind, table);
      context
          .getReport()
          .sweepTable(kind, table, P4kSweepOutcome.SKIPPED_MASS_GUARD, base, rows.gone());
      return false;
    }
    if (unlistedKept == null || rows.gone() > 0) {
      context.getReport().sweepTable(kind, table, P4kSweepOutcome.SWEPT, base, rows.gone());
    }
    if (unlistedKept != null) {
      keeps(table, unlistedKept, rows.known());
    } else if (rows.unjudged() == 0) {
      guard.settle(kind, table);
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
