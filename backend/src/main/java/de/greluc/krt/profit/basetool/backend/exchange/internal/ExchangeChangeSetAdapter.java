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

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangePatchChangeRefDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeRefineryOrderDto;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What one exchange resource contributes to the {@link ExchangeChangeSetRunner}: how it plans a
 * change set, when the mass-change guard holds it back, and how it writes one planned change
 * (ADR-0285).
 *
 * @param <S> the resource's change set
 * @param <C> the resource's planned change
 */
interface ExchangeChangeSetAdapter<S, C> {

  /**
   * Returns the resource whose writes this adapter plans.
   *
   * @return the resource, which names the write counter's {@code resource} label
   */
  @NotNull
  ExchangeResource resource();

  /**
   * Whether a change set only asks what would happen.
   *
   * @param changeSet the change set
   * @return {@code true} for a dry run
   */
  boolean dryRun(@NotNull S changeSet);

  /**
   * Returns the client's id of one op.
   *
   * @param changeSet the change set
   * @param index the op's position
   * @return the op's id, or {@code null}
   */
  @Nullable
  String opId(@NotNull S changeSet, int index);

  /**
   * Decides every op of a change set in order, as if the earlier ops had run.
   *
   * @param caller the client, installation and member
   * @param changeSet the change set
   * @return one plan per op, in the change set's order
   */
  @NotNull
  List<Planned<C>> plan(@NotNull ExchangeCaller caller, @NotNull S changeSet);

  /**
   * Whether the planned change set removes so much that the member must confirm it (REQ-XCH-021).
   *
   * @param caller the client, installation and member
   * @param changeSet the change set
   * @param plan the plan
   * @return {@code true} when the mass-change guard holds it back
   */
  boolean holdsBack(
      @NotNull ExchangeCaller caller, @NotNull S changeSet, @NotNull List<Planned<C>> plan);

  /**
   * Prepares the writes of a planned change set, which the runner then hands over one by one.
   *
   * @param caller the client, installation and member
   * @param batch the change set's id in the journal
   * @param plan the plan
   * @param dryRun whether nothing is written
   * @return the execution
   */
  @NotNull
  Execution<C> start(
      @NotNull ExchangeCaller caller,
      @NotNull UUID batch,
      @NotNull List<Planned<C>> plan,
      boolean dryRun);

  /**
   * One planned op.
   *
   * @param <C> the resource's planned change
   */
  sealed interface Planned<C> permits Skip, Write {}

  /**
   * An op the plan already decided, which writes nothing.
   *
   * @param outcome its result and reason
   * @param <C> the resource's planned change
   */
  record Skip<C>(@NotNull Outcome outcome) implements Planned<C> {}

  /**
   * An op that hands a change to the execution.
   *
   * @param change the change
   * @param <C> the resource's planned change
   */
  record Write<C>(@NotNull C change) implements Planned<C> {}

  /**
   * Plans an op that writes nothing.
   *
   * @param result its result
   * @param reason its reason, or {@code null}
   * @param <C> the resource's planned change
   * @return the plan
   */
  static <C> @NotNull Planned<C> skip(@NotNull String result, @Nullable String reason) {
    return new Skip<>(new Outcome(result, reason));
  }

  /**
   * Plans an op that writes a change.
   *
   * @param change the change
   * @param <C> the resource's planned change
   * @return the plan
   */
  static <C> @NotNull Planned<C> write(@NotNull C change) {
    return new Write<>(change);
  }

  /**
   * Plans the refusal of an op against an entry a patch change removed, naming the patch change
   * (REQ-PATCH-053).
   *
   * @param patchChange the patch change whose change removed the entry
   * @param <C> the resource's planned change
   * @return the plan
   */
  static <C> @NotNull Planned<C> removedByPatch(@NotNull ExchangePatchChangeRefDto patchChange) {
    return new Skip<>(Outcome.removedByPatch(patchChange));
  }

  /**
   * Plans the refusal of an op that expected an older state of its entry, naming the patch change
   * when the entry's latest change came from one (REQ-PATCH-053).
   *
   * @param patchChange the patch change behind the entry's latest change, or {@code null} when it
   *     came from another channel
   * @param <C> the resource's planned change
   * @return the plan
   */
  static <C> @NotNull Planned<C> versionConflict(@Nullable ExchangePatchChangeRefDto patchChange) {
    return new Skip<>(Outcome.versionConflict(patchChange));
  }

