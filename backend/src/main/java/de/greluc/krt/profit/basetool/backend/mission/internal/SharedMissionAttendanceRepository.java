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
 * The statements that leave the kept participation with one attendance where both accounts of a
 * merge take part in a mission (REQ-SEC-046). Two attendances are compared as closed windows,
 * clipped to the mission's actual start and end as in the payout; one without a check-out runs
 * until now at most. {@code GREATEST} and {@code LEAST} ignore a start or an end the mission has
 * not.
 */
public interface SharedMissionAttendanceRepository extends Repository<MissionParticipant, UUID> {

  /** Pairs the two participations of a shared mission, for a statement on {@code kept}. */
  String SHARED =
      """
      WHERE emptied.user_id = :source
        AND kept.user_id = :target
        AND kept.mission_id = emptied.mission_id
      """;

  /** Narrows the pairs to those in which both accounts checked in. */
  String BOTH_ATTENDED =
      SHARED + " AND emptied.start_time IS NOT NULL AND kept.start_time IS NOT NULL";

  /** The emptied participation's attendance as a closed window. */
  String EMPTIED_WINDOW =
      "tstzrange(GREATEST(emptied.start_time, mission.actual_start_time),"
          + " GREATEST(emptied.start_time, mission.actual_start_time,"
          + " LEAST(COALESCE(emptied.end_time, now()), mission.actual_end_time)), '[]')";

  /** The kept participation's attendance as a closed window. */
  String KEPT_WINDOW =
      "tstzrange(GREATEST(kept.start_time, mission.actual_start_time),"
          + " GREATEST(kept.start_time, mission.actual_start_time,"
          + " LEAST(COALESCE(kept.end_time, now()), mission.actual_end_time)), '[]')";

  /**
   * Joins two attendances that overlap or touch: earliest check-in to latest check-out, open when
   * either is.
   *
   * @param source the account being emptied
   * @param target the account being kept
   * @return the attendances joined
   */
  @Modifying
  @Query(
      value =
          """
          UPDATE mission_participant kept
          SET start_time = LEAST(kept.start_time, emptied.start_time),
              end_time = CASE
                WHEN kept.end_time IS NOT NULL AND emptied.end_time IS NOT NULL
                THEN GREATEST(kept.end_time, emptied.end_time)
              END,
              version = kept.version + 1
          FROM mission_participant emptied JOIN mission ON mission.id = emptied.mission_id
          """
              + BOTH_ATTENDED
              + " AND "
              + KEPT_WINDOW
              + " && "
              + EMPTIED_WINDOW,
      nativeQuery = true)
  int joinAttendances(@Param("source") UUID source, @Param("target") UUID target);

  /**
   * Counts the pairs of attendances with a gap between them.
   *
   * @param source the account being emptied
   * @param target the account being kept
   * @return the pairs of which one attendance has to give way
   */
  @Query(
      value =
          "SELECT COUNT(*) FROM mission_participant kept, mission_participant emptied"
              + " JOIN mission ON mission.id = emptied.mission_id "
              + BOTH_ATTENDED
              + " AND NOT "
              + KEPT_WINDOW
              + " && "
              + EMPTIED_WINDOW,
      nativeQuery = true)
  int countAttendancesApart(@Param("source") UUID source, @Param("target") UUID target);

  /**
   * Copies the emptied participation's attendance over the kept one's where there is a gap between
   * them and the emptied one's is longer.
   *
   * @param source the account being emptied
   * @param target the account being kept
   * @return the attendances taken over
   */
  @Modifying
  @Query(
      value =
          """
          UPDATE mission_participant kept
          SET start_time = emptied.start_time,
              end_time = emptied.end_time,
              version = kept.version + 1
          FROM mission_participant emptied JOIN mission ON mission.id = emptied.mission_id
          """
              + BOTH_ATTENDED
              + " AND NOT "
              + KEPT_WINDOW
              + " && "
              + EMPTIED_WINDOW
              + " AND upper("
              + EMPTIED_WINDOW
              + ") - lower("
              + EMPTIED_WINDOW
              + ") > upper("
              + KEPT_WINDOW
              + ") - lower("
              + KEPT_WINDOW
              + ")",
      nativeQuery = true)
  int takeLongerAttendances(@Param("source") UUID source, @Param("target") UUID target);

  /**
   * Copies check-in and check-out to the kept participation where that one has no check-in. The
   * payout choice made for them comes along only in a mission without an operation.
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
              payout_preference = CASE
                WHEN mission.operation_id IS NULL THEN emptied.payout_preference
                ELSE kept.payout_preference
              END,
              version = kept.version + 1
          FROM mission_participant emptied JOIN mission ON mission.id = emptied.mission_id
          """
              + SHARED
              + " AND kept.start_time IS NULL AND emptied.start_time IS NOT NULL",
      nativeQuery = true)
  int carryAttendances(@Param("source") UUID source, @Param("target") UUID target);
}
