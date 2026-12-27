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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import java.math.BigDecimal;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * How one ship of a flight stands.
 *
 * @param cash the aUEC at hand, or {@code null} for unlimited cash
 * @param aboard its cargo
 * @param gone whether the member no longer has the hangar ship, which then shows as its type
 * @param valuesChanged whether its loadout gives other values today than the flight counts with
 */
public record FlightShip(
    @Nullable BigDecimal cash,
    @NotNull @Unmodifiable List<FlightCargo> aboard,
    boolean gone,
    boolean valuesChanged) {

  /** Copies the list. */
  public FlightShip {
    aboard = List.copyOf(aboard);
  }
}
