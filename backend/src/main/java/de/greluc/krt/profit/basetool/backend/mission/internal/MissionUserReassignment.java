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

package de.greluc.krt.profit.basetool.backend.mission.internal;

import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRows;
import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRowsMover;
import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRowsReassignment;
import de.greluc.krt.profit.basetool.backend.platform.api.PreparedUserReassignmentParticipant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The mission module's part of the account merge: owned missions with their ownership companions,
 * party leads, unit responsibilities, manager seats and participations follow the member. The
 * missions and units are locked before the routes, the flights and the accounts, as in every write
 * to a mission (REQ-SEC-046).
 */
@Component
public class MissionUserReassignment extends OwnedRowsReassignment
    implements PreparedUserReassignmentParticipant {

  static final int POSITION = 90;

  private final MissionRepository missions;
  private final MissionUnitRepository units;

  /**
   * Declares the module's columns.
   *
   * @param mover the engine that runs the statements
   * @param missions locks the missions of both accounts before the merge locks the accounts
   * @param units locks the units of both accounts after the missions
   */
  public MissionUserReassignment(
      @NotNull OwnedRowsMover mover,
      @NotNull MissionRepository missions,
      @NotNull MissionUnitRepository units) {
    super(
        mover,
        POSITION,
        List.of(
            OwnedRows.of("mission", "owner_id"),
            OwnedRows.of("mission_ownership", "owner_id"),
            OwnedRows.of("mission", "party_lead_user_id"),
            OwnedRows.of("mission_unit", "responsible_user_id"),
            OwnedRows.deduped("mission_managers", "user_id", "mission_id"),
            OwnedRows.deduped("mission_participant", "user_id", "mission_id")),
        List.of("member_payout_setting.user_id"));
    this.missions = missions;
    this.units = units;
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void prepareMerge(@NotNull UUID source, @NotNull UUID target) {
    List<UUID> members = List.of(source, target);
    missions.lockAllLedBy(members);
    units.lockAllOfMembers(members);
  }
}
