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

import de.greluc.krt.profit.basetool.backend.loadout.api.FreightGrid;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutChoice;
import de.greluc.krt.profit.basetool.backend.loadout.api.OutfitCargo;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipOutfit;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipOutfitReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.StandInPart;
import de.greluc.krt.profit.basetool.backend.loadout.api.StandInReason;
import de.greluc.krt.profit.basetool.backend.travel.api.EquippedShip;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrives;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads what the loadouts of hangar ships mean for a journey (REQ-LOADOUT-044). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ShipOutfitService implements ShipOutfitReader {

  private final OutfitResolver outfits;
  private final ShipDrives drives;

  @NotNull
  @Override
  @Unmodifiable
  public Map<UUID, ShipOutfit> read(@NotNull Map<UUID, LoadoutChoice> choices) {
    checkSize(choices.size());
    List<ResolvedOutfit> resolved =
        outfits.resolve(choices, slot -> DriveSlot.isDrive(slot) || CargoGrids.mayHoldGrid(slot));
    List<ShipDrive> flown =
        drives.flownWith(
            resolved.stream()
                .map(outfit ->
                    new EquippedShip(outfit.ship().shipTypeId(), DriveSlot.driveOf(outfit)))
                .toList());
    Map<UUID, ShipOutfit> answers = new HashMap<>();
    for (int index = 0; index < resolved.size(); index++) {
      ResolvedOutfit outfit = resolved.get(index);
      answers.put(
          outfit.ship().shipId(),
          new ShipOutfit(
              outfit.loadoutId(),
              outfit.chosenGone(),
              flown.get(index),
              CargoGrids.cargoOf(outfit),
              standIns(outfit.flown()),
              CargoGrids.freightOf(outfit.parts())));
    }
    return Map.copyOf(answers);
  }

  @NotNull
  @Override
  @Unmodifiable
  public Map<UUID, OutfitCargo> cargoOf(@NotNull Map<UUID, LoadoutChoice> choices) {
    checkSize(choices.size());
    return outfits.resolve(choices, CargoGrids::mayHoldGrid).stream()
        .collect(
            Collectors.toUnmodifiableMap(outfit -> outfit.ship().shipId(), CargoGrids::cargoOf));
  }

  private static void checkSize(int size) {
    if (size > MAX_SHIPS) {
      throw new IllegalArgumentException("At most " + MAX_SHIPS + " ships per read");
    }
  }

  @NotNull
  @Override
  @Unmodifiable
  public Map<UUID, List<FreightGrid>> factoryGrids(@NotNull Set<UUID> typeIds) {
    if (typeIds.size() > MAX_SHIPS) {
      throw new IllegalArgumentException("At most " + MAX_SHIPS + " types per read");
    }
    List<UUID> types = List.copyOf(typeIds);
    List<List<CountedPart>> parts = outfits.factoryParts(types, CargoGrids::mayHoldGrid);
    Map<UUID, List<FreightGrid>> grids = new HashMap<>();
    for (int i = 0; i < types.size(); i++) {
      grids.put(types.get(i), CargoGrids.freightOf(parts.get(i)));
    }
    return Map.copyOf(grids);
  }

  /**
   * Lists the slots on which the factory part counts, the empty slot of the quantum drive included.
   *
   * @param loadout the resolved loadout
   * @return the slots in game order
   */
  private static @NotNull List<StandInPart> standIns(@NotNull ResolvedLoadout loadout) {
    ResolvedSlot driveSlot = DriveSlot.of(loadout);
    List<StandInPart> named = new ArrayList<>();
    loadout.walk(slot -> {
      StandInReason reason = slot.entry() == null ? null : slot.entry().standIn();
      if (reason != null) {
        named.add(new StandInPart(slot.path(), slot.kind(), reason));
      } else if (slot.equals(driveSlot)
          && slot.origin() == PartOrigin.ENTRY
          && slot.itemId() == null) {
        named.add(new StandInPart(slot.path(), slot.kind(), StandInReason.EMPTY_DRIVE_SLOT));
      }
    });
    return named;
  }
}
