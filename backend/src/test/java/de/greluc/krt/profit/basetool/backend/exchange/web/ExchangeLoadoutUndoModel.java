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
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What REQ-LXCH-008 says about one ship whose loadouts a member and two clients name and mark in
 * turn, told from who did what when. All three share loadouts and end shares, and the clients also
 * give the ship another type. It knows neither counters nor journal rows.
 */
final class ExchangeLoadoutUndoModel {

  /** Who writes. */
  enum Actor {
    MEMBER,
    CLIENT,
    OTHER_CLIENT,
    UNDO
  }

  /** What moved the mark. */
  private enum Cause {
    MARK,
    DELETE,
    RETYPE
  }

  /** One change of the ship's type. */
  private static final class Retype {

    private final long time;
    private final int run;
    private final Actor by;
    private final UUID before;
    private final UUID after;
    private boolean undone;

    private Retype(
        long time, int run, @NotNull Actor by, @NotNull UUID before, @NotNull UUID after) {
      this.time = time;
      this.run = run;
      this.by = by;
      this.before = before;
      this.after = after;
    }
  }

  /** A loadout; one an undo brings back is another one. */
  static final class Loadout {

    private String name;
    private final UUID gun;
    private boolean stored = true;

    /** Who started the running share, or {@code null} while none runs. */
    private Actor sharedBy;

    /** The client's run that started it. */
    private int sharedIn;

