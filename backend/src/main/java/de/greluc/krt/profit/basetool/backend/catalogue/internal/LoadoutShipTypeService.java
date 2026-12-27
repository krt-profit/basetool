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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptShips;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutShipTypes;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Answers from the concept-ship mark and the stored port trees which types carry loadouts. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LoadoutShipTypeService implements LoadoutShipTypes {

  private final ShipTypeLoadoutPortRepository ports;
  private final ShipTypeRepository shipTypes;

  @Override
  public boolean carriesLoadouts(@NotNull ShipType shipType) {
    return !ConceptShips.isConceptShip(shipType) && ports.existsByShipTypeId(shipType.getId());
  }

  @Override
  public @NotNull @Unmodifiable Set<UUID> carrying(@NotNull Collection<UUID> shipTypeIds) {
    if (shipTypeIds.isEmpty()) {
      return Set.of();
    }
    return shipTypes.findAllById(ports.findShipTypesWithTree(shipTypeIds)).stream()
        .filter(type -> !ConceptShips.isConceptShip(type))
        .map(ShipType::getId)
        .collect(Collectors.toUnmodifiableSet());
  }
}
