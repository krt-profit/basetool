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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptMarkShipCounts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatusChange;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatusObserver;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Refreshes the open unit overviews when ship types change their status (REQ-HANGAR-013): a type
 * that becomes a concept ship moves its ships from the type rows into the box „Nicht flugbereit",
 * and back when the mark is lifted. Each unit holding a ship of a changed type and the all-units
 * room hear it once per trigger after the commit; types no ship holds announce nothing.
 */
@Component
@RequiredArgsConstructor
public class HangarTypeStatusLiveSync implements ShipTypeStatusObserver {

  private final ShipRepository shipRepository;
  private final HangarUnitLiveSync unitLiveSync;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull Map<UUID, ConceptMarkShipCounts> typeStatusesChanged(
      @NotNull List<ShipTypeStatusChange> changes) {
    Set<UUID> units = new LinkedHashSet<>();
    boolean held = false;
    for (ShipTypeStatusChange change : changes) {
      List<@Nullable UUID> ofType = shipRepository.findOrgUnitIdsByShipTypeId(change.shipTypeId());
      held |= !ofType.isEmpty();
      ofType.stream().filter(Objects::nonNull).forEach(units::add);
    }
    if (held) {
      unitLiveSync.unitsChanged(units);
    }
    return Map.of();
  }
}
