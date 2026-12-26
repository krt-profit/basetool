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

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapObjectFacts;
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
   * @param facts the object
   * @return the standing, or {@code null} when the object appears nowhere
   */
  @Nullable
  static MapObjectStanding of(@NotNull MapObjectFacts facts) {
    return switch (facts.visibility()) {
      case VISIBLE ->
          facts.position() != null ? new MapObjectStanding(true, null) : withoutPosition(facts);
      case HIDDEN_BY_RULE -> {
        if (facts.position() == null) {
          yield withoutPosition(facts);
        }
        yield facts.storage() ? new MapObjectStanding(true, MapObjectMark.HIDDEN_IN_GAME) : null;
      }
      case HIDDEN_BY_ADMIN -> listedStorage(facts, MapObjectMark.HIDDEN_BY_ADMIN);
      case RETIRED -> listedStorage(facts, MapObjectMark.NOT_IN_GAME);
    };
  }

  @Nullable
  private static MapObjectStanding withoutPosition(@NotNull MapObjectFacts facts) {
    return facts.linked() || facts.storage()
        ? new MapObjectStanding(false, MapObjectMark.POSITION_UNKNOWN)
        : null;
  }

  @Nullable
  private static MapObjectStanding listedStorage(
      @NotNull MapObjectFacts facts, @NotNull MapObjectMark mark) {
    return facts.storage() ? new MapObjectStanding(false, mark) : null;
  }
}
