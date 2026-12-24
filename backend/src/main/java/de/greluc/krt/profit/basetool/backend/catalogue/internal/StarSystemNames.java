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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Finds the UEX star systems by their UEX name or the name of the game's folder. */
final class StarSystemNames {

  private final Map<String, UUID> ids = new HashMap<>();

  /**
   * Names star systems.
   *
   * @param systems the star systems; the first one of a name keeps it
   * @return their names
   */
  @NotNull
  static StarSystemNames of(@NotNull Collection<StarSystem> systems) {
    StarSystemNames names = new StarSystemNames();
    systems.forEach(system -> names.add(system.getName(), system.getId()));
    return names;
  }

  /**
   * Adds a star system. The first one of a name keeps it.
   *
   * @param name its UEX name, or {@code null}
   * @param id its id
   */
  void add(@Nullable String name, @NotNull UUID id) {
    String key = StarmapNames.normalise(name);
    if (key != null) {
      ids.putIfAbsent(key, id);
    }
  }

  /**
   * Finds a star system.
   *
   * @param name the UEX name or the game's folder name, or {@code null}
   * @return its id, or {@code null} when none has the name
   */
  @Nullable
  UUID idOf(@Nullable String name) {
    String key = StarmapNames.normalise(name);
    return key == null ? null : ids.get(key);
  }
}
