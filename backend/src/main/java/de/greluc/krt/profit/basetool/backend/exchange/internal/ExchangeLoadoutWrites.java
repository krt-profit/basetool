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

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoadoutJournal.Changed;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoadoutJournal.Linked;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoadoutJournal.Mark;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoadoutJournal.MarkMove;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoadoutJournal.Marked;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A client's writes to loadouts and active marks that one undo covers, put together ship by ship
 * (REQ-LXCH-008).
 *
 * @param byShip the writes by ship, in ascending order of the ships' ids
 * @param linked the loadouts the client only linked
 * @param unreadable the journal keys of the writes whose state cannot be read
 */
record ExchangeLoadoutWrites(
    @NotNull Map<UUID, ShipWrites> byShip,
    @NotNull List<Linked> linked,
    @NotNull List<String> unreadable) {

  /**
   * Reads the writes from the journal.
   *
   * @param journal reads the states
   * @param loadouts the entries of each loadout and mark, newest first
   * @param ships the entries of each ship, whose retypes cleared marks
   * @return the writes
   */
  static @NotNull ExchangeLoadoutWrites read(
      @NotNull ExchangeLoadoutJournal journal,
      @NotNull Collection<List<ExchangeJournalEntry>> loadouts,
      @NotNull Collection<List<ExchangeJournalEntry>> ships) {
    ExchangeLoadoutWrites writes =
        new ExchangeLoadoutWrites(new TreeMap<>(), new ArrayList<>(), new ArrayList<>());
    for (List<ExchangeJournalEntry> group : loadouts) {
      switch (journal.read(group)) {
        case null -> writes.unreadable.add(group.getFirst().getEntityKey());
        case Linked onlyLinked -> writes.linked.add(onlyLinked);
        case Changed changed -> writes.of(changed.shipId()).loadouts.add(changed);
        case Marked marked -> writes.of(marked.shipId()).marks.add(marked);
      }
    }
    for (List<ExchangeJournalEntry> group : ships) {
      for (ExchangeJournalEntry entry : group) {
        MarkMove cleared = journal.clearedBy(entry);
        if (cleared != null) {
          writes.of(UUID.fromString(entry.getEntityKey())).retypes.add(cleared);
        }
      }
    }
    return writes;
  }

  private @NotNull ShipWrites of(@NotNull UUID shipId) {
    return byShip.computeIfAbsent(shipId, _ -> new ShipWrites());
  }

  /** The client's writes to the loadouts and the mark of one ship. */
  static final class ShipWrites {

    private final List<Changed> loadouts = new ArrayList<>();
    private final List<Marked> marks = new ArrayList<>();
    private final List<MarkMove> retypes = new ArrayList<>();

    /**
     * Lists the writes to the ship's loadouts.
     *
     * @return the writes, the loadout written last first
     */
    @NotNull
    List<Changed> loadoutsNewestFirst() {
      return loadouts.stream()
          .sorted(Comparator.comparingLong(Changed::lastWrite).reversed())
          .toList();
    }

    /**
     * Lists the journaled writes to the ship's mark.
     *
     * @return the writes, at most one element
     */
    @NotNull
    List<Marked> marks() {
      return marks;
    }

    /**
     * Tells the mark before the client's first move of it.
     *
     * @param withRetypes whether the undo takes the client's retypes back as well
     * @return the mark, or {@code null} when the undo takes no move of it back
     */
    @Nullable
    Mark formerMark(boolean withRetypes) {
      return Stream.concat(moves(), withRetypes ? retypes.stream() : Stream.empty())
          .min(Comparator.comparingLong(MarkMove::first))
          .map(MarkMove::before)
          .orElse(null);
    }

    /**
     * Tells the counter the client left the mark at: beside its moves and retypes, a delete of the
     * active loadout raises it.
     *
     * @return the counter after the client's last write, or {@code null} when it never moved the
     *     mark
     */
    @Nullable
    Long lastActiveVersion() {
      return Stream.concat(moves(), retypes.stream())
          .max(Comparator.comparingLong(MarkMove::last))
          .map(move -> move.after().activeVersion() + releasesAfter(move.last()))
          .orElse(null);
    }

    private @NotNull Stream<MarkMove> moves() {
      return marks.stream().map(Marked::move);
    }

    private long releasesAfter(long write) {
      return loadouts.stream()
          .filter(loadout -> loadout.deleted() != null && loadout.deleted().activeSince() != null)
          .filter(loadout -> loadout.lastWrite() > write)
          .count();
    }
  }
}
