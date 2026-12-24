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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptMarkShipCounts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatusChange;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatusObserver;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the {@code typeStatus} of the exchange ship feed and the dormancy of the loadout feed fresh
 * (REQ-XCH-017, REQ-LXCH-003): when a catalogue trigger changes the status of ship types, every
 * ship and every loadout of each type, of every member, comes into its feed again in the trigger's
 * transaction, attributed to whoever made the change. It changes no hangar ship.
 */
@Component
@RequiredArgsConstructor
public class ExchangeShipTypeStatusFeed implements ShipTypeStatusObserver {

  private final ExchangeChangeRepository changeRepository;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull Map<UUID, ConceptMarkShipCounts> typeStatusesChanged(
      @NotNull List<ShipTypeStatusChange> changes) {
    for (ShipTypeStatusChange change : changes) {
      changeRepository.announceShipsOfType(change.shipTypeId());
      changeRepository.announceLoadoutsOfType(change.shipTypeId());
    }
    return Map.of();
  }
}
