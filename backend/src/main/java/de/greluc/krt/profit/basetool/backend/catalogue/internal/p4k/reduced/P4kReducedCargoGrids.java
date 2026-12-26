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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoGridValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kComponentValue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Stream;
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
 * grid the catalogue marks mining-only takes no container. A grid is an item of its own, whose
 * capacity, mining flag and sizes a ship loadout adds up (REQ-P4K-119).
 */
final class P4kReducedCargoGrids {

  /** The facility configurations. */
  static final String FACILITIES = "configurations.facilities";

  /** The facilities each ship mounts. */
  static final String MOUNTS = "placements.facilityInstances";

  /** The datasets this part reads. */
  static final Set<String> PATHS = Set.of(FACILITIES, MOUNTS);

  /** The path of a grid's capacity, for the report of an unreadable one. */
  private static final String CAPACITY = "capacity.scu";

  /** The facility kind of a cargo grid. */
  private static final String CARGO_GRID = "cargoGrid";

  /** The field of a facility and of a mount's configuration naming what it is. */
  private static final String KIND = "kind";

  /** The configuration kind of a mount that addresses {@link #FACILITIES}. */
  private static final String FACILITY = "facility";

  /** The field of a grid holding the smallest item size it permits. */
  private static final String MINIMUM = "minPermittedItemSize";

  /** The field of a grid holding the largest item size it permits. */
  private static final String MAXIMUM = "maxPermittedItemSize";

  /** The field of a grid holding its interior. */
  private static final String INTERIOR = "interiorDimensions";

  /** The field of a grid saying whether it holds only mined material. */
  private static final String MINING_ONLY = "miningOnly";

  /** The path the shapes of the containers are reported under when one cannot be read. */
  private static final String CONTAINERS = "containers";

  /** A facility other than a cargo grid, which takes no container. */
  private static final Facility OTHER =
      new Facility(
          false,
          null,
          null,
          false,
          null,
          null,
          P4kSourced.absent(),
          Set.of(),
          false,
          P4kValueOrigin.UNENCRYPTED);

  /** A facility whose kind nobody knows, so it may be a cargo grid. */
  private static final Facility UNNAMED =
      new Facility(
          true,
          new P4kComponentValue<>(null, P4kValueOrigin.ENCRYPTED, Set.of(KIND)),
          null,
          false,
          null,
          null,
          P4kSourced.absent(),
          Set.of(KIND),
          false,
          P4kValueOrigin.ENCRYPTED);

  /** The facilities by their physical owner and component; the first row of a key counts. */
  private final Map<Key, Facility> facilities = new HashMap<>();

  /** The facilities by their item. */
  private final P4kReducedComponents<Facility> byItem = new P4kReducedComponents<>();

  /** The facility mounts of each ship, by ship GUID. */
  private final Map<String, List<Mount>> mounts = new HashMap<>();

  /** Why the catalogue does not say the facility of a mount, by the ship's GUID. */
  private final Map<String, P4kGap> unresolved = new HashMap<>();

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
   * @param cargoGrid whether it is or may be a cargo grid
   * @param capacity the grid's capacity in SCU, or {@code null} for any other facility
   * @param minimum the smallest item size a grid permits, or {@code null} for none or unknown
   * @param minimumUnknown whether the catalogue does not tell the smallest item size
   * @param maximum the largest item size a grid permits, or {@code null} when unreadable
   * @param interior the grid's interior, or {@code null} when unreadable
   * @param miningOnly whether the grid holds only mined material, absent when unknown
   * @param unreadable the paths of what the grid is judged by that the import cannot read
   * @param untold whether the grid lacks a field it is judged by
   * @param origin the strictest origin of the cells the grid's judgement rests on
   */
  private record Facility(
      boolean cargoGrid,
      @Nullable P4kComponentValue<Double> capacity,
      @Nullable P4kCargoBox minimum,
      boolean minimumUnknown,
      @Nullable P4kCargoBox maximum,
      @Nullable P4kCargoBox interior,
      @NotNull P4kSourced<Boolean> miningOnly,
      @NotNull Set<String> unreadable,
      boolean untold,
      @NotNull P4kValueOrigin origin) {

    /**
     * Tells why the grid cannot be judged.
     *
     * @return the gap of the container sizes that rest on it
     */
    @NotNull
    P4kGap gap() {
      if (!unreadable.isEmpty()) {
        return P4kGap.UNREADABLE;
      }
      return untold ? P4kGap.UNKNOWN : P4kGap.UNSTATED;
    }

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
      if (!cargoGrid || Boolean.TRUE.equals(miningOnly.value())) {
        return true;
      }
      return miningOnly.value() != null && maximum != null && interior != null && !minimumUnknown;
    }

