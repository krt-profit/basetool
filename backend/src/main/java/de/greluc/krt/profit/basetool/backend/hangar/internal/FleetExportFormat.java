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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

/** The ship-export formats the hangar import detects from an upload's payload (REQ-HANGAR-015). */
enum FleetExportFormat {

  /** CCU Game's Fleetview JSON export. */
  CCU_GAME_FLEETVIEW,

  /** HangarXPLOR's Shiplist JSON export. */
  HANGARXPLOR_SHIPLIST,

  /** The Fleetyards JSON export. */
  FLEETYARDS,

  /** StarJump FleetViewer's (Hangar Link) canvas JSON. */
  STARJUMP_FLEETVIEWER,

  /** The fleet JSON of the browser extension „Star Citizen: Hangar Extension". */
  HANGAR_EXTENSION_JSON,

  /** The hangar CSV of the browser extension „Star Citizen: Hangar Extension". */
  HANGAR_EXTENSION_CSV;

  /**
   * Whether the format lists the member's loaners as ordinary ship entries by default, so the
   * import sets aside its possible loaners (REQ-HANGAR-015). Fleetyards lists them only when the
   * member shows them in its hangar filter, and the other formats read the RSI pledges.
   *
   * @return {@code true} for CCU Game's Fleetview only
   */
  boolean listsLoanersAsShips() {
    return switch (this) {
      case CCU_GAME_FLEETVIEW -> true;
      case HANGARXPLOR_SHIPLIST,
          FLEETYARDS,
          STARJUMP_FLEETVIEWER,
          HANGAR_EXTENSION_JSON,
          HANGAR_EXTENSION_CSV ->
          false;
    };
  }
}
