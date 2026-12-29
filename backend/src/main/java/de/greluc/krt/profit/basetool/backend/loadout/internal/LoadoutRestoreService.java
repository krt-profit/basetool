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

import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutFormer;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRestoration;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRestored;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRestorer;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutState;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

/** Puts loadouts back into an earlier state for an undo (REQ-LXCH-008). */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class LoadoutRestoreService implements LoadoutRestorer {

  private static final LoadoutRestored GONE =
      new LoadoutRestored(LoadoutRestoration.GONE, null, List.of());
  private static final LoadoutRestored PLACE_TAKEN =
      new LoadoutRestored(LoadoutRestoration.PLACE_TAKEN, null, List.of());

  private final ShipRepository ships;
  private final LoadoutRepository loadouts;
  private final LoadoutService labels;
  private final LoadoutMementos mementos;
  private final LoadoutEquipmentStore store;
  private final LoadoutEquipmentWriter writer;
  private final LoadoutLiveSync liveSync;

  @Override
  public void announceRestored(@NotNull UUID memberId) {
    liveSync.hangarChanged(memberId);
  }

  @Override
  public void holdItems(
      @NotNull Collection<LoadoutState> formers,
      @NotNull Collection<JsonNode> captured,
      @NotNull Collection<UUID> others) {
    mementos.holdItems(
        formers.stream().map(LoadoutRestoreService::kept).toList(), captured, others);
  }

  @Override
  public @NotNull @Unmodifiable Map<UUID, LoadoutRestored> restore(
      @NotNull UUID memberId, @NotNull UUID shipId, @NotNull List<LoadoutFormer> formers) {
    if (formers.isEmpty()) {
      return Map.of();
    }
    Map<UUID, LoadoutRestored> results = new HashMap<>();
    if (ships.lockHeldBy(shipId, memberId).isEmpty()) {
      formers.forEach(former -> results.put(former.state().id(), GONE));
      return Map.copyOf(results);
    }
    formers.forEach(former -> results.put(former.state().id(), PLACE_TAKEN));
    LoadoutComeback comeback =
        LoadoutComeback.plan(
            loadouts.findByShipIdOrderByCreatedAtAscIdAsc(shipId),
            formers,
            this::lowerCased,
            LoadoutService.MAX_PER_SHIP);
    comeback.inTheWay().forEach(id -> loadouts.park(id, id.toString()));
    for (LoadoutFormer former : comeback.possible()) {
      UUID current = former.currentId();
      KeptParts parts = mementos.partsOf(kept(former.state()));
      UUID id =
          current == null
              ? recreate(memberId, shipId, parts)
              : putBack(memberId, current, former.state(), parts.sets());
      results.put(
          former.state().id(),
          new LoadoutRestored(LoadoutRestoration.RESTORED, id, parts.leftOut(id)));
    }
    return Map.copyOf(results);
  }

  private @NotNull List<String> lowerCased(@NotNull List<String> names) {
    return loadouts.lowerCased(names.toArray(String[]::new));
  }

  private @NotNull UUID recreate(
      @NotNull UUID memberId, @NotNull UUID shipId, @NotNull KeptParts parts) {
    Ship ship = Entities.require(ships.lockHeldBy(shipId, memberId), "Ship not found");
    return mementos.add(ship, labels.freePlace(shipId).orElseThrow(), parts);
  }

  private @NotNull UUID putBack(
      @NotNull UUID memberId,
      @NotNull UUID id,
      @NotNull LoadoutState state,
      @NotNull LoadoutEquipment wanted) {
    Ship ship =
        Entities.require(loadouts.lockShipOf(id, memberId), LoadoutService.LOADOUT_NOT_FOUND);
    Loadout stored = Entities.require(loadouts.findById(id), LoadoutService.LOADOUT_NOT_FOUND);
    LoadoutEquipmentChange change = LoadoutEquipmentChange.between(store.of(stored), wanted);
    if (!change.isEmpty()) {
      writer.write(memberId, ship, id, stored.getEquipmentVersion(), change);
    }
    labels.restoreLabel(memberId, id, state.name(), state.erkulUrl());
    return id;
  }

  private static @NotNull LoadoutMemento.Kept kept(@NotNull LoadoutState state) {
    return new LoadoutMemento.Kept(
        state.id(),
        state.counters(),
        state.name(),
        state.erkulUrl(),
        state.paintItemId(),
        state.buildVersion(),
        state.activeSince(),
        state.entries().stream()
            .map(entry ->
                new SlotEntryRequest(
                    entry.slot(),
                    entry.itemId(),
                    entry.acquisition(),
                    entry.blueprintGuid(),
                    entry.qualities()))
            .toList(),
        state.assignments(),
        state.itemNames());
  }
}
