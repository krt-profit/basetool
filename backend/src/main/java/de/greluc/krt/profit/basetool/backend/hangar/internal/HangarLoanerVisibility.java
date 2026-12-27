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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import de.greluc.krt.profit.basetool.backend.admin.api.events.HangarNotices;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.HangarAuditEventType;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLeaveCause;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLeavesMissionsObserver;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLockWait;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Hides and shows a member's loaners, by the member and by an admin, one at a time or for a
 * selection (REQ-HANGAR-044). The mark is per member and loaner type ({@link LoanerHideMark}); the
 * loaner's row, its location, fitted mark and unit stay as they are.
 *
 * <p>A hide or a show takes the member's loaner locks first, since the merges move the marks
 * (REQ-HANGAR-041), then locks the loaner rows. Hiding counts as the loaner leaving: its mission
 * units let go of it with the gap cause {@link ShipLeaveCause#LOANER_HIDDEN}, the actor left out of
 * the notice. A write that changes a mark records one audit event, refreshes the unit overviews of
 * the loaners' units, and on an admin's behalf tells the member (REQ-HANGAR-008); one that changes
 * nothing writes nothing.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class HangarLoanerVisibility {

  private final ShipRepository shipRepository;
  private final ShipLockWait shipLockWait;
  private final LoanerHideMarkRepository marks;
  private final LoanerLocks locks;
  private final ShipLeavesMissionsObserver shipLeavesMissionsObserver;
  private final AuditRecorder auditRecorder;
  private final HangarAdminNotifier adminNotifier;
  private final HangarUnitLiveSync unitLiveSync;
  private final Clock clock;

  /**
   * Picks the hidden loaners out of the listed entries of a member's hangar, for the marks of one
   * page of the hangar lists, through the one rule every reader applies ({@link
   * ShipRepository#HIDDEN_LOANER}).
   *
   * @param entries the listed entries
   * @return the ids of the hidden loaners among them
   */
  public @NotNull @Unmodifiable Set<UUID> hiddenAmong(@NotNull Collection<Ship> entries) {
    List<UUID> loaners = entries.stream().filter(Ship::isLoaner).map(Ship::getId).toList();
    return loaners.isEmpty() ? Set.of() : Set.copyOf(shipRepository.findHiddenLoanerIds(loaners));
  }

  /**
   * Hides or shows one of the member's loaners.
   *
   * @param userId the loaner's holder, the caller
   * @param loanerId the loaner's row id
   * @param hidden {@code true} to hide it, {@code false} to show it again
   * @return the loaner
   * @throws NotFoundException when no loaner has the id
   * @throws AccessDeniedException when the loaner belongs to another member
   */
  @Transactional
  public @NotNull Ship setHidden(@NotNull UUID userId, @NotNull UUID loanerId, boolean hidden) {
    return change(userId, loanerId, hidden).loaner();
  }

  /**
   * Hides or shows one of the member's loaners for a connected application's change set
   * (REQ-XCH-060), with the rules of {@link #setHidden}, in the caller's transaction.
   *
   * @param userId the loaner's holder, the acting member
   * @param loanerId the loaner's row id
   * @param hidden {@code true} to hide it, {@code false} to show it again
   * @return how many mission units released the loaner; 0 for a show or an unchanged mark
   * @throws NotFoundException when no loaner has the id
   * @throws AccessDeniedException when the loaner belongs to another member
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public int setHiddenForClient(@NotNull UUID userId, @NotNull UUID loanerId, boolean hidden) {
    return change(userId, loanerId, hidden).detachedUnits();
  }

  /**
   * Hides or shows a member's loaner on an admin's behalf and tells the member when the mark
   * changed (REQ-HANGAR-008), with the rules of {@link #setHidden}.
   *
   * @param memberId the loaner's holder
   * @param loanerId the loaner's row id
   * @param hidden {@code true} to hide it, {@code false} to show it again
   * @return the loaner
   * @throws NotFoundException when no loaner has the id
   * @throws AccessDeniedException when the loaner belongs to another member
   */
  @Transactional
  public @NotNull Ship setHiddenByAdmin(
      @NotNull UUID memberId, @NotNull UUID loanerId, boolean hidden) {
    Change change = change(memberId, loanerId, hidden);
    if (change.changed()) {
      adminNotifier.shipChanged(memberId, HangarChangeCode.visibility(hidden), change.loaner());
    }
    return change.loaner();
  }

  /**
   * Hides or shows the loaners of a selection of the member's hangar entries. The ships of the
   * selection and the loaners already in the requested state are skipped; an unknown or foreign
   * entry refuses the whole selection.
   *
   * @param userId the entries' holder, the caller
   * @param shipIds the selected entries
   * @param hidden {@code true} to hide the loaners, {@code false} to show them again
   * @return how many loaners changed and how many entries were skipped
   * @throws NotFoundException when a selected entry does not exist
   * @throws AccessDeniedException when a selected entry belongs to another member
   */
  @Transactional
  public @NotNull LoanerBulkVisibilityResultDto bulkSetHidden(
      @NotNull UUID userId, @NotNull List<UUID> shipIds, boolean hidden) {
    return changeAll(userId, shipIds, hidden).result();
  }

  /**
   * Hides or shows the loaners of a selection of a member's hangar entries on an admin's behalf,
   * with the rules of {@link #bulkSetHidden}. The member hears one notice: about the loaner when
   * one changed, a summary with the count when several did, nothing when none did.
   *
   * @param memberId the entries' holder
   * @param shipIds the selected entries
   * @param hidden {@code true} to hide the loaners, {@code false} to show them again
   * @return how many loaners changed and how many entries were skipped
   * @throws NotFoundException when a selected entry does not exist
   * @throws AccessDeniedException when a selected entry belongs to another member
   */
  @Transactional
  public @NotNull LoanerBulkVisibilityResultDto bulkSetHiddenByAdmin(
      @NotNull UUID memberId, @NotNull List<UUID> shipIds, boolean hidden) {
    BulkChange change = changeAll(memberId, shipIds, hidden);
    HangarChangeCode code = HangarChangeCode.visibility(hidden);
    adminNotifier.shipsChanged(
        memberId,
        change.changedLoaners(),
        code,
        (count, actor) ->
            HangarNotices.loanersVisibilityChanged(memberId, code.name(), count, actor));
    return change.result();
  }

  /**
   * Sets or clears the mark of one loaner under the member's loaner lock and the loaner's row lock.
   *
   * @param userId the loaner's holder
   * @param loanerId the loaner's row id
   * @param hidden the requested state
   * @return the loaner and whether its mark changed
   */
  private @NotNull Change change(@NotNull UUID userId, @NotNull UUID loanerId, boolean hidden) {
    locks.forOwnWrite(userId);
    Ship loaner =
        Entities.require(
            shipRepository.lockAllByIdOrderById(List.of(loanerId)).stream()
                .filter(Ship::isLoaner)
                .findFirst(),
            "Loaner not found");
    ShipOwnership.requireOwner(loaner, userId);
    if (shipRepository.isHiddenLoaner(loanerId) == hidden) {
      return new Change(loaner, false, 0);
    }
    int detached = mark(userId, List.of(loaner), hidden);
    AuditDetails details = AuditDetails.of("hidden", hidden);
    if (hidden) {
      details = details.with("detachedUnits", detached);
    }
    auditRecorder.record(
        HangarAuditEventType.HANGAR_LOANER_VISIBILITY_CHANGED,
        loaner.getShipType().getId(),
        loaner.getShipType().getName(),
        userId,
        details);
    return new Change(loaner, true, detached);
  }

  /**
   * Sets or clears the marks of the selected loaners under the member's loaner lock and the
   * selection's row locks, and records one summary event when anything changed.
   *
   * @param userId the entries' holder
   * @param shipIds the selected entries
   * @param hidden the requested state
   * @return the loaners whose mark changed and the counts
   */
  private @NotNull BulkChange changeAll(
      @NotNull UUID userId, @NotNull List<UUID> shipIds, boolean hidden) {
    locks.forOwnWrite(userId);
    Set<UUID> hiddenLoaners =
        shipIds.isEmpty() ? Set.of() : Set.copyOf(shipRepository.findHiddenLoanerIds(shipIds));
    BulkShipSelection selection =
        BulkShipSelection.lock(
            shipRepository,
            shipLockWait,
            userId,
            shipIds,
            ship -> ship.isLoaner() && hiddenLoaners.contains(ship.getId()) != hidden);
    List<Ship> changing = selection.changing();
    int skipped = selection.skipped();
    if (changing.isEmpty()) {
      return new BulkChange(List.of(), new LoanerBulkVisibilityResultDto(0, skipped));
    }
    int detached = mark(userId, changing, hidden);
    AuditDetails details =
        AuditDetails.of("hidden", hidden).with("changed", changing.size()).with("skipped", skipped);
    if (hidden) {
      details = details.with("detachedUnits", detached);
    }
    auditRecorder.record(
        HangarAuditEventType.HANGAR_LOANERS_BULK_VISIBILITY_CHANGED, null, null, userId, details);
    return new BulkChange(changing, new LoanerBulkVisibilityResultDto(changing.size(), skipped));
  }

  /**
   * Sets or clears the marks of loaners whose mark changes: a hidden loaner leaves its mission
   * units with the gap cause {@link ShipLeaveCause#LOANER_HIDDEN}, and the unit overviews of the
   * loaners' units refresh after the commit.
   *
   * @param userId the loaners' holder
   * @param loaners the loaners, each in the other state than requested, locked
   * @param hidden the requested state
   * @return how many mission units released the loaners; 0 for a show
   */
  private int mark(@NotNull UUID userId, @NotNull List<Ship> loaners, boolean hidden) {
    int detached = 0;
    if (hidden) {
      Instant now = clock.instant();
      for (Ship loaner : loaners) {
        marks.hide(userId, loaner.getShipType().getId(), now);
      }
      detached =
          shipLeavesMissionsObserver.shipsLeave(
              loaners.stream().map(Ship::getId).toList(), ShipLeaveCause.LOANER_HIDDEN);
    } else {
      marks.show(userId, loaners.stream().map(loaner -> loaner.getShipType().getId()).toList());
    }
    unitLiveSync.shipsChanged(loaners.stream().map(Ship::getOwningOrgUnit).toList());
    return detached;
  }

  /**
   * The outcome of hiding or showing one loaner.
   *
   * @param loaner the loaner, locked
   * @param changed whether its mark changed
   * @param detachedUnits how many mission units released the loaner because it was hidden
   */
  private record Change(@NotNull Ship loaner, boolean changed, int detachedUnits) {}

  /**
   * The outcome of hiding or showing a selection.
   *
   * @param changedLoaners the loaners whose mark changed
   * @param result the changed and skipped counts
   */
  private record BulkChange(
      @NotNull List<Ship> changedLoaners, @NotNull LoanerBulkVisibilityResultDto result) {}
}
