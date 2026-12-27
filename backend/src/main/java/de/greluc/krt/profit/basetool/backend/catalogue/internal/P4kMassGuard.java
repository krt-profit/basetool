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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The mass guard of one P4K run (REQ-P4K-012): a run stamps or removes more than {@value #PERCENT}
 * % of a kind's or a table's rows only when the admin overrides it. While the guard holds rows
 * back, the share is taken of the rows there were before, so the rows a held run adds never make
 * room for the removal it held back. A hold ends when the admin releases it, or when a run settles
 * it; the admin releases only what the applied preview named, and no larger removal than it showed.
 */
final class P4kMassGuard {

  /** The share of the rows above which a removal needs the admin's override. */
  static final int PERCENT = 5;

  /** The report's reason of a held removal whose share is taken of fewer rows than are stored. */
  static final String HELD_BASE = "SKIPPED_MASS_GUARD_HELD_BASE";

  /** The report's reason of a hold that outlives a run without a new decision. */
  static final String HOLD_STANDS = "MASS_GUARD_HOLD_STANDS";

  /** The live P4K-known rows of each swept kind when the run started. */
  private final Map<P4kKind, Integer> live;

  /** The rows before the held run, by what the guard holds back. */
  private final Map<Guarded, Integer> heldBases;

  /** What the admin lets the run remove or stop holding, each with the most rows it may lose. */
  private final Map<Guarded, Integer> released;

  /** What the run settled: it judged every row, or it holds the removal back anew. */
  private final Set<Guarded> settled = new HashSet<>();

  /** Whether a released kind or table would have lost more rows than the preview showed. */
  private boolean outgrown;

  /**
   * Creates the guard of a run.
   *
   * @param live the live P4K-known rows of each kind, those no sweep stamped, before the run writes
   * @param heldBases the rows there were before the held run, by what the guard still holds back
   * @param released what the admin's box releases, from {@link #namedBy}; empty without the box
   */
  P4kMassGuard(
      @NotNull Map<P4kKind, Integer> live,
      @NotNull Map<Guarded, Integer> heldBases,
      @NotNull Map<Guarded, Integer> released) {
    this.live = Map.copyOf(live);
    this.heldBases = Map.copyOf(heldBases);
    this.released = Map.copyOf(released);
  }

  /**
   * Returns a guard that holds nothing back yet.
   *
   * @return the guard
   */
  @NotNull
  static P4kMassGuard idle() {
    return new P4kMassGuard(Map.of(), Map.of(), Map.of());
  }

  /**
   * Lists what a preview named as held: what it would hold back itself, with the rows it showed,
   * and the holds of earlier runs it would leave standing, for which it showed no removal.
   *
   * @param preview the preview's result, or {@code null} when none can be read
   * @return the shown rows by kind and table; none for a result that names no holds
   */
  @NotNull
  @Unmodifiable
  static Map<Guarded, Integer> namedBy(@Nullable P4kImportResultDto preview) {
    if (preview == null) {
      return Map.of();
    }
    Map<Guarded, Integer> named = new HashMap<>();
    if (preview.sweeps() != null) {
      preview.sweeps().stream()
          .filter(sweep -> sweep.outcome() == P4kSweepOutcome.SKIPPED_MASS_GUARD)
          .forEach(sweep -> named.put(new Guarded(sweep.kind(), sweep.dataset()), sweep.toStamp()));
    }
    if (preview.standingHolds() != null) {
      preview
          .standingHolds()
          .forEach(hold -> named.putIfAbsent(new Guarded(hold.kind(), hold.dataset()), 0));
    }
    return Map.copyOf(named);
  }

  /**
   * What the guard decides on: a kind, or a table of one.
   *
   * @param kind the kind
   * @param table the table's name in the report, {@code null} for the kind itself
   */
  record Guarded(@NotNull P4kKind kind, @Nullable String table) {}

  /**
   * The rows a removal is measured against.
   *
   * @param rows their number
   * @param stored the rows stored when the run started, never fewer
   */
  record Base(int rows, int stored) {

    /**
     * Takes the stored rows as the base.
     *
     * @param stored their number
     * @return the base
     */
    @NotNull
    static Base of(int stored) {
      return new Base(stored, stored);
    }

    /**
     * Whether a held run added rows the base leaves out.
     *
     * @return {@code true} when more rows are stored than the base counts
     */
    boolean isHeld() {
      return rows < stored;
    }

    /**
     * Whether a removal needs the override.
     *
     * @param toRemove the rows the run would stamp or remove
     * @return {@code true} when that is more than {@value #PERCENT} % of the base
     */
    boolean isExceededBy(int toRemove) {
      return exceeds(rows, toRemove);
    }
  }

  /**
   * Ends the hold of an earlier run, because this one judged every stored row or holds a removal
   * back itself.
   *
   * @param kind the kind
   * @param table the table's name in the report, {@code null} for the kind itself
   */
  void settle(@NotNull P4kKind kind, @Nullable String table) {
    settled.add(new Guarded(kind, table));
  }

  /**
   * Decides whether the admin released a removal the guard would hold back. One larger than the
   * applied preview showed is not released, and {@link #isOutgrown()} tells so afterwards.
   *
   * @param kind the kind
   * @param table the table's name in the report, {@code null} for the kind itself
   * @param toRemove the rows the run would stamp or remove
   * @return {@code true} when the admin ticked the box and the preview named at least that many
   */
  boolean releases(@NotNull P4kKind kind, @Nullable String table, int toRemove) {
    boolean covered = covers(kind, table, toRemove);
    if (!covered) {
      hold(kind, table);
    }
    return covered;
  }

  /**
   * Whether the admin released a removal, without a trace in the guard.
   *
   * @param kind the kind
   * @param table the table's name in the report, {@code null} for the kind itself
   * @param toRemove the rows the run would stamp or remove
   * @return {@code true} when the admin ticked the box and the preview named at least that many
   */
  boolean covers(@NotNull P4kKind kind, @Nullable String table, int toRemove) {
    Integer shown = released.get(new Guarded(kind, table));
    return shown != null && toRemove <= shown;
  }

  /**
   * Notes a removal the run holds back; {@link #isOutgrown()} tells when the admin had released it.
   *
   * @param kind the kind
   * @param table the table's name in the report, {@code null} for the kind itself
   */
  void hold(@NotNull P4kKind kind, @Nullable String table) {
    outgrown |= released.containsKey(new Guarded(kind, table));
  }

  /**
   * Whether the run held back a released kind or table because the removal was larger than the
   * preview showed.
   *
   * @return {@code true} when that happened at least once
   */
  boolean isOutgrown() {
    return outgrown;
  }

  /**
   * Returns the holds of earlier runs this one neither settled nor was allowed to end.
   *
   * @return the holds, a kind before its tables
   */
  @NotNull
  @Unmodifiable
  List<P4kImportResultDto.Hold> standing() {
    return unsettled(false);
  }

  /**
   * Returns the holds of earlier runs that end only because the admin released them.
   *
   * @return the holds, a kind before its tables
   */
  @NotNull
  @Unmodifiable
  List<P4kImportResultDto.Hold> ended() {
    return unsettled(true);
  }

  @NotNull
  @Unmodifiable
  private List<P4kImportResultDto.Hold> unsettled(boolean ofReleased) {
    return heldBases.entrySet().stream()
        .filter(hold -> !settled.contains(hold.getKey()))
        .filter(hold -> released.containsKey(hold.getKey()) == ofReleased)
        .map(hold ->
            new P4kImportResultDto.Hold(
                hold.getKey().kind(), hold.getKey().table(), hold.getValue()))
        .sorted(
            Comparator.comparing(P4kImportResultDto.Hold::kind)
                .thenComparing(
                    P4kImportResultDto.Hold::dataset,
                    Comparator.nullsFirst(Comparator.naturalOrder())))
        .toList();
  }

  /**
   * Returns the live rows of a kind when the run started, without those the run itself adds.
   *
   * @param kind the kind
   * @return their number
   */
  int live(@NotNull P4kKind kind) {
    return live.getOrDefault(kind, 0);
  }

  /**
   * Returns the base of a kind.
   *
   * @param kind the kind
   * @return its live rows when the run started, or those there were before the run whose removal
   *     the guard still holds
   */
  @NotNull
  Base base(@NotNull P4kKind kind) {
    return smaller(kind, null, live(kind));
  }

  /**
   * Returns the base of a table.
   *
   * @param kind the kind the table belongs to
   * @param table the table's name in the report
   * @param stored the table's rows when the run started
   * @return the stored rows, or those there were before the run whose removal the guard still holds
   */
  @NotNull
  Base base(@NotNull P4kKind kind, @NotNull String table, int stored) {
    return smaller(kind, table, stored);
  }

  @NotNull
  private Base smaller(@NotNull P4kKind kind, @Nullable String table, int stored) {
    return new Base(
        Math.min(stored, heldBases.getOrDefault(new Guarded(kind, table), stored)), stored);
  }

  /**
   * Whether removing a number of rows passes the guard.
   *
   * @param base the rows the share is taken of
   * @param toRemove the rows the run would stamp or remove
   * @return {@code true} when that is more than {@value #PERCENT} % of the base
   */
  static boolean exceeds(int base, int toRemove) {
    return (long) toRemove * 100 > (long) base * PERCENT;
  }
}
