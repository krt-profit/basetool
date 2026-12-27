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

package de.greluc.krt.profit.basetool.backend.hangar.api;

import java.util.Collection;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * The hangar's ship writes for other modules (plan §5.3): each joins the caller's transaction and
 * records its {@code HANGAR} audit event (REQ-HANGAR-004). A caller writes a member's ships in a
 * batch: {@link #lockLoaners(UUID)} before it touches a ship, the writes, then {@link
 * #settleLoaners(UUID)} once (REQ-HANGAR-036).
 */
public interface ShipCommands {

  /**
   * Takes the loaner locks of the member before a batch of writes its sender waits for, before any
   * ship row is read or locked: the shared loaner-grants lock and the member's loaner lock, waiting
   * a bounded time for both together.
   *
   * @param member the member whose ships the batch writes
   * @throws ShipsBusyException when a catalogue trigger, a patch change or another write of the
   *     member held one of them past the bound; the caller's transaction can only roll back
   */
  void lockLoaners(@NotNull UUID member);

  /**
   * Takes the locks of {@link #lockLoaners(UUID)} for a run in the background: the bound covers the
   * loaner-grants lock alone, and a running write of the member is waited for up to the
   * transaction's own lock timeout.
   *
   * @param member the member whose ships the run writes
   * @throws ShipsBusyException when a catalogue trigger held the loaner-grants lock past the bound;
   *     the caller's transaction can only roll back
   */
  void lockLoanersForRun(@NotNull UUID member);

  /**
   * Locks the mission units that carry some ships, in ascending id order, before a batch of writes
   * releases them one after the other; the caller holds the ships' row locks.
   *
   * @param shipIds the ships the batch deletes, retypes or hides
   */
  void lockMissionUnits(@NotNull Collection<UUID> shipIds);

  /**
   * Brings the member's loaners in line with their ships after a batch of writes; the caller took
   * {@link #lockLoaners(UUID)} in the same transaction.
   *
   * @param member the member whose ships the batch wrote
   * @return the loaners added and removed and the mission units the removed ones left
   */
  @NotNull
  LoanerSettlement settleLoaners(@NotNull UUID member);

  /**
   * Brings the member's loaners in line as {@link #settleLoaners(UUID)} does, after an undo of a
   * client's ship writes. After a bulk undo a notice tells the member of the loadouts an ended
   * loaner takes along; the answer to the member's own undo names them (REQ-LOADOUT-055).
   *
   * @param member the member whose ships the undo set back
   * @param bulk whether it was an administrator's bulk undo
   */
  void settleLoanersAfterUndo(@NotNull UUID member, boolean bulk);

  /**
   * Adds a ship a connected application creates for the member without naming a unit (REQ-XCH-017),
   * stamped with the member's only org unit or none; audited as {@code HANGAR_SHIP_CREATED}.
   *
   * @param member the owning member
   * @param ship the ship payload; its org unit is ignored
   * @return the persisted ship
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the member does not
   *     exist
   * @throws de.greluc.krt.profit.basetool.backend.kernel.BadRequestException when the ship type or
   *     location id is missing or invalid
   */
  @NotNull
  Ship addShipForClient(@NotNull UUID member, @NotNull ShipRequestDto ship);

  /**
   * Adds a ship a connected application creates for the member in the org unit it names
   * (REQ-XCH-017); audited as {@code HANGAR_SHIP_CREATED}.
   *
   * @param member the owning member
   * @param ship the ship payload; its org unit is ignored
   * @param orgUnitId one of the member's direct memberships, or {@code null} for none
   * @return the persisted ship
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the member does not
   *     exist
   * @throws de.greluc.krt.profit.basetool.backend.kernel.BadRequestException when the unit is not a
   *     direct membership of the member, or the ship type or location id is missing or invalid
   */
  @NotNull
  Ship addShipForClientInOrgUnit(
      @NotNull UUID member, @NotNull ShipRequestDto ship, @Nullable UUID orgUnitId);

  /**
   * Moves one of the member's ships to another of the member's direct memberships or to none,
   * behind the ship's unit counter and without touching its version (REQ-HANGAR-009, ADR-0258);
   * audited as {@code HANGAR_SHIP_ORG_UNIT_CHANGED} when the unit changed.
   *
   * @param member the owning member
   * @param shipId the ship
   * @param orgUnitId the new org unit, or {@code null} for none
   * @param orgUnitVersion the unit counter the caller last saw
   * @return the ship as it is after the change
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the ship does not
   *     exist
   * @throws org.springframework.security.access.AccessDeniedException when the member does not own
   *     the ship
   * @throws de.greluc.krt.profit.basetool.backend.kernel.BadRequestException when the unit is not a
   *     direct membership of the member
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the counter is
   *     stale
   */
  @NotNull
  Ship changeShipOrgUnit(
      @NotNull UUID member, @NotNull UUID shipId, @Nullable UUID orgUnitId, long orgUnitVersion);

  /**
   * Updates one of the member's ships, checking the version when the payload carries one; audited
   * as {@code HANGAR_SHIP_UPDATED} when a field changed. A retype to a concept type releases the
   * ship from the units of unfinished missions (REQ-HANGAR-006).
   *
   * @param member the owning member
   * @param shipId the ship
   * @param ship the update payload
   * @return the persisted ship and how many mission units released it
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the ship does not
   *     exist
   * @throws org.springframework.security.access.AccessDeniedException when the member does not own
   *     the ship
   */
  @NotNull
  ShipUpdate updateShip(@NotNull UUID member, @NotNull UUID shipId, @NotNull ShipRequestDto ship);

  /**
   * Deletes one of the member's ships after detaching it from its mission units; audited as {@code
   * HANGAR_SHIP_DELETED}.
   *
   * @param member the owning member
   * @param shipId the ship
   * @return how many mission units the ship was detached from
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the ship does not
   *     exist
   * @throws org.springframework.security.access.AccessDeniedException when the member does not own
   *     the ship
   */
  int deleteShip(@NotNull UUID member, @NotNull UUID shipId);

  /**
   * Captures the loadouts of one of the member's ships before {@link #deleteShip(UUID, UUID)}, for
   * the undo of the deletion (REQ-LOADOUT-019).
   *
   * @param member the owning member
   * @param shipId the ship
   * @return the loadouts in a form only {@link #restoreLoadouts(UUID, UUID, JsonNode)} reads, or
   *     {@code null} for a ship without any
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the member has no
   *     such ship
   */
  @Nullable
  JsonNode captureLoadouts(@NotNull UUID member, @NotNull UUID shipId);

  /**
   * Gives a ship the undo of a deletion added the loadouts of the deleted one (REQ-LOADOUT-019).
   *
   * @param member the owning member
   * @param shipId the new ship
   * @param captured what {@link #captureLoadouts(UUID, UUID)} returned for the deleted ship
   * @return what came back and what the catalogue no longer holds
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the member has no
   *     such ship
   */
  @NotNull
  RestoredLoadouts restoreLoadouts(
      @NotNull UUID member, @NotNull UUID shipId, @NotNull JsonNode captured);
}
