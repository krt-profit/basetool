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

package de.greluc.krt.profit.basetool.backend.exchange.web;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What REQ-LXCH-008 says about one ship whose loadouts a member and a client name and mark in turn,
 * told from who did what when. It knows neither counters nor journal rows.
 */
final class ExchangeLoadoutUndoModel {

  /** Who writes. */
  enum Actor {
    MEMBER,
    CLIENT,
    UNDO
  }

  /** A loadout; one an undo brings back is another one. */
  static final class Loadout {

    private String name;
    private boolean stored = true;

    private Loadout(@NotNull String name) {
      this.name = name;
    }

    /**
     * Returns the loadout's name.
     *
     * @return the name
     */
    @NotNull
    String name() {
      return name;
    }
  }

  /** One write to a loadout: created without a name before, deleted without one after. */
  private static final class Change {

    private final long time;
    private final int run;
    private final Actor by;
    private final Loadout loadout;
    private final String before;
    private final String after;
    private boolean undone;

    private Change(
        long time,
        int run,
        @NotNull Actor by,
        @NotNull Loadout loadout,
        @Nullable String before,
        @Nullable String after) {
      this.time = time;
      this.run = run;
      this.by = by;
      this.loadout = loadout;
      this.before = before;
      this.after = after;
    }
  }

  /** One move of the mark, {@code byDelete} when the active loadout was deleted. */
  private static final class Move {

    private final long time;
    private final int run;
    private final Actor by;
    private final Loadout before;
    private final boolean byDelete;

    /** The time of the first move an undo took back with this one; else the time itself. */
    private final long from;

    private boolean undone;

    private Move(
        long time,
        int run,
        @NotNull Actor by,
        @Nullable Loadout before,
        boolean byDelete,
        long from) {
      this.time = time;
      this.run = run;
      this.by = by;
      this.before = before;
      this.byDelete = byDelete;
      this.from = from;
    }
  }

  /**
   * How an undo ends.
   *
   * @param restored how many loadouts and marks it sets back
   * @param reasons why it leaves the others alone, sorted
   */
  record Expected(int restored, @NotNull List<String> reasons) {}

  private static final String CHANGED = "CHANGED_AFTERWARDS";
  private static final String ACTIVE_GONE = "ACTIVE_LOADOUT_GONE";

  private final List<Loadout> stored = new ArrayList<>();
  private final List<Change> changes = new ArrayList<>();
  private final List<Move> moves = new ArrayList<>();
  private Loadout active;
  private long clock;

  /**
   * Lists the ship's loadouts.
   *
   * @return the loadouts
   */
  @NotNull
  List<Loadout> stored() {
    return List.copyOf(stored);
  }

  /**
   * Returns the active loadout.
   *
   * @return the loadout, or {@code null} for none
   */
  @Nullable
  Loadout active() {
    return active;
  }

  /**
   * Creates a loadout.
   *
   * @param by who
   * @param run the client's run
   * @param name its name
   * @return the loadout
   */
  @NotNull
  Loadout create(@NotNull Actor by, int run, @NotNull String name) {
    Loadout created = new Loadout(name);
    stored.add(created);
    changes.add(new Change(++clock, run, by, created, null, name));
    return created;
  }

  /**
   * Renames a loadout.
   *
   * @param by who
   * @param run the client's run
   * @param loadout the loadout
   * @param name its new name
   */
  void rename(@NotNull Actor by, int run, @NotNull Loadout loadout, @NotNull String name) {
    changes.add(new Change(++clock, run, by, loadout, loadout.name, name));
    loadout.name = name;
  }

  /**
   * Deletes a loadout and with it the mark it has.
   *
   * @param by who
   * @param run the client's run
   * @param loadout the loadout
   */
  void delete(@NotNull Actor by, int run, @NotNull Loadout loadout) {
    changes.add(new Change(++clock, run, by, loadout, loadout.name, null));
    loadout.stored = false;
    stored.remove(loadout);
    if (active == loadout) {
      moves.add(new Move(clock, run, by, loadout, true, clock));
      active = null;
    }
  }

  /**
   * Moves the mark.
   *
   * @param by who
   * @param run the client's run
   * @param loadout the loadout, or {@code null} for none
   */
  void mark(@NotNull Actor by, int run, @Nullable Loadout loadout) {
    clock++;
    moves.add(new Move(clock, run, by, active, false, clock));
    active = loadout;
  }

