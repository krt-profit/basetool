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

package de.greluc.krt.profit.basetool.backend.hangar.api;

/**
 * The kinds of entry „Meine Schiffe" lists, the filter „Alle · Schiffe · Loaner" (REQ-HANGAR-042):
 * the member's own ships and the loaners the system keeps for them.
 */
public enum HangarEntryKind {
  /** A ship the member owns, of any origin but {@link ShipOrigin#LOANER}. */
  SHIP,
  /** A loaner the member's ships grant (REQ-HANGAR-035). */
  LOANER;

  /**
   * Whether the entries of this kind are loaners, the flag the list query filters on.
   *
   * @return {@code true} for {@link #LOANER}
   */
  public boolean loaners() {
    return switch (this) {
      case SHIP -> false;
      case LOANER -> true;
    };
  }
}
