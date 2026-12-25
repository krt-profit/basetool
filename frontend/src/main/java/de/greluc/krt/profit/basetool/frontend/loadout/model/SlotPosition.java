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

package de.greluc.krt.profit.basetool.frontend.loadout.model;

/** A position word a port name can hold (REQ-LOADOUT-030). */
public enum SlotPosition {
  /** At the nose. */
  NOSE,
  /** On a wing. */
  WING,
  /** On a side. */
  SIDE,
  /** On the left. */
  LEFT,
  /** On the right. */
  RIGHT,
  /** On top. */
  TOP,
  /** The upper one. */
  UPPER,
  /** At the bottom. */
  BOTTOM,
  /** The lower one. */
  LOWER,
  /** At the front. */
  FRONT,
  /** At the rear. */
  REAR,
  /** Aft. */
  AFT,
  /** The outer one. */
  OUTER,
  /** The inner one. */
  INNER,
  /** In the centre. */
  CENTER
}
