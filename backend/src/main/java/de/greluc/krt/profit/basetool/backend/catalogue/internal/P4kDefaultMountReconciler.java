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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Keeps {@code game_item_default_mount} in step with the catalogue's {@code
 * items[].defaultMountEditability} (REQ-P4K-084). An APPLY writes only while the counts cover every
 * vehicle loadout ({@link P4kCatalogue#DEFAULT_MOUNTS}): it replaces the rows of each listed item
 * whose mounts changed, an item without a value losing its rows and one with an unreadable value
 * keeping them but for the vehicles a correction changes, and a complete item kind also removes the
 * rows of items it no longer lists. Any other run keeps the stored rows. Every run reports the
 * count fields the import does not know and the values it cannot read.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class P4kDefaultMountReconciler {

  /** The place a correction of an item's mounts reaches. */
  static final String VEHICLES = "defaultMounts.vehicles";

  private final GameItemDefaultMountRepository mountRepository;
  private final EntityManager entityManager;

  /**
   * Reconciles the default mounts of a run; items must be reconciled first. A preview reports the
   * unknown states and unreadable values and writes nothing.
   *
   * @param catalogue the catalogue, for its items and their completeness
   * @param context the run
   */
  void reconcile(@NotNull P4kCatalogue catalogue, @NotNull P4kImportContext context) {
    catalogue.items().forEach(item -> reportUnknown(item, context));
    if (!context.isApply() || !catalogue.head().isComplete(P4kCatalogue.DEFAULT_MOUNTS)) {
      return;
    }
    P4kRowIds items = P4kRowIds.load(entityManager, P4kKind.ITEM, context);
    Map<UUID, Map<UUID, Mounts>> stored = storedMounts();
    Map<UUID, Map<UUID, Mounts>> listed = new LinkedHashMap<>();
    for (P4kItemDto item : catalogue.items()) {
      UUID itemId = items.id(item.guid());
      if (itemId != null && !listed.containsKey(itemId)) {
        P4kDefaultMounts mounts = item.defaultMounts();
        listed.put(
            itemId,
            mounts != null && mounts.unreadable()
                ? kept(
                    mounts,
                    stored.getOrDefault(itemId, Map.of()),
                    context.corrections(P4kKind.ITEM, item.guid()))
                : mountsByVehicle(mounts));
      }
    }
    List<UUID> outdated = new ArrayList<>();
    List<GameItemDefaultMount> fresh = new ArrayList<>();
    listed.forEach((itemId, mounts) -> {
      Map<UUID, Mounts> current = stored.getOrDefault(itemId, Map.of());
      if (mounts.equals(current)) {
        return;
      }
      if (!current.isEmpty()) {
        outdated.add(itemId);
      }
      mounts.forEach((vehicle, counts) ->
          fresh.add(
              new GameItemDefaultMount(
                  itemId, vehicle, counts.editable(), counts.fixed(), counts.origin())));
    });
    if (catalogue.head().isComplete(P4kKind.ITEM) && !catalogue.items().isEmpty()) {
      stored.keySet().stream().filter(itemId -> !listed.containsKey(itemId)).forEach(outdated::add);
    }
    P4kLinkDiff.inChunks(outdated, mountRepository::deleteByItems);
    P4kRowBatches.persist(entityManager, fresh);
    log.info(
        "P4K default mounts stored: rows of {} items deleted, {} rows written",
        outdated.size(),
        fresh.size());
  }

  /**
   * Reports an item's value the catalogue cannot read, and each of its count fields the import does
   * not know once.
   *
   * @param item the catalogue item
   * @param context the run
   */
  private static void reportUnknown(@NotNull P4kItemDto item, @NotNull P4kImportContext context) {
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

  /**
   * Returns the mounts an item with an unreadable value keeps: the stored ones, corrected where a
   * correction reaches them.
   *
   * @param mounts the item's corrected value
   * @param stored the stored mounts per vehicle GUID
   * @param corrections the corrections the run laid over the item
   * @return the mounts per vehicle GUID; an unchanged vehicle keeps its stored origin
   */
  @NotNull
  private static Map<UUID, Mounts> kept(
      @NotNull P4kDefaultMounts mounts,
      @NotNull Map<UUID, Mounts> stored,
      @NotNull P4kRecordCorrections corrections) {
    if (!corrections.reach(VEHICLES)) {
      return stored;
    }
    List<P4kVehicleMounts> vehicles =
        corrections.settle(
            VEHICLES,
            mounts.vehicles(),
            stored.entrySet().stream()
                .map(entry ->
                    new P4kVehicleMounts(
                        entry.getKey().toString(),
                        entry.getValue().editable(),
                        entry.getValue().fixed()))
                .toList(),
            P4kVehicleMounts.class,
            vehicle -> P4kGuids.parse(vehicle.vehicleGuid()));
    Map<UUID, Mounts> corrected = mountsByVehicle(vehicles, mounts.origin());
    corrected.replaceAll((vehicle, counts) -> {
      Mounts before = stored.get(vehicle);
      return before != null && counts.sameCounts(before) ? before : counts;
    });
    return corrected;
  }

  /**
   * Sums an item's mounts per vehicle GUID, keeping only the vehicles with an editable or a fixed
   * mount.
   *
   * @param mounts the item's mounts, or {@code null} when the catalogue states none
   * @return the mounts per vehicle GUID; empty for {@code null}
   */
  @NotNull
  private static Map<UUID, Mounts> mountsByVehicle(@Nullable P4kDefaultMounts mounts) {
    return mounts == null ? Map.of() : mountsByVehicle(mounts.vehicles(), mounts.origin());
  }

  @NotNull
  private static Map<UUID, Mounts> mountsByVehicle(
      @NotNull List<P4kVehicleMounts> vehicles, @NotNull P4kValueOrigin origin) {
    Map<UUID, Mounts> byVehicle = new HashMap<>();
    for (P4kVehicleMounts vehicle : vehicles) {
      UUID guid = P4kGuids.parse(vehicle.vehicleGuid());
      if (guid != null && (vehicle.editable() > 0 || vehicle.fixed() > 0)) {
        byVehicle.merge(
            guid, new Mounts(vehicle.editable(), vehicle.fixed(), origin), Mounts::plus);
      }
    }
    return byVehicle;
  }

  /**
   * Reads the stored rows, grouped by item and vehicle.
   *
   * @return the mounts per item and vehicle GUID
   */
  @NotNull
  private Map<UUID, Map<UUID, Mounts>> storedMounts() {
    Map<UUID, Map<UUID, Mounts>> stored = new HashMap<>();
    for (GameItemDefaultMountRepository.StoredMount row : mountRepository.findAllMounts()) {
      stored
          .computeIfAbsent(row.getGameItemId(), _ -> new HashMap<>())
          .put(
              row.getVehicleGuid(),
              new Mounts(row.getEditableMounts(), row.getFixedMounts(), row.getP4kValueOrigin()));
    }
    return stored;
  }

  /**
   * The mounts of an item on one vehicle, with their origin; a changed origin rewrites the item's
   * rows like changed counts (REQ-P4K-085).
   *
   * @param editable the mounts on a port flagged editable
   * @param fixed the mounts on a port flagged uneditable
   * @param origin the origin of the item's mounts value, {@code null} for a row no APPLY attested
   */
  private record Mounts(int editable, int fixed, @Nullable P4kValueOrigin origin) {

    /**
     * Whether another row holds the same counts, whatever its origin.
     *
     * @param other the other row's mounts
     * @return {@code true} when both counts are equal
     */
    private boolean sameCounts(@NotNull Mounts other) {
      return editable == other.editable && fixed == other.fixed;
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
          Math.addExact(editable, other.editable), Math.addExact(fixed, other.fixed), origin);
    }
  }
}
