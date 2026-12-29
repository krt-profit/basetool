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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kRecordLists.RecordList;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kRecordLists.StoredEntries;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kUnreadStats;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kPlannedCorrection.Observation;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The corrections of one record laid over it together (REQ-P4K-092). What a correction leads to is
 * judged on the record with all of them, so the outcome does not depend on the order they were made
 * in: one that reaches nothing, feeds a value another source leaves unknown, lies in a tier whose
 * costs stay unread or in a list another value leaves unread, or gives a list its table refuses is
 * left out, and the rest is judged again.
 */
final class P4kLaidCorrections {

  private final P4kRecord raw;
  private final List<RecordList> lists;
  private final P4kKeptEntries kept;

  /** The corrections that replace a value, in the order they are laid. */
  private final List<P4kPlannedCorrection> applied = new ArrayList<>();

  private final P4kEffectiveCorrections effective = new P4kEffectiveCorrections();

  /** Original values of both applied and already fixed steps. */
  private final Map<P4kPlannedCorrection, Observation> observations = new HashMap<>();

  /** The corrections that reach nothing or whose value the record cannot hold. */
  private final List<P4kPlannedCorrection> unreached = new ArrayList<>();

  private Record corrected;

  /**
   * Lays corrections over a record without judging them.
   *
   * @param raw the record as the catalogue lists it
   * @param lists the record's lists
   * @param corrections the corrections in the order they are laid
   */
  private P4kLaidCorrections(
      @NotNull P4kRecord raw,
      @NotNull List<RecordList> lists,
      @NotNull List<P4kPlannedCorrection> corrections) {
    this.raw = raw;
    this.lists = lists;
    this.kept = new P4kKeptEntries((Record) raw, lists.stream().filter(RecordList::kept).toList());
    this.corrected = (Record) raw;
    corrections.forEach(this::lay);
  }

  /**
   * Lays the corrections of a record over it, but for those that cannot be stored.
   *
   * @param raw the record as the catalogue lists it
   * @param lists the record's lists
   * @param corrections the corrections in the order they are laid
   * @return the corrections that fit
   */
  @NotNull
  static P4kLaidCorrections of(
      @NotNull P4kRecord raw,
      @NotNull List<RecordList> lists,
      @NotNull List<P4kPlannedCorrection> corrections) {
    List<P4kPlannedCorrection> open = new ArrayList<>(corrections);
    P4kLaidCorrections laid = new P4kLaidCorrections(raw, lists, open);
    while (open.removeAll(laid.unfit())) {
      laid = new P4kLaidCorrections(raw, lists, open);
    }
    return laid;
  }

  /**
   * Lays the next correction. The catalogue counts as fixed only when it states the corrected
   * value: a value it cannot read is replaced even by an equal one, and an entry it names but does
   * not give is removed.
   *
   * @param correction the correction
   */
  private void lay(@NotNull P4kPlannedCorrection correction) {
    P4kPlannedCorrection.Change change = correction.applyTo((Record) raw, corrected, effective);
    if (change == null
        || !kept.correct(
            change.observation().address(), correction.index(), change.replacement())) {
      unreached.add(correction);
      return;
    }
    Observation observation = change.observation();
    observations.put(correction, observation);
    if (Objects.equals(observation.raw(), change.replacement())
        && (correction.removal() || change.record().equals(corrected))
        && !correction.removesUnread(observation.raw())
        && !kept.reachedBy(correction.path())
        && !P4kUnreadStats.cover(raw, correction.path().place())) {
      return;
    }
    applied.add(correction);
    effective.record(correction, change);
    corrected = change.record();
  }

  /**
   * Returns the corrected record.
   *
   * @return the record with every applied correction
   */
  @NotNull
  P4kRecord corrected() {
    return (P4kRecord) corrected;
  }

  /**
   * Tells whether a correction replaced a value.
   *
   * @param correction the correction
   * @return {@code true} when it did
   */
  boolean applies(@NotNull P4kPlannedCorrection correction) {
    return applied.contains(correction);
  }

  /**
   * Tells whether an applied change still contributes to the final record.
   *
   * @param correction the applied step
   * @return whether no later step replaced or removed its target
   */
  boolean effective(@NotNull P4kPlannedCorrection correction) {
    return effective.contains(correction);
  }

  /**
   * Resolves the final position or key for an Exchange marker.
   *
   * @param step the applied step
   * @param observation its original target
   * @return the resolved path, or {@code null} for an unselected or superseded field
   */
  @Nullable
  String placementPath(@NotNull P4kPlannedCorrection step, @NotNull Observation observation) {
    if (step.path().segments().stream().noneMatch(segment -> segment.selector() != null)
        || !effective(step)) {
      return null;
    }
    P4kCorrectionPath path = effective.placementPath(observation.address(), step.index() != null);
    return P4kStoredCorrectionPath.of(corrected, path);
  }

  /**
   * Identifies the export entry used for a correction and its review case.
   *
   * @param correction the correction
   * @return the observation, or {@code null} if the step could not be stored
   */
  @Nullable
  Observation observation(@NotNull P4kPlannedCorrection correction) {
    return observations.get(correction);
  }

