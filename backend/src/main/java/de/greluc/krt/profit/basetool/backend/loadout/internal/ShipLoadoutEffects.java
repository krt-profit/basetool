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

import de.greluc.krt.profit.basetool.backend.hangar.api.RestoredLoadouts;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLoadoutCount;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLoadoutObserver;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

/**
 * What a change of a hangar ship does to its loadouts (REQ-LOADOUT-019). A type change and a
 * concept mark clear the active mark and keep the loadouts; a deleted ship's row takes them along.
 * A share ends with a type change and with the ship (REQ-LOADOUT-040).
 */
@Component
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class ShipLoadoutEffects implements ShipLoadoutObserver {

  private final LoadoutRepository loadouts;
  private final ActiveLoadoutRepository marks;
  private final LoadoutMementos mementos;
  private final LoadoutLiveSync liveSync;
  private final LoadoutShares shares;

  @Override
  public void holdMarks(@NotNull Collection<UUID> shipIds) {
    marks.holdAllOf(shipIds);
  }

  @Override
  public @NotNull ShipLoadoutCount typeChanged(@NotNull UUID shipId) {
    List<UUID> ship = List.of(shipId);
    ShipLoadoutCount cleared = clearMarks(ship).getOrDefault(shipId, ShipLoadoutCount.NONE);
    long ended = shares.endOfShips(ship).getOrDefault(shipId, 0L);
    loadouts.findOwnersOf(ship).forEach(liveSync::loadoutsChanged);
    return new ShipLoadoutCount(cleared.loadouts(), cleared.activeMarks(), ended);
  }

  @Override
  public @NotNull @Unmodifiable Map<UUID, ShipLoadoutCount> becameConceptShips(
      @NotNull Collection<UUID> shipIds) {
    return clearMarks(shipIds);
  }

  @Override
  public @NotNull @Unmodifiable Map<UUID, ShipLoadoutCount> shipsLeave(
      @NotNull Collection<UUID> shipIds) {
    if (shipIds.isEmpty()) {
      return Map.of();
    }
    Map<UUID, Long> ended = shares.endOfShips(shipIds);
    return loadouts.findMarksOf(shipIds).stream()
        .collect(
            Collectors.toUnmodifiableMap(
                ShipLoadoutMark::shipId,
                ship ->
                    new ShipLoadoutCount(
                        ship.loadouts(),
                        ship.activeLoadoutId() == null ? 0 : 1,
                        ended.getOrDefault(ship.shipId(), 0L))));
  }

  @Override
  public @Nullable JsonNode capture(@NotNull UUID shipId) {
    return mementos.capture(shipId);
  }

  @Override
  public @NotNull RestoredLoadouts shipRestored(@NotNull UUID shipId, @NotNull JsonNode captured) {
    return mementos.restore(shipId, captured);
  }

  /**
   * Leaves the ships without an active loadout.
   *
   * @param shipIds the ships, locked or just written by the caller
   * @return the loadouts and the cleared marks of every ship that has a loadout
   */
  private @NotNull @Unmodifiable Map<UUID, ShipLoadoutCount> clearMarks(
      @NotNull Collection<UUID> shipIds) {
    Map<UUID, ShipLoadoutCount> counts = new HashMap<>();
    for (ShipLoadoutMark ship : loadouts.findMarksOf(shipIds)) {
      counts.put(ship.shipId(), new ShipLoadoutCount(ship.loadouts(), 0, 0));
    }
    List<ActiveLoadout> cleared = marks.lockMarkedOf(shipIds);
    for (ActiveLoadout mark : cleared) {
      mark.clear();
      counts.computeIfPresent(
          mark.getId(), (_, count) -> new ShipLoadoutCount(count.loadouts(), 1, 0));
    }
    marks.saveAllAndFlush(cleared);
    return Map.copyOf(counts);
  }
}
