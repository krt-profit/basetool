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

package de.greluc.krt.profit.basetool.backend.loadout.api;

import de.greluc.krt.profit.basetool.backend.kernel.ProblemCode;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.HttpStatus;

/**
 * The problem codes of the loadouts (REQ-API-019, ADR-0235).
 *
 * <p>The code string equals the constant's name.
 */
@RequiredArgsConstructor
public enum LoadoutProblemCode implements ProblemCode {

  /** The ship already holds ten loadouts (REQ-LOADOUT-001). */
  LOADOUT_LIMIT_REACHED(HttpStatus.CONFLICT),

  /** Another loadout of the ship has the name, ignoring case (REQ-LOADOUT-001). */
  LOADOUT_NAME_TAKEN(HttpStatus.CONFLICT),

  /** The name is missing, over 60 characters or holds control characters (REQ-LOADOUT-001). */
  LOADOUT_NAME_NOT_ALLOWED(HttpStatus.BAD_REQUEST),

  /** The link is no address on erkul.games, or too long (REQ-LOADOUT-012). */
  LOADOUT_LINK_NOT_ALLOWED(HttpStatus.BAD_REQUEST),

  /**
   * The private note is missing, over 2,000 characters or holds control characters other than line
   * breaks and tabs (REQ-LOADOUT-009).
   */
  LOADOUT_NOTE_NOT_ALLOWED(HttpStatus.BAD_REQUEST),

  /** The write does not carry the counter its part is guarded by (REQ-LOADOUT-015). */
  LOADOUT_VERSION_MISSING(HttpStatus.BAD_REQUEST),

  /** The write lacks its slots, or a slot its path or its weapon assignment (REQ-LOADOUT-025). */
  LOADOUT_REQUEST_INCOMPLETE(HttpStatus.BAD_REQUEST),

  /** The save sets more slots than any ship has (REQ-LOADOUT-005). */
  LOADOUT_TOO_MANY_SLOTS(HttpStatus.BAD_REQUEST),

  /** Two entries, or two weapon assignments, name the same slot (REQ-LOADOUT-005). */
  LOADOUT_SLOT_NAMED_TWICE(HttpStatus.BAD_REQUEST),

  /** The catalogue holds no such item (REQ-LOADOUT-005). */
  LOADOUT_ITEM_UNKNOWN(HttpStatus.BAD_REQUEST),

  /** A changed slot or paint names an item that can no longer be selected (REQ-LOADOUT-005). */
  LOADOUT_ITEM_RETIRED(HttpStatus.BAD_REQUEST),

  /**
   * The ship's type carries no loadouts: it is a concept ship or has no port tree
   * (REQ-LOADOUT-014).
   */
  LOADOUT_SHIP_TYPE_CARRIES_NONE(HttpStatus.CONFLICT),

  /**
   * A path names no slot a member can set: the ship has no such port, the port is no equipment, or
   * several ports share the path (REQ-LOADOUT-004, REQ-LOADOUT-029).
   */
  LOADOUT_SLOT_NOT_SETTABLE(HttpStatus.BAD_REQUEST),

  /** The fit rule refuses a part on its slot, or an empty fixed slot (REQ-LOADOUT-005). */
  LOADOUT_PART_DOES_NOT_FIT(HttpStatus.BAD_REQUEST),

  /** The paint is none of the ship type's paints (REQ-LOADOUT-011). */
  LOADOUT_PAINT_NOT_OF_SHIP_TYPE(HttpStatus.BAD_REQUEST),

  /**
   * An empty slot states an acquisition, or a part that is not crafted a blueprint or a quality
   * (REQ-LOADOUT-007).
   */
  LOADOUT_ACQUISITION_NOT_ALLOWED(HttpStatus.BAD_REQUEST),

  /** The stated blueprint does not craft the part (REQ-LOADOUT-007). */
  LOADOUT_BLUEPRINT_NOT_OF_PART(HttpStatus.BAD_REQUEST),

  /** Several blueprints craft the part and none is stated (REQ-LOADOUT-007). */
  LOADOUT_BLUEPRINT_NOT_NAMED(HttpStatus.BAD_REQUEST),

  /**
   * A quality is out of its scale, names its position twice or one the recipe does not have, or the
   * recipe leaves a choice between ingredients and takes none (REQ-LOADOUT-007).
   */
  LOADOUT_QUALITY_NOT_ALLOWED(HttpStatus.BAD_REQUEST),

  /**
   * A weapon assignment is on a slot that is no top mount, or on point defence (REQ-LOADOUT-010).
   */
  LOADOUT_SLOT_NOT_ASSIGNABLE(HttpStatus.BAD_REQUEST),

  /**
   * The target of a move holds entries the member did not confirm to replace, or the target of a
   * note alone holds a note (REQ-LOADOUT-018).
   */
  LOADOUT_TARGET_OCCUPIED(HttpStatus.CONFLICT),

  /** A note that has a slot is to be moved without its entry (REQ-LOADOUT-018). */
  LOADOUT_NOTE_HAS_SLOT(HttpStatus.CONFLICT);

  /** The status the code is answered with. */
  private final HttpStatus status;

  /**
   * Returns the wire value, which is the constant's name.
   *
   * @return the code string
   */
  @NotNull
  @Override
  public String code() {
    return name();
  }

  /**
   * Returns the status the code is answered with.
   *
   * @return the HTTP status
   */
  @NotNull
  @Override
  public HttpStatus status() {
    return status;
  }
}
