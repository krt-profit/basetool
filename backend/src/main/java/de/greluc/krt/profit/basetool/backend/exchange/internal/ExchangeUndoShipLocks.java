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

import de.greluc.krt.profit.basetool.backend.hangar.api.HeldLoaner;
import de.greluc.krt.profit.basetool.backend.hangar.api.HeldShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipCommands;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutBatch;
import de.greluc.krt.profit.basetool.backend.loadout.api.StoredLoadoutReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.StoredShipLoadouts;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.util.function.SingletonSupplier;

/** Locks every ship an undo touches at its start, so that no later step waits for one. */
@Component
@RequiredArgsConstructor
class ExchangeUndoShipLocks {

  private final ShipCommands shipCommands;
  private final HeldShipRepository ships;
  private final StoredLoadoutReader loadouts;
  private final ExchangeClientWork clientWork;
  private final LoadoutBatch batch;

  /**
   * Takes the member's loaner locks, then the ships and then their active marks, each in ascending
   * order of the ships' ids, and reads what loadouts they hold.
   *
   * @param member the member
   * @param clientId the client whose writes are undone
   * @param shipIds every ship and loaner the undo touches; an unknown one is left out
   * @param settlesLoaners whether the undo sets ships back, which can end or change any loaner of
   *     the member
   * @return the locked ships
   */
  @NotNull
  ExchangeUndoShips lock(
      @NotNull UUID member,
      @NotNull String clientId,
      @NotNull Collection<UUID> shipIds,
      boolean settlesLoaners) {
    if (shipIds.isEmpty()) {
      return ExchangeUndoShips.none();
    }
    shipCommands.lockLoaners(member);
    Set<UUID> ids = new HashSet<>(shipIds);
    if (settlesLoaners) {
      ships.findLoanersOf(member).stream().map(HeldLoaner::id).forEach(ids::add);
    }
    List<UUID> locked =
        ships.lockAllHeldByOrderById(ids, member).stream().map(Ship::getId).toList();
    batch.holdMarks(locked);
    List<UUID> held = locked.stream().filter(shipIds::contains).toList();
    Map<UUID, StoredShipLoadouts> stored = loadouts.onShips(member, held);
    return new ExchangeUndoShips(
        stored,
        SingletonSupplier.of(() ->
            clientWork.othersOf(
                member,
                clientId,
                stored.values().stream().flatMap(ship -> ship.loadouts().stream()).toList())));
  }
}
