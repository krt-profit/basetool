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

import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutCounters;
import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A loadout of a member with its ship's mark, read without managing it.
 *
 * @param id the loadout
 * @param shipId its ship
 * @param ownerId the ship's owner
 * @param shipTypeId the ship's type
 * @param name its name
 * @param erkulUrl its link, or {@code null}
 * @param paintItemId its paint, or {@code null} for the factory one
 * @param buildVersion the Build its slots were last saved against, or {@code null}
 * @param labelVersion the counter of name and link
 * @param equipmentVersion the counter of slots, paint and weapon assignment
 * @param activeLoadoutId the ship's active loadout, or {@code null}
 * @param markedAt when that one was marked, or {@code null}
 * @param markVersion the ship's counter of the mark, or {@code null} while it never had one
 */
record HeldLoadout(
    @NotNull UUID id,
    @NotNull UUID shipId,
    @NotNull UUID ownerId,
    @NotNull UUID shipTypeId,
    @NotNull String name,
    @Nullable String erkulUrl,
    @Nullable UUID paintItemId,
    @Nullable String buildVersion,
    long labelVersion,
    long equipmentVersion,
    @Nullable UUID activeLoadoutId,
    @Nullable Instant markedAt,
    @Nullable Long markVersion) {

  /**
   * Returns what the loadout hangs on.
   *
   * @return its header
   */
  @NotNull
  LoadoutHeader header() {
    return new LoadoutHeader(id, shipId, ownerId, shipTypeId, paintItemId, equipmentVersion);
  }

  /**
   * Returns the counters.
   *
   * @return the loadout's two counters and the ship's
   */
  @NotNull
  LoadoutCounters counters() {
    return new LoadoutCounters(
        labelVersion, equipmentVersion, markVersion == null ? 0 : markVersion);
  }

  /**
   * Tells since when the loadout is the ship's active one.
   *
   * @return the time of the mark, or {@code null} while it is not active
   */
  @Nullable
  Instant activeSince() {
    return id.equals(activeLoadoutId) ? markedAt : null;
  }
}
