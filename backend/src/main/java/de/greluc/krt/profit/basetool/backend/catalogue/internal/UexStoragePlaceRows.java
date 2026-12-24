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

import de.greluc.krt.profit.basetool.backend.catalogue.api.City;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CityRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository.StationStoragePlaceRow;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SpaceStation;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SpaceStationRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The UEX cities and space stations a storage place can stand for, read by their starmap links
 * (REQ-P4K-036, REQ-P4K-086).
 */
@Component
@RequiredArgsConstructor
public class UexStoragePlaceRows {

  /** Cities before space stations, rows UEX reports live first, then by UEX id. */
  private static final Comparator<StarmapPlaceRow> ORDER =
      Comparator.comparing(StarmapPlaceRow::kind)
          .thenComparing(row -> !isReportedLive(row))
          .thenComparing(
              StarmapPlaceRow::uexId, Comparator.nullsLast(Comparator.<Integer>naturalOrder()))
          .thenComparing(StarmapPlaceRow::id);

  /** The tables whose rows a storage place references. */
  private static final List<StarmapPlaceKind> KINDS =
      Stream.of(StarmapPlaceKind.values()).filter(StarmapPlaceKind::isOnStoragePlaces).toList();

  /**
   * A city or space station a storage place takes as its own.
   *
   * @param placeId the storage place
   * @param placeName its curated name
   * @param row the city or space station on the place's starmap object
   * @param previous the row it replaces, which UEX no longer reports live, or {@code null} when the
   *     place referenced none of that table
   */
  public record NewReference(
      @NotNull UUID placeId,
      @NotNull String placeName,
      @NotNull StarmapPlaceRow row,
      @Nullable StarmapPlaceRow previous) {}

  private final StarmapPlaceRows placeRows;
  private final CityRepository cityRepository;
  private final SpaceStationRepository spaceStationRepository;
  private final LocationRepository locationRepository;

  /**
   * Reads the storage places of the cities and space stations, hidden ones included (REQ-P4K-035).
   *
   * @return the storage place by the id of its city and of its space station row
   */
  @NotNull
  public Map<UUID, StationStoragePlaceRow> storagePlacesByStation() {
    Map<UUID, StationStoragePlaceRow> places = new HashMap<>();
    for (StationStoragePlaceRow place : locationRepository.findStationStoragePlaces()) {
      Stream.of(place.getCityId(), place.getSpaceStationId())
          .filter(Objects::nonNull)
          .forEach(station -> places.putIfAbsent(station, place));
    }
    return places;
  }

  /**
   * Reads the live cities and space stations that link to a starmap object.
   *
   * @return the rows by the object they link to, a city before a space station
   */
  @NotNull
  public Map<UUID, List<StarmapPlaceRow>> liveByObject() {
    return rows()
        .filter(row -> isLive(row) && row.starmapObjectId() != null)
        .collect(
            Collectors.groupingBy(
                StarmapPlaceRow::starmapObjectId, Collectors.toUnmodifiableList()));
  }

  /**
   * Reads the live cities and space stations that link to no starmap object and have no storage
   * place.
   *
   * @return the rows, cities before space stations
   */
  @NotNull
  public List<StarmapPlaceRow> liveWithoutObject() {
    Set<UUID> placed = storagePlacesByStation().keySet();
    return rows()
        .filter(row -> isLive(row) && row.starmapObjectId() == null && !placed.contains(row.id()))
        .toList();
  }

  /**
   * Reads since when the longest waiting of some cities and space stations is without a storage
   * place.
   *
   * @param rows the rows
   * @return the earliest time, empty without rows
   */
  @NotNull
  public Optional<Instant> missingSince(@NotNull Collection<StarmapPlaceRow> rows) {
    Map<StarmapPlaceKind, Set<UUID>> ids =
        rows.stream()
            .collect(
                Collectors.groupingBy(
                    StarmapPlaceRow::kind,
                    Collectors.mapping(StarmapPlaceRow::id, Collectors.toSet())));
    Set<UUID> cities = ids.getOrDefault(StarmapPlaceKind.CITY, Set.of());
    Set<UUID> stations = ids.getOrDefault(StarmapPlaceKind.SPACE_STATION, Set.of());
    return Stream.of(
            cities.isEmpty()
                ? Optional.<Instant>empty()
                : cityRepository.findEarliestStoragePlaceMissingSince(cities),
            stations.isEmpty()
                ? Optional.<Instant>empty()
                : spaceStationRepository.findEarliestStoragePlaceMissingSince(stations))
        .flatMap(Optional::stream)
        .min(Comparator.naturalOrder());
  }

