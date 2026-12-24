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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.math.BigDecimal;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Normalized vehicle capacities and durability with the Wiki's source build; the fuel capacity
 * (REQ-P4K-031) and the container sizes (REQ-P4K-104) come from the P4K import.
 *
 * @param inventoryScu internal inventory capacity in SCU
 * @param oreCapacityScu raw ore capacity in SCU
 * @param medicalTier medical facility tier
 * @param hullHealth hull durability
 * @param shieldHealth total shield health
 * @param fuelHydrogenScu hydrogen fuel capacity of the default loadout in SCU
 * @param fuelQuantumScu quantum fuel capacity of the default loadout in SCU
 * @param craftingScu storage of workbenches and fabricators in SCU
 * @param miningScu storage of mined material in SCU
 * @param cargoContainerScu the container sizes in SCU the freight grids take, ascending; empty for
 *     a vehicle without a freight grid that holds containers, {@code null} when unknown
 * @param gameVersion the Wiki's source build
 */
public record ShipCatalogueFacts(
    @Nullable Double inventoryScu,
    @Nullable Double oreCapacityScu,
    @Nullable Integer medicalTier,
    @Nullable Double hullHealth,
    @Nullable Double shieldHealth,
    @Nullable Double fuelHydrogenScu,
    @Nullable Double fuelQuantumScu,
    @Nullable BigDecimal craftingScu,
    @Nullable BigDecimal miningScu,
    @Nullable List<Double> cargoContainerScu,
    @Nullable String gameVersion) {

  /**
   * Copies the container sizes.
   *
   * @param inventoryScu internal inventory capacity in SCU
   * @param oreCapacityScu raw ore capacity in SCU
   * @param medicalTier medical facility tier
   * @param hullHealth hull durability
   * @param shieldHealth total shield health
   * @param fuelHydrogenScu hydrogen fuel capacity of the default loadout in SCU
   * @param fuelQuantumScu quantum fuel capacity of the default loadout in SCU
   * @param craftingScu storage of workbenches and fabricators in SCU
   * @param miningScu storage of mined material in SCU
   * @param cargoContainerScu the container sizes in SCU, or {@code null} when unknown
   * @param gameVersion the Wiki's source build
   */
  public ShipCatalogueFacts {
    cargoContainerScu = cargoContainerScu == null ? null : List.copyOf(cargoContainerScu);
  }

  /**
   * Projects only scalar catalogue fields without loading a relationship.
   *
   * @param ship catalogue vehicle
   * @return normalized capacities and durability
   */
  public static ShipCatalogueFacts of(@NotNull ShipType ship) {
    return new ShipCatalogueFacts(
        ship.getVehicleInventoryScu(),
        ship.getOreCapacity(),
        ship.getMaxMedicalTier(),
        ship.getHealth(),
        ship.getShieldHp(),
        ship.getFuelHydrogen(),
        ship.getFuelQuantum(),
        ship.getCraftingScu(),
        ship.getMiningScu(),
        ship.getCargoContainerScu(),
        ship.getScwikiGameVersionSeen());
  }
}
