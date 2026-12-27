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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantOutcome;
import de.greluc.krt.profit.basetool.backend.hangar.api.LoanerSettlement;
import de.greluc.krt.profit.basetool.backend.hangar.api.RestoredLoadouts;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipCommands;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLeavesMissionsObserver;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLoadoutObserver;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRequestDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipUpdate;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import java.util.Collection;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

/**
 * The hangar's published ship writes, delegating to {@link HangarService} and {@link
 * HangarShipOrgUnitService} in the caller's transaction. A caller's batch of writes takes the
 * member's loaner locks once before it and settles the loaners once after it (REQ-HANGAR-036).
 */
@Service
@RequiredArgsConstructor
public class HangarShipCommands implements ShipCommands {

  private final HangarService hangarService;
  private final HangarShipOrgUnitService shipOrgUnitService;
  private final MemberLoaners memberLoaners;
  private final ShipRepository shipRepository;
  private final ShipLoadoutObserver shipLoadoutObserver;
  private final ShipLeavesMissionsObserver shipLeavesMissionsObserver;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void lockLoaners(@NotNull UUID member) {
    memberLoaners.lock(member);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void lockLoanersForRun(@NotNull UUID member) {
    memberLoaners.lockForRun(member);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void lockMissionUnits(@NotNull Collection<UUID> shipIds) {
    shipLeavesMissionsObserver.lockUnitsOf(shipIds);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull LoanerSettlement settleLoaners(@NotNull UUID member) {
    LoanerGrantOutcome outcome = memberLoaners.settle(member, LoanerTrigger.EXCHANGE).outcome();
    return new LoanerSettlement(
        outcome.loanersAdded(), outcome.loanersRemoved(), outcome.detachedUnits());
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void settleLoanersAfterUndo(@NotNull UUID member, boolean bulk) {
    memberLoaners.settle(
        member, bulk ? LoanerTrigger.EXCHANGE_BULK_UNDO : LoanerTrigger.EXCHANGE_UNDO);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull Ship addShipForClient(@NotNull UUID member, @NotNull ShipRequestDto ship) {
    return hangarService.addShipForClient(member, ship);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull Ship addShipForClientInOrgUnit(
      @NotNull UUID member, @NotNull ShipRequestDto ship, @Nullable UUID orgUnitId) {
    return hangarService.addShipForClientInOrgUnit(member, ship, orgUnitId);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull Ship changeShipOrgUnit(
      @NotNull UUID member, @NotNull UUID shipId, @Nullable UUID orgUnitId, long orgUnitVersion) {
    return shipOrgUnitService.changeShipOrgUnit(member, shipId, orgUnitId, orgUnitVersion);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull ShipUpdate updateShip(
      @NotNull UUID member, @NotNull UUID shipId, @NotNull ShipRequestDto ship) {
    return hangarService.updateShipForBatch(member, shipId, ship);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public int deleteShip(@NotNull UUID member, @NotNull UUID shipId) {
    return hangarService.deleteShipForBatch(member, shipId);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @Nullable JsonNode captureLoadouts(@NotNull UUID member, @NotNull UUID shipId) {
    requireHeld(member, shipId);
    return shipLoadoutObserver.capture(shipId);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public @NotNull RestoredLoadouts restoreLoadouts(
      @NotNull UUID member, @NotNull UUID shipId, @NotNull JsonNode captured) {
    requireHeld(member, shipId);
    return shipLoadoutObserver.shipRestored(shipId, captured);
  }

  private void requireHeld(@NotNull UUID member, @NotNull UUID shipId) {
    if (!shipRepository.existsByIdAndOwnerId(shipId, member)) {
      throw new NotFoundException("Ship not found");
    }
  }
}
