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

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * An own ship a shared loadout could be taken over onto.
 *
 * @param shipId the ship
 * @param shipName its name, or {@code null}
 * @param loadouts how many loadouts it holds
 * @param atLimit whether it holds as many as a ship may
 */
public record TakeOverShipDto(
    @NotNull UUID shipId, @Nullable String shipName, long loadouts, boolean atLimit) {

  /**
   * Compares the number of loadouts with the limit.
   *
   * @param shipId the ship
   * @param shipName its name, or {@code null}
   * @param loadouts how many loadouts it holds
   */
  public TakeOverShipDto(@NotNull UUID shipId, @Nullable String shipName, long loadouts) {
    this(shipId, shipName, loadouts, loadouts >= LoadoutService.MAX_PER_SHIP);
  }
}
