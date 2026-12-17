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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Reads the cargo grids of {@code configurations.facilities} and the facilities each ship mounts in
 * {@code placements.facilityInstances}, and derives the container sizes a ship's cargo grids take
 * (REQ-P4K-104, ADR-0459).
 *
 * <p>A grid takes a container whose occupancy lies, in some orientation, within the grid's interior
 * and its largest permitted item size and is no smaller than its smallest permitted item size. A
 * grid the catalogue marks mining-only takes no container.
 */
final class P4kReducedCargoGrids {

  /** The facility configurations. */
  static final String FACILITIES = "configurations.facilities";

  /** The facilities each ship mounts. */
  static final String MOUNTS = "placements.facilityInstances";

  /** The datasets this part reads. */
  static final Set<String> PATHS = Set.of(FACILITIES, MOUNTS);

  /** The facility kind of a cargo grid. */
  private static final String CARGO_GRID = "cargoGrid";

  /** The configuration kind of a mount that addresses {@link #FACILITIES}. */
  private static final String FACILITY = "facility";

  /** A facility other than a cargo grid, which takes no container. */
  private static final Facility OTHER =
      new Facility(false, null, false, null, null, null, P4kValueOrigin.UNENCRYPTED);

  /** The facilities by their physical owner and component; the first row of a key counts. */
  private final Map<Key, Facility> facilities = new HashMap<>();

  /** The facility mounts of each ship, by ship GUID. */
  private final Map<String, List<Mount>> mounts = new HashMap<>();

  /** The ships with a facility mount whose owner the catalogue cannot name. */
  private final Set<String> unresolved = new HashSet<>();

  /**
   * The physical owner and component that address a facility configuration.
   *
   * @param ownerGuid the owner's GUID
   * @param componentOrdinal the component's ordinal on the owner
   */
  private record Key(@NotNull String ownerGuid, long componentOrdinal) {}

  /**
   * One facility configuration.
   *
   * @param cargoGrid whether it is a cargo grid
   * @param minimum the smallest item size a grid permits, or {@code null} for none or unreadable
   * @param minimumUnreadable whether the grid states a smallest item size the catalogue cannot read
   * @param maximum the largest item size a grid permits, or {@code null} when unreadable
   * @param interior the grid's interior, or {@code null} when unreadable
   * @param miningOnly whether the grid holds only mined material, or {@code null} when unknown
   * @param origin the strictest origin of the cells the grid's judgement rests on
   */
  private record Facility(
      boolean cargoGrid,
      @Nullable P4kCargoBox minimum,
      boolean minimumUnreadable,
      @Nullable P4kCargoBox maximum,
      @Nullable P4kCargoBox interior,
      @Nullable Boolean miningOnly,
      @NotNull P4kValueOrigin origin) {

    /**
     * Whether the grid takes a container.
     *
     * @param box the container's occupancy
     * @return {@code true} when the box fits the limits and the interior
     */
    boolean takes(@NotNull P4kCargoBox box) {
      return maximum != null
          && interior != null
          && box.fitsWithin(maximum)
          && box.fitsWithin(interior)
          && (minimum == null || minimum.fitsWithin(box));
    }

    /**
     * Whether the catalogue states enough to judge the grid.
     *
     * @return {@code true} for any other facility and for a cargo grid with a known mining flag
     *     and, when it holds containers, readable limits and interior
     */
    boolean isJudged() {
      if (!cargoGrid || Boolean.TRUE.equals(miningOnly)) {
        return true;
      }
      return miningOnly != null && maximum != null && interior != null && !minimumUnreadable;
    }

    /**
     * Whether the grid holds containers.
     *
     * @return {@code true} for a cargo grid that is not mining-only
     */
    boolean holdsContainers() {
      return cargoGrid && Boolean.FALSE.equals(miningOnly);
    }
  }

  /**
   * One facility a ship mounts.
   *
   * @param key the facility's address
   * @param origin the strictest origin of the mount's cells
   */
  private record Mount(@NotNull Key key, @NotNull P4kValueOrigin origin) {}

