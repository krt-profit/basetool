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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import jakarta.persistence.EntityManager;
import java.util.Set;
import java.util.UUID;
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
@Component
class P4kFuelCapacityReconciler
    extends P4kItemRowReconciler<GameItemFuelCapacity, P4kFuelCapacityReconciler.Capacity> {

  /** The catalogue field an unreadable capacity is reported under. */
  static final String FIELD = "resourceContainers.capacity";

  /**
   * Wires the reconciler to its table.
   *
   * @param capacityRepository the stored capacities
   * @param entityManager the run's entity manager
   */
  P4kFuelCapacityReconciler(
      @NotNull GameItemFuelCapacityRepository capacityRepository,
      @NotNull EntityManager entityManager) {
    super(capacityRepository, entityManager, "fuel tank capacities");
  }

  @Override
  boolean listsEveryValue(@NotNull P4kCatalogueHead head) {
    return head.isComplete(P4kCatalogue.FUEL_TANKS);
  }

  @Override
  @NotNull
  P4kItemReading<Capacity> read(@NotNull P4kItemDto item) {
    P4kSourced<Double> capacity = item.fuelCapacityScu();
    if (capacity == null) {
      return new P4kItemReading.None<>();
    }
    Double scu = capacity.value();
    return scu == null
        ? new P4kItemReading.Unknown<>(Set.of(FIELD))
        : new P4kItemReading.Stated<>(new Capacity(scu, capacity.origin()));
  }

  @Override
  @NotNull
  UUID itemId(@NotNull GameItemFuelCapacity row) {
    return row.getGameItemId();
  }

  @Override
  boolean holds(@NotNull GameItemFuelCapacity row, @NotNull Capacity capacity) {
    return Double.compare(row.getCapacityScu(), capacity.scu()) == 0
        && row.getP4kValueOrigin() == capacity.origin();
  }

  @Override
  @NotNull
  GameItemFuelCapacity create(@NotNull UUID itemId, @NotNull Capacity capacity) {
    return new GameItemFuelCapacity(itemId, capacity.scu(), capacity.origin());
  }

  /**
   * A fuel tank's readable capacity.
   *
   * @param scu the capacity in SCU
   * @param origin the capacity's origin (REQ-P4K-085)
   */
  record Capacity(double scu, @NotNull P4kValueOrigin origin) {}
}
