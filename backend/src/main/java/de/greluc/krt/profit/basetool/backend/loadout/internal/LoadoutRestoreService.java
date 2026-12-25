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
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRestoration;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRestorer;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutState;
import de.greluc.krt.profit.basetool.backend.loadout.api.SlotEntryRequest;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Puts loadouts back into an earlier state for an undo (REQ-LXCH-008). */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class LoadoutRestoreService implements LoadoutRestorer {

  private final ShipRepository ships;
  private final LoadoutRepository loadouts;
  private final LoadoutService labels;
  private final LoadoutMementos mementos;
  private final LoadoutEquipmentStore store;
  private final LoadoutEquipmentWriter writer;

  @Override
  public @NotNull LoadoutRestoration recreate(@NotNull UUID memberId, @NotNull LoadoutState state) {
    Optional<Ship> held = ships.lockHeldBy(state.shipId(), memberId);
    if (held.isEmpty()) {
      return LoadoutRestoration.GONE;
    }
    Ship ship = held.get();
    OptionalInt place = labels.freePlace(ship.getId());
    if (place.isEmpty() || isNameTaken(state)) {
      return LoadoutRestoration.PLACE_TAKEN;
    }
    mementos.add(ship, place.getAsInt(), kept(state));
    return LoadoutRestoration.RESTORED;
  }

  @Override
  public @NotNull LoadoutRestoration putBack(@NotNull UUID memberId, @NotNull LoadoutState state) {
    UUID id = state.id();
    Optional<Ship> held = loadouts.lockShipOf(id, memberId);
    Optional<Loadout> stored = held.isEmpty() ? Optional.empty() : loadouts.findById(id);
    if (held.isEmpty() || stored.isEmpty()) {
      return LoadoutRestoration.GONE;
    }
    if (isNameTaken(state)) {
      return LoadoutRestoration.PLACE_TAKEN;
    }
    LoadoutEquipmentChange change =
        LoadoutEquipmentChange.between(store.of(stored.get()), mementos.stillHeld(kept(state)));
    if (!change.isEmpty()) {
      writer.write(memberId, held.get(), id, stored.get().getEquipmentVersion(), change);
    }
    labels.restoreLabel(memberId, id, state.name(), state.erkulUrl());
    return LoadoutRestoration.RESTORED;
  }

  private boolean isNameTaken(@NotNull LoadoutState state) {
    return loadouts
        .findIdByShipIdAndName(state.shipId(), state.name())
        .filter(other -> !Objects.equals(other, state.id()))
        .isPresent();
  }

  private static @NotNull LoadoutMemento.Kept kept(@NotNull LoadoutState state) {
    return new LoadoutMemento.Kept(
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
        state.assignments());
  }
}
