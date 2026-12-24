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

/**
 * How a loadout stands against the current Build (REQ-LOADOUT-022).
 *
 * @param loadoutId the loadout
 * @param shipId its ship
 * @param ownerId the ship's owner
 * @param dormant whether the ship's type carries no loadouts at present; then nothing else holds
 * @param stale whether an entry or the paint no longer holds (REQ-LOADOUT-016)
 * @param qualityFlagged whether a quality is stored for a position the recipe no longer has
 * @param statusDigest the digest of the status of every entry and of the paint (REQ-LXCH-003)
 */
record LoadoutCondition(
    @NotNull UUID loadoutId,
    @NotNull UUID shipId,
    @NotNull UUID ownerId,
    boolean dormant,
    boolean stale,
    boolean qualityFlagged,
    @NotNull String statusDigest) {

  /**
   * Tells whether the loadout carries the flag its owner sees.
   *
   * @return {@code true} when the owner should look at it
   */
  boolean needsAttention() {
    return stale || qualityFlagged;
  }

  /**
   * Tells whether an entry, the paint or the whole loadout stands differently.
   *
   * @param before the condition of the same loadout at another time
   * @return {@code true} when a status or being dormant differs
   */
  boolean statusesDiffer(@NotNull LoadoutCondition before) {
    return dormant != before.dormant || !statusDigest.equals(before.statusDigest);
  }
}