  /**
   * Undoes the client's writes from one run on.
   *
   * @param run the first run
   * @return what the undo answers
   */
  @NotNull
  Expected undo(int run) {
    Map<Loadout, List<Change>> written = new LinkedHashMap<>();
    changes.stream()
        .filter(change -> change.by == Actor.CLIENT && change.run >= run && !change.undone)
        .forEach(
            change -> written.computeIfAbsent(change.loadout, _ -> new ArrayList<>()).add(change));
    List<Move> moved =
        moves.stream()
            .filter(move -> move.by == Actor.CLIENT && move.run >= run && !move.undone)
            .toList();
    List<String> reasons = new ArrayList<>();
    int restored = 0;
    List<List<Change>> returning = new ArrayList<>();
    for (List<Change> group :
        written.values().stream()
            .sorted(Comparator.comparingLong(group -> -group.getLast().time))
            .toList()) {
      Change last = group.getLast();
      boolean created = group.getFirst().before == null;
      if (last.after != null && changedSince(last)) {
        reasons.add(CHANGED);
      } else if (!created) {
        returning.add(group);
      } else {
        if (last.after != null) {
          delete(Actor.UNDO, run, last.loadout);
        }
        close(group);
        restored++;
      }
    }
    List<List<Change>> back = new ArrayList<>(returning);
    while (dropOneWithoutPlace(back)) {
      reasons.add(CHANGED);
    }
    Map<Loadout, Loadout> again = new HashMap<>();
    back.forEach(group -> setBack(group, again));
    restored += back.size();
    List<Move> marks = moved.stream().filter(move -> !move.byDelete).toList();
    boolean theirs = !marks.isEmpty() && memberMovedAfter(marks.getLast().time);
    if (marks.isEmpty() || theirs) {
      moved.stream()
          .filter(move -> move.byDelete && again.containsKey(move.before))
          .filter(this::stillDecides)
          .forEach(move -> setMark(again.get(move.before), move.time));
    }
    if (theirs) {
      reasons.add(CHANGED);
    } else if (!marks.isEmpty()) {
      Loadout former = moved.getFirst().before;
      Loadout target = former == null || former.stored ? former : again.get(former);
      setMark(target, moved.getFirst().time);
      marks.forEach(move -> move.undone = true);
      if (former != null && target == null) {
        reasons.add(ACTIVE_GONE);
      } else {
        restored++;
      }
    }
    reasons.sort(Comparator.naturalOrder());
    return new Expected(restored, reasons);
  }

  private boolean changedSince(@NotNull Change last) {
    return changes.stream()
        .anyMatch(change -> change.loadout == last.loadout && change.time > last.time);
  }

  private boolean memberMovedAfter(long time) {
    return moves.stream().anyMatch(move -> move.by == Actor.MEMBER && move.time > time);
  }

  /**
   * Tells whether the mark a deleted loadout had is still nobody else's: the member has not moved
   * it since, and no undo has set it back to a time before.
   */
  private boolean stillDecides(@NotNull Move release) {
    return !memberMovedAfter(release.time)
        && moves.stream()
            .noneMatch(move ->
                move.by == Actor.UNDO && move.time > release.time && move.from < release.time);
  }

  /** Takes out the first loadout whose earlier name is taken by one that stays or goes first. */
  private boolean dropOneWithoutPlace(@NotNull List<List<Change>> back) {
    Set<String> taken = new HashSet<>();
    stored.stream()
        .filter(loadout -> back.stream().noneMatch(group -> group.getLast().loadout == loadout))
        .forEach(loadout -> taken.add(loadout.name));
    for (List<Change> group : back) {
      if (!taken.add(group.getFirst().before)) {
        return back.remove(group);
      }
    }
    return false;
  }

  private void setBack(@NotNull List<Change> group, @NotNull Map<Loadout, Loadout> again) {
    Loadout loadout = group.getLast().loadout;
    String name = group.getFirst().before;
    if (!loadout.stored) {
      again.put(loadout, create(Actor.UNDO, 0, name));
    } else if (!loadout.name.equals(name)) {
      rename(Actor.UNDO, 0, loadout, name);
    }
    close(group);
  }

  private void setMark(@Nullable Loadout loadout, long from) {
    moves.add(new Move(++clock, 0, Actor.UNDO, active, false, from));
    active = loadout;
  }

  /** Closes a loadout's writes and the moves of the mark its delete made. */
  private void close(@NotNull List<Change> group) {
    group.forEach(change -> {
      change.undone = true;
      moves.stream()
          .filter(move -> move.byDelete && move.time == change.time)
          .forEach(move -> move.undone = true);
    });
  }
}
