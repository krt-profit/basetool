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
 * @param objectIds the starmap objects that can give its position, the nearest first: its own link,
 *     then those of its places up to the planet, never the star
 * @param starSystemId the UEX star system, or {@code null} when unknown
 * @param orbitId the UEX orbit, or {@code null} when unknown
 */
public record TravelTerminalFacts(
    @NotNull UUID terminalId,
    @NotNull @Unmodifiable List<UUID> objectIds,
    @Nullable UUID starSystemId,
    @Nullable UUID orbitId) {

  /** Copies the list. */
  public TravelTerminalFacts {
    objectIds = List.copyOf(objectIds);
  }
}
