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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptMarkShipCounts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatusChange;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatusObserver;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tells the open loadout pages of everyone who holds a ship of a type that became a concept ship or
 * stopped being one, and the open pages of its shared loadouts (REQ-LOADOUT-048): its loadouts
 * start or stop to be dormant.
 */
@Component
@RequiredArgsConstructor
public class LoadoutTypeStatusLiveSync implements ShipTypeStatusObserver {

  private final LoadoutRepository loadouts;
  private final LoadoutLiveSync liveSync;
  private final LoadoutShares shares;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull @Unmodifiable Map<UUID, ConceptMarkShipCounts> typeStatusesChanged(
      @NotNull List<ShipTypeStatusChange> changes) {
    List<UUID> moved =
        changes.stream()
            .filter(change -> change.from().isConceptShip() != change.to().isConceptShip())
            .map(ShipTypeStatusChange::shipTypeId)
            .toList();
    if (!moved.isEmpty()) {
      loadouts.findOwnersOfTypes(moved).forEach(liveSync::loadoutsChanged);
      shares.changed(loadouts.findIdsOfTypes(moved));
    }
    return Map.of();
  }
}
