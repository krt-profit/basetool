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
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoadoutJournal.MarkMove;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoadoutJournal.Marked;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeMarkTrail.Step;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutState;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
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

  /**
   * Tells which ship each loadout and mark belongs to.
   *
   * @return the ships by journal key
   */
  @NotNull
  Map<String, UUID> shipsByKey() {
    Map<String, UUID> ships = new HashMap<>();
    byShip.forEach((ship, writes) ->
        Stream.concat(writes.loadouts.stream(), writes.marks.stream())
            .forEach(written -> ships.put(written.group().getFirst().getEntityKey(), ship)));
    return ships;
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
     * Finds the last active loadout the client deleted, unless the journal holds the client's mark
     * on its own. One the client created itself is passed over, since the undo leaves it deleted.
     *
     * @return the writes to it, or {@code null} for none
     */
    @Nullable
    Changed lastReleased() {
      return marks.isEmpty()
          ? loadoutsNewestFirst().stream()
              .filter(loadout -> loadout.before() != null)
              .filter(loadout -> releaseBy(loadout).findAny().isPresent())
              .findFirst()
              .orElse(null)
          : null;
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
     * Tells which loadout was active before the client's first move of the mark. A delete of the
     * active loadout that came earlier moved it as well.
     *
     * @param withRetypes whether the undo takes the client's retypes back as well
     * @return the mark, or {@code null} when the undo takes no journaled move of it back
     */
    @Nullable
    FormerMark formerMark(boolean withRetypes) {
      return Stream.concat(moves(), withRetypes ? retypes.stream() : Stream.empty())
          .map(move ->
              new FormerMark(
                  move.first(), move.before().loadoutId(), move.before().activeVersion()))
          .min(FormerMark.EARLIEST)
          .map(moved ->
              Stream.concat(Stream.of(moved), releases()).min(FormerMark.EARLIEST).orElse(moved))
          .orElse(null);
    }

    /**
     * Tells the counter after the client's last move of the mark, a delete of the active loadout
     * aside.
     *
     * @return the counter, or {@code null} when the client never moved the mark
     */
    @Nullable
    Long lastActiveVersion() {
      return Stream.concat(moves(), retypes.stream())
          .max(Comparator.comparingLong(MarkMove::last))
          .map(move -> move.after().activeVersion())
          .orElse(null);
    }

    /**
     * Puts the client's deletes of the active loadout and the earlier undos of the ship together.
     *
     * @param undone how earlier undos moved the mark
     * @return the moves of the mark that are nobody else's
     */
    @NotNull
    ExchangeMarkTrail trail(@NotNull List<Step> undone) {
      return ExchangeMarkTrail.of(
          Stream.concat(
              releases().map(release -> new Step(release.version(), release.version() + 1)),
              undone.stream()));
    }

    private @NotNull Stream<MarkMove> moves() {
      return marks.stream().map(Marked::move);
    }

    private @NotNull Stream<FormerMark> releases() {
      return loadouts.stream().flatMap(ShipWrites::releaseBy);
    }

    private static @NotNull Stream<FormerMark> releaseBy(@NotNull Changed loadout) {
      LoadoutState deleted = loadout.deleted();
      return deleted == null || deleted.activeSince() == null
          ? Stream.empty()
          : Stream.of(
              new FormerMark(loadout.lastWrite(), deleted.id(), deleted.counters().activeMark()));
    }
  }

  /**
   * The mark as one write of the client found it.
   *
   * @param write the place of that write in the journal
   * @param loadoutId the active loadout, or {@code null} for none
   * @param version the counter of the mark
   */
  record FormerMark(long write, @Nullable UUID loadoutId, long version) {

    private static final Comparator<FormerMark> EARLIEST =
        Comparator.comparingLong(FormerMark::write);
  }
}
