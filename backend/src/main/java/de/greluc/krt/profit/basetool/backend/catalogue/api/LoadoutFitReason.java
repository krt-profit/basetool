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

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Why an item does not fit a loadout port, or why the fit cannot be verified (REQ-P4K-103). */
@Getter
@RequiredArgsConstructor
public enum LoadoutFitReason {

  /** The game marks the port {@code uneditable}, so it keeps its factory occupant. */
  FIXED_PORT(LoadoutFitVerdict.DOES_NOT_FIT),

  /** The port takes none of the item's type and subtype, or no item type at all. */
  TYPE_MISMATCH(LoadoutFitVerdict.DOES_NOT_FIT),

  /** The catalogue states no type of the item. */
  TYPE_UNKNOWN(LoadoutFitVerdict.UNVERIFIED),

  /** The item's size lies outside the port's size range. */
  SIZE_OUT_OF_RANGE(LoadoutFitVerdict.DOES_NOT_FIT),

  /** The port bounds the size, and the catalogue states no size of the item. */
  SIZE_UNKNOWN(LoadoutFitVerdict.UNVERIFIED),

  /** The item lacks a tag the port requires. */
  MISSING_REQUIRED_TAG(LoadoutFitVerdict.DOES_NOT_FIT),

  /**
   * The catalogue states no tags of the item, so neither the tags the port requires nor those the
   * item requires can be checked.
   */
  ITEM_TAGS_UNKNOWN(LoadoutFitVerdict.UNVERIFIED),

  /**
   * The item requires a tag the port does not show; the catalogue lacks the tags a vehicle gives
   * its own ports, so the port may still offer it.
   */
  PORT_TAGS_INCOMPLETE(LoadoutFitVerdict.UNVERIFIED);

  /** The verdict this reason alone gives. */
  private final LoadoutFitVerdict verdict;
}
