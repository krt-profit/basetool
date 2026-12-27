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
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLockWait;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.scope.api.OrgUnitStampingService;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Changes the owning org unit of one or several of a member's ships, for the owner and for an admin
 * (REQ-HANGAR-009, REQ-HANGAR-010, REQ-HANGAR-012).
 *
 * <p>A single change is guarded by the ship's unit counter alone (ADR-0258) and checks the
 * relocation lock; a bulk change locks the ships in ascending id order and raises each moved ship's
 * counter. Neither takes a loaner lock, and both bound the wait for a ship (REQ-HANGAR-036); each
 * records one {@code HANGAR} audit event when a unit changed and announces every unit it touched
 * (REQ-HANGAR-013).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class HangarShipOrgUnitService {

  private final ShipRepository shipRepository;
  private final ShipLockWait shipLockWait;
  private final OrgUnitStampingService orgUnitStampingService;
  private final AuditRecorder auditRecorder;
  private final HangarUnitLiveSync unitLiveSync;
  private final HangarAdminNotifier adminNotifier;
  private final HangarRelocationGuard relocationGuard;

  /**
   * Changes the owning org unit of a ship owned by {@code userId} to one of the owner's direct
   * memberships or none (REQ-HANGAR-009). Guarded by the ship's unit counter alone, so it never
   * conflicts with an edit of the other fields (ADR-0258). An unchanged unit writes and records
   * nothing.
   *
   * @param userId calling user's id
   * @param shipId ship primary key
   * @param orgUnitId the new org unit, or {@code null} for none
   * @param owningOrgUnitVersion the unit counter the caller last saw
   * @return the ship as it is after the change
   * @throws NotFoundException when the ship does not exist
   * @throws AccessDeniedException when the calling user is not the owner
   * @throws BadRequestException when the target is not a direct membership of the owner
   * @throws ObjectOptimisticLockingFailureException when the unit counter is stale
   */
  @Transactional
  public Ship changeShipOrgUnit(
      @NotNull UUID userId,
      @NotNull UUID shipId,
      @Nullable UUID orgUnitId,
      long owningOrgUnitVersion) {
    return moveShip(userId, shipId, orgUnitId, owningOrgUnitVersion).ship();
  }

  /**
   * Changes the owning org unit of a member's ship on an admin's behalf to one of the member's
   * direct memberships or none, and tells the member when it moved (REQ-HANGAR-012). Same rules as
   * {@link #changeShipOrgUnit}.
   *
   * @param memberId the ship's owner
   * @param shipId ship primary key
   * @param orgUnitId the new org unit, or {@code null} for none
   * @param owningOrgUnitVersion the unit counter the admin last saw
   * @return the ship as it is after the change
   * @throws NotFoundException when the ship does not exist
   * @throws AccessDeniedException when the ship belongs to another member
   * @throws BadRequestException when the target is not a direct membership of the member
   * @throws ObjectOptimisticLockingFailureException when the unit counter is stale
   */
  @Transactional
  public Ship changeShipOrgUnitByAdmin(
      @NotNull UUID memberId,
      @NotNull UUID shipId,
      @Nullable UUID orgUnitId,
      long owningOrgUnitVersion) {
    ShipMove move = moveShip(memberId, shipId, orgUnitId, owningOrgUnitVersion);
    if (move.moved()) {
      adminNotifier.shipChanged(memberId, HangarChangeCode.ORG_UNIT_CHANGED, move.ship());
    }
    return move.ship();
  }

  /**
   * Moves one ship of {@code userId} to the target unit behind its unit counter and audits it.
   *
   * @param userId the ship's owner
   * @param shipId ship primary key
   * @param orgUnitId the new org unit, or {@code null} for none
   * @param owningOrgUnitVersion the unit counter the caller last saw
   * @return the ship after the change and whether it moved
   */
  private @NotNull ShipMove moveShip(
      @NotNull UUID userId,
      @NotNull UUID shipId,
      @Nullable UUID orgUnitId,
      long owningOrgUnitVersion) {
    Ship ship = Entities.require(shipRepository.findById(shipId), "Ship not found");
    ShipOwnership.requireOwner(ship, userId);
    relocationGuard.requireWritable(List.of(shipId));
    OrgUnit current = ship.getOwningOrgUnit();
    if (Objects.equals(current == null ? null : current.getId(), orgUnitId)) {
      return new ShipMove(ship, false);
    }
    OrgUnit target =
        orgUnitStampingService.resolveOwnerMembershipTarget(ship.getOwner(), orgUnitId);
    String from = orgUnitRef(current);
    String shipTypeName = ship.getShipType().getName();
    shipLockWait.bounded(() -> shipRepository.lockIds(List.of(shipId)));
    if (shipRepository.changeOwningOrgUnitIfVersionMatches(shipId, target, owningOrgUnitVersion)
        == 0) {
      throw new ObjectOptimisticLockingFailureException(Ship.class, shipId);
    }
    auditRecorder.record(
        HangarAuditEventType.HANGAR_SHIP_ORG_UNIT_CHANGED,
        shipId,
        shipTypeName,
        userId,
        LoanerAuditMarks.ofShip(
            ship, AuditDetails.of("from", from).with("to", orgUnitRef(target))));
    unitLiveSync.shipsChanged(Arrays.asList(current, target));
    return new ShipMove(Entities.require(shipRepository.findById(shipId), "Ship not found"), true);
  }

  /**
   * Changes the owning org unit of a selection of ships owned by {@code userId} to one of the
   * owner's direct memberships or none (REQ-HANGAR-010). The ships are locked in ascending id order
   * and checked before the first write, so a foreign or unknown ship refuses the whole selection;
   * ships already in the target are skipped. Each moved ship's unit counter goes up, and one
   * summary event is recorded when anything moved.
   *
   * @param userId calling user's id
   * @param shipIds the selected ships
   * @param orgUnitId the new org unit, or {@code null} for none
   * @return how many ships moved and how many were skipped
   * @throws NotFoundException when a selected ship does not exist
   * @throws AccessDeniedException when a selected ship belongs to another member
   * @throws BadRequestException when the target is not a direct membership of the owner
   */
  @Transactional
  public @NotNull ShipBulkOrgUnitResultDto bulkChangeShipOrgUnit(
      @NotNull UUID userId, @NotNull List<UUID> shipIds, @Nullable UUID orgUnitId) {
    return moveShips(userId, shipIds, orgUnitId).result();
  }

  /**
   * Changes the owning org unit of a selection of a member's ships on an admin's behalf to one of
   * the member's direct memberships or none, with the rules of {@link #bulkChangeShipOrgUnit}
   * (REQ-HANGAR-012). The member hears one notice: about the ship when one moved, a summary with
   * the count when several did, nothing when none did.
   *
   * @param memberId the ships' owner
   * @param shipIds the selected ships
   * @param orgUnitId the new org unit, or {@code null} for none
   * @return how many ships moved and how many were skipped
   * @throws NotFoundException when a selected ship does not exist
   * @throws AccessDeniedException when a selected ship belongs to another member
   * @throws BadRequestException when the target is not a direct membership of the member
   */
  @Transactional
  public @NotNull ShipBulkOrgUnitResultDto bulkChangeShipOrgUnitByAdmin(
      @NotNull UUID memberId, @NotNull List<UUID> shipIds, @Nullable UUID orgUnitId) {
    BulkMove move = moveShips(memberId, shipIds, orgUnitId);
    adminNotifier.shipsChanged(
        memberId,
        move.movedShips(),
        HangarChangeCode.ORG_UNIT_CHANGED,
        (count, actor) -> HangarNotices.shipsOrgUnitChanged(memberId, count, actor));
    return move.result();
  }

  /**
   * Moves the selected ships of {@code userId} to the target unit under sorted row locks and
   * records one summary event when anything moved.
   *
   * @param userId the ships' owner
   * @param shipIds the selected ships
   * @param orgUnitId the new org unit, or {@code null} for none
   * @return the ships that moved and the counts
   */
  private @NotNull BulkMove moveShips(
      @NotNull UUID userId, @NotNull List<UUID> shipIds, @Nullable UUID orgUnitId) {
    BulkShipSelection selection =
        BulkShipSelection.lock(
            shipRepository,
            shipLockWait,
            userId,
            shipIds,
            ship -> !Objects.equals(orgUnitIdOf(ship.getOwningOrgUnit()), orgUnitId));
    List<Ship> moving = selection.changing();
    int skipped = selection.skipped();
    if (moving.isEmpty()) {
      return new BulkMove(List.of(), new ShipBulkOrgUnitResultDto(0, skipped));
    }
    OrgUnit target =
        orgUnitStampingService.resolveOwnerMembershipTarget(
            moving.getFirst().getOwner(), orgUnitId);
    List<OrgUnit> touched = new ArrayList<>();
    touched.add(target);
    moving.forEach(ship -> touched.add(ship.getOwningOrgUnit()));
    String from =
        moving.stream()
            .map(ship -> orgUnitRef(ship.getOwningOrgUnit()))
            .distinct()
            .sorted()
            .collect(Collectors.joining(","));
    for (Ship ship : moving) {
      ship.setOwningOrgUnit(target);
      ship.setOwningOrgUnitVersion(ship.getOwningOrgUnitVersion() + 1);
    }
    shipRepository.flush();
    auditRecorder.record(
        HangarAuditEventType.HANGAR_SHIPS_BULK_ORG_UNIT_CHANGED,
        null,
        null,
        userId,
        LoanerAuditMarks.ofShips(
            moving,
            AuditDetails.of("changed", moving.size())
                .with("skipped", skipped)
                .with("from", from)
                .with("to", orgUnitRef(target))));
    unitLiveSync.shipsChanged(touched);
    return new BulkMove(moving, new ShipBulkOrgUnitResultDto(moving.size(), skipped));
  }

  /**
   * The outcome of a single unit change.
   *
   * @param ship the ship as it is after the change
   * @param moved whether its unit changed
   */
  private record ShipMove(@NotNull Ship ship, boolean moved) {}

  /**
   * The outcome of a bulk unit change.
   *
   * @param movedShips the ships whose unit changed
   * @param result the changed and skipped counts
   */
  private record BulkMove(
      @NotNull List<Ship> movedShips, @NotNull ShipBulkOrgUnitResultDto result) {}

  /**
   * Reads an org unit's id without initialising a lazy reference.
   *
   * @param orgUnit the org unit, or {@code null}
   * @return its id, or {@code null} for none
   */
  private static @Nullable UUID orgUnitIdOf(@Nullable OrgUnit orgUnit) {
    return orgUnit == null ? null : orgUnit.getId();
  }

  /**
   * Renders an org unit for an audit detail as {@code kind:id}, or {@code none}.
   *
   * @param orgUnit the org unit, or {@code null}
   * @return the reference, free of names
   */
  private static @NotNull String orgUnitRef(@Nullable OrgUnit orgUnit) {
    return orgUnit == null ? "none" : orgUnit.getKind().name() + ":" + orgUnit.getId();
  }
}
