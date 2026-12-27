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
 * @param loadoutId the loadout that counts, or {@code null} for the default one and for a reader
 *     who may not see it
 * @param chosenGone whether the ship no longer has the chosen loadout, so the active one counts
 * @param standIns the slots a route depends on where the factory part counts (REQ-TRADE-016)
 */
public record RouteJobLoadout(
    @Nullable UUID loadoutId,
    boolean chosenGone,
    @NotNull @Unmodifiable List<StandInPart> standIns) {

  /** What a reader who may not see the loadout gets: that the ship has one, and nothing of it. */
  static final RouteJobLoadout CONCEALED = new RouteJobLoadout(null, false, List.of());

  /** Copies the slots. */
  public RouteJobLoadout {
    standIns = List.copyOf(standIns);
  }
}
