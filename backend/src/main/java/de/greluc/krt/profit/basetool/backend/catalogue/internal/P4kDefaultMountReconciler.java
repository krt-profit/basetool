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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kRecordCorrections;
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
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Keeps {@code game_item_default_mount} in step with the catalogue's {@code
 * items[].defaultMountEditability} (REQ-P4K-084): one row per item and vehicle with an editable or
 * a fixed mount. An item without a value loses its rows, one with an unreadable value keeps them
 * but for the vehicles a correction changes. Every run reports the count fields the import does not
 * know and the values it cannot read.
 */
@Component
class P4kDefaultMountReconciler extends P4kItemListReconciler<P4kDefaultMountReconciler.Mounts> {

  /** The place a correction of an item's mounts reaches. */
  static final String VEHICLES = "defaultMounts.vehicles";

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
    super(entityManager, P4kCatalogue.DEFAULT_MOUNTS);
    this.mountRepository = mountRepository;
  }

  @Override
  void report(@NotNull P4kItemDto item, @NotNull P4kImportContext context) {
    P4kDefaultMounts mounts = item.defaultMounts();
    if (mounts == null) {
      return;
    }
    if (mounts.unreadable()) {
      context.getReport().unreadable(P4kKind.ITEM, item, P4kDefaultMounts.FIELD);
    }
    mounts.unknownStates().stream()
        .sorted()
        .forEach(state ->
            context.getReport().unknownValue(P4kKind.ITEM, item, P4kDefaultMounts.FIELD, state));
  }

  @Override
  @NotNull
  Listing<Mounts> listing(
      @NotNull P4kItemDto item,
      @NotNull List<Mounts> stored,
      @NotNull P4kRecordCorrections corrections) {
    P4kDefaultMounts mounts = item.defaultMounts();
    boolean corrected = corrections.reach(VEHICLES);
    if (mounts == null) {
      return new Listing<>(List.of(), true, corrected);
    }
    if (!mounts.unreadable()) {
      return new Listing<>(byVehicle(mounts.vehicles(), mounts.origin()), true, corrected);
    }
    List<P4kVehicleMounts> vehicles =
        corrections.settle(
            VEHICLES,
            mounts.vehicles(),
            stored.stream().map(Mounts::stated).toList(),
            P4kVehicleMounts.class,
            vehicle -> P4kGuids.parse(vehicle.vehicleGuid()));
    return new Listing<>(byVehicle(vehicles, null), false, corrected);
  }

  /**
   * Sums an item's mounts per vehicle GUID, keeping only the vehicles with an editable or a fixed
   * mount.
   *
   * @param vehicles the mounts per breakdown row
   * @param origin the origin of the item's mounts value, or {@code null} for unattested mounts
   * @return the mounts per vehicle, ordered
   */
  @NotNull
  private List<Mounts> byVehicle(
      @NotNull List<P4kVehicleMounts> vehicles, @Nullable P4kValueOrigin origin) {
    Map<UUID, Mounts> byVehicle = new HashMap<>();
    for (P4kVehicleMounts vehicle : vehicles) {
      UUID guid = P4kGuids.parse(vehicle.vehicleGuid());
      if (guid != null && (vehicle.editable() > 0 || vehicle.fixed() > 0)) {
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
      stored
          .computeIfAbsent(row.getGameItemId(), _ -> new ArrayList<>())
          .add(
              new Mounts(
                  row.getVehicleGuid(),
                  row.getEditableMounts(),
                  row.getFixedMounts(),
                  row.getP4kValueOrigin()));
    }
    stored.replaceAll((_, mounts) -> ordered(mounts));
    return stored;
  }

  @Override
  @NotNull
  List<Mounts> ordered(@NotNull List<Mounts> rows) {
    return rows.stream().sorted(Comparator.comparing(Mounts::vehicle)).toList();
  }

  @Override
  @NotNull
  Object key(@NotNull Mounts row) {
    return row.vehicle();
  }

  @Override
  @NotNull
  Mounts unattested(@NotNull Mounts row) {
    return row.withOrigin(null);
  }

  @Override
  @NotNull
  Object entity(@NotNull UUID itemId, @NotNull Mounts row) {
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
     * Returns the mounts as the catalogue states them.
     *
     * @return the breakdown row
     */
    @NotNull
    private P4kVehicleMounts stated() {
      return new P4kVehicleMounts(vehicle.toString(), editable, fixed);
    }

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
