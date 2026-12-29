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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionPath.At;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionPath.Segment;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;

/** Tracks which applied steps still contribute to one corrected record (REQ-P4K-108). */
final class P4kEffectiveCorrections {
  private final Map<List<Segment>, P4kPlannedCorrection> byAddress = new HashMap<>();
  private final List<List<Segment>> removals = new ArrayList<>();

  /**
   * Records a successful write and retires earlier writes it supersedes.
   *
   * @param step the applied step
   * @param change the write with its original and current positions
   */
  void record(@NotNull P4kPlannedCorrection step, P4kPlannedCorrection.@NotNull Change change) {
    List<Segment> address = change.observation().address().segments();
    if (step.removal()) {
      removals.add(change.address());
    }
    if (step.removal()
        || change.observation().raw() instanceof Record
        || step.value() instanceof Record) {
      byAddress
          .keySet()
          .removeIf(previous ->
              previous.size() > address.size()
                  && previous.subList(0, address.size()).equals(address));
    }
    byAddress.put(address, step);
  }

  /**
   * Tells whether a step still determines the target after all subsequent writes.
   *
   * @param step the applied step
   * @return whether the step is still effective
   */
  boolean contains(@NotNull P4kPlannedCorrection step) {
    return byAddress.containsValue(step);
  }

  /**
   * Undoes each list shift in reverse order, including shifts of an enclosing entry.
   *
   * @param reached the positional path just before this step
   * @return the path in the record before the removals
   */
  @NotNull
  List<Segment> originalAddress(@NotNull List<Segment> reached) {
    if (removals.isEmpty()) {
      return reached;
    }
    List<Segment> original = new ArrayList<>(reached);
    for (List<Segment> removed : removals.reversed()) {
      shift(original, removed, true);
    }
    return List.copyOf(original);
  }

  /**
   * Locates the surviving field after all list removals.
   *
   * @param original its positional path in the raw export
   * @param indexed whether the last selector belongs to a separate list index
   * @return the path in the stored record, excluding the separate index
   */
  @NotNull
  P4kCorrectionPath placementPath(@NotNull P4kCorrectionPath original, boolean indexed) {
    List<Segment> path = new ArrayList<>(original.segments());
    if (indexed) {
      path.set(path.size() - 1, new Segment(path.getLast().component(), null));
    }
    for (List<Segment> removed : removals) {
      shift(path, removed, false);
    }
    return new P4kCorrectionPath(path);
  }

  private static void shift(
      @NotNull List<Segment> path, @NotNull List<Segment> removed, boolean undo) {
    int depth = removed.size() - 1;
    if (path.size() <= depth || !path.subList(0, depth).equals(removed.subList(0, depth))) {
      return;
    }
    Segment entry = path.get(depth);
    Segment deleted = removed.getLast();
    if (entry.component().equals(deleted.component())
        && entry.selector() instanceof At current
        && deleted.selector() instanceof At prior
        && (undo ? current.index() >= prior.index() : current.index() > prior.index())) {
      int position = undo ? current.index() + 1 : current.index() - 1;
      path.set(depth, new Segment(entry.component(), new At(position)));
    }
  }
}
