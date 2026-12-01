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
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipCommands;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRequestDto;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipUpdate;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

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

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void lockLoaners(@NotNull UUID member) {
    memberLoaners.lock(member);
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
}