  /**
   * Notes that the city and the space station of a deleted storage place are without one from now
   * on.
   *
   * @param place the place
   */
  public void placeDeleted(@NotNull Location place) {
    Instant now = Instant.now();
    if (place.getCity() != null) {
      place.getCity().setStoragePlaceMissingSince(now);
    }
    if (place.getSpaceStation() != null) {
      place.getSpaceStation().setStoragePlaceMissingSince(now);
    }
  }

  /**
   * Gives a storage place that moved to another object the row of the other table that links to it
   * there; a row it leaves behind is without a storage place from now on.
   *
   * @param place the moved place
   * @param kept the table of the row that moved with it
   */
  public void placeMoved(@NotNull Location place, @NotNull StarmapPlaceKind kept) {
    Map<StarmapPlaceKind, UUID> linked = linkedTo(Objects.requireNonNull(place.getId()));
    if (kept == StarmapPlaceKind.CITY) {
      UUID next = linked.get(StarmapPlaceKind.SPACE_STATION);
      SpaceStation left = place.getSpaceStation();
      if (left != null && !left.getId().equals(next)) {
        left.setStoragePlaceMissingSince(Instant.now());
      }
      place.setSpaceStation(next == null ? null : spaceStationRepository.getReferenceById(next));
    } else {
      UUID next = linked.get(StarmapPlaceKind.CITY);
      City left = place.getCity();
      if (left != null && !left.getId().equals(next)) {
        left.setStoragePlaceMissingSince(Instant.now());
      }
      place.setCity(next == null ? null : cityRepository.getReferenceById(next));
    }
  }

  /**
   * Takes the city or the space station from a storage place that stays on its object; another row
   * that links there takes its place, and the one that left is without a storage place from now on.
   *
   * @param placeId the storage place
   * @param kind the table of the row that leaves
   * @return the cities and space stations the place took
   */
  @NotNull
  @Unmodifiable
  public List<NewReference> leave(@NotNull UUID placeId, @NotNull StarmapPlaceKind kind) {
    Location place = Entities.require(locationRepository.findById(placeId), "Location not found");
    if (kind == StarmapPlaceKind.CITY) {
      Objects.requireNonNull(place.getCity()).setStoragePlaceMissingSince(Instant.now());
      place.setCity(null);
    } else {
      Objects.requireNonNull(place.getSpaceStation()).setStoragePlaceMissingSince(Instant.now());
      place.setSpaceStation(null);
    }
    return completeReferences(placeId);
  }

  /**
   * Gives a new storage place the city and the space station that link to its starmap object; of
   * several of one table a live one wins, then the lowest UEX id.
   *
   * @param place the unsaved place
   * @param objectId its starmap object, whose id it shares
   */
  public void reference(@NotNull Location place, @NotNull UUID objectId) {
    Map<StarmapPlaceKind, UUID> first = linkedTo(objectId);
    UUID city = first.get(StarmapPlaceKind.CITY);
    if (city != null) {
      place.setCity(cityRepository.getReferenceById(city));
    }
    UUID station = first.get(StarmapPlaceKind.SPACE_STATION);
    if (station != null) {
      place.setSpaceStation(spaceStationRepository.getReferenceById(station));
    }
  }

  /**
   * Notes which cities or space stations a complete UEX feed contained, so a storage place leaves a
   * vanished one for its successor; the live flag of a vanished row stays as UEX last stated it.
   *
   * @param kind the table
   * @param uexIds the UEX ids of the feed
   */
  @Transactional
  public void noteCompleteFeed(
      @NotNull StarmapPlaceKind kind, @NotNull Collection<Integer> uexIds) {
    placeRows.noteReported(kind, uexIds);
  }

  /**
   * Gives every storage place the city and the space station on its starmap object that it lacks,
   * by the current starmap links. The caller holds the {@link SyncCoordinator} lock, so no link
   * changes and no place moves meanwhile.
   */
  @Transactional
  public void completeReferences() {
    write(newReferences(StarmapPlaceRow::starmapObjectId));
  }

  /**
   * Gives one storage place the city and the space station on its starmap object that it lacks, by
   * the current starmap links.
   *
   * @param placeId the storage place, whose id its starmap object shares; without a place there it
   *     does nothing
   * @return the cities and space stations the place took
   */
  @NotNull
  @Unmodifiable
  public List<NewReference> completeReferences(@NotNull UUID placeId) {
    List<NewReference> references =
        newReferences(StarmapPlaceRow::starmapObjectId).stream()
            .filter(reference -> reference.placeId().equals(placeId))
            .toList();
    write(references);
    return references;
  }

