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

/**
 * Why an undo left an entry alone or did not set all of it back (REQ-XCH-022, REQ-XCH-034). The API
 * and the rows of a bulk undo carry the name.
 */
public enum ExchangeUndoSkipReason {

  /** Something else changed the entry after the client's last write to it. */
  CHANGED_AFTERWARDS,

  /** The entry no longer belongs to the member, or its catalogue entry is gone. */
  GONE,

  /**
   * The loadout that was active before does not exist under its id any more, so the undo cleared
   * the client's mark.
   */
  ACTIVE_LOADOUT_GONE,

  /**
   * The loadout is back but not active, because someone else moved the mark after the client
   * deleted it. It counts as restored, not as skipped.
   */
  ACTIVE_LOADOUT_CHANGED,

  /** A ship the client created holds a loadout or note of the member's own. */
  HOLDS_OWN_LOADOUTS,

  /** A refinery pickup booked stock, which the member takes back in the Lager. */
  STOCK_BOOKED,

  /**
   * Something of the member stayed locked through every attempt of a bulk undo; a later run can
   * undo it.
   */
  BUSY,

  /** A bulk undo could not process the member. */
  FAILED;

  /**
   * Tells whether the undo changed the entry all the same, so that no later undo looks at it again.
   *
   * @return whether it did
   */
  boolean changedTheEntry() {
    return this == ACTIVE_LOADOUT_GONE;
  }
}
