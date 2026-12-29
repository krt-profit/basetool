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

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The loadouts of a ship as they are stored now.
 *
 * @param activeLoadoutId the active loadout, or {@code null} for none
 * @param activeVersion the counter of the active mark
 * @param loadouts the loadouts
 */
public record ShipLoadoutRevisions(
    @Nullable UUID activeLoadoutId,
    long activeVersion,
    @NotNull @Unmodifiable List<LoadoutRevision> loadouts) {

  /**
   * Copies the loadouts.
   *
   * @param activeLoadoutId the active loadout
   * @param activeVersion the counter of the active mark
   * @param loadouts the loadouts
   */
  public ShipLoadoutRevisions {
    loadouts = List.copyOf(loadouts);
  }
}
