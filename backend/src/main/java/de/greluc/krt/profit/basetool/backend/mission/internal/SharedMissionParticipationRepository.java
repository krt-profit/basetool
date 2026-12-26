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

import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipant;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * The statements that carry what hangs on a participation to the other account's participation in
 * the same mission, for an account merge.
 */
public interface SharedMissionParticipationRepository extends Repository<MissionParticipant, UUID> {

  /** Pairs the emptied account's participation with the kept account's in the same mission. */
  String SHARED_PARTICIPATIONS =
      """
      FROM mission_participant emptied
      JOIN mission_participant kept
        ON kept.mission_id = emptied.mission_id AND kept.user_id = :target
      WHERE emptied.user_id = :source
      """;

  /**
   * Moves the finance entries of every shared mission to the kept participation.
   *
   * @param source the account being emptied
   * @param target the account being kept
   * @return the entries moved
   */
  @Modifying
  @Query(
      value =
          """
          UPDATE mission_finance_entry entry
          SET mission_participant_id = kept.id, version = entry.version + 1
          """
              + SHARED_PARTICIPATIONS
              + " AND entry.mission_participant_id = emptied.id",
      nativeQuery = true)
  int moveFinanceEntries(@Param("source") UUID source, @Param("target") UUID target);

  /**
   * Moves the crew place to the kept participation where that one holds none.
   *
   * @param source the account being emptied
   * @param target the account being kept
   * @return the crew places moved
   */
  @Modifying
  @Query(
      value =
          """
          UPDATE mission_crew crew
          SET mission_participant_id = kept.id, version = crew.version + 1
          """
              + SHARED_PARTICIPATIONS
              + " AND crew.mission_participant_id = emptied.id"
              + " AND NOT EXISTS (SELECT 1 FROM mission_crew taken"
              + " WHERE taken.mission_participant_id = kept.id)",
      nativeQuery = true)
  int moveCrewPlaces(@Param("source") UUID source, @Param("target") UUID target);

  /**
   * Removes the jobs of the crew places the emptied participations still hold.
   *
   * @param source the account being emptied
   * @param target the account being kept
   * @return the job assignments removed
   */
  @Modifying
  @Query(
      value =
          """
          DELETE FROM mission_crew_job_types job
          WHERE job.mission_crew_id IN (
            SELECT crew.id FROM mission_crew crew
            WHERE crew.mission_participant_id IN (SELECT emptied.id
          """
              + SHARED_PARTICIPATIONS
              + "))",
      nativeQuery = true)
  int dropJobsOfRemainingCrewPlaces(@Param("source") UUID source, @Param("target") UUID target);

  /**
   * Removes the crew places the emptied participations still hold; their jobs must be gone.
   *
   * @param source the account being emptied
   * @param target the account being kept
   * @return the crew places removed
   */
  @Modifying
  @Query(
      value =
          """
          DELETE FROM mission_crew crew
          WHERE crew.mission_participant_id IN (SELECT emptied.id
          """
              + SHARED_PARTICIPATIONS
              + ")",
      nativeQuery = true)
  int dropRemainingCrewPlaces(@Param("source") UUID source, @Param("target") UUID target);

  /**
   * Copies check-in and check-out to the kept participation where that one has no check-in.
   *
   * @param source the account being emptied
   * @param target the account being kept
   * @return the participations that took over an attendance
   */
  @Modifying
  @Query(
      value =
          """
          UPDATE mission_participant kept
          SET start_time = emptied.start_time,
              end_time = emptied.end_time,
              version = kept.version + 1
          FROM mission_participant emptied
          WHERE emptied.user_id = :source
            AND kept.user_id = :target
            AND kept.mission_id = emptied.mission_id
            AND kept.start_time IS NULL
            AND emptied.start_time IS NOT NULL
          """,
      nativeQuery = true)
  int carryAttendance(@Param("source") UUID source, @Param("target") UUID target);
}
