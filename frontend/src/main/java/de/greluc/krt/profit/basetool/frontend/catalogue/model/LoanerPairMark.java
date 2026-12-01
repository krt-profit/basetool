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

package de.greluc.krt.profit.basetool.frontend.catalogue.model;

/**
 * Where a pair of the column „Loaner" on {@code /ship-data} comes from, as an administrator sees
 * it; the constant names are the backend's (REQ-ADMIN-001).
 */
public enum LoanerPairMark {

  /** „Artikel". */
  ARTICLE,

  /** „eigener Eintrag". */
  OWN_ENTRY,

  /** „abgeschaltet", shown struck through. */
  SWITCHED_OFF,

  /** „ruht". */
  RESTING;

  /**
   * Whether the pair grants nothing now, so its chip is dimmed.
   *
   * @return {@code true} for a switched-off or a resting pair
   */
  public boolean idle() {
    return this == SWITCHED_OFF || this == RESTING;
  }
}
