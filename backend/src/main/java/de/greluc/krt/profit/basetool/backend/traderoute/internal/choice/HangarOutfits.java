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
import de.greluc.krt.profit.basetool.backend.loadout.api.OutfitCargo;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipOutfit;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipOutfitReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.StoredLoadout;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.stream.Collectors;
import java.util.stream.Gatherers;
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
    Map<UUID, Deque<LoadoutChoice>> pending = pendingChoices(shipIds, stored);
    Map<UUID, Map<LoadoutChoice, ShipOutfit>> outfits = new HashMap<>();
    while (!pending.isEmpty()) {
      for (Map<UUID, LoadoutChoice> batch : nextRound(pending)) {
        Map<UUID, ShipOutfit> answers = reader.read(batch);
        for (UUID shipId : batch.keySet()) {
          ShipOutfit outfit = answers.get(shipId);
          if (outfit == null) {
            pending.remove(shipId);
            outfits.remove(shipId);
            continue;
          }
          Deque<LoadoutChoice> choices = Objects.requireNonNull(pending.get(shipId));
          keep(choices, outfit, outfits.computeIfAbsent(shipId, _ -> new HashMap<>()));
          if (choices.isEmpty()) {
            pending.remove(shipId);
          }
        }
      }
    }
    return outfits;
  }

  /**
   * Checks stored cargo only where neither the active nor the factory outfit has room.
   *
   * @param base the active and factory outfits
   * @param stored the alternatives by ship
   * @param usable whether the cargo can carry trade goods
   * @return the ships with at least one usable outfit among those with alternatives
   */
  @NotNull
  Set<UUID> withRoom(
      @NotNull Map<UUID, Map<LoadoutChoice, ShipOutfit>> base,
      @NotNull Map<UUID, List<StoredLoadout>> stored,
      @NotNull BiPredicate<UUID, OutfitCargo> usable) {
    Set<UUID> accepted = new HashSet<>();
    Map<UUID, Deque<LoadoutChoice>> pending = new HashMap<>();
    stored.forEach((id, alternatives) -> {
      Map<LoadoutChoice, ShipOutfit> outfits = base.get(id);
      if (outfits == null) {
        return;
      }
      if (outfits.values().stream().anyMatch(outfit -> usable.test(id, outfit.cargo()))) {
        accepted.add(id);
        return;
      }
      UUID active = Objects.requireNonNull(outfits.get(new LoadoutChoice.Active())).loadoutId();
      for (StoredLoadout option : alternatives) {
        if (!option.id().equals(active)) {
          pending
              .computeIfAbsent(id, _ -> new ArrayDeque<>())
              .add(new LoadoutChoice.Stored(option.id()));
        }
      }
    });
    while (!pending.isEmpty()) {
      for (Map<UUID, LoadoutChoice> batch : nextRound(pending)) {
        checkCargo(batch, pending, accepted, usable);
      }
    }
    return accepted;
  }

  private void checkCargo(
      @NotNull Map<UUID, LoadoutChoice> batch,
      @NotNull Map<UUID, Deque<LoadoutChoice>> pending,
      @NotNull Set<UUID> accepted,
      @NotNull BiPredicate<UUID, OutfitCargo> usable) {
    Map<UUID, OutfitCargo> cargo = reader.cargoOf(batch);
    for (UUID id : batch.keySet()) {
      Deque<LoadoutChoice> choices = Objects.requireNonNull(pending.get(id));
      choices.removeFirst();
      OutfitCargo hold = cargo.get(id);
      if (hold != null && usable.test(id, hold)) {
        accepted.add(id);
        pending.remove(id);
      } else if (hold == null || choices.isEmpty()) {
        pending.remove(id);
      }
    }
  }

  @NotNull
  private static Map<UUID, Deque<LoadoutChoice>> pendingChoices(
      @NotNull Collection<UUID> shipIds, @NotNull List<StoredLoadout> stored) {
    Map<UUID, Deque<LoadoutChoice>> pending = new HashMap<>();
    for (UUID shipId : shipIds) {
      pending.put(
          shipId,
          new ArrayDeque<>(List.of(new LoadoutChoice.Active(), new LoadoutChoice.Default())));
    }
    for (StoredLoadout loadout : stored) {
      Deque<LoadoutChoice> ofShip = pending.get(loadout.shipId());
      if (ofShip != null) {
        ofShip.addLast(new LoadoutChoice.Stored(loadout.id()));
      }
    }
    return pending;
  }

  private static void keep(
      @NotNull Deque<LoadoutChoice> pending,
      @NotNull ShipOutfit outfit,
      @NotNull Map<LoadoutChoice, ShipOutfit> outfits) {
    LoadoutChoice choice = pending.removeFirst();
    outfits.put(choice, outfit);
    if (choice instanceof LoadoutChoice.Active) {
      UUID id = outfit.loadoutId();
      LoadoutChoice actual =
          id == null ? new LoadoutChoice.Default() : new LoadoutChoice.Stored(id);
      if (pending.remove(actual)) {
        outfits.put(actual, outfit);
      }
    }
  }

  /** Takes one loadout of each ship, for one read answers for a ship once. */
  @NotNull
  private static List<Map<UUID, LoadoutChoice>> nextRound(
      @NotNull Map<UUID, Deque<LoadoutChoice>> choices) {
    return choices.entrySet().stream()
        .gather(Gatherers.windowFixed(ShipOutfitReader.MAX_SHIPS))
        .map(window ->
            window.stream()
                .collect(Collectors.toMap(Map.Entry::getKey, ship -> ship.getValue().getFirst())))
        .toList();
  }
}
