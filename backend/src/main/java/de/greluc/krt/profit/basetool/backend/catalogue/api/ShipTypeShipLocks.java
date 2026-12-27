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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import de.greluc.krt.profit.basetool.backend.platform.api.ObserverSpi;
import java.util.Collection;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Locks the ships of ship types for a trigger that merges several of them in one transaction
 * (REQ-DATA-042): each merge writes the mission units that carry its ships, so the ships of all of
 * them are locked before the first merge.
 */
@ObserverSpi
public interface ShipTypeShipLocks {

  /**
   * Locks every ship of the given types in ascending id order across the types.
   *
   * @param shipTypeIds the ship types about to be merged, those that stay included
   */
  void lockShipsOf(@NotNull Collection<UUID> shipTypeIds);
}
