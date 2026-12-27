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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.MissionAuditEventType;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutChoiceGuard;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionFinishedException;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionUnit;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lets a member choose the loadout of an own ship for a mission (REQ-MISSION-040). A mission the
 * member cannot see, a unit without the member's ship and a member who left the roster read as a
 * missing unit, for a manager and an admin as well.
 *
 * <p>The choice has a counter of its own and never writes the unit, so it conflicts with no edit of
 * the unit or its crew. It locks the ship, the unit and the choice in this order, so no choice is
 * stored for a ship that leaves the unit at the same moment.
 */
@Service
@RequiredArgsConstructor
public class MissionLoadoutChoiceService {

  private static final String UNIT_NOT_FOUND = "Mission unit not found";
  private static final List<String> LOADOUTS = List.of("loadouts");

  private final MissionRepository missions;
  private final MissionUnitRepository units;
  private final MissionLoadoutChoiceRepository choices;
  private final MissionEditor missionEditor;
  private final MissionAccessPolicy access;
  private final MissionCircleRooms rooms;
  private final LoadoutChoiceGuard guard;
  private final LiveSyncPublisher liveSync;

  /**
   * Reads what the member chose for a unit.
   *
   * @param userId the member's {@code app_user.id}
   * @param missionId the mission
   * @param unitId the unit
   * @return the choice, or none, and its counter
   * @throws NotFoundException when the member cannot see the mission or is not on its roster, or
   *     the mission has no unit with a ship of the member
   */
  @Transactional(readOnly = true)
  public @NotNull MissionUnitLoadoutDto view(
      @NotNull UUID userId, @NotNull UUID missionId, @NotNull UUID unitId) {
    UUID shipId = ownShipOf(seen(missionId), unitId, userId);
    return dto(choices.findById(unitId).orElseGet(() -> new MissionLoadoutChoice(unitId)), shipId);
  }

  /**
   * Chooses a loadout for a unit, or takes the choice back. A write that keeps the choice changes
   * and records nothing.
   *
   * @param userId the member's {@code app_user.id}
   * @param missionId the mission
   * @param unitId the unit
   * @param request the loadout, or none, and the counter the caller last saw
   * @return the choice after the write
   * @throws NotFoundException when the member cannot see the mission or is not on its roster, the
   *     mission has no unit with a ship of the member, or the ship has no such loadout
   * @throws MissionFinishedException when the mission is completed or cancelled
   * @throws de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutRefusedException when the
   *     ship's type carries no loadouts
   * @throws org.springframework.orm.ObjectOptimisticLockingFailureException when the counter is
   *     stale
   */
  @Transactional
  public @NotNull MissionUnitLoadoutDto choose(
      @NotNull UUID userId,
      @NotNull UUID missionId,
      @NotNull UUID unitId,
      @NotNull MissionUnitLoadoutRequest request) {
    ownShipOf(seen(missionId), unitId, userId);
    Mission mission =
        missionEditor.edit(
            missionId, MissionGate.SEE, loaded -> store(loaded, unitId, userId, request));
    UUID shipId = ownShipOf(mission, unitId, userId);
    return dto(choices.findById(unitId).orElseGet(() -> new MissionLoadoutChoice(unitId)), shipId);
  }

  private @NotNull MissionEdit store(
      @NotNull Mission mission,
      @NotNull UUID unitId,
      @NotNull UUID userId,
      @NotNull MissionUnitLoadoutRequest request) {
    UUID shipId = ownShipOf(mission, unitId, userId);
    if (UnitShipRelease.isFinished(mission.getStatus())) {
      throw new MissionFinishedException();
    }
    UUID wanted = request.loadoutId();
    guard.lockForChoice(userId, shipId, wanted);
    Entities.require(units.lockShipOf(unitId).filter(shipId::equals), UNIT_NOT_FOUND);
    MissionLoadoutChoice choice =
        choices.lockOf(unitId).orElseGet(() -> new MissionLoadoutChoice(unitId));
    OptimisticLock.checkRequired(
        choice.getChoiceVersion(), request.choiceVersion(), MissionLoadoutChoice.class, unitId);
    if (Objects.equals(wanted, choice.chosenFor(shipId))) {
      return MissionEdit.unchanged();
    }
    if (wanted == null) {
      choice.clear();
    } else {
      choice.choose(shipId, wanted);
    }
    choices.saveAndFlush(choice);
    rooms.changed(mission.getId());
    liveSync.publishAfterCommit(
        LiveSyncTopic.of(LiveSyncTopicClass.LOADOUTS_OWN, userId), LOADOUTS);
    return MissionEdit.audited(
        MissionAuditEventType.MISSION_UNIT_LOADOUT_CHOSEN,
        userId,
        AuditDetails.of("unit", unitId)
            .with("state", wanted == null ? ChoiceState.CLEARED : ChoiceState.SET));
  }

  /**
   * Reads a mission the caller can see; any other one answers like an unknown unit.
   *
   * @param missionId the mission
   * @return the mission
   * @throws NotFoundException when the mission is unknown or not the caller's to see
   */
  private @NotNull Mission seen(@NotNull UUID missionId) {
    return Entities.require(
        missions.findById(missionId).filter(access::canSeeMission), UNIT_NOT_FOUND);
  }

  /**
   * Finds the member's ship on a unit.
   *
   * @param mission the mission
   * @param unitId the unit
   * @param userId the member
   * @return the ship
   * @throws NotFoundException when the unit is missing, carries no ship of the member, or the
   *     member is not on the roster
   */
  private static @NotNull UUID ownShipOf(
      @NotNull Mission mission, @NotNull UUID unitId, @NotNull UUID userId) {
    boolean onRoster =
        mission.getParticipants().stream()
            .anyMatch(row -> row.getUser() != null && userId.equals(row.getUser().getId()));
    return Entities.require(
        mission.getAssignedUnits().stream()
            .filter(unit -> onRoster && unitId.equals(unit.getId()))
            .map(MissionUnit::getShip)
            .filter(ship -> isHeldBy(ship, userId))
            .map(Ship::getId)
            .findFirst(),
        UNIT_NOT_FOUND);
  }

  private static boolean isHeldBy(@Nullable Ship ship, @NotNull UUID userId) {
    return ship != null && userId.equals(ship.getOwner().getId());
  }

  private static @NotNull MissionUnitLoadoutDto dto(
      @NotNull MissionLoadoutChoice choice, @NotNull UUID shipId) {
    return new MissionUnitLoadoutDto(
        choice.getId(), shipId, choice.chosenFor(shipId), choice.getChoiceVersion());
  }

  /** What a write did to the choice, as its audit row names it. */
  private enum ChoiceState {
    /** A loadout was chosen, in place of another one or of none. */
    SET,
    /** The active loadout counts again. */
    CLEARED
  }
}
