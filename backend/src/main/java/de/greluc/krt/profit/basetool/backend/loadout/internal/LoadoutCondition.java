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
 * How a loadout stands against the current Build (REQ-LOADOUT-022).
 *
 * @param loadoutId the loadout
 * @param shipId its ship
 * @param ownerId the ship's owner
 * @param equipmentVersion the counter of slots, paint and weapon assignment
 * @param dormant whether the ship's type carries no loadouts at present; then nothing else holds
 * @param stale whether an entry or the paint no longer holds (REQ-LOADOUT-016)
 * @param qualityFlagged whether a quality is stored for a position the recipe no longer has
 * @param statusDigest the digest of the status of every entry and of the paint (REQ-LXCH-003)
 */
record LoadoutCondition(
    @NotNull UUID loadoutId,
    @NotNull UUID shipId,
    @NotNull UUID ownerId,
    long equipmentVersion,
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
   * Tells whether an entry, the paint or the whole loadout may stand differently than before. A
   * status is only comparable while the loadout sets the same parts.
   *
   * @param before the earlier condition of the same loadout, or {@code null} when it had none
   * @return {@code true} when the loadout is new, was saved since, or a status or being dormant
   *     differs
   */
  boolean standsDifferently(@Nullable LoadoutCondition before) {
    return before == null
        || equipmentVersion != before.equipmentVersion
        || dormant != before.dormant
        || !statusDigest.equals(before.statusDigest);
  }
}
