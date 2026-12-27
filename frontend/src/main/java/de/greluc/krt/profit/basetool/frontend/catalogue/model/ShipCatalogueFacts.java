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

package de.greluc.krt.profit.basetool.frontend.catalogue.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.math.BigDecimal;
import java.util.List;

/**
 * Normalized vehicle capacities and durability with the Wiki's source build; the fuel capacity and
 * the container sizes come from the P4K import.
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
 * @param gameVersion source build
 */
@DtoMirror
public record ShipCatalogueFacts(
    Double inventoryScu,
    Double oreCapacityScu,
    Integer medicalTier,
    Double hullHealth,
    Double shieldHealth,
    Double fuelHydrogenScu,
    Double fuelQuantumScu,
    BigDecimal craftingScu,
    BigDecimal miningScu,
    List<Double> cargoContainerScu,
    String gameVersion) {}
