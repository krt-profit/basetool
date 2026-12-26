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

package de.greluc.krt.profit.basetool.backend.hangar.api;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The ships the unit overview lists to the caller with their owner (REQ-HANGAR-003): those in the
 * caller's overview scope whose unit the caller reaches as an officer. A loaner its holder hid is
 * none of them.
 */
public interface UnitOverviewShips {

  /**
   * Lists the ships of a type.
   *
   * @param shipTypeId the ship type
   * @return the ships, none when the caller reaches none or the type is unknown
   */
  @NotNull
  @Unmodifiable
  List<Ship> ofType(@NotNull UUID shipTypeId);

  /**
   * Finds one ship.
   *
   * @param shipId the ship
   * @return the ship, or nothing when the overview lists no such ship to the caller
   */
  @NotNull
  Optional<Ship> find(@NotNull UUID shipId);
}
