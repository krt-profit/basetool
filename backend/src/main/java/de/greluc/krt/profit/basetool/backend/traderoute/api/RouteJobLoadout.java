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

import de.greluc.krt.profit.basetool.backend.loadout.api.StandInPart;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What the loadout of a member's hangar ship means for a route.
 *
 * @param loadoutId the loadout that counts, or {@code null} for the default one
 * @param chosenGone whether the ship no longer has the chosen loadout, so the active one counts
 * @param capacityEstimated whether the type's hold stands in, since the capacity of a cargo grid is
 *     not known (REQ-TRADE-018)
 * @param standIns the slots a route depends on where the factory part counts (REQ-TRADE-016)
 */
public record RouteJobLoadout(
    @Nullable UUID loadoutId,
    boolean chosenGone,
    boolean capacityEstimated,
    @NotNull @Unmodifiable List<StandInPart> standIns) {

  /** Copies the slots. */
  public RouteJobLoadout {
    standIns = List.copyOf(standIns);
  }
}
