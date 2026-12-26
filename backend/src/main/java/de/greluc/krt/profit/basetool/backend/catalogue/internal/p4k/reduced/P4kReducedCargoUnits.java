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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Reads an amount of cargo in the units p4kx writes for a resource container's capacity and a cargo
 * item's occupancy volume: {@code standardCargoUnit} in SCU, {@code centiCargoUnit} in hundredths
 * and {@code microCargoUnit} in millionths of an SCU.
 */
final class P4kReducedCargoUnits {

  /** The unit kind of an amount in SCU. */
  private static final String STANDARD = "standardCargoUnit";

  /** The unit kind of an amount in hundredths of an SCU. */
  private static final String CENTI = "centiCargoUnit";

  /** The unit kind of an amount in millionths of an SCU. */
  private static final String MICRO = "microCargoUnit";

  /** The unit kind of an amount the source leaves open. */
  private static final String BASE = "base";

  /** Hundredths of an SCU per SCU. */
  private static final double CENTI_PER_SCU = 100.0;

  /** Millionths of an SCU per SCU. */
  private static final double MICRO_PER_SCU = 1_000_000.0;

  /** Non-instantiable holder of static helpers. */
  private P4kReducedCargoUnits() {}

  /**
   * Reads an amount cell into SCU.
   *
   * @param cell the amount's cell, e.g. a container's {@code capacity}, or {@code null}
   * @return the amount in SCU, or {@code null} for a unit without an amount ({@value #BASE}), an
   *     unknown unit and an amount that is no number of its unit
   */
  @Nullable
  static Double scu(@Nullable JsonNode cell) {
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
   * Tells why a cell states no amount.
   *
   * @param cell the cell {@link #scu} reads nothing from, or {@code null}
   * @return the gap; a unit without an amount states none
   */
  @NotNull
  static P4kGap gap(@Nullable JsonNode cell) {
    return BASE.equals(P4kReducedCells.text(P4kReducedCells.value(cell).get("kind")))
        ? P4kGap.UNSTATED
        : P4kReducedCells.gap(cell);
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
