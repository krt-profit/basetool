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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutShipTypes;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutChoice;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/**
 * Computes the lines about the loadouts of some ships, with a number of queries that does not
 * depend on how many there are. It checks no access. Callers hold a transaction.
 */
@Component
@RequiredArgsConstructor
class KeyValuesReader {

  private final OutfitResolver outfits;
  private final LoadoutShipTypes shipTypes;
  private final LoadoutCatalogueReader catalogueReader;
  private final CountedParts countedParts;
  private final LoadoutCalculationMetrics metrics;

  /**
   * Computes the lines.
   *
   * @param choices the loadout each ship is shown with, by ship
   * @return one line per ship the hangar holds, by ship id; a ship whose type carries no loadouts
   *     has none
   */
  @NotNull
  @Unmodifiable
  List<ShipKeyValuesDto> of(@NotNull Map<UUID, LoadoutChoice> choices) {
    return choices.isEmpty() ? List.of() : metrics.time(() -> lines(choices));
  }

  private @NotNull @Unmodifiable List<ShipKeyValuesDto> lines(
      @NotNull Map<UUID, LoadoutChoice> choices) {
    List<ResolvedOutfit> resolved = outfits.resolve(choices, _ -> true);
    Map<UUID, KeyValuesDto> standard =
        standardOf(
            resolved.stream()
                .filter(outfit -> outfit.loadoutId() == null)
                .map(outfit -> outfit.ship().shipTypeId())
                .collect(Collectors.toSet()));
    List<ShipKeyValuesDto> lines = new ArrayList<>();
    for (ResolvedOutfit outfit : resolved) {
      UUID shipId = outfit.ship().shipId();
      if (outfit.loadoutId() != null) {
        lines.add(
            new ShipKeyValuesDto(
                shipId,
                false,
                outfit.flown().stale(),
                KeyValuesDto.of(outfit.flown(), outfit.parts())));
      } else {
        KeyValuesDto values = standard.get(outfit.ship().shipTypeId());
        if (values != null) {
          lines.add(new ShipKeyValuesDto(shipId, true, false, values));
        }
      }
    }
    lines.sort(Comparator.comparing(ShipKeyValuesDto::shipId));
    return List.copyOf(lines);
  }

  private @NotNull @Unmodifiable Map<UUID, KeyValuesDto> standardOf(
      @NotNull Set<UUID> shipTypeIds) {
    List<UUID> carrying =
        shipTypeIds.isEmpty() ? List.of() : List.copyOf(shipTypes.carrying(shipTypeIds));
    if (carrying.isEmpty()) {
      return Map.of();
    }
    LoadoutCatalogue catalogue = catalogueReader.read(Set.copyOf(carrying), Set.of());
    List<ResolvedLoadout> resolved =
        carrying.stream()
            .map(type -> LoadoutResolver.resolve(type, LoadoutEquipment.NONE, catalogue))
            .toList();
    List<List<CountedPart>> parts = countedParts.ofAll(resolved, _ -> true);
    Map<UUID, KeyValuesDto> values = new HashMap<>();
    for (int index = 0; index < carrying.size(); index++) {
      values.put(carrying.get(index), KeyValuesDto.of(resolved.get(index), parts.get(index)));
    }
    return Map.copyOf(values);
  }
}