    /**
     * Whether the grid holds containers.
     *
     * @return {@code true} for a cargo grid that is not mining-only
     */
    boolean holdsContainers() {
      return cargoGrid && Boolean.FALSE.equals(miningOnly.value());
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
      Facility facility = facility(row);
      byItem.accept(row, facility);
      Key key = key(row);
      if (key != null) {
        facilities.putIfAbsent(key, facility);
      }
      return;
    }
    String ship = P4kReducedCells.text(row.get("shipGuid"));
    if (ship == null) {
      return;
    }
    JsonNode configurations = row.get("configurations");
    if (!P4kReducedCells.value(configurations).isArray()) {
      leaveOpen(ship, P4kReducedCells.gap(configurations));
    }
    P4kReducedCells.list(configurations).forEach(configuration -> mount(ship, configuration));
  }

  /**
   * Takes one configuration a ship mounts.
   *
   * @param ship the ship's GUID
   * @param configuration the configuration
   */
  private void mount(@NotNull String ship, @NotNull JsonNode configuration) {
    if (!configuration.isObject()) {
      leaveOpen(ship, P4kGap.UNREADABLE);
      return;
    }
    P4kSourced<String> kind = P4kReducedCells.sourcedText(configuration.get(KIND));
    if (!FACILITY.equals(kind.value())) {
      if (kind.value() == null || !P4kReducedWords.GRIDLESS_MOUNTS.contains(kind.value())) {
        leaveOpen(ship, kind.gap() == null ? P4kGap.UNREADABLE : kind.gap());
      }
      return;
    }
    JsonNode owner = configuration.get("owner");
    Key key = key(P4kReducedCells.value(owner));
    if (key == null) {
      boolean isLeftOut =
          P4kReducedCells.value(owner).isMissingNode() || P4kReducedCells.value(owner).isNull();
      leaveOpen(ship, isLeftOut ? P4kGap.UNKNOWN : P4kGap.UNREADABLE);
      return;
    }
    mounts
        .computeIfAbsent(ship, _ -> new ArrayList<>())
        .add(new Mount(key, P4kReducedCells.strictest(owner)));
  }

  /**
   * Notes that a ship may mount a facility the catalogue does not tell.
   *
   * @param ship the ship's GUID
   * @param gap why it does not; nothing is open for a configuration that states no kind
   */
  private void leaveOpen(@NotNull String ship, @Nullable P4kGap gap) {
    if (gap != null && gap != P4kGap.UNSTATED) {
      unresolved.merge(ship, gap, P4kReducedCells::joined);
    }
  }

  /**
   * Derives the container sizes a ship's cargo grids take.
   *
   * @param shipGuid the ship's GUID
   * @param containers the freight containers' shapes, one per size, with their origin
   * @param complete whether the catalogue lists every facility, mount and item definition
   * @return the sizes in SCU, ascending and distinct, with the strictest origin of the mounts,
   *     grids and shapes they rest on; empty for a ship without a grid that holds containers; the
   *     gap of the containers, of a mount the catalogue cannot name or of a grid it cannot judge;
   *     {@link P4kGap#UNKNOWN} for a partial catalogue and a mount of an unlisted facility
   */
  @NotNull
  P4kSourced<List<Double>> containerSizes(
      @NotNull String shipGuid,
      @NotNull P4kSourced<Map<P4kCargoShape, P4kValueOrigin>> containers,
      boolean complete) {
    if (!complete) {
      return P4kSourced.missing(P4kGap.UNKNOWN);
    }
    Map<P4kCargoShape, P4kValueOrigin> shapes = containers.value();
    if (shapes == null) {
      return P4kSourced.missing(Objects.requireNonNull(containers.gap()));
    }
    P4kGap open = unresolved.get(shipGuid);
    if (open != null) {
      return P4kSourced.missing(open);
    }
    P4kValueOrigin origin = P4kValueOrigin.UNENCRYPTED;
    Map<Double, P4kValueOrigin> sizes = new TreeMap<>();
    for (Mount mount : mounts.getOrDefault(shipGuid, List.of())) {
      Facility facility = facilities.get(mount.key());
      if (facility == null) {
        return P4kSourced.missing(P4kGap.UNKNOWN);
      }
      if (!facility.isJudged()) {
        return P4kSourced.missing(facility.gap());
      }
      if (!facility.holdsContainers()) {
        continue;
      }
      origin = origin.and(mount.origin()).and(facility.origin());
      collectSizes(facility, shapes, sizes);
    }
    return joined(sizes, origin);
  }

  /**
   * Derives what an item holds as a cargo grid (REQ-P4K-119).
   *
   * @param itemGuid the item's GUID, or {@code null}
   * @param shapes the freight containers' shapes, one per size, with their origin
   * @return the grid's capacity, mining flag and container sizes with their strictest origin, the
   *     sizes unknown without shapes and for a grid the catalogue does not state enough of; not to
   *     be used when the grid lacks a field and when a value or a shape cannot be read; {@code
   *     null} for an item that is no cargo grid
   */
  @Nullable
  P4kComponentValue<CargoGridValues> grid(
      @Nullable String itemGuid, @NotNull P4kSourced<Map<P4kCargoShape, P4kValueOrigin>> shapes) {
    Facility facility = byItem.of(itemGuid);
    if (facility == null || facility.capacity() == null) {
      return null;
    }
    P4kComponentValue<Double> capacity = facility.capacity();
    P4kSourced<List<Double>> containers = containers(facility, shapes);
    P4kValueOrigin origin = capacity.origin();
    P4kSourced<Boolean> miningOnly = facility.miningOnly();
    if (miningOnly.value() != null) {
      origin = origin.and(miningOnly.origin());
    }
    if (containers.value() != null) {
      origin = origin.and(containers.origin());
    }
    Set<String> unreadable = new HashSet<>(facility.unreadable());
    unreadable.addAll(capacity.unreadable());
    if (shapes.keepsStored()) {
      unreadable.add(CONTAINERS);
    }
    return new P4kComponentValue<>(
        capacity.value() == null
            ? null
            : new CargoGridValues(capacity.value(), miningOnly.value(), containers.value()),
        origin,
        unreadable,
        capacity.untold() || facility.untold());
  }

  /**
   * Derives the container sizes one grid takes.
   *
   * @param facility the grid
   * @param containers the freight containers' shapes with their origin
   * @return the sizes, empty for a mining-only grid; the absent value without shapes and for a grid
   *     that cannot be judged
   */
  @NotNull
  private static P4kSourced<List<Double>> containers(
      @NotNull Facility facility,
      @NotNull P4kSourced<Map<P4kCargoShape, P4kValueOrigin>> containers) {
    Map<P4kCargoShape, P4kValueOrigin> shapes = containers.value();
    if (shapes == null || !facility.isJudged()) {
      return P4kSourced.absent();
    }
    Map<Double, P4kValueOrigin> sizes = new TreeMap<>();
    if (facility.holdsContainers()) {
      collectSizes(facility, shapes, sizes);
    }
    return joined(sizes, facility.origin());
  }

  /**
   * Adds the container sizes a grid takes.
   *
   * @param facility the grid
   * @param shapes the freight containers' shapes with their origin
   * @param sizes receives each size with the strictest origin of its shapes
   */
  private static void collectSizes(
      @NotNull Facility facility,
      @NotNull Map<P4kCargoShape, P4kValueOrigin> shapes,
      @NotNull Map<Double, P4kValueOrigin> sizes) {
    shapes.forEach((shape, origin) -> {
      if (facility.takes(shape.box())) {
        sizes.merge(shape.scu(), origin, P4kValueOrigin::and);
      }
    });
  }

  /**
   * Joins the collected sizes.
   *
   * @param sizes the sizes, ascending, with the origin of their shapes
   * @param grids the strictest origin of the grids they were judged by
   * @return the sizes with the strictest origin of the grids and shapes
   */
  @NotNull
  private static P4kSourced<List<Double>> joined(
      @NotNull Map<Double, P4kValueOrigin> sizes, @NotNull P4kValueOrigin grids) {
    P4kValueOrigin origin = sizes.values().stream().reduce(grids, P4kValueOrigin::and);
    return new P4kSourced<>(List.copyOf(sizes.keySet()), origin);
  }

  /**
   * Reads a grid's capacity.
   *
   * @param row the {@code configurations.facilities} row
   * @return the capacity in SCU; a cell that is stated but holds no finite number of at least zero
   *     is unreadable, and a row without a capacity does not tell it
   */
  @NotNull
  private static P4kComponentValue<Double> capacity(@NotNull JsonNode row) {
    boolean untold = !row.has("capacity");
    JsonNode cell = P4kReducedCells.child(row.get("capacity"), "scu");
    Double scu = P4kReducedCells.number(cell);
    if (scu == null || scu < 0) {
      return new P4kComponentValue<>(
          null,
          P4kValueOrigin.ENCRYPTED,
          untold || P4kReducedCells.isUnstated(cell) ? Set.of() : Set.of(CAPACITY),
          untold);
    }
    return new P4kComponentValue<>(scu, P4kReducedCells.strictest(cell), Set.of());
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
   *     without a smallest permitted item size has no lower limit; {@link #OTHER} for one of no
   *     kind and {@link #UNNAMED} for a kind that cannot be read, that the row lacks or that the
   *     Basetool does not know
   */
  @NotNull
  private static Facility facility(@NotNull JsonNode row) {
    P4kSourced<String> kind = P4kReducedCells.sourcedText(row.get(KIND));
    if (kind.gap() == P4kGap.UNSTATED) {
      return OTHER;
    }
    if (!CARGO_GRID.equals(kind.value())) {
      return UNNAMED;
    }
    JsonNode minimum = row.get(MINIMUM);
    JsonNode maximum = row.get(MAXIMUM);
    JsonNode interior = row.get(INTERIOR);
    JsonNode miningOnly = row.get(MINING_ONLY);
    P4kValueOrigin origin =
        P4kReducedCells.strictest(maximum)
            .and(P4kReducedCells.strictest(interior))
            .and(P4kReducedCells.strictest(miningOnly));
    boolean minimumStated = P4kReducedCells.gap(minimum) == P4kGap.UNREADABLE;
    if (minimumStated) {
      origin = origin.and(P4kReducedCells.strictest(minimum));
    }
    Set<String> unreadable = new HashSet<>();
    for (String field : List.of(MINIMUM, MAXIMUM, INTERIOR)) {
      unreadable.addAll(unreadable(row.get(field), field, P4kCargoBox::read));
    }
    unreadable.addAll(unreadable(miningOnly, MINING_ONLY, P4kReducedCells::bool));
    boolean untold =
        Stream.of(MINIMUM, MAXIMUM, INTERIOR, MINING_ONLY).anyMatch(field -> !row.has(field));
    P4kCargoBox lowerLimit = P4kCargoBox.read(minimum);
    return new Facility(
        true,
        capacity(row),
        lowerLimit,
        minimum == null || (minimumStated && lowerLimit == null),
        P4kCargoBox.read(maximum),
        P4kCargoBox.read(interior),
        P4kReducedCells.sourcedBool(miningOnly),
        Set.copyOf(unreadable),
        untold,
        origin);
  }

  /**
   * Lists what of a field cannot be read.
   *
   * @param node the field's cell, or {@code null}
   * @param field the field
   * @param reader reads the value, {@code null} when it has another form
   * @return the paths of the unreadable cells, the field itself for a value of another form
   */
  @NotNull
  private static Set<String> unreadable(
      @Nullable JsonNode node, @NotNull String field, @NotNull Function<JsonNode, ?> reader) {
    Set<String> paths = P4kReducedCells.unreadable(node, field);
    return paths.isEmpty() && P4kReducedCells.isUnusable(node, reader) ? Set.of(field) : paths;
  }
}
