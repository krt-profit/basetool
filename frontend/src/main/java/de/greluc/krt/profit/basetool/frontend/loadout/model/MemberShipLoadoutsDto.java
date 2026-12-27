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

package de.greluc.krt.profit.basetool.frontend.loadout.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The loadouts of a member's ship as an administrator lists them (REQ-LOADOUT-036).
 *
 * @param shipId the ship
 * @param shipName the name the member gave it, or {@code null}
 * @param shipTypeName the name of its type
 * @param activeLoadoutId the active loadout, or {@code null} for none
 * @param loadouts the ship's loadouts, oldest first
 */
@DtoMirror
public record MemberShipLoadoutsDto(
    @NotNull UUID shipId,
    @Nullable String shipName,
    @NotNull String shipTypeName,
    @Nullable UUID activeLoadoutId,
    @NotNull @Unmodifiable List<LoadoutDto> loadouts) {

  /**
   * Copies the loadouts.
   *
   * @param shipId the ship
   * @param shipName its name
   * @param shipTypeName the name of its type
   * @param activeLoadoutId the active loadout
   * @param loadouts the ship's loadouts
   */
  public MemberShipLoadoutsDto {
    loadouts = List.copyOf(loadouts);
  }

  /**
   * Picks the loadout a window opens with.
   *
   * @return the active one, else the oldest one, or {@code null} for a ship without loadouts
   */
  public @Nullable UUID first() {
    if (activeLoadoutId != null) {
      return activeLoadoutId;
    }
    return loadouts.isEmpty() ? null : loadouts.getFirst().id();
  }
}