  /**
   * The result of one op as the client sees it.
   *
   * @param result {@code applied}, {@code unchanged}, {@code unmatched}, {@code ambiguous} or
   *     {@code rejected}, which is also the write counter's {@code outcome} label
   * @param reason the error-registry code of a refusal, or {@code null}
   * @param written the entry an applied op wrote, or the existing entry a refusal names; {@code
   *     null} for resources whose result names no entry
   * @param patchChange the patch change behind the change a {@code REMOVED_ELSEWHERE} or {@code
   *     VERSION_CONFLICT} refusal names, or {@code null}
   * @param slots the slots a loadout op was refused for, or {@code null}
   */
  record Outcome(
      @NotNull String result,
      @Nullable String reason,
      @Nullable Written written,
      @Nullable ExchangePatchChangeRefDto patchChange,
      @Nullable @Unmodifiable List<String> slots) {

    /**
     * The outcome of an op that names no patch change.
     *
     * @param result the result
     * @param reason the error-registry code of a refusal, or {@code null}
     * @param written the entry an applied op wrote, or the existing entry a refusal names, or
     *     {@code null}
     */
    Outcome(@NotNull String result, @Nullable String reason, @Nullable Written written) {
      this(result, reason, written, null, null);
    }

    /**
     * The outcome of an op whose result names no entry.
     *
     * @param result the result
     * @param reason the error-registry code of a refusal, or {@code null}
     */
    Outcome(@NotNull String result, @Nullable String reason) {
      this(result, reason, null, null, null);
    }

    /** The outcome of an op that changed something, or would have in a dry run. */
    static final Outcome APPLIED = new Outcome(ExchangeOps.APPLIED, null);

    /** The outcome of an op that found the state it asked for. */
    static final Outcome UNCHANGED = new Outcome(ExchangeOps.UNCHANGED, null);

    /**
     * The outcome of a refused op.
     *
     * @param reason the refusal's code
     * @return the outcome
     */
    static @NotNull Outcome rejected(@NotNull String reason) {
      return new Outcome(ExchangeOps.REJECTED, reason);
    }

    /**
     * The outcome of an op refused because another entry has what it asked for.
     *
     * @param reason the refusal's code
     * @param id the other entry's id, or {@code null} when it is not known
     * @return the outcome
     */
    static @NotNull Outcome taken(@NotNull String reason, @Nullable String id) {
      return new Outcome(
          ExchangeOps.REJECTED, reason, id == null ? null : new Written(id, null, null));
    }

    /**
     * The outcome of a loadout op refused for some of its slots (REQ-LXCH-011).
     *
     * @param reason the refusal's code
     * @param slots the slots it names; empty when it names none
     * @return the outcome
     */
    static @NotNull Outcome rejectedSlots(@NotNull String reason, @NotNull List<String> slots) {
      return new Outcome(
          ExchangeOps.REJECTED, reason, null, null, slots.isEmpty() ? null : List.copyOf(slots));
    }

    /**
     * The refusal of an op against an entry a patch change removed, naming the patch change
     * (REQ-PATCH-053, REQ-PATCH-057).
     *
     * @param patchChange the patch change whose change removed the entry
     * @return the outcome
     */
    static @NotNull Outcome removedByPatch(@NotNull ExchangePatchChangeRefDto patchChange) {
      return new Outcome(
          ExchangeOps.REJECTED, ExchangeReasons.REMOVED_ELSEWHERE, null, patchChange, null);
    }

    /**
     * The refusal of an op that expected an older state of its entry, naming the patch change when
     * the entry's latest change came from one (REQ-PATCH-054, REQ-PATCH-057).
     *
     * @param patchChange the patch change behind the entry's latest change, or {@code null} when it
     *     came from another channel
     * @return the outcome
     */
    static @NotNull Outcome versionConflict(@Nullable ExchangePatchChangeRefDto patchChange) {
      return new Outcome(
          ExchangeOps.REJECTED, ExchangeReasons.VERSION_CONFLICT, null, patchChange, null);
    }
  }

  /**
   * The entry an op names in the result: the order an applied refinery-order op wrote, the existing
   * order an {@code ALREADY_EXISTS} refusal names (REQ-XCH-052) or the loadout a {@code NAME_TAKEN}
   * refusal names (REQ-LXCH-006).
   *
   * @param id the entry's id
   * @param goods the ids of the goods rows the op created, or {@code null} when it created none
   * @param versions the section counters after an applied op, or {@code null} for a refusal
   */
  record Written(
      @NotNull String id,
      @Nullable @Unmodifiable List<String> goods,
      @Nullable ExchangeRefineryOrderDto.Versions versions) {}

  /**
   * The resource-specific counts of a change set's result.
   *
   * @param offersReduced the Materialbörse offers lowered, or {@code null} when the resource has
   *     none
   * @param offersRemoved the Materialbörse offers removed, or {@code null} when the resource has
   *     none
   * @param detachedFromMissions the mission units removed or hidden hangar entries left, or {@code
   *     null} when the resource has none
   * @param loanersAdded the loaners the batch's reconcile added, or {@code null} when the resource
   *     has none
   * @param loanersRemoved the loaners the batch's reconcile removed, or {@code null} when the
   *     resource has none
   */
  record Effects(
      @Nullable Integer offersReduced,
      @Nullable Integer offersRemoved,
      @Nullable Integer detachedFromMissions,
      @Nullable Integer loanersAdded,
      @Nullable Integer loanersRemoved) {

    /** The effects of a resource that reports none. */
    static final Effects NONE = new Effects(null, null, null);

    /**
     * The effects of a resource whose batches change no loaners.
     *
     * @param offersReduced the Materialbörse offers lowered, or {@code null}
     * @param offersRemoved the Materialbörse offers removed, or {@code null}
     * @param detachedFromMissions the mission units the writes detached, or {@code null}
     */
    Effects(
        @Nullable Integer offersReduced,
        @Nullable Integer offersRemoved,
        @Nullable Integer detachedFromMissions) {
      this(offersReduced, offersRemoved, detachedFromMissions, null, null);
    }
  }

  /**
   * The writes of one planned change set.
   *
   * @param <C> the resource's planned change
   */
  interface Execution<C> {

    /**
     * Writes one planned change, or in a dry run checks it only.
     *
     * @param change the change
     * @return the op's outcome; {@link Outcome#APPLIED} when it changed something or would have
     */
    @NotNull
    Outcome run(@NotNull C change);

    /**
     * Completes the writes after the last op, inside the transaction, when at least one op applied
     * and the change set is no dry run; the default does nothing.
     */
    default void complete() {}

    /**
     * Returns what the writes did beyond the ops' outcomes.
     *
     * @return the effects
     */
    @NotNull
    Effects effects();

    /** Tells the member's open pages about the writes, once the transaction commits. */
    void announce();
  }
}
