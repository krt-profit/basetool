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
 * The statements that let the kept account's payout choice count where both accounts of a merge
 * take part in an operation (REQ-SEC-046). One {@code DONATE} makes a member's whole operation a
 * donation, {@code PAYOUT} and no choice are neutral.
 */
public interface SharedOperationChoiceRepository extends Repository<MissionParticipant, UUID> {

  /**
   * Counts the emptied account's choices that differ from the kept account's in the same operation,
   * or in a mission without one that both checked in to. {@code MIN} lets {@code DONATE} win over
   * {@code PAYOUT}.
   *
   * @param source the account being emptied
   * @param target the account being kept
   * @return the choices of the emptied account that give way
   */
  @Query(
      value =
          """
          SELECT COUNT(*)
          FROM mission_participant emptied JOIN mission ON mission.id = emptied.mission_id
          WHERE emptied.user_id = :source
            AND COALESCE(emptied.payout_preference, 'PAYOUT') <> (
              SELECT MIN(COALESCE(kept.payout_preference, 'PAYOUT'))
              FROM mission_participant kept JOIN mission other ON other.id = kept.mission_id
              WHERE kept.user_id = :target
                AND (other.operation_id = mission.operation_id
                  OR (mission.operation_id IS NULL
                    AND kept.mission_id = emptied.mission_id
                    AND kept.start_time IS NOT NULL
                    AND emptied.start_time IS NOT NULL)))
          """,
      nativeQuery = true)
  int countChoicesGivingWay(@Param("source") UUID source, @Param("target") UUID target);

  /**
   * Withdraws the emptied account's donations in every operation the kept account takes part in, so
   * the payout derives the member's choice from the kept account's participations alone.
   *
   * @param source the account being emptied
   * @param target the account being kept
   * @return the donations withdrawn
   */
  @Modifying
  @Query(
      value =
          """
          UPDATE mission_participant emptied
          SET payout_preference = 'PAYOUT', version = emptied.version + 1
          FROM mission
          WHERE mission.id = emptied.mission_id
            AND emptied.user_id = :source
            AND emptied.payout_preference = 'DONATE'
            AND EXISTS (
              SELECT 1 FROM mission_participant kept JOIN mission other ON other.id = kept.mission_id
              WHERE kept.user_id = :target AND other.operation_id = mission.operation_id)
          """,
      nativeQuery = true)
  int withdrawDonations(@Param("source") UUID source, @Param("target") UUID target);
}
