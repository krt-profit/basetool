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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Builds the RSI identities of ship types the catalogue tests hand to the code (REQ-P4K-087). */
public final class ShipTypeRsiIdentityFixtures {

  /** Non-instantiable static-helper holder. */
  private ShipTypeRsiIdentityFixtures() {}

  /**
   * Builds an unsaved RSI identity the pledge dataset wrote.
   *
   * @param shipTypeId the ship type holding it
   * @param rsiId RSI's Ship Matrix id
   * @param slug RSI's store slug, or {@code null}
   * @param storeName RSI's short store name, or {@code null}
   * @return the identity
   */
  public static @NotNull ShipTypeRsiIdentity identity(
      @NotNull UUID shipTypeId, int rsiId, @Nullable String slug, @Nullable String storeName) {
    ShipTypeRsiIdentity identity = new ShipTypeRsiIdentity();
    identity.setShipTypeId(shipTypeId);
    identity.setRsiId(rsiId);
    identity.setSlug(slug);
    identity.setStoreName(storeName);
    identity.setSource(RsiIdentitySource.PLEDGE_DATASET);
    return identity;
  }
}
