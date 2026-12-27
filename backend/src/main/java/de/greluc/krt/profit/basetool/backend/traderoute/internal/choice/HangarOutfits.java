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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.choice;

import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutChoice;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipOutfit;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipOutfitReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.StoredLoadout;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Gatherers;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Reads what hangar ships fly with for every loadout a member can choose (REQ-TRADE-017). */
@Component
@RequiredArgsConstructor
class HangarOutfits {

  private final ShipOutfitReader reader;

  /**
   * Reads the outfits of the active, the default and every stored loadout.
   *
   * @param shipIds the ships
   * @param stored the stored loadouts of the ships
   * @return the outfits by ship and loadout; a ship the hangar no longer holds is absent
   */
  @NotNull
  Map<UUID, Map<LoadoutChoice, ShipOutfit>> read(
      @NotNull Collection<UUID> shipIds, @NotNull List<StoredLoadout> stored) {
    Map<UUID, List<LoadoutChoice>> choices = new HashMap<>();
    for (UUID shipId : shipIds) {
      choices.put(
          shipId,
          new ArrayList<>(List.of(new LoadoutChoice.Active(), new LoadoutChoice.Default())));
    }
    for (StoredLoadout loadout : stored) {
      List<LoadoutChoice> ofShip = choices.get(loadout.shipId());
      if (ofShip != null) {
        ofShip.add(new LoadoutChoice.Stored(loadout.id()));
      }
    }
    int rounds = choices.values().stream().mapToInt(List::size).max().orElse(0);
    Map<UUID, Map<LoadoutChoice, ShipOutfit>> outfits = new HashMap<>();
    IntStream.range(0, rounds)
        .boxed()
        .flatMap(round -> roundOf(choices, round).stream())
        .forEach(asked ->
            reader
                .read(asked)
                .forEach((shipId, outfit) ->
                    outfits
                        .computeIfAbsent(shipId, _ -> new HashMap<>())
                        .put(asked.get(shipId), outfit)));
    return outfits;
  }

  /** Takes one loadout of each ship, for one read answers for a ship once. */
  @NotNull
  private static List<Map<UUID, LoadoutChoice>> roundOf(
      @NotNull Map<UUID, List<LoadoutChoice>> choices, int round) {
    return choices.entrySet().stream()
        .filter(ship -> ship.getValue().size() > round)
        .gather(Gatherers.windowFixed(ShipOutfitReader.MAX_SHIPS))
        .map(window ->
            window.stream()
                .collect(Collectors.toMap(Map.Entry::getKey, ship -> ship.getValue().get(round))))
        .toList();
  }
}
