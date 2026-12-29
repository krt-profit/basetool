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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The compact outcome of a change set: counts, per-op detail for ops that were not applied, and for
 * refinery orders the entry each applied op wrote (REQ-XCH-015…-017, REQ-XCH-052).
 *
 * @param dryRun whether nothing was written
 * @param applied the ops that changed something, or would have in a dry run
 * @param unchanged the ops that found the state they asked for
 * @param notApplied the ops refused, unmatched or ambiguous
 * @param results the detail of every op that was not applied
 * @param offersReduced the Materialbörse offers a stock book-out lowered, or {@code null} for other
 *     resources
 * @param offersRemoved the Materialbörse offers a stock book-out removed, or {@code null} for other
 *     resources
 * @param orders the order each applied refinery-order op wrote, or {@code null} when no op wrote
 *     one, always for other resources and in a dry run
 * @param detachedFromMissions the mission units the removed or retyped ships, the loaners their
 *     reconcile removed and the hidden loaners were detached from, or {@code null} for other
 *     resources
 * @param loanersAdded the loaners a ship batch's reconcile added, or {@code null} for other
 *     resources
 * @param loanersRemoved the loaners a ship batch's reconcile removed, or {@code null} for other
 *     resources
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExchangeChangeResultDto(
    boolean dryRun,
    int applied,
    int unchanged,
    int notApplied,
    @NotNull @Unmodifiable List<OpResult> results,
    @Nullable Integer offersReduced,
    @Nullable Integer offersRemoved,
    @Nullable @Unmodifiable List<OrderResult> orders,
    @Nullable Integer detachedFromMissions,
    @Nullable Integer loanersAdded,
    @Nullable Integer loanersRemoved) {

  /**
   * Picks the ops of a change set that this result reports as applied.
   *
   * @param ops the ops the result is about, in the order they were sent
   * @param <O> the resource's op
   * @return the applied ops in that order
   */
  public <O> @NotNull Stream<O> appliedOf(@NotNull List<O> ops) {
    Set<Integer> notApplied = results.stream().map(OpResult::index).collect(Collectors.toSet());
    return IntStream.range(0, ops.size())
        .filter(index -> !notApplied.contains(index))
        .mapToObj(ops::get);
  }

  /**
   * The outcome of one op that was not applied.
   *
   * @param index the op's position in the change set
   * @param opId the client's id for the op, or {@code null}
   * @param result {@code unchanged}, {@code unmatched}, {@code ambiguous} or {@code rejected}
   * @param reason the error-registry code of a refusal, or {@code null}
   * @param id the existing order an {@code ALREADY_EXISTS} refusal names, the loadout a {@code
   *     NAME_TAKEN} refusal names, or {@code null}
   * @param patchChange the patch change behind the lot, ship or org-stock entry a {@code
   *     REMOVED_ELSEWHERE} or {@code VERSION_CONFLICT} refusal names, or {@code null}
   *     (REQ-PATCH-053, REQ-PATCH-054, REQ-PATCH-057)
   * @param slots the slots a loadout op was refused for, or {@code null} (REQ-LXCH-011)
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record OpResult(
      int index,
      @Nullable String opId,
      @NotNull String result,
      @Nullable String reason,
      @Nullable String id,
      @Nullable ExchangePatchChangeRefDto patchChange,
      @Nullable @Unmodifiable List<String> slots) {}

  /**
   * The order one applied refinery-order op wrote (REQ-XCH-052).
   *
   * @param index the op's position in the change set
   * @param opId the client's id for the op, or {@code null}
   * @param id the order's id
   * @param goods the ids of the goods rows the op created, or {@code null} when it created none
   * @param versions the order's section counters after the op
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record OrderResult(
      int index,
      @Nullable String opId,
      @NotNull String id,
      @Nullable @Unmodifiable List<String> goods,
      @NotNull ExchangeRefineryOrderDto.Versions versions) {}
}
