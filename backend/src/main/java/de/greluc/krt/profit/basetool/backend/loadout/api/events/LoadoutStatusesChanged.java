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

package de.greluc.krt.profit.basetool.backend.loadout.api.events;

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * An import changed how loadouts stand against the Build: the status of an entry or paint, or
 * whether the loadout is dormant (REQ-LXCH-003). Published inside the import's transaction, in as
 * many events as {@link #MAX_LOADOUTS} asks for.
 *
 * @param loadoutIds the loadouts of any member, at most {@link #MAX_LOADOUTS}
 */
public record LoadoutStatusesChanged(@NotNull @Unmodifiable List<UUID> loadoutIds) {

  /** The most loadouts one event names. */
  public static final int MAX_LOADOUTS = 500;

  /**
   * Copies the ids.
   *
   * @param loadoutIds the loadouts
   */
  public LoadoutStatusesChanged {
    loadoutIds = List.copyOf(loadoutIds);
  }
}
