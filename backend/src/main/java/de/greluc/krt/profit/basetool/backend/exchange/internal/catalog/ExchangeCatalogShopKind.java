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
 * The shop kinds a row of the catalogue domain {@code shops} names on the wire
 * (catalog-shops.schema.json, REQ-CATX-027).
 */
enum ExchangeCatalogShopKind {

  /** An admin office. */
  ADMIN,

  /** An armour shop. */
  ARMOR,

  /** A bar. */
  BAR,

  /** A cargo admin office. */
  CARGO_ADMIN,

  /** A clothing shop. */
  CLOTHING,

  /** A commodity exchange. */
  COMMEX,

  /** A convenience store. */
  CONVENIENCE_STORE,

  /** A courier office. */
  COURIER,

  /** A ship dealership. */
  DEALERSHIP,

  /** An electronics shop. */
  ELECTRONICS,

  /** A food stand. */
  FOOD,

  /** A market stall. */
  MARKET_STALLS,

  /** A pharmacy or clinic. */
  MEDICAL,

  /** A personal weapon shop. */
  PERSONAL_WEAPON,

  /** A refinery desk. */
  REFINERY,

  /** A service desk, such as Platinum Bay. */
  SERVICE,

  /** A ship part shop. */
  SHIP_PART,

  /** A ship weapon shop. */
  SHIP_WEAPON,

  /** A shop container of a location below {@code PU\loc\shopcomm}. */
  SHOP_COMM,

  /** A food container of a location below {@code PU\loc\shopfood}. */
  SHOP_FOOD,

  /** A kind the catalogue holds that the wire does not name. */
  UNKNOWN;

  /**
   * Maps the catalogue's shop kind to its wire name.
   *
   * @param kind the name of the catalogue's shop kind, or {@code null}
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
