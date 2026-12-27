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

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeChangeSetAdapter.Planned;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeChangeSetAdapter.Write;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutChangeSet;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutChangeSet.Op;
import de.greluc.krt.profit.basetool.backend.hangar.api.HeldShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLockWait;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipsBusyException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutBatch;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutState;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutStateReader;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Starts the runs of loadout change sets and holds what they work with (REQ-LXCH-006). */
@Component
@RequiredArgsConstructor
class ExchangeLoadoutRuns {

  /** Writes the loadouts. */
  final LoadoutBatch batch;

  /** Reads the loadouts around a write. */
  final LoadoutStateReader states;

  /** Holds the installations' own ids. */
  final ExchangeLoadoutLinks links;

  /** Records the writes for the undo. */
  final ExchangeJournalService journal;

  /** Tells what became of a loadout that is gone. */
  final ExchangeChangeRepository changes;

  /** Names the patch change behind a change. */
  final ExchangePatchRemovals patchRemovals;

  /** Refreshes the member's open pages. */
  final ExchangeLiveSync liveSync;

  private final HeldShipRepository ships;
  private final ShipLockWait shipWait;

  /**
   * Locks every ship a change set touches and then their active marks, each in ascending order of
   * the ships' ids, holds the items its ops name, and reads the loadouts it names.
   *
   * @param caller the client, installation and member
   * @param batchId the change set's id in the journal
   * @param plan the ops
   * @param dryRun whether the caller rolls everything back
   * @return the run
   * @throws ShipsBusyException when another transaction holds one of the ships past the bound
   * @throws org.springframework.dao.PessimisticLockingFailureException when another transaction
   *     holds a mark or an item past the bound
   */
  @NotNull
  ExchangeLoadoutRun start(
      @NotNull ExchangeCaller caller,
      @NotNull UUID batchId,
      @NotNull List<Planned<Op>> plan,
      boolean dryRun) {
    Set<UUID> named = new HashSet<>();
    Set<UUID> shipIds = new HashSet<>();
    Set<UUID> items = new HashSet<>();
    for (Planned<Op> planned : plan) {
      if (planned instanceof Write<Op>(Op op)) {
        addId(named, op.loadoutId());
        addId(shipIds, op.shipId());
        addId(shipIds, op.loanerId());
        Stream.concat(
                op.slots().stream().map(ExchangeLoadoutChangeSet.Slot::itemBt),
                Stream.ofNullable(op.paint()).map(ExchangeLoadoutChangeSet.Paint::itemBt))
            .filter(Objects::nonNull)
            .forEach(items::add);
      }
    }
    states.of(caller.member(), named).values().stream()
        .map(LoadoutState::shipId)
        .forEach(shipIds::add);
    Map<UUID, Boolean> loaners =
        shipWait.bounded(() -> ships.lockAllHeldByOrderById(shipIds, caller.member())).stream()
            .collect(Collectors.toUnmodifiableMap(Ship::getId, Ship::isLoaner));
    batch.hold(loaners.keySet(), items);
    return new ExchangeLoadoutRun(
        this, caller, batchId, dryRun, loaners, states.of(caller.member(), named));
  }

  private static void addId(@NotNull Set<UUID> ids, @Nullable String raw) {
    UUID id = ExchangeIds.parse(raw);
    if (id != null) {
      ids.add(id);
    }
  }
}
