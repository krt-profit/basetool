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

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeChangeResultDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutChangeSet;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutChangeSet.Kind;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoadoutChangeSet.Op;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipCommands;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutStateReader;
import de.greluc.krt.profit.basetool.backend.loadout.api.MemberLoadoutReader;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

/**
 * Applies a client's changes to the member's loadouts (REQ-LXCH-006): links, creates, changes of
 * the label, the slots and the active mark, and deletes, each through the loadout module's own
 * writer and journaled for the undo. The {@link ExchangeChangeSetRunner} runs the change set
 * (ADR-0285); an {@link ExchangeLoadoutRun} decides its ops.
 *
 * <p>Every op is decided when it runs. A dry run writes as well and rolls everything back, so its
 * answer is the write's.
 */
@Service
@RequiredArgsConstructor
public class ExchangeLoadoutWriteService
    implements ExchangeChangeSetAdapter<ExchangeLoadoutChangeSet, Op> {

  private final MemberLoadoutReader loadouts;
  private final LoadoutStateReader states;
  private final ExchangeLoadoutRuns runs;
  private final ShipCommands shipCommands;
  private final ExchangeMassChangeGuard guard;
  private final ExchangeChangeSetRunner runner;

  /**
   * Applies one change set in one transaction, or tells what it would do.
   *
   * @param caller the client, installation and member
   * @param changeSet the changes
   * @return the counts and the detail of every op that was not applied
   * @throws BadRequestException when an op lacks a field its kind needs or names a slot twice, or
   *     the set holds too many slot changes; nothing is written then
   */
  @Transactional
  public @NotNull ExchangeChangeResultDto apply(
      @NotNull ExchangeCaller caller, @NotNull ExchangeLoadoutChangeSet changeSet) {
    ExchangeChangeResultDto result = runner.run(caller, this, changeSet, true);
    if (changeSet.dryRun()) {
      TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
    }
    return result;
  }

  /**
   * Applies a change set the member confirmed after the mass-change guard held it back, without
   * asking the guard again (REQ-XCH-021).
   *
   * @param caller the client, installation and member the change set was staged for
   * @param changeSet the changes, no dry run
   * @return the counts and the detail of every op that was not applied
   * @throws BadRequestException when the set is malformed; nothing is written then
   */
  @Transactional
  public @NotNull ExchangeChangeResultDto applyConfirmed(
      @NotNull ExchangeCaller caller, @NotNull ExchangeLoadoutChangeSet changeSet) {
    return runner.run(caller, this, changeSet, false);
  }

  @Override
  public @NotNull ExchangeResource resource() {
    return ExchangeResource.LOADOUT;
  }

  @Override
  public boolean dryRun(@NotNull ExchangeLoadoutChangeSet changeSet) {
    return changeSet.dryRun();
  }

  @Override
  public @Nullable String opId(@NotNull ExchangeLoadoutChangeSet changeSet, int index) {
    return changeSet.ops().get(index).opId();
  }

  /**
   * Checks that every op is complete; the ops themselves are decided when they run. A set that
   * creates or deletes takes the member's loaner locks, as every write of a ship does first, so two
   * of them count and check one after the other (REQ-LXCH-006).
   *
   * @param caller the client, installation and member
   * @param changeSet the changes
   * @return one write per op
   * @throws BadRequestException when the set is malformed
   */
  @Override
  public @NotNull List<Planned<Op>> plan(
      @NotNull ExchangeCaller caller, @NotNull ExchangeLoadoutChangeSet changeSet) {
    if (changeSet.slotChanges() > ExchangeLoadoutChangeSet.MAX_SLOT_CHANGES) {
      throw new BadRequestException("The loadout change set holds too many slot changes");
    }
    if (!changeSet.ops().stream().allMatch(ExchangeLoadoutWriteService::isComplete)) {
      throw new BadRequestException("A loadout op lacks a field its kind needs");
    }
    if (changeSet.ops().stream().anyMatch(ExchangeLoadoutWriteService::needsMemberLock)) {
      shipCommands.lockLoaners(caller.member());
    }
    return changeSet.ops().stream().map(ExchangeChangeSetAdapter::write).toList();
  }

  /**
   * Counts the stored loadouts the set names for a delete against the member's loadouts, whatever
   * the counters of the delete; no other op is a removal (REQ-LXCH-008).
   *
   * @param caller the client, installation and member
   * @param changeSet the changes
   * @param plan the plan
   * @return {@code true} when the member must confirm the set
   */
  @Override
  public boolean holdsBack(
      @NotNull ExchangeCaller caller,
      @NotNull ExchangeLoadoutChangeSet changeSet,
      @NotNull List<Planned<Op>> plan) {
    Set<UUID> deletes =
        changeSet.ops().stream()
            .filter(op -> op.kind() == Kind.DELETE)
            .map(op -> ExchangeIds.parse(op.loadoutId()))
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
    if (deletes.isEmpty()) {
      return false;
    }
    long removals = states.of(caller.member(), deletes).size();
    return guard.requiresConfirmation(
        caller, ExchangeResource.LOADOUT, loadouts.count(caller.member()), removals);
  }

  private static boolean needsMemberLock(@NotNull Op op) {
    return op.kind() == Kind.DELETE || op.kind() == Kind.CREATE;
  }

  @Override
  public @NotNull Execution<Op> start(
      @NotNull ExchangeCaller caller,
      @NotNull UUID batch,
      @NotNull List<Planned<Op>> plan,
      boolean dryRun) {
    return runs.start(caller, batch, plan, dryRun);
  }

  private static boolean isComplete(@NotNull Op op) {
    boolean oneShip = (op.shipId() == null) != (op.loanerId() == null);
    return switch (op.kind()) {
      case LINK -> op.externalId() != null && op.loadoutId() != null;
      case CREATE -> op.externalId() != null && oneShip;
      case UPDATE -> op.loadoutId() != null && op.version() != null;
      case SLOTS -> op.loadoutId() != null && op.slotsVersion() != null;
      case ACTIVATE -> oneShip && op.activeVersion() != null;
      case DELETE -> op.loadoutId() != null && op.version() != null && op.slotsVersion() != null;
    };
  }
}
