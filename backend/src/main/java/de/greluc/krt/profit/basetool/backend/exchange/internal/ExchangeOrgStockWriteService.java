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

import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeProblemException;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeChangeSetAdapter.Execution;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeChangeSetAdapter.Planned;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeChangeSetAdapter.Write;
import de.greluc.krt.profit.basetool.backend.exchange.internal.OrgStockPlan.PoolWrite;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeChangeResultDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeOrgStockChangeSet;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeOrgStockMembersDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeOrgStockTargetsDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeOrgStockUnitDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeOrgUnitDto;
import de.greluc.krt.profit.basetool.backend.inventory.api.StockReads;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Coordinates org-stock change sets through planning, guarded execution and read lookups. */
@Service
@RequiredArgsConstructor
public class ExchangeOrgStockWriteService
    implements ExchangeChangeSetAdapter<ExchangeOrgStockChangeSet, OrgStockPlan.PoolWrite> {
  /** What a kept idempotency key of an org-stock change set stands for. */
  private static final String OPERATION = "org-stock/changes";

  private final ExchangeOrgUnitService orgUnitService;
  private final ExchangeOrgStockRoster roster;
  private final ExchangeOrgStockTargets targets;
  private final ExchangeMassChangeGuard guard;
  private final StockReads stockReads;
  private final ExchangeChangeSetRunner runner;
  private final OrgStockPlanner planner;
  private final OrgStockExecutor executor;
  private final ExchangeKeyedWrites keyedWrites;
  private final MeterRegistry meterRegistry;

  /**
   * Applies one change set in one transaction, op by op in its order, unless it takes so much out
   * of one pool that the writer must confirm it (REQ-XCH-046). A repeat under the same key gets the
   * first result and books nothing (REQ-XCH-045).
   *
   * @param caller the client, installation and writer
   * @param changeSet the writes
   * @param idempotencyKey the client's key, or {@code null} when none was relayed
   * @return the counts, the offers the ops lowered or removed, and the detail of every op that was
   *     not applied
   * @throws BadRequestException when an op lacks a field its kind needs
   * @throws ExchangeProblemException {@code 409 MASS_CHANGE_CONFIRMATION_REQUIRED} when the batch
   *     takes too much out of one pool, {@code 422 IDEMPOTENCY_KEY_REUSED} when the key stands for
   *     another change set; nothing is written then
   */
  @Transactional
  public @NotNull ExchangeChangeResultDto apply(
      @NotNull ExchangeCaller caller,
      @NotNull ExchangeOrgStockChangeSet changeSet,
      @Nullable String idempotencyKey) {
    return once(caller, changeSet, idempotencyKey, () -> runner.run(caller, this, changeSet, true))
        .result();
  }

  /**
   * Runs a write of a change set once per key, in the caller's transaction. A change set that
   * applied nothing is not kept, and a dry run neither reads nor keeps the key (REQ-XCH-045). A
   * repeat counts as {@code replayed} on the write counter.
   *
   * @param caller the client, installation and writer
   * @param changeSet the writes
   * @param idempotencyKey the client's key, or {@code null} to run the write as it is
   * @param write applies the change set
   * @return the write's result, or the first one for a repeat, and which of the two it is
   * @throws ExchangeProblemException {@code 422 IDEMPOTENCY_KEY_REUSED} when the key stands for
   *     another change set
   */
  public @NotNull ExchangeKeyedWrites.Outcome<ExchangeChangeResultDto> once(
      @NotNull ExchangeCaller caller,
      @NotNull ExchangeOrgStockChangeSet changeSet,
      @Nullable String idempotencyKey,
      @NotNull Supplier<@NotNull ExchangeChangeResultDto> write) {
    if (idempotencyKey == null || changeSet.dryRun()) {
      return new ExchangeKeyedWrites.Outcome<>(write.get(), false);
    }
    ExchangeKeyedWrites.Outcome<ExchangeChangeResultDto> outcome =
        keyedWrites.once(
            caller,
            new ExchangeKeyedWrites.KeyedRequest<>(
                idempotencyKey,
                OPERATION,
                changeSet.ops(),
                ExchangeChangeResultDto.class,
                ExchangeOrgStockWriteService::kept,
                kept -> withOpIds(kept, op -> changeSet.ops().get(op.index()).opId())),
            write);
    if (outcome.replayed()) {
      ExchangeWrites.count(
          meterRegistry, caller.clientId(), resource().feed(), ExchangeOps.REPLAYED);
    }
    return outcome;
  }

  /**
   * Applies a change set the writer confirmed after the mass-change guard held it back, without
   * asking the guard again (REQ-XCH-021, REQ-XCH-046).
   *
   * @param caller the client, installation and writer the change set was staged for
   * @param changeSet the writes
   * @return the counts, the offers the ops lowered or removed, and the detail of every op that was
   *     not applied
   * @throws BadRequestException when an op lacks a field its kind needs
   */
  @Transactional
  public @NotNull ExchangeChangeResultDto applyConfirmed(
      @NotNull ExchangeCaller caller, @NotNull ExchangeOrgStockChangeSet changeSet) {
    return runner.run(caller, this, changeSet, false);
  }

  @Override
  public @NotNull ExchangeResource resource() {
    return ExchangeResource.ORG_STOCK;
  }

  @Override
  public boolean dryRun(@NotNull ExchangeOrgStockChangeSet changeSet) {
    return changeSet.dryRun();
  }

  @Override
  public @Nullable String opId(@NotNull ExchangeOrgStockChangeSet changeSet, int index) {
    return changeSet.ops().get(index).opId();
  }

  /**
   * Whether the batch's book-outs, sales and moves out of a pool take any one pool over the
   * mass-change guard's threshold for the writer.
   *
   * @param caller the client and writer
   * @param changeSet the writes
   * @param plan what each op will do
   * @return {@code true} when the writer must confirm the batch
   */
  @Override
  public boolean holdsBack(
      @NotNull ExchangeCaller caller,
      @NotNull ExchangeOrgStockChangeSet changeSet,
      @NotNull List<Planned<PoolWrite>> plan) {
    Map<UUID, Long> removals = new TreeMap<>();
    for (int i = 0; i < plan.size(); i++) {
      if (plan.get(i) instanceof Write<PoolWrite>(PoolWrite write) && write.removedFrom() != null) {
        removals.merge(changeSet.ops().get(i).unit(), 1L, Long::sum);
      }
    }
    for (Map.Entry<UUID, Long> pool : removals.entrySet()) {
      if (guard.requiresPoolConfirmation(
          caller, pool.getKey(), stockReads.countPoolEntries(pool.getKey()), pool.getValue())) {
        return true;
      }
    }
    return false;
  }

  /**
   * Lists the roster of one of the writer's Logistician units.
   *
   * @param caller the client and writer
   * @param unit the unit
   * @return the unit and its members who do not withhold their name
   * @throws AccessDeniedException when the writer's own membership in the unit does not make them
   *     its Logistician
   */
  @Transactional(readOnly = true)
  public @NotNull ExchangeOrgStockMembersDto members(
      @NotNull ExchangeCaller caller, @NotNull UUID unit) {
    return new ExchangeOrgStockMembersDto(
        logisticianUnit(caller, unit),
        roster.of(caller.clientId(), unit).stream()
            .map(holder -> new ExchangeOrgStockMembersDto.Member(holder.ref(), holder.name()))
            .toList());
  }

  /**
   * Lists the job orders and missions an entry of one of the writer's Logistician units may be
   * earmarked to, as the web's picker offers them for that unit.
   *
   * @param caller the writer
   * @param unit the unit
   * @param material the material or item, as the org stock's lots name it
   * @return the unit and its targets; no targets for an id that names no material or item
   * @throws AccessDeniedException when the writer's own membership in the unit does not make them
   *     its Logistician
   */
  @Transactional(readOnly = true)
  public @NotNull ExchangeOrgStockTargetsDto targets(
      @NotNull ExchangeCaller caller, @NotNull UUID unit, @NotNull UUID material) {
    ExchangeOrgStockUnitDto named = logisticianUnit(caller, unit);
    ExchangeOrgStockTargets.Targets found = targets.of(unit, material);
    return new ExchangeOrgStockTargetsDto(named, found.jobOrders(), found.missions());
  }

  /**
   * Reduces a result to what a repeat needs: without the client's own op ids, which the repeat
   * brings along.
   *
   * @param result the result
   * @return the result to keep, or {@code null} when nothing was applied
   */
  private static @Nullable ExchangeChangeResultDto kept(@NotNull ExchangeChangeResultDto result) {
    return result.applied() == 0 ? null : withOpIds(result, _ -> null);
  }

  /**
   * Copies a result with other op ids.
   *
   * @param result the result
   * @param opId names the op id of an op's outcome
   * @return the copy
   */
  private static @NotNull ExchangeChangeResultDto withOpIds(
      @NotNull ExchangeChangeResultDto result,
      @NotNull Function<ExchangeChangeResultDto.OpResult, @Nullable String> opId) {
    return new ExchangeChangeResultDto(
        result.dryRun(),
        result.applied(),
        result.unchanged(),
        result.notApplied(),
        result.results().stream()
            .map(op ->
                new ExchangeChangeResultDto.OpResult(
                    op.index(),
                    opId.apply(op),
                    op.result(),
                    op.reason(),
                    op.id(),
                    op.patchChange(),
                    op.slots()))
            .toList(),
        result.offersReduced(),
        result.offersRemoved(),
        result.orders(),
        result.detachedFromMissions(),
        result.loanersAdded(),
        result.loanersRemoved());
  }

  /**
   * Names one of the writer's Logistician units.
   *
   * @param caller the writer
   * @param unit the unit
   * @return the unit's id and name
   * @throws AccessDeniedException when the writer's own membership in the unit does not make them
   *     its Logistician
   */
  private @NotNull ExchangeOrgStockUnitDto logisticianUnit(
      @NotNull ExchangeCaller caller, @NotNull UUID unit) {
    if (orgUnitService.logisticianUnitsByOwnMembership(caller.member()).contains(unit)) {
      for (ExchangeOrgUnitDto named : orgUnitService.orgUnits(caller.member()).items()) {
        if (named.id().equals(unit)) {
          return new ExchangeOrgStockUnitDto(named.id(), named.name());
        }
      }
    }
    throw new AccessDeniedException(
        "The member's own membership in the unit does not make them its Logistician");
  }

  /**
   * Decides every op on its own, before anything is locked.
   *
   * @param caller the client, installation and writer
   * @param changeSet the writes
   * @return one plan per op
   * @throws BadRequestException when an op lacks a field its kind needs
   */
  @Override
  public @NotNull List<Planned<PoolWrite>> plan(
      @NotNull ExchangeCaller caller, @NotNull ExchangeOrgStockChangeSet changeSet) {
    return planner.plan(caller, changeSet);
  }

  /**
   * Locks every holder lot and entry the plan touches, then hands each op to the Lager, journals
   * what it changed and refreshes the Lager pages afterwards.
   *
   * @param caller the client, installation and writer
   * @param batch the change set's id
   * @param plan the plan
   * @param dryRun whether the Lager only checks the ops
   * @return the execution
   */
  @Override
  public @NotNull Execution<PoolWrite> start(
      @NotNull ExchangeCaller caller,
      @NotNull UUID batch,
      @NotNull List<Planned<PoolWrite>> plan,
      boolean dryRun) {
    return executor.start(caller, batch, plan, dryRun);
  }
}
