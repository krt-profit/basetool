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

package de.greluc.krt.profit.basetool.ingest.web;

import java.util.List;
import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * The size limits of a change set of loadouts or of their notes, below those of the other resources
 * (REQ-LXCH-006, REQ-LXCH-007).
 */
@UtilityClass
class LoadoutChangeSetLimits {

  /** The change-set definition of the loadouts. */
  static final String DEFINITION = "loadoutChangeSet";

  /** The change-set definition of the private notes. */
  static final String NOTES_DEFINITION = "loadoutNoteChangeSet";

  /** The most ops a set holds. */
  static final int MAX_OPS = 100;

  /** The most slots, resets and weapon assignments all ops of a set name together. */
  static final int MAX_SLOT_CHANGES = 2000;

  private static final List<String> SLOT_LISTS =
      List.of("slots", "resetSlots", "assignments", "resetAssignments");

  /**
   * Whether the limits belong to a change set.
   *
   * @param definition the set's definition
   * @return {@code true} for loadouts and their notes
   */
  static boolean appliesTo(@NotNull String definition) {
    return DEFINITION.equals(definition) || NOTES_DEFINITION.equals(definition);
  }

  /**
   * Checks the size of a loadout change set before its schema.
   *
   * @param body the change set as it arrived
   * @return the sentence that names the exceeded limit, or {@code null} within both
   */
  static @Nullable String exceededBy(@NotNull JsonNode body) {
    JsonNode ops = body.path("ops");
    if (ops.size() > MAX_OPS) {
      return "A loadout change set holds at most " + MAX_OPS + " ops.";
    }
    int slotChanges = 0;
    for (JsonNode op : ops) {
      for (String list : SLOT_LISTS) {
        slotChanges += op.path(list).size();
      }
    }
    return slotChanges > MAX_SLOT_CHANGES
        ? "A loadout change set holds at most " + MAX_SLOT_CHANGES + " slot changes."
        : null;
  }
}
