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

import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOwnershipRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserDtoRedaction;
import de.greluc.krt.profit.basetool.backend.identity.api.UserReferenceDto;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.mission.api.LoadoutReach;
import de.greluc.krt.profit.basetool.backend.mission.api.LoadoutSight;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionCrew;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipantRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRouteBoard;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionUnit;
import de.greluc.krt.profit.basetool.backend.mission.api.RouteMission;
import de.greluc.krt.profit.basetool.backend.mission.api.RouteUnit;
import de.greluc.krt.profit.basetool.backend.mission.internal.MissionSectionVersions.MissionSection;
import de.greluc.krt.profit.basetool.backend.orgunit.api.UserMapper;
import de.greluc.krt.profit.basetool.backend.platform.api.AuthHelperService;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Answers {@link MissionRouteBoard} from the mission's own rules and rows. */
@Service
@RequiredArgsConstructor
class MissionRouteBoardService implements MissionRouteBoard {

  private final MissionRepository missions;
  private final MissionUnitRepository units;
  private final MissionParticipantRepository participants;
  private final ShipOwnershipRepository ships;
  private final MissionAccessPolicy access;
  private final AuthHelperService callers;
  private final UserMapper users;
  private final MissionNotificationPublisher publisher;

  @NotNull
  @Override
  @Transactional(readOnly = true)
  public RouteMission readable(@NotNull UUID missionId) {
    Mission mission = load(missionId);
    if (!access.canSeeMission(mission)) {
      throw new AccessDeniedException("Caller may not see mission " + missionId);
    }
    return described(mission);
  }

  @NotNull
  @Override
  @Transactional(readOnly = true)
  public RouteMission manageable(@NotNull UUID missionId) {
    return described(managed(load(missionId)));
  }

  @NotNull
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public RouteMission holdManageable(@NotNull UUID missionId) {
    return described(managed(hold(missionId)));
  }

  @NotNull
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public RouteMission changeOrder(@NotNull UUID missionId, long expectedVersion) {
    Mission mission = managed(hold(missionId));
    MissionSectionVersions.enforceSectionVersion(
        missions, mission, MissionSection.ROUTES, expectedVersion, missionId);
    return described(mission);
  }

  @NotNull
  @Override
  @Transactional(readOnly = true)
  public List<RouteUnit> units(@NotNull UUID missionId) {
    Set<UUID> roster = participants.findRegisteredUserIdsByMission(missionId);
    UUID caller = callers.currentUserId().orElse(null);
    return units.findBoardByMissionId(missionId).stream()
        .sorted(
            Comparator.comparing(MissionUnit::getName, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(MissionUnit::getId))
        .map(unit -> unitFor(unit, roster, caller))
        .toList();
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void planChanged(
      @NotNull UUID missionId,
      @NotNull UUID routeId,
      int position,
      @NotNull Collection<UUID> unitIds) {
    Set<UUID> roster = participants.findRegisteredUserIdsByMission(missionId);
    Set<UUID> recipients =
        units.findBoardByMissionId(missionId).stream()
            .filter(unit -> unitIds.contains(unit.getId()))
            .flatMap(MissionRouteBoardService::membersOf)
            .filter(roster::contains)
            .collect(Collectors.toUnmodifiableSet());
    if (!recipients.isEmpty()) {
      publisher.routePlanChanged(load(missionId), routeId, position, recipients);
    }
  }

  @NotNull
  private Mission load(@NotNull UUID missionId) {
    return Entities.require(missions.findById(missionId), "Mission not found");
  }

  /** Reads the mission after every writer before it, so that its status is the current one. */
  @NotNull
  private Mission hold(@NotNull UUID missionId) {
    return Entities.require(missions.lockById(missionId), "Mission not found");
  }

  @NotNull
  private Mission managed(@NotNull Mission mission) {
    if (!access.canManageLoadedMission(mission, callers.rawAuthentication())) {
      throw new AccessDeniedException("Caller may not manage mission " + mission.getId());
    }
    return mission;
  }

  @NotNull
  private RouteMission described(@NotNull Mission mission) {
    boolean manages = access.canManageLoadedMission(mission, callers.rawAuthentication());
    boolean finished = UnitShipRelease.isFinished(mission.getStatus());
    return new RouteMission(
        mission.getId(),
        mission.getName(),
        mission.getOperationId(),
        MissionSection.ROUTES.current(mission),
        finished,
        manages,
        sightOf(mission, finished, manages));
  }

  @NotNull
  private LoadoutSight sightOf(@NotNull Mission mission, boolean finished, boolean manages) {
    if (callers.isAdmin()) {
      return new LoadoutSight(LoadoutReach.EVERY, Set.of());
    }
    return new LoadoutSight(
        !finished && (manages || isRegistered(mission)) ? LoadoutReach.MISSION : LoadoutReach.OWN,
        callers.currentUserId().map(ships::findIdsByOwnerId).orElse(Set.of()));
  }

  private boolean isRegistered(@NotNull Mission mission) {
    return callers
        .currentUserId()
        .filter(
            caller -> participants.findByMissionIdAndUserId(mission.getId(), caller).isPresent())
        .isPresent();
  }

  @NotNull
  private RouteUnit unitFor(
      @NotNull MissionUnit unit, @NotNull Set<UUID> roster, @Nullable UUID caller) {
    Ship ship = unit.getShip();
    UUID ownerId = ship == null ? null : ship.getOwner().getId();
    return new RouteUnit(
        unit.getId(),
        unit.getName(),
        typeIdOf(unit),
        ship == null ? null : ship.getId(),
        ship == null ? null : peer(ship.getOwner()),
        ownerId != null && roster.contains(ownerId),
        caller != null && membersOf(unit).anyMatch(caller::equals));
  }

  @Nullable
  private static UUID typeIdOf(@NotNull MissionUnit unit) {
    if (unit.getShip() != null) {
      return unit.getShip().getShipType().getId();
    }
    return unit.getShipType() == null ? null : unit.getShipType().getId();
  }

  @Nullable
  private UserReferenceDto peer(@NotNull User owner) {
    return UserDtoRedaction.toPeerReference(users.toReferenceDto(owner));
  }

  /** Names the owner of the unit's hangar ship and the members of its crew, guests left out. */
  @NotNull
  private static Stream<UUID> membersOf(@NotNull MissionUnit unit) {
    Stream<User> owner = Stream.ofNullable(unit.getShip()).map(Ship::getOwner);
    Stream<User> crew =
        unit.getCrew().stream()
            .map(MissionCrew::getParticipant)
            .map(participant -> participant.getUser());
    return Stream.concat(owner, crew).filter(Objects::nonNull).map(User::getId);
  }
}
