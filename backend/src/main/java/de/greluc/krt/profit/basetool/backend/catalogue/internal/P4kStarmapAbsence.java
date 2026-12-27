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
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Which starmap objects left the game by a run's catalogue (REQ-P4K-116).
 *
 * @param complete whether the run compared every starmap object with the catalogue
 * @param marked whether the run's sweep marks the objects it does not list, so another object may
 *     take their place
 * @param unlisted the GUIDs of the known objects the catalogue does not list
 */
record P4kStarmapAbsence(
    boolean complete, boolean marked, @NotNull @Unmodifiable Set<UUID> unlisted) {

  /**
   * Copies the set.
   *
   * @param complete whether the run compared every starmap object with the catalogue
   * @param marked whether the run's sweep marks the objects it does not list
   * @param unlisted the GUIDs of the known objects the catalogue does not list
   */
  P4kStarmapAbsence {
    unlisted = Set.copyOf(unlisted);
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
    Set<UUID> unlisted = new HashSet<>(tree.objects().keySet());
    unlisted.removeAll(
        catalogue.starmapObjects().stream().map(P4kRecord::parsedGuid).collect(Collectors.toSet()));
    return new P4kStarmapAbsence(sweep.verdict().isJudged(), sweep.verdict().sweeps(), unlisted);
  }

  /**
   * Returns the objects that left the game.
   *
   * @return the GUIDs of the known objects a complete catalogue does not list, none for another one
   */
  @NotNull
  @Unmodifiable
  Set<UUID> gone() {
    return complete ? unlisted : Set.of();
  }

  /**
   * Whether the run cannot tell if an object left the game.
   *
   * @param guid the object, or {@code null}
   * @return {@code true} for an object the catalogue does not list and allows no conclusion about
   */
  boolean isUndecided(@Nullable UUID guid) {
    return !complete && guid != null && unlisted.contains(guid);
  }

  /**
   * Returns the objects no UEX location links to any more.
   *
   * @return the GUIDs of the objects this run marks as gone
   */
  @NotNull
  @Unmodifiable
  Set<UUID> unlinkable() {
    return marked ? unlisted : Set.of();
  }
}
