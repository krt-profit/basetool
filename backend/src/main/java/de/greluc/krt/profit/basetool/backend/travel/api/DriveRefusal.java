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

package de.greluc.krt.profit.basetool.backend.travel.api;

/** Why a chosen drive cannot be used. */
public enum DriveRefusal {

  /** The item does not exist or is no quantum drive. */
  NO_QUANTUM_DRIVE,

  /** The catalogue has withdrawn the drive, so a new choice cannot take it. */
  NOT_OFFERED,

  /** The ship type's drive port does not take the drive. */
  DOES_NOT_FIT
}
