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

package de.greluc.krt.profit.basetool.frontend.blueprint.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;

/** Filter categories for crafted products. */
@DtoMirror
public enum BlueprintOutputCategory {
  /** Sights. */
  SIGHTS,
  /** Weapons. */
  WEAPONS,
  /** Tools. */
  TOOLS,
  /** Quantum drives (QD). */
  QUANTUM_DRIVES,
  /** Weapon attachments. */
  ATTACHMENTS,
  /** Magazines. */
  MAGAZINES,
  /** Armor. */
  ARMOR,
  /** Clothing. */
  CLOTHING,
  /** Vehicle weapons. */
  VEHICLE_WEAPONS,
  /** Other vehicle components. */
  COMPONENTS,
  /** Consumables. */
  CONSUMABLES,
  /** Other. */
  OTHER
}