    private Loadout(@NotNull String name, @NotNull UUID gun) {
      this.name = name;
      this.gun = gun;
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

    /**
     * Tells whether a share of the loadout runs.
     *
     * @return whether it does
     */
    boolean isShared() {
      return sharedBy != null;
    }

    /**
     * Returns the item in the loadout's slot, which no other loadout has but one an undo brings
     * back in its place.
     *
     * @return the item
     */
    @NotNull
    UUID gun() {
      return gun;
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

    private @NotNull String name() {
      return after == null ? before : after;
    }
  }

  /** One move of the mark. */
  private static final class Move {

    private final long time;
    private final int run;
    private final Actor by;
    private final Loadout before;
    private final Cause cause;

    /** The time of the first move an undo took back with this one; else the time itself. */
    private final long from;

    private boolean undone;

    private Move(
        long time,
        int run,
        @NotNull Actor by,
        @Nullable Loadout before,
        @NotNull Cause cause,
        long from) {
      this.time = time;
      this.run = run;
      this.by = by;
      this.before = before;
      this.cause = cause;
      this.from = from;
    }
  }

  /**
   * How an undo ends.
   *
   * @param restored how many entries it sets back
   * @param skipped each entry it leaves alone with the reason, sorted
   * @param inactive the name of the deleted loadout that came back but is not active again, or none
   * @param endedShares how many shares it ends, each of them a restored entry
   */
  record Answer(
      int restored,
      @NotNull List<String> skipped,
      @NotNull List<String> inactive,
      int endedShares) {}

  /**
   * What an undo does.
   *
   * @param answer what it answers
   * @param activeReturned whether a deleted loadout that came back is active
   * @param typeReturned whether the ship has its earlier type again
   * @param markReturned whether a mark the client set is back where it was
   * @param keptForShare whether a loadout the client created stays because somebody else shares it
   */
  record Expected(
      @NotNull Answer answer,
      boolean activeReturned,
      boolean typeReturned,
      boolean markReturned,
      boolean keptForShare) {}

  private static final String LOADOUT = "LOADOUT";
  private static final String SHIP = "SHIP";
  static final String CHANGED = "CHANGED_AFTERWARDS";
  static final String ACTIVE_GONE = "ACTIVE_LOADOUT_GONE";

  private final List<Loadout> stored = new ArrayList<>();
  private final List<Change> changes = new ArrayList<>();
  private final List<Move> moves = new ArrayList<>();
  private final List<Retype> retypes = new ArrayList<>();
  private UUID type;
  private Loadout active;
  private long clock;

  /**
   * Starts with a ship without loadouts.
   *
   * @param type the ship's type
   */
  ExchangeLoadoutUndoModel(@NotNull UUID type) {
    this.type = type;
  }

  /**
   * Returns the ship's type.
   *
   * @return the type
   */
  @NotNull
  UUID type() {
    return type;
  }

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
   * Returns the loadout that was active before the mark last moved.
   *
   * @return the loadout, stored or not, or {@code null} for none
   */
  @Nullable
  Loadout formerlyActive() {
    return moves.isEmpty() ? null : moves.getLast().before;
  }

  /**
   * Creates a loadout.
   *
   * @param by who
   * @param run the client's run
   * @param name its name
   * @param gun the item in its slot
   * @return the loadout
   */
  @NotNull
  Loadout create(@NotNull Actor by, int run, @NotNull String name, @NotNull UUID gun) {
    Loadout created = new Loadout(name, gun);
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
   * Shares a loadout that is not shared.
   *
   * @param by who
   * @param run the client's run
   * @param loadout the loadout
   */
  void share(@NotNull Actor by, int run, @NotNull Loadout loadout) {
    loadout.sharedBy = by;
    loadout.sharedIn = run;
  }

  /**
   * Ends the share of a loadout, whoever started it.
   *
   * @param loadout the loadout
   */
  void endShare(@NotNull Loadout loadout) {
    loadout.sharedBy = null;
  }

  /**
   * Deletes a loadout and with it the mark and the share it has.
   *
   * @param by who
   * @param run the client's run
   * @param loadout the loadout
   */
  void delete(@NotNull Actor by, int run, @NotNull Loadout loadout) {
    changes.add(new Change(++clock, run, by, loadout, loadout.name, null));
    loadout.stored = false;
    stored.remove(loadout);
    endShare(loadout);
    if (active == loadout) {
      moves.add(new Move(clock, run, by, loadout, Cause.DELETE, clock));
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
    moves.add(new Move(clock, run, by, active, Cause.MARK, clock));
    active = loadout;
  }

  /**
   * Gives the ship another type, which leaves no loadout active and ends every share.
   *
   * @param by who
   * @param run the client's run
   * @param to the type
   */
  void retype(@NotNull Actor by, int run, @NotNull UUID to) {
    retypes.add(new Retype(++clock, run, by, type, to));
    type = to;
    stored.forEach(this::endShare);
    if (active != null) {
      moves.add(new Move(clock, run, by, active, Cause.RETYPE, clock));
      active = null;
    }
  }

  /**
   * Undoes a client's writes from one run on.
   *
   * @param client the client
   * @param run the first run
   * @param shipsOnly whether the undo takes back retypes only
   * @return what the undo does
   */
  @NotNull
  Expected undo(@NotNull Actor client, int run, boolean shipsOnly) {
    final List<String> reasons = new ArrayList<>();
    final Set<Loadout> sharedByOthers =
        stored.stream()
            .filter(loadout -> loadout.isShared() && loadout.sharedBy != client)
            .collect(Collectors.toSet());
    final int endedShares = shipsOnly ? 0 : endShares(client, run);
    List<Retype> retyped =
        retypes.stream()
            .filter(retype -> retype.by == client && retype.run >= run && !retype.undone)
            .toList();
    final boolean typeReturns =
        !retyped.isEmpty() && retypes.getLast().time == retyped.getLast().time;
    if (typeReturns) {
      setType(retyped.getFirst().before);
      retyped.forEach(retype -> retype.undone = true);
    } else if (!retyped.isEmpty()) {
      reasons.add(skipped(SHIP, retyped.getLast().after.toString(), CHANGED));
    }
    Map<Loadout, List<Change>> written = new LinkedHashMap<>();
    changes.stream()
        .filter(change -> !shipsOnly && change.by == client && change.run >= run && !change.undone)
        .forEach(
            change -> written.computeIfAbsent(change.loadout, _ -> new ArrayList<>()).add(change));
    List<Move> moved =
        moves.stream()
            .filter(move -> move.by == client && move.run >= run && !move.undone)
            .filter(move -> !shipsOnly || move.cause == Cause.RETYPE)
            .toList();
    int restored = endedShares + (typeReturns ? 1 : 0);
    boolean keptForShare = false;
    Set<Loadout> own = new HashSet<>();
    List<List<Change>> returning = new ArrayList<>();
    for (List<Change> group :
        written.values().stream()
            .sorted(Comparator.comparingLong(group -> -group.getLast().time))
            .toList()) {
      Change last = group.getLast();
      boolean created = group.getFirst().before == null;
      if (last.after != null && changedOutside(group)) {
        reasons.add(skipped(LOADOUT, last.name(), CHANGED));
      } else if (!created) {
        returning.add(group);
      } else if (sharedByOthers.contains(last.loadout)) {
        reasons.add(skipped(LOADOUT, last.name(), CHANGED));
        keptForShare = true;
      } else {
        if (last.after != null) {
          delete(Actor.UNDO, run, last.loadout);
        }
        own.add(last.loadout);
        close(group);
        restored++;
      }
    }
    List<List<Change>> back = new ArrayList<>(returning);
    for (List<Change> left = dropOneWithoutPlace(back);
        left != null;
        left = dropOneWithoutPlace(back)) {
      reasons.add(skipped(LOADOUT, left.getLast().name(), CHANGED));
    }
    Map<Loadout, Loadout> again = new HashMap<>();
    back.forEach(group -> setBack(group, again));
    restored += back.size();
    Predicate<Move> others = move -> move.by != client || (shipsOnly && move.cause != Cause.RETYPE);
    List<String> inactive =
        inactiveAgain(others, moved, typeReturns, own, again).stream().map(Loadout::name).toList();
    int marksReturned = returnMark(others, moved, typeReturns, again, reasons);
    return new Expected(
        new Answer(
            restored + marksReturned, reasons.stream().sorted().toList(), inactive, endedShares),
        active != null && again.containsValue(active),
        typeReturns,
        marksReturned > 0,
        keptForShare);
  }

  /** Ends the shares a client started from one run on and tells how many there were. */
  private int endShares(@NotNull Actor client, int run) {
    List<Loadout> shared =
        stored.stream()
            .filter(loadout -> loadout.sharedBy == client && loadout.sharedIn >= run)
            .toList();
    shared.forEach(this::endShare);
    return shared.size();
  }

  /**
   * Finds the loadout the client deleted last while it was active, one of its own aside, when it
   * came back and the mark is somebody else's.
   *
   * @param others tells whose moves are not the undone ones
   * @param moved the client's moves of the mark
   * @param typeReturns whether the ship has its earlier type again
   * @param own the loadouts the client created and the undo takes away
   * @param again the deleted loadouts that came back
   * @return the loadout that came back, or nothing
   */
  private @NotNull Optional<Loadout> inactiveAgain(
      @NotNull Predicate<Move> others,
      @NotNull List<Move> moved,
      boolean typeReturns,
      @NotNull Set<Loadout> own,
      @NotNull Map<Loadout, Loadout> again) {
    if (moved.stream().anyMatch(move -> move.cause == Cause.MARK)
        || (decides(moved, typeReturns) && !isTheirs(others, moved))) {
      return Optional.empty();
    }
    return moved.stream()
        .filter(move -> move.cause == Cause.DELETE && !own.contains(move.before))
        .reduce((_, later) -> later)
        .filter(move -> again.containsKey(move.before) && movedAfter(others, move.time))
        .map(move -> again.get(move.before));
  }

  /** Tells whether the client moved the mark by more than deletes the undo takes back. */
  private static boolean decides(@NotNull List<Move> moved, boolean typeReturns) {
    return moved.stream()
        .anyMatch(move -> move.cause == Cause.MARK || (typeReturns && move.cause == Cause.RETYPE));
  }

  /** Tells whether somebody else moved the mark after the client's last move, deletes aside. */
  private boolean isTheirs(@NotNull Predicate<Move> others, @NotNull List<Move> moved) {
    return moved.stream()
        .filter(move -> move.cause != Cause.DELETE)
        .reduce((_, later) -> later)
        .filter(last -> movedAfter(others, last.time))
        .isPresent();
  }

  /**
   * Names an entry an undo leaves alone.
   *
   * @param resource the entry's resource
   * @param label a loadout's name, or the id of the ship's type for a ship and a mark
   * @param reason why
   * @return the three in one text
   */
  @NotNull
  static String skipped(@NotNull String resource, @NotNull String label, @NotNull String reason) {
    return String.join(" ", resource, label, reason);
  }

  /**
   * Sets the mark back, last of all.
   *
   * @param others tells whose moves are not the undone ones
   * @param moved its moves of the mark
   * @param typeReturns whether the ship has its earlier type again, and with it the mark a retype
   *     cleared
   * @param again the deleted loadouts that came back
   * @param reasons why something was left alone
   * @return {@code 1} when the mark counts as set back
   */
  private int returnMark(
      @NotNull Predicate<Move> others,
      @NotNull List<Move> moved,
      boolean typeReturns,
      @NotNull Map<Loadout, Loadout> again,
      @NotNull List<String> reasons) {
    List<Move> back =
        moved.stream().filter(move -> typeReturns || move.cause != Cause.RETYPE).toList();
    boolean marked = moved.stream().anyMatch(move -> move.cause == Cause.MARK);
    boolean decides = decides(moved, typeReturns);
    boolean theirs = decides && isTheirs(others, moved);
    if (!decides || theirs) {
      moved.stream()
          .filter(move -> move.cause == Cause.DELETE && again.containsKey(move.before))
          .filter(move -> !movedAfter(others, move.time))
          .forEach(move -> setMark(again.get(move.before), move.time));
    }
    if (theirs && marked) {
      reasons.add(skipped(LOADOUT, type.toString(), CHANGED));
    }
    if (!decides || theirs) {
      return 0;
    }
    Loadout former = back.getFirst().before;
    Loadout target = former == null || former.stored ? former : again.get(former);
    setMark(target, back.getFirst().time);
    back.stream().filter(move -> move.cause != Cause.DELETE).forEach(move -> move.undone = true);
    if (!marked) {
      return 0;
    }
    if (former != null && target == null) {
      reasons.add(skipped(LOADOUT, type.toString(), ACTIVE_GONE));
      return 0;
    }
    return 1;
  }

  private boolean changedOutside(@NotNull List<Change> group) {
    Change first = group.getFirst();
    return changes.stream()
        .anyMatch(change ->
            change.loadout == first.loadout && change.time > first.time && !group.contains(change));
  }

  /**
   * Tells whether the mark is somebody else's since a move of the client: the member or the other
   * client moved it later and no undo took that back, or an undo set it back to a time before.
   */
  private boolean movedAfter(@NotNull Predicate<Move> others, long time) {
    return moves.stream()
        .filter(move -> move.time > time)
        .anyMatch(move ->
            move.by == Actor.UNDO ? move.from < time : others.test(move) && !takenBack(move));
  }

  private boolean takenBack(@NotNull Move move) {
    return moves.stream()
        .anyMatch(undo -> undo.by == Actor.UNDO && undo.from <= move.time && undo.time > move.time);
  }

  private void setType(@NotNull UUID to) {
    if (!type.equals(to)) {
      retypes.add(new Retype(++clock, 0, Actor.UNDO, type, to));
      type = to;
      stored.forEach(this::endShare);
    }
  }

  /** Takes out the first loadout whose earlier name is taken by one that stays or goes first. */
  private @Nullable List<Change> dropOneWithoutPlace(@NotNull List<List<Change>> back) {
    Set<String> taken = new HashSet<>();
    stored.stream()
        .filter(loadout -> back.stream().noneMatch(group -> group.getLast().loadout == loadout))
        .forEach(loadout -> taken.add(loadout.name));
    for (List<Change> group : back) {
      if (!taken.add(group.getFirst().before)) {
        back.remove(group);
        return group;
      }
    }
    return null;
  }

  private void setBack(@NotNull List<Change> group, @NotNull Map<Loadout, Loadout> again) {
    Loadout loadout = group.getLast().loadout;
    String name = group.getFirst().before;
    if (!loadout.stored) {
      again.put(loadout, create(Actor.UNDO, 0, name, loadout.gun));
    } else if (!loadout.name.equals(name)) {
      rename(Actor.UNDO, 0, loadout, name);
    }
    close(group);
  }

  private void setMark(@Nullable Loadout loadout, long from) {
    moves.add(new Move(++clock, 0, Actor.UNDO, active, Cause.MARK, from));
    active = loadout;
  }

  /** Closes a loadout's writes and the moves of the mark its delete made. */
  private void close(@NotNull List<Change> group) {
    group.forEach(change -> {
      change.undone = true;
      moves.stream()
          .filter(move -> move.cause == Cause.DELETE && move.time == change.time)
          .forEach(move -> move.undone = true);
    });
  }
}
