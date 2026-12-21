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

package de.greluc.krt.profit.basetool.backend.exchange.internal.catalog;

import java.util.Arrays;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.Nullable;

/**
 * The vehicle kinds a row of the catalogue domain {@code ships} names on the wire
 * (catalog-ships.schema.json, REQ-CATX-010, REQ-CATX-024).
 */
enum ExchangeCatalogVehicleKind {

  /** A spaceship. */
  SPACESHIP,

  /** A ground vehicle. */
  GROUND_VEHICLE,

  /** An exosuit. */
  EXOSUIT,

  /** A kind the catalogue holds that the wire does not name. */
  UNKNOWN;

  /**
   * Maps the catalogue's vehicle kind to its wire name.
   *
   * @param kind the name of the catalogue's vehicle kind, or {@code null}
   * @return the wire name, {@code UNKNOWN} for a kind the wire does not name, or {@code null} when
   *     the catalogue holds none
   */
  @Nullable
  @Contract("null -> null; !null -> !null")
  static String wireNameOf(@Nullable String kind) {
    if (kind == null) {
      return null;
    }
    return Arrays.stream(values())
        .filter(value -> value != UNKNOWN && value.name().equals(kind))
        .findFirst()
        .orElse(UNKNOWN)
        .name();
  }
}