  /**
   * Takes one row.
   *
   * @param path {@link #FACILITIES} or {@link #MOUNTS}
   * @param row the row
   */
  void accept(@NotNull String path, @NotNull JsonNode row) {
    if (FACILITIES.equals(path)) {
      Key key = key(row);
      if (key != null) {
        facilities.putIfAbsent(key, facility(row));
      }
      return;
    }
    String ship = P4kReducedCells.text(row.get("shipGuid"));
    if (ship == null) {
      return;
    }
    for (JsonNode configuration : P4kReducedCells.list(row.get("configurations"))) {
      if (!FACILITY.equals(P4kReducedCells.text(configuration.get("kind")))) {
        continue;
      }
      JsonNode owner = configuration.get("owner");
      Key key = key(P4kReducedCells.value(owner));
      if (key == null) {
        unresolved.add(ship);
      } else {
        mounts
            .computeIfAbsent(ship, _ -> new ArrayList<>())
            .add(new Mount(key, P4kReducedCells.strictest(owner)));
      }
    }
  }

  /**
   * Derives the container sizes a ship's cargo grids take.
   *
   * @param shipGuid the ship's GUID
   * @param shapes the freight containers' shapes, one per size, with their origin
   * @param complete whether the catalogue lists every facility, mount and item definition
   * @return the sizes in SCU, ascending and distinct, with the strictest origin of the mounts,
   *     grids and shapes they rest on; empty for a ship without a grid that holds containers; the
   *     absent value for a partial catalogue, a catalogue without containers and a ship with a
   *     mount the catalogue cannot name or a grid it cannot judge
   */
  @NotNull
  P4kSourced<List<Double>> containerSizes(
      @NotNull String shipGuid,
      @NotNull Map<P4kCargoShape, P4kValueOrigin> shapes,
      boolean complete) {
    if (!complete || shapes.isEmpty() || unresolved.contains(shipGuid)) {
      return P4kSourced.absent();
    }
    P4kValueOrigin origin = P4kValueOrigin.UNENCRYPTED;
    Map<Double, P4kValueOrigin> sizes = new TreeMap<>();
    for (Mount mount : mounts.getOrDefault(shipGuid, List.of())) {
      Facility facility = facilities.get(mount.key());
      if (facility == null || !facility.isJudged()) {
        return P4kSourced.absent();
      }
      if (!facility.holdsContainers()) {
        continue;
      }
      origin = origin.and(mount.origin()).and(facility.origin());
      for (Map.Entry<P4kCargoShape, P4kValueOrigin> shape : shapes.entrySet()) {
        if (facility.takes(shape.getKey().box())) {
          sizes.merge(shape.getKey().scu(), shape.getValue(), P4kValueOrigin::and);
        }
      }
    }
    for (P4kValueOrigin shapeOrigin : sizes.values()) {
      origin = origin.and(shapeOrigin);
    }
    return new P4kSourced<>(List.copyOf(sizes.keySet()), origin);
  }

  /**
   * Reads the address of a facility configuration.
   *
   * @param holder the row or owner object holding {@code ownerGuid} and {@code componentOrdinal}
   * @return the address, or {@code null} when either part is missing or unreadable
   */
  @Nullable
  private static Key key(@NotNull JsonNode holder) {
    String owner = P4kReducedCells.text(holder.get("ownerGuid"));
    Long ordinal = P4kReducedCells.whole(holder.get("componentOrdinal"));
    return owner == null || ordinal == null ? null : new Key(owner, ordinal);
  }

  /**
   * Reads a facility configuration.
   *
   * @param row the {@code configurations.facilities} row
   * @return the facility; a grid's origin covers its limits, interior and mining flag, and a grid
   *     without a smallest permitted item size has no lower limit
   */
  @NotNull
  private static Facility facility(@NotNull JsonNode row) {
    if (!CARGO_GRID.equals(P4kReducedCells.text(row.get("kind")))) {
      return OTHER;
    }
    JsonNode minimum = row.get("minPermittedItemSize");
    JsonNode maximum = row.get("maxPermittedItemSize");
    JsonNode interior = row.get("interiorDimensions");
    JsonNode miningOnly = row.get("miningOnly");
    P4kValueOrigin origin =
        P4kReducedCells.strictest(maximum)
            .and(P4kReducedCells.strictest(interior))
            .and(P4kReducedCells.strictest(miningOnly));
    boolean minimumStated =
        minimum != null && !minimum.isNull() && !P4kReducedCells.isAbsentCell(minimum);
    P4kCargoBox lowerLimit = P4kCargoBox.read(minimum);
    if (minimumStated) {
      origin = origin.and(P4kReducedCells.strictest(minimum));
    }
    return new Facility(
        true,
        lowerLimit,
        minimumStated && lowerLimit == null,
        P4kCargoBox.read(maximum),
        P4kCargoBox.read(interior),
        P4kReducedCells.bool(miningOnly),
        origin);
  }
}
