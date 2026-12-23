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

package de.greluc.krt.profit.basetool.backend.starmap.internal.measure;

import de.greluc.krt.profit.basetool.backend.starmap.internal.StarmapProperties.Measure;
import de.greluc.krt.profit.basetool.backend.travel.api.RouteAvoidances;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * What a member measures (REQ-MAP-001).
 *
 * @param points the measuring points in order, ids of starmap objects
 * @param ship the ship the flight time is computed for, or {@code null} to measure distances only
 * @param avoided what the way must not take, or {@code null} while nothing is avoided
 */
public record MeasurementRequest(
    @NotNull @Size(min = Measure.MIN_POINTS, max = Measure.MAX_POINTS) List<@NotNull UUID> points,
    @Nullable @Valid MeasuringShip ship,
    @Nullable @Valid RouteAvoidances avoided) {

  /**
   * The ship of a measurement (REQ-MAP-004).
   *
   * @param shipTypeId its ship type
   * @param quantumDriveId the drive chosen for it, or {@code null} for the type's factory drive
   */
  public record MeasuringShip(@NotNull UUID shipTypeId, @Nullable UUID quantumDriveId) {}
}
