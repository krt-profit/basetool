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

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeEntryRestorer.UndoScope;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeJournalRepository.UndoneMark;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeMarkTrail.Step;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRevisionReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.ShipLoadoutRevisions;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.BinaryOperator;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Remembers in the journal how far each undo moved the active mark of a ship, so that a later undo
 * does not take that for a change by somebody else (REQ-LXCH-008).
 */
@Component
@RequiredArgsConstructor
class ExchangeUndoMarks {

  /** Of two entries the one written later. */
  private static final BinaryOperator<ExchangeJournalEntry> LATER =
      BinaryOperator.maxBy(Comparator.comparingLong(ExchangeJournalEntry::getSeq));

  private final ExchangeJournalRepository journalRepository;
  private final LoadoutRevisionReader loadouts;

  /**
   * Reads how earlier undos moved the marks of some ships.
   *
   * @param member the member
   * @param shipIds the ships
   * @return the moves by ship; a ship without any is absent
   */
  @NotNull
  Map<UUID, List<Step>> of(@NotNull UUID member, @NotNull Collection<UUID> shipIds) {
    return shipIds.isEmpty()
        ? Map.of()
        : journalRepository.findUndoneMarks(member, shipIds).stream()
            .collect(
                Collectors.groupingBy(
                    UndoneMark::getShipId,
                    Collectors.mapping(
                        mark -> new Step(mark.getFound(), mark.getLeft()), Collectors.toList())));
  }

  /**
   * Keeps how far this undo moved the marks, each on the newest journal entry of the ship it
   * closed, which the retention removes last.
   *
   * @param scope the member and the ships as the undo locked them
   * @param writes the client's writes to loadouts and marks
   * @param marksFrom by ship the counter the first write found whose move of the mark was taken
   *     back
   * @param closed the entries of everything the undo changed, newest first each
   */
  void keep(
      @NotNull UndoScope scope,
      @NotNull ExchangeLoadoutWrites writes,
      @NotNull Map<UUID, Long> marksFrom,
      @NotNull Collection<List<ExchangeJournalEntry>> closed) {
    Map<String, UUID> ships = writes.shipsByKey();
    Map<UUID, ExchangeJournalEntry> entries = new TreeMap<>();
    for (List<ExchangeJournalEntry> group : closed) {
      ExchangeJournalEntry newest = group.getFirst();
      UUID ship = shipOf(newest, ships);
      if (ship != null && scope.ships().storedOn(ship) != null) {
        entries.merge(ship, newest, LATER);
      }
    }
    if (entries.isEmpty()) {
      return;
    }
    Map<UUID, ShipLoadoutRevisions> now = loadouts.onShips(scope.member(), entries.keySet());
    entries.forEach((ship, entry) -> {
      long before = scope.ships().activeVersionOf(ship);
      long found = Math.min(before, marksFrom.getOrDefault(ship, before));
      long left = Objects.requireNonNull(now.get(ship)).activeVersion();
      if (left > found) {
        journalRepository.keepUndoneMark(entry.getId(), ship, found, left);
      }
    });
  }

  private static @Nullable UUID shipOf(
      @NotNull ExchangeJournalEntry entry, @NotNull Map<String, UUID> shipsByKey) {
    return switch (entry.getResource()) {
      case LOADOUT -> shipsByKey.get(entry.getEntityKey());
      case SHIP -> ExchangeIds.parse(entry.getEntityKey());
      case BLUEPRINT, STOCK, ORG_STOCK, REFINERY_ORDER, LOANER, LOADOUT_NOTE -> null;
      case null -> throw new NullPointerException("resource");
    };
  }
}
