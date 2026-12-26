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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kDefaultMounts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGuids;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kVehicleMounts;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Keeps {@code game_item_default_mount} in step with the catalogue's {@code
 * items[].defaultMountEditability} (REQ-P4K-084): one row per item and vehicle with an editable or
 * a fixed mount. An item without a value loses its rows, one with an unreadable value keeps them.
 * Every run reports the count fields the import does not know and the values it cannot read.
 */
@Component
class P4kDefaultMountReconciler
    extends P4kItemListReconciler<P4kVehicleMounts, P4kDefaultMountReconciler.Mounts> {

  /** The mounts of an item. */
  private static final Table<P4kVehicleMounts> TABLE =
      new Table<>(
          P4kCatalogue.DEFAULT_MOUNTS,
          P4kCatalogue.DEFAULT_MOUNTS,
          "defaultMounts.vehicles",
          P4kVehicleMounts.class,
          false);

  private final GameItemDefaultMountRepository mountRepository;

  /**
   * Wires the reconciler to its table.
   *
   * @param mountRepository the stored mounts
   * @param entityManager the run's entity manager
   */
  P4kDefaultMountReconciler(
      @NotNull GameItemDefaultMountRepository mountRepository,
      @NotNull EntityManager entityManager) {
    super(entityManager, TABLE);
    this.mountRepository = mountRepository;
  }

  @Override
  void report(@NotNull P4kItemDto item, @NotNull P4kImportContext context) {
    P4kDefaultMounts mounts = item.defaultMounts();
    if (mounts == null) {
      return;
    }
    if (!isUsable(mounts)) {
      context.getReport().unreadable(P4kKind.ITEM, item, P4kDefaultMounts.FIELD);
    }
    mounts.unknownStates().stream()
        .sorted()
        .forEach(state ->
            context.getReport().unknownValue(P4kKind.ITEM, item, P4kDefaultMounts.FIELD, state));
  }

  @Override
  @Nullable
  List<Mounts> rows(@NotNull P4kItemDto item) {
    P4kDefaultMounts mounts = item.defaultMounts();
    if (mounts == null) {
      return List.of();
    }
    return isUsable(mounts) ? byVehicle(mounts.vehicles(), mounts.origin()) : null;
  }

  /**
   * Whether the mounts can be stored: all of them could be read and a row holds the sum of each
   * vehicle.
   *
   * @param mounts the mounts
   * @return {@code false} when the stored rows stay
   */
  private boolean isUsable(@NotNull P4kDefaultMounts mounts) {
    return !mounts.unreadable() && conflicts(mounts.vehicles()) == 0;
  }

  @Override
  @NotNull
  P4kVehicleMounts entry(@NotNull Mounts row) {
    return new P4kVehicleMounts(row.vehicle().toString(), row.editable(), row.fixed());
  }

  @Override
  @NotNull
  List<Mounts> unattestedRows(@NotNull List<P4kVehicleMounts> entries) {
    return byVehicle(entries, null);
  }

  /**
   * Whether a vehicle has a row: it needs an editable or a fixed mount.
   *
   * @param entry the mounts of a vehicle
   * @return {@code false} for a vehicle with neither
   */
  @Override
  boolean isStored(@NotNull P4kVehicleMounts entry) {
    return entry.editable() > 0 || entry.fixed() > 0;
  }

  /**
   * Counts the vehicles whose summed mounts exceed what a row holds.
   *
   * @param entries the mounts per breakdown row
   * @return the vehicles
   */
  @Override
  int conflicts(@NotNull List<P4kVehicleMounts> entries) {
    return exceeding(entries, P4kVehicleMounts::editable)
        + exceeding(entries, P4kVehicleMounts::fixed);
  }

  private int exceeding(
      @NotNull List<P4kVehicleMounts> entries, @NotNull ToLongFunction<P4kVehicleMounts> count) {
    return (int)
        entries.stream()
            .collect(Collectors.groupingBy(this::key, Collectors.summingLong(count)))
            .values()
            .stream()
            .filter(sum -> sum > Integer.MAX_VALUE)
            .count();
  }

  @Override
  @NotNull
  Object key(@NotNull P4kVehicleMounts entry) {
    return String.valueOf(P4kGuids.parse(entry.vehicleGuid()));
  }

  /**
   * Sums an item's mounts per vehicle GUID, keeping only the vehicles with an editable or a fixed
   * mount.
   *
   * @param vehicles the mounts per breakdown row
   * @param origin the origin of the item's mounts value, {@code null} for unattested rows
   * @return the mounts per vehicle, ordered
   */
  @NotNull
  private List<Mounts> byVehicle(
      @NotNull List<P4kVehicleMounts> vehicles, @Nullable P4kValueOrigin origin) {
    Map<UUID, Mounts> byVehicle = new HashMap<>();
    for (P4kVehicleMounts vehicle : vehicles) {
      UUID guid = P4kGuids.parse(vehicle.vehicleGuid());
      if (guid != null && isStored(vehicle)) {
        byVehicle.merge(
            guid, new Mounts(guid, vehicle.editable(), vehicle.fixed(), origin), Mounts::plus);
      }
    }
    return ordered(List.copyOf(byVehicle.values()));
  }

  @Override
  @NotNull
  Map<UUID, List<Mounts>> storedRows() {
    Map<UUID, List<Mounts>> stored = new HashMap<>();
    for (GameItemDefaultMountRepository.StoredMount row : mountRepository.findAllMounts()) {
      stored.computeIfAbsent(row.getGameItemId(), _ -> new ArrayList<>()).add(read(row));
    }
    stored.replaceAll((_, mounts) -> ordered(mounts));
    return stored;
  }

  @Override
  @NotNull
  List<Mounts> storedRows(@NotNull UUID itemId) {
    return ordered(
        mountRepository.findMounts(itemId).stream().map(P4kDefaultMountReconciler::read).toList());
  }

  @NotNull
  private static Mounts read(@NotNull GameItemDefaultMountRepository.StoredMount row) {
    return new Mounts(
        row.getVehicleGuid(),
        row.getEditableMounts(),
        row.getFixedMounts(),
        row.getP4kValueOrigin());
  }

  @Override
  @NotNull
  List<Mounts> ordered(@NotNull List<Mounts> rows) {
    return rows.stream().sorted(Comparator.comparing(Mounts::vehicle)).toList();
  }

  @Override
  @NotNull
  Mounts unattested(@NotNull Mounts row) {
    return row.withOrigin(null);
  }

  @Override
  @NotNull
  Object entity(@NotNull UUID itemId, int position, @NotNull Mounts row) {
    return new GameItemDefaultMount(
        itemId, row.vehicle(), row.editable(), row.fixed(), row.origin());
  }

  @Override
  void deleteByItems(@NotNull List<UUID> itemIds) {
    mountRepository.deleteByItems(itemIds);
  }

  /**
   * The mounts of an item on one vehicle, with their origin; a changed origin rewrites the item's
   * rows like changed counts (REQ-P4K-085).
   *
   * @param vehicle the vehicle's P4K GUID
   * @param editable the mounts on a port flagged editable
   * @param fixed the mounts on a port flagged uneditable
   * @param origin the origin of the item's mounts value, {@code null} for an unattested row
   */
  record Mounts(
      @NotNull UUID vehicle, int editable, int fixed, @With @Nullable P4kValueOrigin origin) {

    /**
     * Adds the mounts of another breakdown row of the same vehicle GUID, which comes from the same
     * value and so has the same origin.
     *
     * @param other the other row's mounts
     * @return the summed mounts
     * @throws ArithmeticException when a sum overflows an {@code int}
     */
    @NotNull
    private Mounts plus(@NotNull Mounts other) {
      return new Mounts(
          vehicle,
          Math.addExact(editable, other.editable),
          Math.addExact(fixed, other.fixed),
          origin);
    }
  }
}