  /**
   * Finds the cities and space stations the storage places take as their own (REQ-P4K-036). A place
   * without a city, or without a space station, takes the one {@link #reference} would give it; a
   * row UEX reports live also replaces a referenced one that UEX no longer reports live, or that
   * its last complete feed no longer contained. A row another place references is never taken.
   *
   * @param placeOf the storage place on the starmap object a row links to; {@code null}, or an id
   *     that is no place's, without one
   * @return the references, by place and table
   */
  @NotNull
  @Unmodifiable
  List<NewReference> newReferences(@NotNull Function<StarmapPlaceRow, @Nullable UUID> placeOf) {
    List<StationStoragePlaceRow> places = locationRepository.findStationStoragePlaces();
    Set<UUID> referenced =
        places.stream()
            .flatMap(place -> KINDS.stream().map(kind -> referenceOf(place, kind)))
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
    Map<UUID, StarmapPlaceRow> byId = new HashMap<>();
    Map<UUID, Map<StarmapPlaceKind, StarmapPlaceRow>> free = new HashMap<>();
    rows()
        .forEach(row -> {
          byId.put(row.id(), row);
          UUID placeId = placeOf.apply(row);
          if (placeId != null && !referenced.contains(row.id())) {
            free.computeIfAbsent(placeId, _ -> new EnumMap<>(StarmapPlaceKind.class))
                .putIfAbsent(row.kind(), row);
          }
        });
    List<NewReference> references = new ArrayList<>();
    for (StationStoragePlaceRow place : places) {
      free.getOrDefault(place.getLocationId(), Map.of())
          .forEach((kind, row) -> {
            UUID current = referenceOf(place, kind);
            StarmapPlaceRow previous = current == null ? null : byId.get(current);
            if (previous == null || (isReportedLive(row) && !isReportedLive(previous))) {
              references.add(
                  new NewReference(place.getLocationId(), place.getName(), row, previous));
            }
          });
    }
    return List.copyOf(references);
  }

  /**
   * Writes the references {@link #newReferences} found; a row that is replaced is without a storage
   * place from now on.
   *
   * @param references the references
   */
  void write(@NotNull List<NewReference> references) {
    for (NewReference reference : references) {
      Location place =
          Entities.require(locationRepository.findById(reference.placeId()), "Location not found");
      UUID rowId = reference.row().id();
      if (reference.row().kind() == StarmapPlaceKind.CITY) {
        City left = place.getCity();
        if (left != null) {
          left.setStoragePlaceMissingSince(Instant.now());
        }
        place.setCity(cityRepository.getReferenceById(rowId));
      } else {
        SpaceStation left = place.getSpaceStation();
        if (left != null) {
          left.setStoragePlaceMissingSince(Instant.now());
        }
        place.setSpaceStation(spaceStationRepository.getReferenceById(rowId));
      }
    }
  }

  /**
   * Returns the city or the space station a storage place references.
   *
   * @param place the place
   * @param kind the table
   * @return the row's id, or {@code null}
   */
  @Nullable
  private static UUID referenceOf(
      @NotNull StationStoragePlaceRow place, @NotNull StarmapPlaceKind kind) {
    return kind == StarmapPlaceKind.CITY ? place.getCityId() : place.getSpaceStationId();
  }

  /**
   * Reads the city and the space station that link to a starmap object; of several of one table a
   * live one wins, then the lowest UEX id.
   *
   * @param objectId the object
   * @return the row by table, absent where none links to it
   */
  @NotNull
  private Map<StarmapPlaceKind, UUID> linkedTo(@NotNull UUID objectId) {
    return rows()
        .filter(row -> objectId.equals(row.starmapObjectId()))
        .collect(Collectors.toMap(StarmapPlaceRow::kind, StarmapPlaceRow::id, (kept, _) -> kept));
  }

  /**
   * Reads every city and space station in the order that decides between several on one object.
   *
   * @return the rows
   */
  @NotNull
  private Stream<StarmapPlaceRow> rows() {
    return KINDS.stream().flatMap(kind -> placeRows.rows(kind).stream()).sorted(ORDER);
  }

  /**
   * Whether UEX reports a row available live and its last complete feed contained it.
   *
   * @param row the row
   * @return {@code true} when a storage place may keep or take it before others
   */
  private static boolean isReportedLive(@NotNull StarmapPlaceRow row) {
    return row.reported() && isLive(row);
  }

  /**
   * Whether UEX reports a row available live.
   *
   * @param row the row
   * @return {@code true} when it is live
   */
  private static boolean isLive(@NotNull StarmapPlaceRow row) {
    return Boolean.TRUE.equals(row.live());
  }
}