  /**
   * Returns the applied corrections for the reconcilers.
   *
   * @return the corrections of the record
   */
  @NotNull
  P4kRecordCorrections forReconcilers() {
    return new P4kRecordCorrections(
        raw, applied.stream().map(P4kPlannedCorrection::step).toList(), kept.corrected());
  }

  /**
   * Finds the corrections the run cannot store.
   *
   * @return the corrections to leave out, empty when the rest fits
   */
  @NotNull
  private Set<P4kPlannedCorrection> unfit() {
    Set<P4kPlannedCorrection> unfit = new LinkedHashSet<>(unreached);
    P4kRecordCorrections corrections = forReconcilers();
    Record allTiers =
        applied.stream().anyMatch(P4kTierCosts::removesTier) ? withEveryTier(applied) : corrected;
    applied.stream()
        .filter(correction ->
            !P4kUnreadStats.settled(corrected(), corrections, correction.path().place())
                || !kept.holds(
                    Objects.requireNonNull(observations.get(correction)).address(), corrected)
                || P4kRecordPaths.isUnread(corrected, correction.path())
                || leavesCostsUnread(correction, allTiers))
        .forEach(unfit::add);
    if (unfit.isEmpty() && !P4kTierCosts.firstGivesRecipe(corrected)) {
      applied.stream().filter(P4kTierCosts::removesTier).forEach(unfit::add);
    }
    if (unfit.isEmpty()) {
      lists.forEach(list -> unfit.addAll(refused(list)));
    }
    return unfit;
  }

  /**
   * Tells whether the costs of the tier a correction reaches cannot be stored and it is to blame:
   * the corrections without which they could be stored; when none is, those that spoil readable
   * costs on their own; when none is either, all of the tier.
   *
   * @param correction the correction
   * @param allTiers the corrected record before any removal of a tier
   * @return {@code true} when the run leaves the correction out
   */
  private boolean leavesCostsUnread(
      @NotNull P4kPlannedCorrection correction, @NotNull Record allTiers) {
    if (storesTier(allTiers, correction)) {
      return false;
    }
    List<P4kPlannedCorrection> causing =
        select(applied, other -> storesTier(withEveryTier(without(other)), correction));
    if (causing.isEmpty() && storesTier((Record) raw, correction)) {
      causing = select(applied, other -> !storesTier(withEveryTier(List.of(other)), correction));
    }
    return causing.isEmpty() || causing.contains(correction);
  }

  private boolean storesTier(@NotNull Record record, @NotNull P4kPlannedCorrection correction) {
    return P4kTierCosts.storable((Record) raw, record, correction);
  }

  /**
   * Lays corrections over the record but for those that remove a tier, so a path still finds its
   * tier by position.
   *
   * @param corrections the corrections
   * @return the corrected record
   */
  @NotNull
  private Record withEveryTier(@NotNull List<P4kPlannedCorrection> corrections) {
    return with(select(corrections, other -> !P4kTierCosts.removesTier(other))).corrected;
  }

  /**
   * Finds the corrections that give a list its table refuses: those without which it refuses less;
   * when none is, those it refuses on their own; when none is either, all of the list.
   *
   * @param list the list
   * @return the corrections, empty when the table refuses no more than without any
   */
  @NotNull
  @Unmodifiable
  private List<P4kPlannedCorrection> refused(@NotNull RecordList list) {
    List<P4kPlannedCorrection> touching =
        applied.stream()
            .filter(
                correction -> P4kRecordCorrections.overlap(list.place(), correction.path().place()))
            .toList();
    int refusals = touching.isEmpty() ? 0 : refusals(list);
    int uncorrected = refusals == 0 ? 0 : with(List.of()).refusals(list);
    if (refusals <= uncorrected) {
      return List.of();
    }
    List<P4kPlannedCorrection> causing =
        select(touching, correction -> with(without(correction)).refusals(list) < refusals);
    if (causing.isEmpty()) {
      causing =
          select(touching, correction -> with(List.of(correction)).refusals(list) > uncorrected);
    }
    return causing.isEmpty() ? touching : causing;
  }

  @NotNull
  private static List<P4kPlannedCorrection> select(
      @NotNull List<P4kPlannedCorrection> corrections,
      @NotNull Predicate<P4kPlannedCorrection> chosen) {
    return corrections.stream().filter(chosen).toList();
  }

  @NotNull
  private List<P4kPlannedCorrection> without(@NotNull P4kPlannedCorrection left) {
    return select(applied, correction -> !correction.equals(left));
  }

  @NotNull
  private P4kLaidCorrections with(@NotNull List<P4kPlannedCorrection> corrections) {
    return new P4kLaidCorrections(raw, lists, corrections);
  }

  /**
   * Counts what keeps a list's table from storing the list as the run would write it.
   *
   * @param list the list
   * @return the number of findings
   */
  private int refusals(@NotNull RecordList list) {
    if (!list.kept()) {
      return list.refusals(P4kRecordPaths.entries(corrected, list.place()));
    }
    StoredEntries stored = kept.corrected().get(list.place());
    return stored == null ? 0 : list.refusals(stored.entries());
  }
}
