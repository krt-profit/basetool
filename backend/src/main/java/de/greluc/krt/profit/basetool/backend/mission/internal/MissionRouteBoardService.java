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
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserDtoRedaction;
import de.greluc.krt.profit.basetool.backend.identity.api.UserReferenceDto;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionPart;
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
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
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
  private final MissionAccessPolicy access;
  private final AuthHelperService callers;
  private final UserMapper users;
  private final UserRepository accounts;

  @NotNull
  @Override
  @Transactional(readOnly = true)
  public RouteMission readable(@NotNull UUID missionId) {
    Mission mission = load(missionId);
    if (!access.canSeeMission(mission)) {
      throw new AccessDeniedException("Caller may not see mission " + missionId);
    }
    return described(mission, access.canManageLoadedMission(mission, callers.rawAuthentication()));
  }

  @NotNull
  @Override
  @Transactional(readOnly = true)
  public RouteMission manageable(@NotNull UUID missionId) {
    return described(loadManageable(missionId), true);
  }

  @NotNull
  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public RouteMission changeOrder(@NotNull UUID missionId, long expectedVersion) {
    Mission mission = loadManageable(missionId);
    MissionSectionVersions.enforceSectionVersion(
        missions, mission, MissionSection.ROUTES, expectedVersion, missionId);
    return described(mission, true);
  }

  @NotNull
  @Override
  @Transactional(readOnly = true)
  public List<RouteUnit> units(@NotNull UUID missionId) {
    Set<UUID> roster = participants.findRegisteredUserIdsByMission(missionId);
    UUID caller = callers.currentUserId().orElse(null);
    Set<UUID> flown = caller == null ? Set.of() : units.findFlownBy(missionId, caller);
    return units.findBoardByMissionId(missionId).stream()
        .sorted(
            Comparator.comparing(MissionUnit::getName, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(MissionUnit::getId))
        .map(unit -> unitFor(unit, roster, caller, flown.contains(unit.getId())))
        .toList();
  }

  @NotNull
  @Override
  @Transactional(readOnly = true)
  public MissionPart partOf(@NotNull UUID missionId, @NotNull UUID memberId) {
    return new MissionPart(
        missions.findOwnerUserIdById(missionId).filter(memberId::equals).isPresent()
            || missions.findManagerUserIdsById(missionId).contains(memberId),
        units.findFlownBy(missionId, memberId));
  }

  @NotNull
  @Override
  @Transactional(readOnly = true)
  public String nameOf(@NotNull UUID missionId) {
    return load(missionId).getName();
  }

  @NotNull
  @Override
  @Transactional(readOnly = true)
  public Map<UUID, UserReferenceDto> peers(@NotNull Collection<UUID> members) {
    return accounts.findAllById(members).stream()
        .collect(
            Collectors.toUnmodifiableMap(
                User::getId, user -> UserDtoRedaction.toPeerReference(users.toReferenceDto(user))));
  }

  @NotNull
  private Mission load(@NotNull UUID missionId) {
    return Entities.require(missions.findById(missionId), "Mission not found");
  }

  /** Loads a mission the caller sees and manages; owning a mission does not make it visible. */
  @NotNull
  private Mission loadManageable(@NotNull UUID missionId) {
    Mission mission = load(missionId);
    if (!access.canSeeMission(mission)
        || !access.canManageLoadedMission(mission, callers.rawAuthentication())) {
      throw new AccessDeniedException("Caller may not manage mission " + missionId);
    }
    return mission;
  }

  @NotNull
  private RouteMission described(@NotNull Mission mission, boolean manages) {
    boolean finished = UnitShipRelease.isFinished(mission.getStatus());
    boolean inCircle = !finished && (manages || isRegistered(mission));
    return new RouteMission(
        mission.getId(),
        mission.getName(),
        mission.getOperationId(),
        MissionSection.ROUTES.current(mission),
        finished,
        manages,
        callers.isAdmin() || inCircle);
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
      @NotNull MissionUnit unit, @NotNull Set<UUID> roster, @Nullable UUID caller, boolean aboard) {
    Ship ship = unit.getShip();
    UUID ownerId = ship == null ? null : ship.getOwner().getId();
    return new RouteUnit(
        unit.getId(),
        unit.getName(),
        typeIdOf(unit),
        ship == null ? null : ship.getId(),
        ship == null ? null : peer(ship.getOwner()),
        ownerId != null && roster.contains(ownerId),
        caller != null && caller.equals(ownerId),
        aboard);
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
}
