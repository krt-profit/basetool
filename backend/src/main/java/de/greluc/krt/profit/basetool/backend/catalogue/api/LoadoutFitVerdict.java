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
 * Whether an item fits a loadout port by the rules the game files state (REQ-P4K-103). The
 * constants run from the best verdict to the worst, so the worst of several is the greatest.
 */
public enum LoadoutFitVerdict {

  /** Every rule holds, or the item is the port's factory occupant. */
  FITS,

  /** No rule fails, but the catalogue lacks a fact a rule needs. */
  UNVERIFIED,

  /** A rule fails. */
  DOES_NOT_FIT
}
