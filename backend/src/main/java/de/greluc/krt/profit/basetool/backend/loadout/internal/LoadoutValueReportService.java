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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutReportProblemCode;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutReportRefusedException;
import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Takes a member's report that a value of the calculator is wrong (REQ-LCALC-009). */
@Service
@RequiredArgsConstructor
@Transactional
public class LoadoutValueReportService {

  private final LoadoutRepository loadouts;
  private final LoadoutShips ships;
  private final ShipLoadoutReader reader;
  private final LoadoutCalculator calculator;
  private final LoadoutValueReportRepository reports;
  private final LoadoutReportBudget budget;
  private final LoadoutDisputes disputes;
  private final LoadoutLiveSync liveSync;
  private final Clock clock;

  /**
   * Computes the value itself and stores the report.
   *
   * @param reporterId the reporter's {@code app_user.id}
   * @param loadoutId the reporter's loadout
   * @param request the value, the number the game showed and the slots
   * @throws NotFoundException when the member has no such loadout
   * @throws LoadoutRefusedException when the slots are refused
   * @throws LoadoutReportRefusedException when the text is not allowed or the calculator states no
   *     such value
   */
  public void report(
      @NotNull UUID reporterId,
      @NotNull UUID loadoutId,
      @NotNull LoadoutValueReportRequest request) {
    Loadout loadout =
        Entities.require(
            loadouts.findHeldBy(loadoutId, reporterId), LoadoutService.LOADOUT_NOT_FOUND);
    LoadoutLimitChecks.requireReportText(request.text());
    Ship ship = ships.held(reporterId, loadout.getShipId());
    ShipType type = ship.getShipType();
    LoadoutEquipment equipment =
        LoadoutRequests.assembled(request.entries(), request.assignments(), null);
    ResolvedLoadout resolved = reader.read(type, equipment).resolved();
    String build = calculator.build();
    Double calculated =
        ships.carriesLoadouts(ship)
            ? request
                .value()
                .of(calculator.values(type, equipment, resolved, calculator.parts(resolved)))
            : null;
    if (build == null || calculated == null) {
      throw new LoadoutReportRefusedException(LoadoutReportProblemCode.LOADOUT_VALUE_NOT_STATED);
    }
    budget.spend(reporterId);
    reports.lockShipType(type.getId().hashCode());
    reports.saveAndFlush(
        LoadoutValueReport.builder()
            .id(UUID.randomUUID())
            .shipTypeId(type.getId())
            .shipTypeName(type.getName())
            .value(request.value())
            .buildVersion(build)
            .formulaVersion(LoadoutCalculator.FORMULA_VERSION)
            .calculated(calculated)
            .shown(request.shown())
            .setup(ReportedSetup.of(equipment, resolved))
            .text(request.text())
            .reporterId(reporterId)
            .reportedAt(clock.instant())
            .build());
    disputes.weigh(
        new ReportedValue(type.getId(), request.value(), build, LoadoutCalculator.FORMULA_VERSION),
        type.getName());
    liveSync.reportsChanged();
  }
}
