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

import java.util.Collection;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Tells the open loadout pages of everyone who holds a ship of a type, and the open pages of its
 * shared loadouts, that its loadouts read differently (REQ-LOADOUT-048). Callers hold a
 * transaction.
 */
@Component
@RequiredArgsConstructor
class LoadoutTypeSignals {

  private final LoadoutRepository loadouts;
  private final LoadoutLiveSync liveSync;
  private final LoadoutShares shares;

  /**
   * Announces a change of some ship types.
   *
   * @param shipTypeIds the ship types, at least one
   */
  void changed(@NotNull Collection<UUID> shipTypeIds) {
    loadouts.findOwnersOfTypes(shipTypeIds).forEach(liveSync::loadoutsChanged);
    shares.changed(loadouts.findIdsOfTypes(shipTypeIds));
  }
}
