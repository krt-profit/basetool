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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Keeps {@code game_item_fuel_capacity} in step with the catalogue's fuel tank capacities
 * (REQ-P4K-100). An APPLY writes only while the catalogue lists every fuel tank's containers
 * ({@link P4kCatalogue#FUEL_TANKS}): it stores each listed item's changed capacity, removes the row
 * of a listed item without containers, keeps the row of one whose capacity is unreadable, and a
 * complete item kind also removes the rows of items it no longer lists. Any other run keeps the
 * stored rows. Every run reports an unreadable capacity as an unknown value of the item.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class P4kFuelCapacityReconciler {

  /** The catalogue field an unreadable capacity is reported under. */
  static final String FIELD = "resourceContainers.capacity";

  /** The value an unreadable capacity is reported with. */
  static final String UNREADABLE = "unreadable";

  private final GameItemFuelCapacityRepository capacityRepository;
  private final EntityManager entityManager;

  /**
   * Reconciles the fuel tank capacities of a run; items must be reconciled first. Every run reports
   * each tank whose capacity is unreadable, a preview writes nothing.
   *
   * @param catalogue the catalogue, for its items and their completeness
   * @param context the run
   */
  void reconcile(@NotNull P4kCatalogue catalogue, @NotNull P4kImportContext context) {
    for (P4kItemDto item : catalogue.items()) {
      P4kSourced<Double> capacity = item.fuelCapacityScu();
      if (capacity != null && capacity.value() == null) {
        context.getReport().unknownValue(P4kKind.ITEM, item, FIELD, UNREADABLE);
      }
    }
    if (!context.isApply() || !catalogue.head().isComplete(P4kCatalogue.FUEL_TANKS)) {
      return;
    }
    P4kRowIds items = P4kRowIds.load(entityManager, P4kKind.ITEM, context);
    Map<UUID, GameItemFuelCapacity> stored = new HashMap<>();
    capacityRepository.findAll().forEach(row -> stored.put(row.getGameItemId(), row));
    Set<UUID> listed = new HashSet<>();
    List<GameItemFuelCapacity> fresh = new ArrayList<>();
    List<GameItemFuelCapacity> outdated = new ArrayList<>();
    int changed = 0;
    for (P4kItemDto item : catalogue.items()) {
      UUID itemId = items.id(item.guid());
      if (itemId == null || !listed.add(itemId)) {
        continue;
      }
      GameItemFuelCapacity current = stored.get(itemId);
      P4kSourced<Double> capacity = item.fuelCapacityScu();
      if (capacity == null) {
        if (current != null) {
          outdated.add(current);
        }
        continue;
      }
      Double scu = capacity.value();
      if (scu == null) {
        continue;
      }
      if (current == null) {
        fresh.add(new GameItemFuelCapacity(itemId, scu, capacity.origin()));
      } else if (Double.compare(current.getCapacityScu(), scu) != 0
          || current.getP4kValueOrigin() != capacity.origin()) {
        current.setCapacityScu(scu);
        current.setP4kValueOrigin(capacity.origin());
        changed++;
      }
    }
    if (catalogue.head().isComplete(P4kKind.ITEM) && !catalogue.items().isEmpty()) {
      stored.forEach((itemId, row) -> {
        if (!listed.contains(itemId)) {
          outdated.add(row);
        }
      });
    }
    outdated.forEach(entityManager::remove);
    fresh.forEach(entityManager::persist);
    entityManager.flush();
    log.info(
        "P4K fuel tank capacities stored: {} written, {} changed, {} deleted",
        fresh.size(),
        changed,
        outdated.size());
  }
}
