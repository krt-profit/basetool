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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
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

  /** The unit kind of a capacity in SCU. */
  private static final String STANDARD = "standardCargoUnit";

  /** The unit kind of a capacity in hundredths of an SCU. */
  private static final String CENTI = "centiCargoUnit";

  /** The unit kind of a capacity in millionths of an SCU. */
  private static final String MICRO = "microCargoUnit";

  /** Hundredths of an SCU per SCU. */
  private static final double CENTI_PER_SCU = 100.0;

  /** Millionths of an SCU per SCU. */
  private static final double MICRO_PER_SCU = 1_000_000.0;

  /** The summed capacity in SCU of each owner's readable containers, by owner GUID. */
  private final Map<String, Double> capacities = new HashMap<>();

  /** The strictest origin of each owner's readable containers, by owner GUID. */
  private final Map<String, P4kValueOrigin> origins = new HashMap<>();

  /** The owners with a container whose capacity is unreadable. */
  private final Set<String> unreadable = new HashSet<>();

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
    Double scu = scu(capacity);
    if (scu == null || scu <= 0) {
      unreadable.add(owner);
      return;
    }
    capacities.merge(owner, scu, Double::sum);
    origins.merge(owner, P4kReducedCells.strictest(capacity), P4kValueOrigin::and);
  }

  /**
   * Returns the capacity of a fuel tank.
   *
   * @param guid the item GUID
   * @return the capacity in SCU with its origin; the absent value for an item with a container
   *     whose capacity is unreadable, {@code null} for one without containers
   */
  @Nullable
  P4kSourced<Double> capacity(@NotNull String guid) {
    if (unreadable.contains(guid)) {
      return P4kSourced.absent();
    }
    Double scu = capacities.get(guid);
    return scu == null
        ? null
        : new P4kSourced<>(scu, origins.getOrDefault(guid, P4kValueOrigin.ENCRYPTED));
  }

  /**
   * Reads a capacity cell into SCU.
   *
   * @param cell the {@code capacity} cell, or {@code null}
   * @return the capacity in SCU, or {@code null} for a unit without an amount or an unknown one
   */
  @Nullable
  private static Double scu(@Nullable JsonNode cell) {
    JsonNode value = P4kReducedCells.value(cell);
    String kind = P4kReducedCells.text(value.get("kind"));
    if (kind == null) {
      return null;
    }
    return switch (kind) {
      case STANDARD -> P4kReducedCells.number(value.get("standardCargoUnits"));
      case CENTI -> scaled(value.get("centiSCU"), CENTI_PER_SCU);
      case MICRO -> scaled(value.get("microSCU"), MICRO_PER_SCU);
      default -> null;
    };
  }

  /**
   * Converts a whole amount of a fraction of an SCU into SCU.
   *
   * @param cell the amount's cell, or {@code null}
   * @param perScu the fractions per SCU
   * @return the amount in SCU, or {@code null} when the cell holds no whole number
   */
  @Nullable
  private static Double scaled(@Nullable JsonNode cell, double perScu) {
    Long amount = P4kReducedCells.whole(cell);
    return amount == null ? null : amount / perScu;
  }
}
