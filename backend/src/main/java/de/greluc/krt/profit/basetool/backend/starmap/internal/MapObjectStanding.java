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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectPresence;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Whether the starmap draws an object or only lists it (REQ-MAP-009).
 *
 * @param drawn whether the map draws the object; otherwise only the list and the search name it
 * @param mark what the map says about it, or {@code null}
 */
record MapObjectStanding(boolean drawn, @Nullable MapObjectMark mark) {

  /**
   * Finds an object's standing.
   *
   * @param presence what is known of the object
   * @return the standing, or {@code null} when the object, one without a star system included,
   *     appears nowhere
   */
  @Nullable
  static MapObjectStanding of(@NotNull MapObjectPresence presence) {
    if (presence.systemId() == null) {
      return null;
    }
    return switch (presence.visibility()) {
      case VISIBLE ->
          presence.placed() ? new MapObjectStanding(true, null) : withoutPosition(presence);
      case HIDDEN_BY_RULE -> {
        if (!presence.placed()) {
          yield withoutPosition(presence);
        }
        yield presence.storage() ? new MapObjectStanding(true, MapObjectMark.HIDDEN_IN_GAME) : null;
      }
      case HIDDEN_BY_ADMIN -> listedStorage(presence, MapObjectMark.HIDDEN_BY_ADMIN);
      case RETIRED -> listedStorage(presence, MapObjectMark.NOT_IN_GAME);
    };
  }

  @Nullable
  private static MapObjectStanding withoutPosition(@NotNull MapObjectPresence presence) {
    return presence.linked() || presence.storage()
        ? new MapObjectStanding(false, MapObjectMark.POSITION_UNKNOWN)
        : null;
  }

  @Nullable
  private static MapObjectStanding listedStorage(
      @NotNull MapObjectPresence presence, @NotNull MapObjectMark mark) {
    return presence.storage() ? new MapObjectStanding(false, mark) : null;
  }
}
