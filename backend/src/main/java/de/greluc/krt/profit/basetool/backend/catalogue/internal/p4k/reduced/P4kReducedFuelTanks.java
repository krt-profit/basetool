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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.HashMap;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Reads the capacity of each fuel tank from {@code configurations.resourceContainers}, the resource
 * containers p4kx selects on fuel tank Records (REQ-P4K-100). The containers of one owner add up;
 * an owner with a container whose capacity is no positive amount of a known unit states none.
 */
final class P4kReducedFuelTanks {

  /** The dataset this part reads. */
  static final String CONTAINERS = "configurations.resourceContainers";

  /** The selection p4kx gives the containers: every container on a fuel tank Record. */
  static final String SELECTION = "fuelTankOwners";

  /** The summed capacity in SCU of each owner's readable containers, by owner GUID. */
  private final Map<String, Double> capacities = new HashMap<>();

  /** The strictest origin of each owner's readable containers, by owner GUID. */
  private final Map<String, P4kValueOrigin> origins = new HashMap<>();

  /** Why the capacity of a container is missing, by owner GUID. */
  private final Map<String, P4kGap> gaps = new HashMap<>();

  /**
   * Takes one container row.
   *
   * @param row the row
   */
  void accept(@NotNull JsonNode row) {
    String owner = P4kReducedCells.text(row.get("ownerGuid"));
    if (owner == null) {
      return;
    }
    JsonNode capacity = row.get("capacity");
    Double scu = P4kReducedCargoUnits.scu(capacity);
    if (scu == null || scu <= 0) {
      gaps.merge(owner, P4kReducedCargoUnits.gap(capacity), P4kReducedCells::joined);
      return;
    }
    capacities.merge(owner, scu, Double::sum);
    origins.merge(owner, P4kReducedCells.strictest(capacity), P4kValueOrigin::and);
  }

  /**
   * Returns the capacity of a fuel tank.
   *
   * @param guid the item GUID
   * @return the capacity in SCU with its origin; the gap of a container whose capacity is no
   *     positive amount, {@code null} for an item without containers
   */
  @Nullable
  P4kSourced<Double> capacity(@NotNull String guid) {
    P4kGap gap = gaps.get(guid);
    if (gap != null) {
      return P4kSourced.missing(gap);
    }
    Double scu = capacities.get(guid);
    return scu == null
        ? null
        : new P4kSourced<>(scu, origins.getOrDefault(guid, P4kValueOrigin.ENCRYPTED));
  }
}
