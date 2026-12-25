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

import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What became of one ship of a stored route (REQ-TRADE-084, REQ-TRADE-085).
 *
 * @param ship the position of the ship
 * @param kinds what is different
 * @param plannedScuBefore the hold it was planned with
 * @param plannedScuNow the hold it plans with today, or {@code null} when it cannot fly the route
 * @param driveItemIdBefore the quantum drive it was planned with, or {@code null} when unknown
 * @param driveItemIdNow its quantum drive today, or {@code null} when unknown
 */
public record TradeRouteShipDeviation(
    int ship,
    @NotNull @Unmodifiable Set<Kind> kinds,
    int plannedScuBefore,
    @Nullable Integer plannedScuNow,
    @Nullable UUID driveItemIdBefore,
    @Nullable UUID driveItemIdNow) {

  /** Copies the set. */
  public TradeRouteShipDeviation {
    kinds = Set.copyOf(kinds);
  }

  /** What is different about a ship. */
  public enum Kind {
    /** The member no longer has the hangar ship, so its type counts. */
    HANGAR_SHIP_GONE,
    /** The hangar ship has no room for cargo, so the route cannot be computed. */
    NO_CARGO_SPACE,
    /** It cannot fly the route any more, for the reason the result's refusal names. */
    NOT_USABLE,
    /** Its loadout gives it another hold or another quantum drive. */
    LOADOUT_CHANGED,
    /** The chosen loadout is gone, so the active one counts. */
    CHOSEN_LOADOUT_GONE
  }
}
