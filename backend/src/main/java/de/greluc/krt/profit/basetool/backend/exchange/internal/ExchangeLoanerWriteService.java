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

import static de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeOps.REJECTED;
import static de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeOps.UNCHANGED;
import static de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeOps.UNMATCHED;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeNameDto;
import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeProblemException;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeLoanerJournal.State;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeChangeResultDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeLoanerChangeSet;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangePatchChangeRefDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.LoanerCommands;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipCommands;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitSeatEligibility;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Applies a client's loaner changes to the member's loaners (REQ-XCH-060): an {@code update} of the
 * location, fitted mark and unit, and a {@code hide} or {@code show} of the member's mark, through
 * the Hangar's own loaner writes, every entry journaled (ADR-0285). No op creates, retypes or
 * removes a loaner.
 */
@Service
@RequiredArgsConstructor
public class ExchangeLoanerWriteService
    implements ExchangeChangeSetAdapter<
        ExchangeLoanerChangeSet, ExchangeLoanerWriteService.Change> {

  private final ShipRepository shipRepository;
  private final ExchangeNamedShipLocks namedShipLocks;
  private final ExchangeLocationResolver locationResolver;
  private final ShipCommands shipCommands;
  private final LoanerCommands loanerCommands;
  private final ExchangeChangeRepository changeRepository;
  private final ExchangePatchRemovals patchRemovals;
  private final ExchangeJournalService journalService;
  private final ExchangeMassChangeGuard guard;
  private final ExchangeChangeSetRunner runner;
  private final ExchangeLiveSync liveSync;
  private final OrgUnitSeatEligibility seatEligibility;

  /**
   * Plans and applies one change set in one transaction.
   *
   * @param caller the client, installation and member
   * @param changeSet the changes
   * @return the counts, the mission units the hides released, and the detail of every op that was
   *     not applied
   * @throws BadRequestException when an {@code update} lacks its {@code version}
   * @throws ExchangeProblemException {@code 409 MASS_CHANGE_CONFIRMATION_REQUIRED} when the batch
   *     hides too many loaners; nothing is written then
   */
  @Transactional
  public @NotNull ExchangeChangeResultDto apply(
      @NotNull ExchangeCaller caller, @NotNull ExchangeLoanerChangeSet changeSet) {
    return runner.run(caller, this, changeSet, true);
  }

  /**
   * Applies a change set the member confirmed after the mass-change guard held it back, without
   * asking the guard again (REQ-XCH-021).
   *
   * @param caller the client, installation and member the change set was staged for
   * @param changeSet the changes
   * @return the counts and the detail of every op that was not applied
   */
  @Transactional
  public @NotNull ExchangeChangeResultDto applyConfirmed(
      @NotNull ExchangeCaller caller, @NotNull ExchangeLoanerChangeSet changeSet) {
    return runner.run(caller, this, changeSet, false);
  }

  /**
   * Names the loaner types a change set's {@code hide} ops hide, or hid, for the member's preview
   * and confirmation of a held-back batch (REQ-XCH-021); an op the result lists as not applied is
   * left out.
   *
   * @param member the member the change set is for
   * @param changeSet the change set
   * @param result what it does, or did
   * @return the member's hidden loaner types in name order
   */
  @Transactional(readOnly = true)
  public @NotNull List<ShipTypeNameDto> hiddenTypes(
      @NotNull UUID member,
      @NotNull ExchangeLoanerChangeSet changeSet,
      @NotNull ExchangeChangeResultDto result) {
    Set<Integer> notApplied =
        result.results().stream()
            .map(ExchangeChangeResultDto.OpResult::index)
            .collect(Collectors.toSet());
    List<ExchangeLoanerChangeSet.Op> ops = changeSet.ops();
    List<UUID> hidden =
        IntStream.range(0, ops.size())
            .filter(index -> !notApplied.contains(index))
            .mapToObj(ops::get)
            .filter(op -> ExchangeLoanerChangeSet.HIDE.equals(op.op()))
            .map(op -> ExchangeIds.parse(op.loanerId()))
            .filter(Objects::nonNull)
            .toList();
    return shipRepository.findAllById(hidden).stream()
        .filter(ship -> ship.isLoaner() && member.equals(ship.getOwner().getId()))
        .map(ship -> ShipTypeNameDto.of(ship.getShipType()))
        .sorted(ShipTypeNameDto.BY_NAME)
        .toList();
  }

  @Override
  public @NotNull ExchangeResource resource() {
    return ExchangeResource.LOANER;
  }

  @Override
  public boolean dryRun(@NotNull ExchangeLoanerChangeSet changeSet) {
    return changeSet.dryRun();
  }

  @Override
  public @Nullable String opId(@NotNull ExchangeLoanerChangeSet changeSet, int index) {
    return changeSet.ops().get(index).opId();
  }

  /**
   * Counts the batch's hides against the member's shown loaners; an {@code update} never counts.
   *
   * @param caller the client, installation and member of the batch
   * @param changeSet the changes
   * @param plan the planned write or refusal of every op, in op order
   * @return {@code true} when the member must confirm the batch
   */
  @Override
  public boolean holdsBack(
      @NotNull ExchangeCaller caller,
      @NotNull ExchangeLoanerChangeSet changeSet,
      @NotNull List<Planned<Change>> plan) {
    long hides =
        plan.stream()
            .filter(p -> p instanceof Write<Change>(Visibility(var _, var _, boolean hide)) && hide)
            .count();
    return guard.requiresConfirmation(
        caller,
        ExchangeResource.LOANER,
        shipRepository.countShownLoanersOf(caller.member()),
        hides);
  }

  /**
   * Writes the planned updates, hides and shows, counting the mission units the hides release, and
   * refreshes the member's hangar afterwards; a dry run counts none. The mission units of the
   * loaners the batch hides are locked together before the first op writes.
   *
   * @param caller the client, installation and member the batch writes for
   * @param batch the change set's id
   * @param plan the planned write or refusal of every op, in op order
   * @param dryRun whether nothing is written
   * @return the run that writes each planned change and refreshes the member's hangar
   */
  @Override
  public @NotNull Execution<Change> start(
      @NotNull ExchangeCaller caller,
      @NotNull UUID batch,
      @NotNull List<Planned<Change>> plan,
      boolean dryRun) {
    if (!dryRun) {
      shipCommands.lockMissionUnits(
          plan.stream()
              .map(p ->
                  p instanceof Write<Change>(Visibility(UUID loanerId, var _, boolean hide)) && hide
                      ? loanerId
                      : null)
              .filter(Objects::nonNull)
              .toList());
    }
    return new Execution<>() {
      private int detached;

      @Override
      public @NotNull Outcome run(@NotNull Change change) {
        if (!dryRun) {
          detached += execute(caller, batch, change);
        }
        return Outcome.APPLIED;
      }

      @Override
      public @NotNull Effects effects() {
        return new Effects(null, null, detached);
      }

      @Override
      public void announce() {
        liveSync.hangarChanged(caller.member());
      }
    };
  }

  /**
   * Decides every op in order, as if the earlier ops had run. The member's loaner locks come first,
   * before any loaner row is locked, since a hide or a show moves the member's marks
   * (REQ-HANGAR-036); the loaners the ops name follow in ascending id order.
   *
   * @param caller the client, installation and member the batch writes for
   * @param changeSet the changes
   * @return one plan per op
   * @throws BadRequestException when an {@code update} lacks its {@code version}
   */
  @Override
  public @NotNull List<Planned<Change>> plan(
      @NotNull ExchangeCaller caller, @NotNull ExchangeLoanerChangeSet changeSet) {
    shipCommands.lockLoaners(caller.member());
    List<ExchangeLoanerChangeSet.Op> ops = changeSet.ops();
    namedShipLocks.lockLoaners(
        caller.member(), ops.stream().map(ExchangeLoanerChangeSet.Op::loanerId));
    Set<UUID> memberships =
        ops.stream().anyMatch(op -> op.orgUnit() != null)
            ? seatEligibility.findStampableOrgUnitIds(caller.member())
            : Set.of();
    Set<UUID> touched = new HashSet<>();
    List<Planned<Change>> plan = new ArrayList<>();
    for (ExchangeLoanerChangeSet.Op op : ops) {
      plan.add(
          switch (op.op()) {
            case ExchangeLoanerChangeSet.UPDATE -> planUpdate(caller, op, touched, memberships);
            case ExchangeLoanerChangeSet.HIDE -> planVisibility(caller, op, touched, true);
            case ExchangeLoanerChangeSet.SHOW -> planVisibility(caller, op, touched, false);
            default -> throw new IllegalArgumentException("Unknown loaner operation: " + op.op());
          });
    }
    return plan;
  }

  /**
   * Plans an update of the location, fitted mark and unit: {@code location} as sent, {@code fitted}
   * kept when absent, the unit kept when absent and moved behind its own counter otherwise.
   *
   * @param caller the client, installation and member the batch writes for
   * @param op the {@code update} op
   * @param touched the loaners the earlier ops change
   * @param memberships the member's direct org-unit memberships, empty when no op names a unit
   * @return the planned update, or the op's refusal or {@code unchanged}
   */
  private @NotNull Planned<Change> planUpdate(
      @NotNull ExchangeCaller caller,
      @NotNull ExchangeLoanerChangeSet.Op op,
      @NotNull Set<UUID> touched,
      @NotNull Set<UUID> memberships) {
    Long version = op.version();
    if (version == null) {
      throw new BadRequestException("Missing version");
    }
    Found found = find(caller, op.loanerId(), touched);
    if (found.loaner() == null) {
      return Objects.requireNonNull(found.refusal());
    }
    Ship loaner = found.loaner();
    UUID loanerId = loaner.getId();
    if (!OptimisticLock.isCurrent(loaner.getVersion(), version)) {
      return ExchangeChangeSetAdapter.versionConflict(
          patchRemovals.latestPatchChangeOf(
              caller.member(), ExchangeFeedResource.LOANER, loanerId.toString()));
    }
    UUID locationId = null;
    if (op.location() != null) {
      Optional<Location> location = locationResolver.resolve(op.location());
      if (location.isEmpty()) {
        return ExchangeChangeSetAdapter.skip(REJECTED, ExchangeReasons.LOCATION_UNKNOWN);
      }
      locationId = location.get().getId();
    }
    ExchangeUnitTarget unit = ExchangeUnitTarget.of(op.orgUnit());
    if (unit != null && !unit.valid()) {
      return ExchangeChangeSetAdapter.skip(REJECTED, ExchangeReasons.ORG_UNIT_NOT_ALLOWED);
    }
    UnitMove move =
        unit == null || Objects.equals(unit.orgUnitId(), loaner.owningOrgUnitId())
            ? null
            : new UnitMove(unit.orgUnitId(), loaner.getOwningOrgUnitVersion());
    if (move != null && !ExchangeUnitTarget.allowed(unit, memberships)) {
      return ExchangeChangeSetAdapter.skip(REJECTED, ExchangeReasons.ORG_UNIT_NOT_ALLOWED);
    }
    if (move != null && !Objects.equals(op.orgUnitVersion(), move.expectedVersion())) {
      return ExchangeChangeSetAdapter.skip(REJECTED, ExchangeReasons.ORG_UNIT_VERSION_CONFLICT);
    }
    boolean fitted = Objects.requireNonNullElse(op.fitted(), loaner.isFitted());
    State before = State.of(loaner, shipRepository.isHiddenLoaner(loanerId));
    boolean changes = !Objects.equals(before.location(), locationId) || before.fitted() != fitted;
    if (!changes && move == null) {
      return ExchangeChangeSetAdapter.skip(UNCHANGED, null);
    }
    touched.add(loanerId);
    return ExchangeChangeSetAdapter.write(
        new Update(loanerId, before, changes, locationId, fitted, version, move));
  }

  /**
   * Plans a hide or a show of the member's mark of the loaner's type.
   *
   * @param caller the client, installation and member the batch writes for
   * @param op the {@code hide} or {@code show} op
   * @param touched the loaners the earlier ops change
   * @param hide {@code true} for a hide, {@code false} for a show
   * @return the plan; {@code unchanged} when the loaner is already hidden or shown
   */
  private @NotNull Planned<Change> planVisibility(
      @NotNull ExchangeCaller caller,
      @NotNull ExchangeLoanerChangeSet.Op op,
      @NotNull Set<UUID> touched,
      boolean hide) {
    Found found = find(caller, op.loanerId(), touched);
    if (found.loaner() == null) {
      return Objects.requireNonNull(found.refusal());
    }
    Ship loaner = found.loaner();
    boolean hidden = shipRepository.isHiddenLoaner(loaner.getId());
    if (hidden == hide) {
      return ExchangeChangeSetAdapter.skip(UNCHANGED, null);
    }
    touched.add(loaner.getId());
    return ExchangeChangeSetAdapter.write(
        new Visibility(loaner.getId(), State.of(loaner, hidden), hide));
  }

  /**
   * Finds and locks the loaner an op names, or plans the op's refusal: an earlier op of the batch
   * changed it, it is one of the member's own ships, the member no longer holds it, or it is none
   * the member ever held.
   *
   * @param caller the client, installation and member the batch writes for
   * @param rawId the client's loaner id
   * @param touched the loaners the earlier ops change
   * @return the loaner, locked for this transaction, or the refusal
   */
  private @NotNull Found find(
      @NotNull ExchangeCaller caller, @NotNull String rawId, @NotNull Set<UUID> touched) {
    UUID id = ExchangeIds.parse(rawId);
    if (id == null) {
      return Found.refused(ExchangeChangeSetAdapter.skip(UNMATCHED, ExchangeReasons.UNMATCHED));
    }
    if (touched.contains(id)) {
      return Found.refused(
          ExchangeChangeSetAdapter.skip(REJECTED, ExchangeReasons.VERSION_CONFLICT));
    }
    Optional<Ship> loaner = shipRepository.lockLoanerOf(id, caller.member());
    if (loaner.isPresent()) {
      return new Found(loaner.get(), null);
    }
    if (shipRepository.existsByIdAndOwnerId(id, caller.member())) {
      return Found.refused(ExchangeChangeSetAdapter.skip(REJECTED, ExchangeReasons.IS_SHIP));
    }
    Optional<ExchangeChange> tombstone =
        changeRepository.findLatestForKey(
            caller.member(), ExchangeFeedResource.LOANER.name(), id.toString());
    if (tombstone.isEmpty()) {
      return Found.refused(ExchangeChangeSetAdapter.skip(UNMATCHED, ExchangeReasons.UNMATCHED));
    }
    ExchangePatchChangeRefDto patchChange = patchRemovals.patchChangeOf(tombstone.get());
    return Found.refused(
        patchChange == null
            ? ExchangeChangeSetAdapter.skip(REJECTED, ExchangeReasons.REMOVED_ELSEWHERE)
            : ExchangeChangeSetAdapter.removedByPatch(patchChange));
  }

  /**
   * Writes one planned change and journals it.
   *
   * @param caller the client, installation and member the change is journaled for
   * @param batch the change set's id
   * @param planned the change
   * @return the mission units a hide released; otherwise 0
   */
  private int execute(
      @NotNull ExchangeCaller caller, @NotNull UUID batch, @NotNull Change planned) {
    UUID member = caller.member();
    return switch (planned) {
      case Update update -> {
        Ship after = null;
        if (update.changes()) {
          after =
              loanerCommands.updateLoaner(
                  member, update.loanerId(), update.location(), update.fitted(), update.version());
        }
        if (update.move() != null) {
          after =
              shipCommands.changeShipOrgUnit(
                  member,
                  update.loanerId(),
                  update.move().orgUnitId(),
                  update.move().expectedVersion());
        }
        journalService.record(
            caller,
            batch,
            ExchangeJournalAction.LOANER_UPDATE,
            update.loanerId().toString(),
            false,
            update.before().toJournal(),
            State.of(Objects.requireNonNull(after), update.before().hidden()).toJournal());
        yield 0;
      }
      case Visibility visibility -> {
        int detached =
            loanerCommands.setLoanerHidden(member, visibility.loanerId(), visibility.hide());
        journalService.record(
            caller,
            batch,
            visibility.hide()
                ? ExchangeJournalAction.LOANER_HIDE
                : ExchangeJournalAction.LOANER_SHOW,
            visibility.loanerId().toString(),
            visibility.hide(),
            visibility.before().toJournal(),
            visibility.before().withHidden(visibility.hide()).toJournal());
        yield detached;
      }
    };
  }

  /** One change a planned op writes. */
  sealed interface Change permits Update, Visibility {}

  /**
   * Writes a loaner's location and fitted mark and moves its unit.
   *
   * @param loanerId the loaner
   * @param before the loaner's state before
   * @param changes whether the location or the fitted mark changes
   * @param location the location to write, or {@code null} for none
   * @param fitted the fitted mark to write
   * @param version the loaner's version the client sent
   * @param move the change of the loaner's unit, or {@code null} when it keeps its unit
   */
  private record Update(
      @NotNull UUID loanerId,
      @NotNull State before,
      boolean changes,
      @Nullable UUID location,
      boolean fitted,
      long version,
      @Nullable UnitMove move)
      implements Change {}

  /**
   * Sets or clears the member's mark of the loaner's type.
   *
   * @param loanerId the loaner
   * @param before the loaner's state before
   * @param hide {@code true} to hide it, {@code false} to show it
   */
  private record Visibility(@NotNull UUID loanerId, @NotNull State before, boolean hide)
      implements Change {}

  /**
   * A change of a loaner's org unit behind its unit counter.
   *
   * @param orgUnitId the new unit, or {@code null} for none
   * @param expectedVersion the unit counter the loaner has
   */
  private record UnitMove(@Nullable UUID orgUnitId, long expectedVersion) {}

  /**
   * The loaner an op names, or the op's refusal.
   *
   * @param loaner the loaner, locked, or {@code null} when the op is refused
   * @param refusal the refusal, or {@code null} when the loaner was found
   */
  private record Found(@Nullable Ship loaner, @Nullable Planned<Change> refusal) {

    /**
     * Plans the refusal of an op.
     *
     * @param refusal the op's planned refusal
     * @return the outcome without a loaner
     */
    static @NotNull Found refused(@NotNull Planned<Change> refusal) {
      return new Found(null, refusal);
    }
  }
}
