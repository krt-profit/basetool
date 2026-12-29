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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.hangar.api.HeldShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipCommands;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutBatch;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRevisionReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipLoadoutRevisions;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Locks every ship an undo touches at its start, so that no later step waits for one. */
@Component
@RequiredArgsConstructor
class ExchangeUndoShipLocks {

  private final ShipCommands shipCommands;
  private final HeldShipRepository ships;
  private final ShipRepository shipRepository;
  private final LoadoutRevisionReader loadouts;
  private final ExchangeClientWork clientWork;
  private final LoadoutBatch batch;

  /**
   * Takes the member's loaner locks, then the ships, their mission units and their active marks,
   * each in ascending id order, and reads what loadouts the ships hold and which of them others
   * wrote or use. That is read here because setting a ship's type back ends the shares that tell
   * it.
   *
   * @param member the member
   * @param clientId the client whose writes are undone
   * @param shipIds every ship and loaner the undo touches; an unknown one is left out
   * @param wholeHangar whether the undo sets ships or loaners back, which can end or change any
   *     loaner of the member; it then locks every ship of the member and their mission units
   * @param run whether an administrator's run undoes, which waits for a running write of the member
   *     up to the transaction's own lock timeout
   * @return the locked ships
   */
  @NotNull
  ExchangeUndoShips lock(
      @NotNull UUID member,
      @NotNull String clientId,
      @NotNull Collection<UUID> shipIds,
      boolean wholeHangar,
      boolean run) {
    if (shipIds.isEmpty()) {
      return ExchangeUndoShips.none();
    }
    if (run) {
      shipCommands.lockLoanersForRun(member);
    } else {
      shipCommands.lockLoaners(member);
    }
    List<UUID> locked;
    if (wholeHangar) {
      locked = shipRepository.lockIdsOwnedBy(List.of(member));
      shipCommands.lockMissionUnits(locked);
    } else {
      locked = ships.lockAllHeldByOrderById(shipIds, member).stream().map(Ship::getId).toList();
    }
    batch.holdMarks(locked);
    List<UUID> held = locked.stream().filter(shipIds::contains).toList();
    Map<UUID, ShipLoadoutRevisions> stored = loadouts.onShips(member, held);
    return new ExchangeUndoShips(
        stored,
        clientWork.othersOf(
            member,
            clientId,
            stored.values().stream().flatMap(ship -> ship.loadouts().stream()).toList()));
  }
}
