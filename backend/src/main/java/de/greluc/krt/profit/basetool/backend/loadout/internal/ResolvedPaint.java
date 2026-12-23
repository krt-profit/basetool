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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItem;
import org.jetbrains.annotations.NotNull;

/**
 * The paint a loadout names, against the current Build (REQ-LOADOUT-016).
 *
 * @param item the paint
 * @param ofShipType whether it is one of the ship type's paints
 */
record ResolvedPaint(@NotNull LoadoutItem item, boolean ofShipType) {

  /**
   * Tells whether the paint no longer holds, so the factory paint counts.
   *
   * @return {@code true} when it is retired or not of the ship type
   */
  boolean stale() {
    return !ofShipType || !item.selectable();
  }
}
