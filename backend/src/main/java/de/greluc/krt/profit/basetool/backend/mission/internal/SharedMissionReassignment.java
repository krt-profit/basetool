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

import de.greluc.krt.profit.basetool.backend.platform.api.OwnedRows;
import de.greluc.krt.profit.basetool.backend.platform.api.UserReassignmentParticipant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The missions both accounts of a merge take part in (REQ-SEC-046): what hangs on the emptied
 * account's participation moves to the kept one, before {@link MissionUserReassignment} drops the
 * emptied participation as a duplicate.
 */
@Component
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class SharedMissionReassignment implements UserReassignmentParticipant {

  static final int POSITION = MissionUserReassignment.POSITION - 5;

  private final SharedMissionParticipationRepository participations;

  @Override
  public int position() {
    return POSITION;
  }

  @Override
  public @NotNull List<OwnedRows> followsTheMember() {
    return List.of();
  }

  @Override
  public @NotNull List<String> staysWithTheAct() {
    return List.of();
  }

  @Override
  public void assertMergeable(@NotNull UUID source, @NotNull UUID target) {}

  /**
   * Moves the finance entries, the crew places and the attendance of the shared missions. Where
   * both participations hold a crew place or an attendance, the target's stays.
   *
   * @param source the account being emptied
   * @param target the account being kept
   * @return one entry per kind that had a row to move or to drop
   */
  @Override
  public @NotNull List<Moved> reassign(@NotNull UUID source, @NotNull UUID target) {
    final int entries = participations.moveFinanceEntries(source, target);
    final int crewPlaces = participations.moveCrewPlaces(source, target);
    participations.dropJobsOfRemainingCrewPlaces(source, target);
    final int droppedCrewPlaces = participations.dropRemainingCrewPlaces(source, target);
    final int attendances = participations.carryAttendance(source, target);
    return Stream.of(
            new Moved("mission_finance_entry.mission_participant_id", entries),
            new Moved("mission_crew.mission_participant_id", crewPlaces, droppedCrewPlaces),
            new Moved("mission_participant.start_time", attendances))
        .filter(moved -> moved.rows() + moved.dropped() > 0)
        .toList();
  }
}
