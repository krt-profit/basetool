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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutProblemCode;
import org.jetbrains.annotations.NotNull;

/**
 * Translates the refusals of the loadout module into the per-op reasons of the error registry
 * (REQ-LXCH-011).
 */
final class ExchangeLoadoutReasons {

  /** The refusal of a name another loadout of the ship has. */
  static final String NAME_TAKEN = "NAME_TAKEN";

  private ExchangeLoadoutReasons() {}

  /**
   * Names the reason of a refusal.
   *
   * @param code the loadout module's code
   * @return the reason
   * @throws BadRequestException when the op itself is malformed, which refuses the whole set
   */
  static @NotNull String of(@NotNull LoadoutProblemCode code) {
    return switch (code) {
      case LOADOUT_LIMIT_REACHED -> "LOADOUT_LIMIT";
      case LOADOUT_NAME_TAKEN -> NAME_TAKEN;
      case LOADOUT_NAME_NOT_ALLOWED -> "NAME_NOT_ALLOWED";
      case LOADOUT_LINK_NOT_ALLOWED -> "LINK_NOT_ALLOWED";
      case LOADOUT_NOTE_NOT_ALLOWED -> "NOTE_TOO_LONG";
      case LOADOUT_TOO_MANY_SLOTS -> "TOO_MANY_SLOTS";
      case LOADOUT_SHIP_TYPE_CARRIES_NONE -> "LOADOUT_DORMANT";
      case LOADOUT_SLOT_NOT_SETTABLE -> "SLOT_NOT_OFFERED";
      case LOADOUT_PART_DOES_NOT_FIT,
          LOADOUT_PAINT_NOT_OF_SHIP_TYPE,
          LOADOUT_ITEM_UNKNOWN,
          LOADOUT_ITEM_RETIRED ->
          "ITEM_DOES_NOT_FIT";
      case LOADOUT_ACQUISITION_NOT_ALLOWED, LOADOUT_QUALITY_NOT_ALLOWED -> "ACQUISITION_INVALID";
      case LOADOUT_BLUEPRINT_NOT_OF_PART, LOADOUT_BLUEPRINT_NOT_NAMED -> "BLUEPRINT_MISMATCH";
      case LOADOUT_SLOT_NOT_ASSIGNABLE -> "ASSIGNMENT_NOT_ALLOWED";
      case LOADOUT_VERSION_MISSING,
          LOADOUT_REQUEST_INCOMPLETE,
          LOADOUT_SLOT_NAMED_TWICE,
          LOADOUT_TARGET_OCCUPIED,
          LOADOUT_NOTE_HAS_SLOT ->
          throw new BadRequestException("The loadout op is malformed: " + code.code());
    };
  }
}
