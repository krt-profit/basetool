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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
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

  /** The GUIDs of the objects the catalogue cannot place. */
  private final Set<UUID> unplaceable;

  /** The place of each city and space-station row whose place has lost its object. */
  private final Map<UUID, StationStoragePlaceRow> placeByRow = new HashMap<>();

  /** The places held back so far, in the order of their first row. */
  private final Map<UUID, Held> held = new LinkedHashMap<>();

  /**
   * Picks the places that lost their object.
   *
   * @param places the storage places by their city and space-station rows
   * @param guidById the GUIDs of the stored objects by id
   * @param absence the objects that left the game and those the catalogue cannot place
   */
  StarmapGonePlaces(
      @NotNull Map<UUID, StationStoragePlaceRow> places,
      @NotNull Map<UUID, UUID> guidById,
      @NotNull P4kStarmapAbsence absence) {
    this.gone = absence.gone();
    this.unplaceable = absence.unplaceable();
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
    Held entry =
        held.computeIfAbsent(
            place.getLocationId(),
            _ -> new Held(place, new ArrayList<>(), new TreeSet<>(), new HashSet<>()));
    entry.rows().add(row);
    if (!row.manual()) {
      run.decide(row).found().stream()
          .filter(guid -> !gone.contains(guid))
          .forEach(entry.matches()::add);
      run.namesakes(row).stream().filter(unplaceable::contains).forEach(entry.doubtful()::add);
    }
    return true;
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
   * Finds the new object each place follows its station to: the only one its rows match, when it
   * carries no storage place, no other place matches it and the catalogue can place every other
   * object of the rows' names.
   *
   * @param carriers the GUIDs of the objects a storage place sits on
   * @return the new object's GUID by place
   */
  @NotNull
  @Unmodifiable
  Map<UUID, UUID> successors(@NotNull Set<UUID> carriers) {
    Map<UUID, Long> claims =
        held.values().stream()
            .flatMap(entry -> entry.matches().stream())
            .collect(Collectors.groupingBy(guid -> guid, Collectors.counting()));
    Map<UUID, UUID> successors = new HashMap<>();
    held.forEach((place, entry) -> {
      UUID match = entry.onlyMatch();
      if (match != null && claims.getOrDefault(match, 0L) == 1L && !carriers.contains(match)) {
        successors.put(place, match);
      }
    });
    return Map.copyOf(successors);
  }

  /**
   * A place without its object.
   *
   * @param place the place
   * @param rows its city and space-station rows, the city first
   * @param matches the GUIDs of the objects the rows match
   * @param doubtful the GUIDs of the objects of the rows' names the catalogue cannot place
   */
  record Held(
      @NotNull StationStoragePlaceRow place,
      @NotNull List<StarmapPlaceRow> rows,
      @NotNull Set<UUID> matches,
      @NotNull Set<UUID> doubtful) {

    /**
     * Returns the object the rows agree on; the link of a row an admin linked stays the admin's.
     *
     * @return the only match, or {@code null}
     */
    @Nullable
    private UUID onlyMatch() {
      return matches.size() == 1
              && matches.containsAll(doubtful)
              && rows.stream().noneMatch(StarmapPlaceRow::manual)
          ? matches.iterator().next()
          : null;
    }

    /**
     * Returns the row whose review case offers the matches.
     *
     * @return the first row the import owns, or {@code null} without a match
     */
    @Nullable
    StarmapPlaceRow reviewRow() {
      return matches.isEmpty()
          ? null
          : rows.stream().filter(row -> !row.manual()).findFirst().orElse(null);
    }
  }
}
