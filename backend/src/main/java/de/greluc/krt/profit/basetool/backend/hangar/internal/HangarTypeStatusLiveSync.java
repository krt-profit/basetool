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
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatusObserver;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Refreshes the open unit overviews when a ship type's status changes (REQ-HANGAR-013): a type that
 * becomes a concept ship moves its ships from the type rows into the box „Nicht flugbereit", and
 * back when the mark is lifted. Each unit holding a ship of the type and the all-units room hear it
 * after the commit; a type no ship holds announces nothing.
 */
@Component
@RequiredArgsConstructor
public class HangarTypeStatusLiveSync implements ShipTypeStatusObserver {

  private final ShipRepository shipRepository;
  private final HangarUnitLiveSync unitLiveSync;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull ConceptMarkShipCounts typeStatusChanged(
      @NotNull UUID shipTypeId, @NotNull ShipTypeStatus from, @NotNull ShipTypeStatus to) {
    List<@Nullable UUID> units = shipRepository.findOrgUnitIdsByShipTypeId(shipTypeId);
    if (!units.isEmpty()) {
      unitLiveSync.unitsChanged(units.stream().filter(Objects::nonNull).toList());
    }
    return ConceptMarkShipCounts.NONE;
  }
}
