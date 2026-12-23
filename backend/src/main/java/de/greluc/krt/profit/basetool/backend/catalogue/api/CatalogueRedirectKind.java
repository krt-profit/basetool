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

/** The kind of catalogue row whose former ids a redirect table keeps as aliases (REQ-CATX-008). */
public enum CatalogueRedirectKind {

  /** A game item merged into another. */
  ITEM,

  /** A manufacturer merged into another. */
  MANUFACTURER,

  /** A ship type merged into another. */
  SHIP_TYPE,

  /** A material merged into another. */
  MATERIAL,

  /**
   * A starmap object that took over the id of its storage place, or that such an object absorbed.
   */
  STARMAP_OBJECT
}
