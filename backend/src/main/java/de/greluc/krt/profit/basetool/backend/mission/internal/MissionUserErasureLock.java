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
import de.greluc.krt.profit.basetool.backend.platform.api.PreparedUserErasureParticipant;
import de.greluc.krt.profit.basetool.backend.platform.api.UserErasureLock;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Locks the missions a departing member owns or leads, then the units that name them or carry their
 * ships, before the deletion locks routes, flights and the account, as in every write to a mission
 * (REQ-SEC-046). {@link MissionOwnerReassignment} hands the missions over in a later phase.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class MissionUserErasureLock extends UserErasureLock
    implements PreparedUserErasureParticipant {

  static final int POSITION = 5;

  private final MissionRepository missions;
  private final MissionUnitRepository units;

  /**
   * Places the locks in the deletion's order.
   *
   * @param missions the repository locking the missions
   * @param units the repository locking the units
   */
  MissionUserErasureLock(
      @NotNull MissionRepository missions, @NotNull MissionUnitRepository units) {
    super(POSITION);
    this.missions = missions;
    this.units = units;
  }

  @Override
  public void prepareErasure(@NotNull UUID userId) {
    List<UUID> members = List.of(userId);
    missions.lockAllLedBy(members);
    units.lockAllOfMembers(members);
  }
}
