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

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A ship in the loadouts of a mission (REQ-MISSION-039).
 *
 * @param unitId the unit
 * @param unitName the unit's name
 * @param shipTypeName the name of the ship's type
 * @param line the line about its loadout, or {@code null} while the ship shows none
 * @param own the reader's choice, or {@code null} unless the ship is the reader's
 */
public record MissionLoadoutRow(
    @NotNull UUID unitId,
    @NotNull String unitName,
    @NotNull String shipTypeName,
    @Nullable LoadoutLine line,
    @Nullable OwnShipChoiceDto own) {

  /**
   * Tells whether the reader has a loadout to choose.
   *
   * @return {@code true} for an own ship with at least one
   */
  public boolean choosable() {
    return own != null && !own.loadouts().isEmpty();
  }
}
