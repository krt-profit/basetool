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

/** The equipment of a place a member can filter the starmap by (REQ-MAP-023). */
public enum MapEquipment {

  /** A refinery that takes refinery orders (REQ-REFINERY-020). */
  REFINERY,

  /** A clinic. */
  CLINIC,

  /** Refuelling. */
  REFUEL,

  /** Repairs. */
  REPAIR,

  /** A freight elevator. */
  FREIGHT_ELEVATOR,

  /** A loading dock. */
  LOADING_DOCK
}
