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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One entry of the curated {@code shipStoreSlugs} kind (contract, "Ship store slugs"), bound to the
 * fields the store-URL cross-check (REQ-P4K-031) and the RSI identities (REQ-P4K-087) read.
 *
 * @param rsiId RSI's ship id, or {@code null} when the entry states none
 * @param slug the last segment of the ship's RSI pledge URL
 * @param storeName RSI's short store name, or {@code null}
 * @param shipGuid the GUID of the mapped ship, {@code null} for a retired slug
 * @param retired whether the slug's ship no longer exists in the game data
 * @param gaps why a text is missing that the entry does not leave out, by field of {@link
 *     P4kShipStorePledge}
 */
public record P4kShipStoreSlug(
    @Nullable Integer rsiId,
    @Nullable String slug,
    @Nullable String storeName,
    @Nullable String shipGuid,
    @Nullable Boolean retired,
    @NotNull @Unmodifiable Map<String, P4kGap> gaps) {

  /**
   * Copies the gaps.
   *
   * @param rsiId RSI's ship id
   * @param slug the slug
   * @param storeName the store name
   * @param shipGuid the GUID of the mapped ship
   * @param retired whether the ship no longer exists
   * @param gaps the gaps
   */
  public P4kShipStoreSlug {
    gaps = Map.copyOf(gaps);
  }

  /**
   * Returns the pledge row that gives the entry's ship its RSI identity.
   *
   * @return the row with the entry's RSI id, slug and store name
   */
  @NotNull
  public P4kShipStorePledge identity() {
    return new P4kShipStorePledge(rsiId, slug, storeName, null, null, gaps);
  }

  /**
   * Whether the entry binds a live ship: it is not retired and names the ship's GUID.
   *
   * @return {@code true} for an active binding
   */
  public boolean isActive() {
    return !Boolean.TRUE.equals(retired) && P4kGuids.parse(shipGuid) != null;
  }
}
