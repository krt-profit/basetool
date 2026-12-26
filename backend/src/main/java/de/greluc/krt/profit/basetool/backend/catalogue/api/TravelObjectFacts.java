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
 * What the travel model reads of one starmap object (REQ-TRADE-012, REQ-TRADE-043).
 *
 * @param id the object
 * @param parentId the object above it, or {@code null}
 * @param kind what the object is
 * @param starSystemId the UEX star system whose frame holds the position, or {@code null}
 * @param orbitId the UEX orbit the object lies in, or {@code null} when no UEX place tells it
 * @param enclosingObjectIds the city, space station and outpost UEX names around the places the
 *     object stands for, nearest first and without the object itself
 * @param surroundingObjectIds the moon, planet and orbit UEX names around the places the object
 *     stands for, nearest first
 * @param position the position, or {@code null} when the game data places the object nowhere
 * @param obstructionRadius the radius in metres a jump must not cross, or {@code null} when the
 *     object obstructs no jump
 * @param arrivalRadius the distance in metres at which a jump to the object ends, or {@code null}
 *     when unstated
 * @param bodyRadius the radius in metres of a celestial body's surface, or {@code null} when it is
 *     unknown or the object is no body
 * @param visible whether players see the object on the starmap (REQ-P4K-038)
 * @param waypoint whether a jump may go over the object
 * @param largestShipSize the largest ship the jump tunnel at the object takes, or {@code null} when
 *     it is unknown or the object is no jump point
 */
public record TravelObjectFacts(
    @NotNull UUID id,
    @Nullable UUID parentId,
    @NotNull TravelObjectKind kind,
    @Nullable UUID starSystemId,
    @Nullable UUID orbitId,
    @NotNull @Unmodifiable List<UUID> enclosingObjectIds,
    @NotNull @Unmodifiable List<UUID> surroundingObjectIds,
    @Nullable StarmapPosition position,
    @Nullable Double obstructionRadius,
    @Nullable Double arrivalRadius,
    @Nullable Double bodyRadius,
    boolean visible,
    boolean waypoint,
    @Nullable JumpTunnelSize largestShipSize) {

  /** Copies the lists. */
  public TravelObjectFacts {
    enclosingObjectIds = List.copyOf(enclosingObjectIds);
    surroundingObjectIds = List.copyOf(surroundingObjectIds);
  }
}
