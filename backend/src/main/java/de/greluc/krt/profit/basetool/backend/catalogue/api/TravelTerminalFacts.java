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

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Where a UEX terminal lies (REQ-TRADE-010).
 *
 * @param terminalId the terminal
 * @param placeObjectIds the starmap objects that are its place, the nearest first: its own link,
 *     then that of its city, space station or outpost
 * @param surroundingObjectIds the starmap objects its place lies at, the nearest first: the moon,
 *     the planet and the orbit's object, never the star
 * @param starSystemId the UEX star system, or {@code null} when unknown
 * @param orbitId the UEX orbit, or {@code null} when unknown
 */
public record TravelTerminalFacts(
    @NotNull UUID terminalId,
    @NotNull @Unmodifiable List<UUID> placeObjectIds,
    @NotNull @Unmodifiable List<UUID> surroundingObjectIds,
    @Nullable UUID starSystemId,
    @Nullable UUID orbitId) {

  /** Copies the lists. */
  public TravelTerminalFacts {
    placeObjectIds = List.copyOf(placeObjectIds);
    surroundingObjectIds = List.copyOf(surroundingObjectIds);
  }
}
