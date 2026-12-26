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

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePlaceKind;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Finds the place of a commodity terminal (REQ-TRADE-023): its starmap object leads up the tree to
 * the first station, city or outpost. Only a terminal without an object is placed by the UEX names.
 */
final class TradePlaces {

  /** Which place an object linked by several rows is, first match wins. */
  private static final List<StarmapPlaceKind> PRECEDENCE =
      List.of(
          StarmapPlaceKind.SPACE_STATION,
          StarmapPlaceKind.CITY,
          StarmapPlaceKind.OUTPOST,
          StarmapPlaceKind.POI);

  private static final Place ELSEWHERE = new Place(TradePlaceKind.OTHER, null);

  private final Map<UUID, TradePlaceRow> byObject = new HashMap<>();
  private final StarmapParentLinks<TradePlaceRow> byName = new StarmapParentLinks<>();
  private final Map<UUID, UUID> parents;

  /**
   * Indexes the places by starmap object and by name.
   *
   * @param places the stations, cities, outposts and points of interest
   * @param parents the parent of each starmap object
   */
  TradePlaces(@NotNull Collection<TradePlaceRow> places, @NotNull Map<UUID, UUID> parents) {
    this.parents = parents;
    places.stream()
        .sorted(Comparator.comparingInt(place -> PRECEDENCE.indexOf(place.getKind())))
        .forEach(this::index);
  }

  /**
   * Finds the place of a terminal.
   *
   * @param terminal the terminal
   * @param object the starmap object of its place ({@link TerminalPlaceObjects}), or {@code null}
   *     when neither it nor one of its UEX parents is linked
   * @return its place; {@link TradePlaceKind#OTHER} when it lies in no station, city or outpost
   */
  @NotNull
  Place placeOf(@NotNull TradeTerminalRow terminal, @Nullable UUID object) {
    return object == null ? namedPlace(terminal) : linkedPlace(object);
  }

  @NotNull
  private Place linkedPlace(@NotNull UUID object) {
    List<TradePlaceRow> linked =
        AncestorChain.of(object, parents::get).stream()
            .map(byObject::get)
            .filter(Objects::nonNull)
            .toList();
    return linked.stream()
        .filter(place -> place.getKind() != StarmapPlaceKind.POI)
        .findFirst()
        .or(() -> linked.stream().findFirst())
        .map(place -> new Place(kind(place.getKind()), place))
        .orElse(ELSEWHERE);
  }

  @NotNull
  private Place namedPlace(@NotNull TradeTerminalRow terminal) {
    return named(terminal, StarmapPlaceKind.SPACE_STATION, terminal.getSpaceStationName())
        .or(() -> named(terminal, StarmapPlaceKind.CITY, terminal.getCityName()))
        .or(() -> named(terminal, StarmapPlaceKind.OUTPOST, terminal.getOutpostName()))
        .orElse(ELSEWHERE);
  }

  @NotNull
  private Optional<Place> named(
      @NotNull TradeTerminalRow terminal, @NotNull StarmapPlaceKind table, @Nullable String name) {
    if (name == null || name.isBlank()) {
      return Optional.empty();
    }
    TradePlaceRow row =
        byName
            .byKind()
            .getOrDefault(table, Map.of())
            .get(StarmapNames.key(terminal.getStarSystemName(), name));
    return Optional.of(new Place(kind(table), row));
  }

  private void index(@NotNull TradePlaceRow place) {
    if (place.getStarmapObjectId() != null) {
      byObject.putIfAbsent(place.getStarmapObjectId(), place);
    }
    byName.put(place.getKind(), place.getStarSystemName(), place.getName(), place);
  }

  @NotNull
  private static TradePlaceKind kind(@NotNull StarmapPlaceKind table) {
    return switch (table) {
      case SPACE_STATION -> TradePlaceKind.SPACE_STATION;
      case CITY -> TradePlaceKind.CITY;
      case OUTPOST -> TradePlaceKind.OUTPOST;
      case STAR_SYSTEM, PLANET, ORBIT, MOON, POI, TERMINAL -> TradePlaceKind.OTHER;
    };
  }

  /**
   * The place of a terminal.
   *
   * @param kind its kind
   * @param row the UEX row that states its attributes, or {@code null} when none is known
   */
  record Place(@NotNull TradePlaceKind kind, @Nullable TradePlaceRow row) {

    /**
     * Whether the place is an armistice zone.
     *
     * @return the flag, or {@code null} when it is unknown
     */
    @Nullable
    Boolean armistice() {
      return row == null ? null : row.getArmistice();
    }

    /**
     * Whether the place is monitored.
     *
     * @return the flag, or {@code null} when it is unknown
     */
    @Nullable
    Boolean monitored() {
      return row == null ? null : row.getMonitored();
    }

    /**
     * Whether a ship can refuel at the place.
     *
     * @return {@code true} when UEX says so; unknown counts as no
     */
    boolean refuelling() {
      return row != null && Boolean.TRUE.equals(row.getRefuelling());
    }
  }
}
