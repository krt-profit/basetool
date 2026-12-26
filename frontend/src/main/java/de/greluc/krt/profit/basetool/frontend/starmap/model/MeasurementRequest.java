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

package de.greluc.krt.profit.basetool.frontend.starmap.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code MeasurementRequest}: what a member measures (REQ-MAP-001).
 * The backend checks it.
 *
 * @param points the measuring points in order, ids of starmap objects
 * @param ship the ship the flight time is computed for, or {@code null} to measure distances only
 * @param avoided what the way must not take, or {@code null} while nothing is avoided
 */
@DtoMirror
public record MeasurementRequest(List<UUID> points, MeasuringShip ship, RouteAvoidances avoided) {

  /**
   * The ship of a measurement (REQ-MAP-004): one of the member's own or a ship type.
   *
   * @param hangarShipId the own ship, or {@code null} for a ship type
   * @param shipTypeId the ship type, or {@code null} for an own ship
   * @param quantumDriveId the drive chosen for it, or {@code null} for the ship's own
   */
  public record MeasuringShip(UUID hangarShipId, UUID shipTypeId, UUID quantumDriveId) {}
}
