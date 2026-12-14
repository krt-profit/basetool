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
 * whose mounts changed, an item without a value losing its rows, and a complete item kind also
 * removes the rows of items it no longer lists. Any other run keeps the stored rows. Every run
 * reports the count fields the import does not know.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class P4kDefaultMountReconciler {

  /** The most new rows one flush writes before they leave the persistence context. */
  private static final int WRITE_BATCH = 500;

  private final GameItemDefaultMountRepository mountRepository;
  private final EntityManager entityManager;

  /**
   * Reconciles the default mounts of a run; items must be reconciled first. A preview reports the
   * unknown states and writes nothing.
   *
   * @param catalogue the catalogue, for its items and their completeness
   * @param context the run
   */
  void reconcile(@NotNull P4kCatalogue catalogue, @NotNull P4kImportContext context) {
    catalogue.items().forEach(item -> reportUnknownStates(item, context));
    if (!context.isApply() || !catalogue.head().isComplete(P4kCatalogue.DEFAULT_MOUNTS)) {
      return;
    }
    P4kRowIds items = P4kRowIds.load(entityManager, P4kKind.ITEM, context);
    Map<UUID, Map<UUID, Mounts>> stored = storedMounts();
    Map<UUID, Map<UUID, Mounts>> listed = new LinkedHashMap<>();
    for (P4kItemDto item : catalogue.items()) {
      UUID itemId = items.id(item.guid());
      if (itemId != null && !listed.containsKey(itemId)) {
        listed.put(itemId, mountsByVehicle(item.defaultMounts()));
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
    write(fresh);
    log.info(
        "P4K default mounts stored: rows of {} items deleted, {} rows written",
        outdated.size(),
        fresh.size());
  }

  /**
   * Reports each count field of an item's value the import does not know, once per field.
   *
   * @param item the catalogue item
   * @param context the run
   */
  private static void reportUnknownStates(
      @NotNull P4kItemDto item, @NotNull P4kImportContext context) {
    P4kDefaultMounts mounts = item.defaultMounts();
    if (mounts == null) {
      return;
    }
    mounts.unknownStates().stream()
        .sorted()
        .forEach(state ->
            context.getReport().unknownValue(P4kKind.ITEM, item, P4kDefaultMounts.FIELD, state));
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
    Map<UUID, Mounts> byVehicle = new HashMap<>();
    if (mounts == null) {
      return byVehicle;
    }
    for (P4kVehicleMounts vehicle : mounts.vehicles()) {
      UUID guid = P4kGuids.parse(vehicle.vehicleGuid());
      if (guid != null && (vehicle.editable() > 0 || vehicle.fixed() > 0)) {
        byVehicle.merge(
            guid, new Mounts(vehicle.editable(), vehicle.fixed(), mounts.origin()), Mounts::plus);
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
   * Persists new rows in flushes of at most {@value #WRITE_BATCH}, each detached afterwards so the
   * persistence context stays small.
   *
   * @param rows the rows to insert
   */
  private void write(@NotNull List<GameItemDefaultMount> rows) {
    for (int from = 0; from < rows.size(); from += WRITE_BATCH) {
      List<GameItemDefaultMount> batch =
          rows.subList(from, Math.min(rows.size(), from + WRITE_BATCH));
      batch.forEach(entityManager::persist);
      entityManager.flush();
      batch.forEach(entityManager::detach);
    }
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
