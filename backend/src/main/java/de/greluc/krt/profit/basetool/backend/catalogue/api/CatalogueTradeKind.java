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

/** The kinds of catalogue row a trade route refers to. */
public enum CatalogueTradeKind {
  /** A commodity terminal, {@code terminal}. */
  TERMINAL,
  /** A star system, {@code star_system}. */
  STAR_SYSTEM,
  /** A commodity, {@code material}. */
  COMMODITY,
  /** A commodity category, {@code material_category}; it has no UEX id. */
  CATEGORY,
  /** A ship type, {@code ship_type}. */
  SHIP_TYPE,
  /** A quantum drive, {@code game_item}. */
  QUANTUM_DRIVE
}
