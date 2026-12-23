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

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** What a UEX terminal is for, by UEX's type. */
public enum MapTerminalKind {

  /** Trades commodities. */
  COMMODITY,

  /** Sells items. */
  ITEM,

  /** Refines. */
  REFINERY,

  /** Sells fuel. */
  FUEL,

  /** Sells vehicles. */
  VEHICLE_DEALER,

  /** Rents vehicles. */
  VEHICLE_RENTAL,

  /** Any other type, or none. */
  OTHER;

  /**
   * Finds the kind of a UEX type.
   *
   * @param type the type as UEX writes it, or {@code null}
   * @return its kind, {@link #OTHER} for an unknown one
   */
  @NotNull
  public static MapTerminalKind of(@Nullable String type) {
    return switch (type) {
      case "commodity", "commodity_raw" -> COMMODITY;
      case "item" -> ITEM;
      case "refinery" -> REFINERY;
      case "fuel" -> FUEL;
      case "vehicle_buy" -> VEHICLE_DEALER;
      case "vehicle_rent" -> VEHICLE_RENTAL;
      case null, default -> OTHER;
    };
  }
}
