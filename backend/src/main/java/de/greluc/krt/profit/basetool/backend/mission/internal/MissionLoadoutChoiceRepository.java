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

import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutMissionDto;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data repository for the loadouts chosen for missions (REQ-MISSION-040). */
public interface MissionLoadoutChoiceRepository extends JpaRepository<MissionLoadoutChoice, UUID> {

  /**
   * The mission aliased {@code m} is unfinished and the owner of the ship aliased {@code s} is on
   * its roster.
   */
  String OPEN_WITH_OWNER =
      """
       m.status NOT IN :finished AND EXISTS (
        SELECT p.id FROM MissionParticipant p WHERE p.mission = m AND p.user = s.owner)
      """;

  /**
   * Locks the choice of a unit, set or not.
   *
   * @param unitId the unit
   * @return the choice, locked for this transaction, if the unit ever had one
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT c FROM MissionLoadoutChoice c WHERE c.id = :unitId")
  Optional<MissionLoadoutChoice> lockOf(@Param("unitId") UUID unitId);

  /**
   * Locks every choice of a loadout, in ascending id order.
   *
   * @param loadoutId the loadout
   * @return the choices, locked for this transaction
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT c FROM MissionLoadoutChoice c WHERE c.loadoutId = :loadoutId ORDER BY c.id")
  List<MissionLoadoutChoice> lockAllOf(@Param("loadoutId") UUID loadoutId);

  /**
   * Lists the missions of some units.
   *
   * @param unitIds the units
   * @return each mission once
   */
  @Query("SELECT DISTINCT u.mission.id FROM MissionUnit u WHERE u.id IN :unitIds")
  List<UUID> findMissionsOfUnits(@Param("unitIds") Collection<UUID> unitIds);

  /**
   * Lists the ships of an unfinished mission whose owners are on its roster.
   *
   * @param missionId the mission
   * @param finished the statuses of a finished mission
   * @return one row per unit with such a ship, with the choice made for that ship
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.mission.internal.ChosenUnitLoadout(
        u.id, s.id, c.loadoutId)
      FROM MissionUnit u JOIN u.mission m JOIN u.ship s
        LEFT JOIN MissionLoadoutChoice c ON c.id = u.id AND c.shipId = s.id
      WHERE m.id = :missionId AND
      """
          + OPEN_WITH_OWNER
          + " ORDER BY u.id")
  List<ChosenUnitLoadout> findShipsOf(
      @Param("missionId") UUID missionId, @Param("finished") Collection<String> finished);

  /**
   * Lists the ships of a mission for its circle.
   *
   * @param missionId the mission
   * @return one row per unit with a ship, by the unit's name
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.mission.internal.CircleShip(
        u.id, u.name, s.id, t.name, s.owner.id,
        CASE WHEN EXISTS (
          SELECT p.id FROM MissionParticipant p WHERE p.mission = u.mission AND p.user = s.owner)
          THEN true ELSE false END,
        CASE WHEN c.shipId = s.id THEN c.loadoutId ELSE NULL END, c.choiceVersion)
      FROM MissionUnit u JOIN u.ship s JOIN s.shipType t
        LEFT JOIN MissionLoadoutChoice c ON c.id = u.id
      WHERE u.mission.id = :missionId ORDER BY u.name, u.id
      """)
  List<CircleShip> findCircleShipsOf(@Param("missionId") UUID missionId);

  /**
   * Lists the unfinished missions that show a ship of a member.
   *
   * @param ownerId the member
   * @param finished the statuses of a finished mission
   * @return each mission once
   */
  @Query(
      """
      SELECT DISTINCT m.id FROM MissionUnit u JOIN u.mission m JOIN u.ship s
      WHERE s.owner.id = :ownerId AND
      """
          + OPEN_WITH_OWNER)
  List<UUID> findOpenMissionsOfOwner(
      @Param("ownerId") UUID ownerId, @Param("finished") Collection<String> finished);

  /**
   * Picks the loadouts that an unfinished mission has chosen.
   *
   * @param loadoutIds the loadouts
   * @param finished the statuses of a finished mission
   * @return those that are chosen, each once
   */
  @Query(
      """
      SELECT DISTINCT c.loadoutId
      FROM MissionLoadoutChoice c JOIN MissionUnit u ON u.id = c.id JOIN u.mission m
        JOIN u.ship s
      WHERE c.loadoutId IN :loadoutIds AND c.shipId = s.id AND
      """
          + OPEN_WITH_OWNER)
  Set<UUID> findChosenAmong(
      @Param("loadoutIds") Collection<UUID> loadoutIds,
      @Param("finished") Collection<String> finished);

  /**
   * Names the unfinished missions some loadouts are chosen for.
   *
   * @param loadoutIds the loadouts
   * @param finished the statuses of a finished mission
   * @param limit the most rows
   * @return one row per loadout and mission, the earliest planned first
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutMissionDto(
        c.loadoutId, m.name)
      FROM MissionLoadoutChoice c JOIN MissionUnit u ON u.id = c.id JOIN u.mission m
        JOIN u.ship s
      WHERE c.loadoutId IN :loadoutIds AND c.shipId = s.id AND
      """
          + OPEN_WITH_OWNER
          + " GROUP BY c.loadoutId, m.id, m.name, m.plannedStartTime"
          + " ORDER BY m.plannedStartTime NULLS LAST, m.id, c.loadoutId")
  List<LoadoutMissionDto> findUnfinishedMissions(
      @Param("loadoutIds") Collection<UUID> loadoutIds,
      @Param("finished") Collection<String> finished,
      Limit limit);
}
