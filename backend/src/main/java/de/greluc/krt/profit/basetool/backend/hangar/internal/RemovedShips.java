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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLoadoutCount;
import org.jetbrains.annotations.NotNull;

/**
 * What a removal of ships took along.
 *
 * @param detachedUnits how many mission units the ships were detached from
 * @param loadouts the loadouts that went with the ships
 */
record RemovedShips(int detachedUnits, @NotNull ShipLoadoutCount loadouts) {

  /** A removal that took nothing along. */
  static final RemovedShips NONE = new RemovedShips(0, ShipLoadoutCount.NONE);
}
