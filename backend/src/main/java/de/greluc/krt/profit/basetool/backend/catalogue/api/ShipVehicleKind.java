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

/**
 * Whether a ship type is a spaceship, a ground vehicle or an exosuit, as the P4K catalogue's {@code
 * vehicleKind} states it (REQ-P4K-031); stored in {@code ship_type.vehicle_kind}.
 */
public enum ShipVehicleKind {

  /** A spaceship. */
  SPACESHIP,

  /** A ground vehicle. */
  GROUND_VEHICLE,

  /** A player-controllable exosuit such as the ATLS. */
  EXOSUIT
}
