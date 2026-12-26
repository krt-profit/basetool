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
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.MissionAuditEventType;
import de.greluc.krt.profit.basetool.backend.hangar.api.AccountMerge;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLeaveCause;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLeavesMissionsObserver;
import de.greluc.krt.profit.basetool.backend.identity.api.UserService;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionUnit;
import de.greluc.krt.profit.basetool.backend.mission.api.events.MissionNotices;
import de.greluc.krt.profit.basetool.backend.notification.api.events.ActorRef;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.UnaryOperator;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Releases a ship that leaves its missions from the mission units that carry it, recording one
 * {@code MISSION_UNIT_UPDATED} event per unit so the mission trail shows the change
 * (REQ-AUDIT-001), tells the mission leadership, with the cause, when the ship leaves a mission
 * that is not finished, and refreshes each touched mission's crew board after the commit
 * (REQ-HANGAR-006).
 */
@Component
@RequiredArgsConstructor
public class MissionUnitShipRelease implements ShipLeavesMissionsObserver {

  /** The mission page's section that shows the units and their ships. */
  private static final String CREW_SECTION = "crew";

  private final MissionUnitRepository missionUnitRepository;
  private final AuditRecorder auditRecorder;
  private final ApplicationEventPublisher eventPublisher;
  private final UserService userService;
  private final LiveSyncPublisher liveSync;
  private final MissionChosenLoadouts chosenLoadouts;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void lockUnitsOf(@NotNull Collection<UUID> shipIds) {
    if (!shipIds.isEmpty()) {
      missionUnitRepository.lockIdsCarrying(shipIds);
    }
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public int shipsLeave(@NotNull Collection<UUID> shipIds, @NotNull ShipLeaveCause cause) {
    return release(shipIds, cause, UnaryOperator.identity());
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public int shipsLeave(
      @NotNull Collection<UUID> shipIds,
      @NotNull ShipLeaveCause cause,
      @NotNull AccountMerge merge) {
    return release(shipIds, cause, unitRelease -> unitRelease.withResponsibleMerged(merge));
  }

  /**
   * Releases the ships from the units their cause names, each reported as {@code addressing} makes
   * it. Locks the units of all ships before it writes the first one, since every flush in between
   * locks the units written so far.
   *
   * @param shipIds the ships that leave their missions
   * @param cause why they leave them
   * @param addressing what each unit's release names as its responsible member
   * @return the number of mission units released
   */
  private int release(
      @NotNull Collection<UUID> shipIds,
      @NotNull ShipLeaveCause cause,
      @NotNull UnaryOperator<UnitShipRelease> addressing) {
    if (shipIds.isEmpty()) {
      return 0;
    }
    missionUnitRepository.lockIdsCarrying(shipIds);
    List<MissionUnit> units =
        missionUnitRepository.findByShipIdInOrderById(shipIds).stream()
            .filter(unit ->
                cause.leavesFinishedMissions()
                    || !UnitShipRelease.isFinished(unit.getMission().getStatus()))
            .toList();
    if (units.isEmpty()) {
      return 0;
    }
    ActorRef actor = userService.currentActor();
    for (MissionUnit unit : units) {
      Ship ship = Objects.requireNonNull(unit.getShip());
      UnitShipRelease release = addressing.apply(UnitShipRelease.of(unit, ship));
      unit.setShip(null);
      missionUnitRepository.save(unit);
      report(release, cause, actor);
      chosenLoadouts.shipLeft(unit.getId());
    }
    return units.size();
  }

  /**
   * Releases the units through one projection and one bulk update, so neither a unit nor a ship of
   * the departing member enters the persistence context; the member is never the notice's
   * recipient.
   */
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public int beforeOwnerShipsDelete(@NotNull UUID ownerId) {
    List<UnitShipRelease> releases = missionUnitRepository.findShipReleasesByShipOwnerId(ownerId);
    if (releases.isEmpty()) {
      return 0;
    }
    missionUnitRepository.releaseShipsOfOwner(ownerId, Instant.now());
    ActorRef actor = userService.currentActor();
    for (UnitShipRelease release : releases) {
      report(release.withoutResponsible(ownerId), ShipLeaveCause.DELETED, actor);
    }
    return releases.size();
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public int countAssigned(@NotNull Collection<UUID> shipIds) {
    return shipIds.isEmpty()
        ? 0
        : Math.toIntExact(missionUnitRepository.countDistinctShipsIn(shipIds));
  }

  /**
   * Records the unit's change on the mission trail, announces the gap with its cause unless the
   * mission is finished, and refreshes the mission's crew board after the commit.
   *
   * @param release the unit that lost its ship
   * @param cause why the ship left the unit
   * @param actor who caused it
   */
  private void report(
      @NotNull UnitShipRelease release, @NotNull ShipLeaveCause cause, @NotNull ActorRef actor) {
    liveSync.publishAfterCommit(
        LiveSyncTopic.of(LiveSyncTopicClass.MISSION, release.missionId()), List.of(CREW_SECTION));
    if (!release.missionFinished()) {
      eventPublisher.publishEvent(
          MissionNotices.shipLeftMission(
              release.missionId(),
              release.responsibleUserId(),
              release.shipTypeName(),
              release.missionName(),
              release.unitName(),
              cause,
              actor));
    }
    auditRecorder.record(
        MissionAuditEventType.MISSION_UNIT_UPDATED,
        release.missionId(),
        release.missionName(),
        null,
        AuditDetails.of("unit", release.unitId()).with("shipDetached", release.shipId()));
  }
}
