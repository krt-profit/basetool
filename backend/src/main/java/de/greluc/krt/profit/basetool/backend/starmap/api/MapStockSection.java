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

package de.greluc.krt.profit.basetool.backend.starmap.api;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** The sections of the tab <em>Bestand</em> in their order (REQ-MAP-020). */
@Getter
@RequiredArgsConstructor
public enum MapStockSection {
  /** <em>Mein Lager</em>. */
  OWN_LAGER(MapStockBlock.OWN),
  /** The caller's personal inventory. */
  OWN_INVENTORY(MapStockBlock.OWN),
  /** The caller's ships. */
  OWN_SHIPS(MapStockBlock.OWN),
  /** The caller's refinery orders. */
  OWN_REFINERY_ORDERS(MapStockBlock.OWN),
  /** The unit's <em>Lager</em>. */
  UNIT_LAGER(MapStockBlock.UNIT),
  /** The unit's refinery orders. */
  UNIT_REFINERY_ORDERS(MapStockBlock.UNIT);

  /** Whose stock it is. */
  private final MapStockBlock block;
}
