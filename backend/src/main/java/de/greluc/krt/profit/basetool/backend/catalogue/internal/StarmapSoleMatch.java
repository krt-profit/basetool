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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kStarmapTree.Reach;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.StarmapMatchFacts.Fact;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds the starmap object that is a UEX location row's beyond doubt, the conditions 1 and 2 of
 * REQ-P4K-116. Unlike {@link StarmapCandidates} it prefers none of several objects: it reads every
 * name of the row and the whole star system. An object that left the game or is hidden does not
 * count.
 */
final class StarmapSoleMatch {

  private final P4kStarmapTree tree;

  /** The objects by the compact form of their name, which equal normalised names share. */
  private final Map<String, List<StarmapMatchFacts>> byCompact = new HashMap<>();

  /** The objects whose name the catalogue does not confirm, so each may be of any name. */
  private final List<StarmapMatchFacts> anyNamed = new ArrayList<>();

  /**
   * Indexes the objects of a tree by their names.
   *
   * @param tree the starmap tree after the run's reconciliation
   * @param gone the GUIDs of the objects the run marks as gone
   */
  StarmapSoleMatch(@NotNull P4kStarmapTree tree, @NotNull Set<UUID> gone) {
    this.tree = tree;
    for (StarmapMatchFacts object : tree.linkable(gone)) {
      String compact = StarmapNames.compact(object.name());
      if (compact != null) {
        byCompact.computeIfAbsent(compact, _ -> new ArrayList<>()).add(object);
      }
      if (object.lacks(Fact.NAME)) {
        anyNamed.add(object);
      }
    }
  }

  /**
   * Finds the row's object.
   *
   * @param row the row
   * @param system the GUID of the row's star system
   * @return the object's GUID, or {@code null} while a condition fails
   */
  @Nullable
  UUID find(@NotNull StarmapPlaceRow row, @NotNull UUID system) {
    List<StarmapMatchFacts> possible =
        Stream.concat(namesakes(row), anyNamed.stream().filter(object -> mayFit(row, object)))
            .distinct()
            .filter(object -> tree.reach(object.guid(), system) != Reach.ELSEWHERE)
            .toList();
    if (possible.size() != 1) {
      return null;
    }
    StarmapMatchFacts object = possible.getFirst();
    boolean confirmed =
        object.unread().isEmpty() && tree.reach(object.guid(), system) == Reach.BELOW;
    return confirmed ? object.guid() : null;
  }

  /**
   * Lists the objects of every star system that carry one of a row's names, also spelled with or
   * without spaces, and may be of a type its table accepts.
   *
   * @param row the row
   * @return the objects, each once
   */
  @NotNull
  Stream<StarmapMatchFacts> namesakes(@NotNull StarmapPlaceRow row) {
    return StarmapNameKeys.compactNames(row).stream()
        .flatMap(name -> byCompact.getOrDefault(name, List.of()).stream())
        .filter(object -> mayFit(row, object));
  }

  /**
   * Whether an object may be of a type a row's table accepts.
   *
   * @param row the row
   * @param object the object
   * @return {@code true} also for a type the catalogue does not confirm
   */
  private static boolean mayFit(@NotNull StarmapPlaceRow row, @NotNull StarmapMatchFacts object) {
    return object.lacks(Fact.TYPE) || row.kind().accepts(object.type());
  }
}
