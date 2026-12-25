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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository.StationStoragePlaceRow;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The storage places of cities and space stations whose starmap object left the game (REQ-P4K-116).
 * A run holds their rows back until it has matched both the city's and the space station's, and
 * then learns which new object a place follows its station to.
 */
final class StarmapGonePlaces {

  /** The GUIDs of the objects that left the game, which no place follows its station to. */
  private final Set<UUID> gone;

  /** The place of each city and space-station row whose place has lost its object. */
  private final Map<UUID, StationStoragePlaceRow> placeByRow = new HashMap<>();

  /** The places held back so far, in the order of their first row. */
  private final Map<UUID, Held> held = new LinkedHashMap<>();

  /**
   * Picks the places that lost their object.
   *
   * @param places the storage places by their city and space-station rows
   * @param guidById the GUIDs of the stored objects by id
   * @param gone the GUIDs of the objects that left the game
   */
  StarmapGonePlaces(
      @NotNull Map<UUID, StationStoragePlaceRow> places,
      @NotNull Map<UUID, UUID> guidById,
      @NotNull @Unmodifiable Set<UUID> gone) {
    this.gone = gone;
    places.forEach((row, place) -> {
      UUID guid = guidById.get(place.getLocationId());
      if (guid != null && gone.contains(guid)) {
        placeByRow.put(row, place);
      }
    });
  }

  /**
   * Holds a row back when its place has lost its object.
   *
   * @param row the row
   * @param run decides the objects the row matches; a row an admin linked matches none
   * @return whether the row is held back
   */
  boolean hold(@NotNull StarmapPlaceRow row, @NotNull StarmapLinkRun run) {
    StationStoragePlaceRow place = placeByRow.get(row.id());
    if (place == null) {
      return false;
    }
    held.computeIfAbsent(place.getLocationId(), _ -> new Held(place, new ArrayList<>()))
        .matches()
        .add(match(row, run));
    return true;
  }

  /**
   * Matches a row that is held back. An object is the row's beyond doubt when it is the only
   * possible one and also the one the import would link the row to.
   *
   * @param row the row
   * @param run decides the objects the row matches
   * @return the match; the link of a row an admin linked stays the admin's
   */
  @NotNull
  private Match match(@NotNull StarmapPlaceRow row, @NotNull StarmapLinkRun run) {
    if (row.manual()) {
      return new Match(row, Set.of(), null);
    }
    StarmapLinkRun.Decision decision = run.decide(row);
    Set<UUID> found =
        decision.found().stream()
            .filter(guid -> !gone.contains(guid))
            .collect(Collectors.toUnmodifiableSet());
    UUID certain = run.certain(row);
    return new Match(
        row, found, certain != null && certain.equals(decision.target()) ? certain : null);
  }

  /**
   * Returns the places held back.
   *
   * @return the places with their rows
   */
  @NotNull
  @Unmodifiable
  Collection<Held> places() {
    return List.copyOf(held.values());
  }

  /**
   * Finds the object each place follows its station to, the conditions of REQ-P4K-116 in their
   * order: {@link #match} has checked those of a single row.
   *
   * @param justListed whether the APPLY directly before the run listed the object of a place
   * @param added whether the run adds an object
   * @param run the run, with every city and space station decided
   * @return the object's GUID by place
   */
  @NotNull
  @Unmodifiable
  Map<UUID, UUID> successors(
      @NotNull Predicate<UUID> justListed,
      @NotNull Predicate<UUID> added,
      @NotNull StarmapLinkRun run) {
    Map<UUID, UUID> successors = new HashMap<>();
    held.forEach((place, entry) -> {
      UUID agreed = entry.agreed();
      if (agreed != null
          && justListed.test(place)
          && added.test(agreed)
          && !run.isMatchedBeside(agreed, entry.rowIds())) {
        successors.put(place, agreed);
      }
    });
    return Map.copyOf(successors);
  }

  /**
   * What a row held back matches.
   *
   * @param row the row
   * @param found the GUIDs of the objects it matches
   * @param certain the GUID of the one that is the row's beyond doubt, or {@code null}
   */
  record Match(
      @NotNull StarmapPlaceRow row,
      @NotNull @Unmodifiable Set<UUID> found,
      @Nullable UUID certain) {}

  /**
   * A place without its object.
   *
   * @param place the place
   * @param matches what its city and space-station rows match, the city first
   */
  record Held(@NotNull StationStoragePlaceRow place, @NotNull List<Match> matches) {

    /**
     * Returns the rows of the place.
     *
     * @return the rows, the city first
     */
    @NotNull
    @Unmodifiable
    List<StarmapPlaceRow> rows() {
      return matches.stream().map(Match::row).toList();
    }

    /**
     * Returns the ids of the rows of the place.
     *
     * @return the ids
     */
    @NotNull
    @Unmodifiable
    private Set<UUID> rowIds() {
      return matches.stream()
          .map(match -> match.row().id())
          .collect(Collectors.toUnmodifiableSet());
    }

    /**
     * Returns the object that is every row's beyond doubt.
     *
     * @return its GUID, or {@code null} when a row has none or another one
     */
    @Nullable
    private UUID agreed() {
      UUID first = matches.getFirst().certain();
      return first != null && matches.stream().allMatch(match -> first.equals(match.certain()))
          ? first
          : null;
    }

    /**
     * Returns the row whose review case offers the objects it matches.
     *
     * @return the first row that matches any, or {@code null} without a match
     */
    @Nullable
    StarmapPlaceRow reviewRow() {
      return matches.stream()
          .filter(match -> !match.found().isEmpty())
          .map(Match::row)
          .findFirst()
          .orElse(null);
    }
  }
}
