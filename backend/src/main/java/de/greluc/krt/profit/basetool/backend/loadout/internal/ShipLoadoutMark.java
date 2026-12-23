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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The loadout mark of a ship in „Meine Schiffe" (REQ-LOADOUT-026).
 *
 * @param shipId the ship
 * @param loadouts how many loadouts it has, dormant ones included
 * @param activeLoadoutId the active loadout, or {@code null} for none
 * @param activeName the active loadout's name, or {@code null} for none
 * @param needsAttention whether one of its loadouts has a stale entry, a stale paint or a flagged
 *     quality (REQ-LOADOUT-022)
 */
public record ShipLoadoutMark(
    @NotNull UUID shipId,
    long loadouts,
    @Nullable UUID activeLoadoutId,
    @Nullable String activeName,
    boolean needsAttention) {

  /**
   * Reads a mark without the condition of the ship's loadouts.
   *
   * @param shipId the ship
   * @param loadouts how many loadouts it has
   * @param activeLoadoutId the active loadout, or {@code null}
   * @param activeName the active loadout's name, or {@code null}
   */
  public ShipLoadoutMark(
      @NotNull UUID shipId,
      long loadouts,
      @Nullable UUID activeLoadoutId,
      @Nullable String activeName) {
    this(shipId, loadouts, activeLoadoutId, activeName, false);
  }

  /**
   * Adds the condition of the ship's loadouts.
   *
   * @param attention whether one of them needs attention
   * @return the mark with it
   */
  @NotNull
  ShipLoadoutMark withAttention(boolean attention) {
    return new ShipLoadoutMark(shipId, loadouts, activeLoadoutId, activeName, attention);
  }
}
