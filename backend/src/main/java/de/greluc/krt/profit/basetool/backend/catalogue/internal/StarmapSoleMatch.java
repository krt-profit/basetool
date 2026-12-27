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
 * name of the row and the whole star system. An object that left the game or is hidden is never the
 * row's, but one of the row's name may leave a doubt ({@link #hasUnsettledNamesake}).
 */
final class StarmapSoleMatch {

  private final P4kStarmapTree tree;

  /** The linkable objects by the compact form of their name, which equal normalised names share. */
  private final Map<String, List<StarmapMatchFacts>> byCompact = new HashMap<>();

  /** The objects that left the game or are hidden, by the compact form of their name. */
  private final Map<String, List<StarmapMatchFacts>> retiredByCompact = new HashMap<>();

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
    for (StarmapMatchFacts object : tree.facts().values()) {
      boolean linkable = !object.retired() && !gone.contains(object.guid());
      String compact = StarmapNames.compact(object.name());
      if (compact != null) {
        (linkable ? byCompact : retiredByCompact)
            .computeIfAbsent(compact, _ -> new ArrayList<>())
            .add(object);
      }
      if (linkable && object.lacks(Fact.NAME)) {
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
        Stream.concat(namesakes(row), anyNamed.stream())
            .distinct()
            .filter(object -> mayFit(row, object))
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
   * Lists the objects of every star system and type that carry one of a row's names, also spelled
   * with or without spaces.
   *
   * @param row the row
   * @return the objects, each once
   */
  @NotNull
  Stream<StarmapMatchFacts> namesakes(@NotNull StarmapPlaceRow row) {
    return named(row, byCompact);
  }

  /**
   * Whether an object that left the game or is hidden carries one of a row's names, with a fitting
   * type and in the row's star system, and has no successor yet ({@link StarmapSuccession}), so the
   * only object left may be that one's.
   *
   * @param row the row
   * @param system the GUID of the row's star system
   * @param own the GUID of the object the row's storage place stands for, which is no rival
   * @return {@code true} for a doubt
   */
  boolean hasUnsettledNamesake(
      @NotNull StarmapPlaceRow row, @NotNull UUID system, @Nullable UUID own) {
    List<StarmapObject> rivals =
        named(row, retiredByCompact)
            .filter(object -> !object.guid().equals(own))
            .filter(object -> object.type() == null || mayFit(row, object))
            .map(StarmapMatchFacts::guid)
            .filter(guid -> tree.mayHaveBeenIn(guid, system))
            .map(tree.objects()::get)
            .toList();
    return !StarmapSuccession.isSettled(rivals, tree.object(own));
  }

  /**
   * Whether an object carries one of a row's names, with a type and a place that allow it to be the
   * row's.
   *
   * @param row the row
   * @param system the GUID of the row's star system
   * @param guid the object
   * @return {@code true} also when another object may be the row's as well
   */
  boolean mayBe(@NotNull StarmapPlaceRow row, @NotNull UUID system, @NotNull UUID guid) {
    return namesakes(row)
        .filter(object -> object.guid().equals(guid))
        .anyMatch(object -> mayFit(row, object) && tree.reach(guid, system) != Reach.ELSEWHERE);
  }

  /**
   * Lists the objects of an index that carry one of a row's names.
   *
   * @param row the row
   * @param index the objects by the compact form of their name
   * @return the objects, each once
   */
  @NotNull
  private static Stream<StarmapMatchFacts> named(
      @NotNull StarmapPlaceRow row, @NotNull Map<String, List<StarmapMatchFacts>> index) {
    return StarmapNameKeys.compactNames(row).stream()
        .flatMap(name -> index.getOrDefault(name, List.of()).stream());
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
