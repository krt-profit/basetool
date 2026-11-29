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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What one revision's rows add and drop against another's (REQ-HANGAR-023, REQ-HANGAR-031): a row
 * counts by its ship text, its loaner texts and its mark, duplicates included, so a row whose texts
 * or mark changed is one dropped and one added row.
 *
 * @param added the rows only the later revision holds, in its order
 * @param dropped the rows only the earlier revision holds, in its order
 */
public record LoanerRowDiff(
    @NotNull @Unmodifiable List<LoanerMatrixRowText> added,
    @NotNull @Unmodifiable List<LoanerMatrixRowText> dropped) {

  /**
   * Copies the lists so the diff stays immutable.
   *
   * @param added the rows only the later revision holds
   * @param dropped the rows only the earlier revision holds
   */
  public LoanerRowDiff {
    added = List.copyOf(added);
    dropped = List.copyOf(dropped);
  }

  /**
   * Compares two revisions' rows.
   *
   * @param before the earlier revision's rows, empty when there is none
   * @param after the later revision's rows
   * @return the rows the later one adds and drops
   */
  static @NotNull LoanerRowDiff of(
      @NotNull List<LoanerMatrixRowText> before, @NotNull List<LoanerMatrixRowText> after) {
    return new LoanerRowDiff(without(after, before), without(before, after));
  }

  /**
   * Lists the rows of {@code rows} that {@code other} does not hold, counting duplicates.
   *
   * @param rows the rows to keep in their order
   * @param other the rows to take away
   * @return the rows only {@code rows} holds
   */
  private static @NotNull List<LoanerMatrixRowText> without(
      @NotNull List<LoanerMatrixRowText> rows, @NotNull List<LoanerMatrixRowText> other) {
    Map<LoanerMatrixRowText, Integer> remaining = new HashMap<>();
    other.forEach(row -> remaining.merge(row, 1, Integer::sum));
    List<LoanerMatrixRowText> only = new ArrayList<>();
    for (LoanerMatrixRowText row : rows) {
      Integer left = remaining.get(row);
      if (left == null) {
        only.add(row);
      } else if (left == 1) {
        remaining.remove(row);
      } else {
        remaining.put(row, left - 1);
      }
    }
    return only;
  }
}
