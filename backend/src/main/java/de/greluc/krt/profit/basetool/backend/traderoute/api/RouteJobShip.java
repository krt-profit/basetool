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

import de.greluc.krt.profit.basetool.backend.travel.api.DriveEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a member's own ship adds to a job's answer. It is never part of the shared result
 * (REQ-TRADE-040).
 *
 * @param shipTypeId its type
 * @param hangarShipId the member's hangar ship, or {@code null} for a catalogue type
 * @param plannedScu the hold it plans with
 * @param driveItemId its quantum drive, or {@code null} when nothing names one
 * @param driveSource where the drive comes from, or {@code null} when it is unknown
 * @param driveEstimates why the drive's values are an estimate, empty when they are its own
 * @param loadout what its loadout means, or {@code null} for a catalogue type
 */
public record RouteJobShip(
    @NotNull UUID shipTypeId,
    @Nullable UUID hangarShipId,
    int plannedScu,
    @Nullable UUID driveItemId,
    @Nullable DriveSource driveSource,
    @NotNull @Unmodifiable Set<DriveEstimate> driveEstimates,
    @Nullable RouteJobLoadout loadout) {

  /** Copies the set. */
  public RouteJobShip {
    driveEstimates = Set.copyOf(driveEstimates);
  }
}
