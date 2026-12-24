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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStarmapObjectDto;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Which starmap objects left the game by a run's catalogue, and which it cannot place in the
 * starmap tree (REQ-P4K-116).
 *
 * @param complete whether the run compared every starmap object with the catalogue
 * @param marked whether the run's sweep marks the objects it does not list, so another object may
 *     take their place
 * @param gone the GUIDs of the known objects a complete catalogue does not list; empty for a
 *     partial one
 * @param unplaceable the GUIDs of the objects without a type, parent or position because the
 *     catalogue states one it cannot give, so no other object of their name is certain to be the
 *     only one
 */
record P4kStarmapAbsence(
    boolean complete,
    boolean marked,
    @NotNull @Unmodifiable Set<UUID> gone,
    @NotNull @Unmodifiable Set<UUID> unplaceable) {

  /**
   * Copies the sets.
   *
   * @param complete whether the run compared every starmap object with the catalogue
   * @param marked whether the run's sweep marks the objects it does not list
   * @param gone the GUIDs of the known objects a complete catalogue does not list
   * @param unplaceable the GUIDs of the objects the catalogue cannot place
   */
  P4kStarmapAbsence {
    gone = Set.copyOf(gone);
    unplaceable = Set.copyOf(unplaceable);
  }

  /**
   * Compares a catalogue with the known objects.
   *
   * @param catalogue the catalogue
   * @param tree the starmap tree after the run's reconciliation
   * @param sweep what the run's sweep does with the starmap objects
   * @return the comparison
   */
  @NotNull
  static P4kStarmapAbsence of(
      @NotNull P4kCatalogue catalogue, @NotNull P4kStarmapTree tree, @NotNull P4kSweepPlan sweep) {
    if (!sweep.isJudged()) {
      return new P4kStarmapAbsence(false, false, Set.of(), Set.of());
    }
    Set<UUID> gone = new HashSet<>(tree.objects().keySet());
    gone.removeAll(
        catalogue.starmapObjects().stream().map(P4kRecord::parsedGuid).collect(Collectors.toSet()));
    Set<UUID> unplaceable =
        catalogue.starmapObjects().stream()
            .filter(record -> isUnplaceable(record, tree))
            .map(P4kRecord::parsedGuid)
            .collect(Collectors.toSet());
    return new P4kStarmapAbsence(true, sweep.marks(), gone, unplaceable);
  }

  /**
   * Whether an object holds no type, parent or position although the catalogue states one.
   *
   * @param record the object's catalogue record
   * @param tree the starmap tree after the run's reconciliation
   * @return {@code true} when the catalogue cannot give a value the object lacks
   */
  private static boolean isUnplaceable(
      @NotNull P4kStarmapObjectDto record, @NotNull P4kStarmapTree tree) {
    StarmapObject object = tree.object(record.parsedGuid());
    return object != null
        && ((object.getType() == null && record.type().keepsStored())
            || (!object.hasPosition() && record.position().keepsStored())
            || (!tree.parents().containsKey(object.getP4kUuid())
                && record.parentGuid().keepsStored()));
  }

  /**
   * Returns the objects no UEX location links to any more.
   *
   * @return the GUIDs of the objects this run marks as gone
   */
  @NotNull
  @Unmodifiable
  Set<UUID> unlinkable() {
    return marked ? gone : Set.of();
  }
}
