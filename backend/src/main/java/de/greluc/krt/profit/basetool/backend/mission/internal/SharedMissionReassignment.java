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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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

  /** The audit label of an attendance taken over or dropped. */
  private static final String ATTENDANCE = "mission_participant.start_time";

  private final SharedMissionParticipationRepository participations;
  private final SharedMissionAttendanceRepository attendances;
  private final SharedOperationChoiceRepository choices;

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
   * Moves the finance entries and the crew places of the shared missions, makes one attendance of
   * two, fills the planned job and the comment the kept participation has not, and lets the kept
   * account's payout choice count in every operation both take part in.
   *
   * @param source the account being emptied
   * @param target the account being kept
   * @return one entry per kind that had a row to move or to drop
   */
  @Override
  public @NotNull List<Moved> reassign(@NotNull UUID source, @NotNull UUID target) {
    List<Moved> moved = new ArrayList<>();
    moved.add(
        new Moved(
            "mission_finance_entry.mission_participant_id",
            participations.moveFinanceEntries(source, target)));
    moved.add(moveCrewPlaces(source, target));
    moved.add(settleChoices(source, target));
    moved.addAll(uniteAttendances(source, target));
    moved.add(carryPlannedJobs(source, target));
    moved.add(carryComments(source, target));
    return moved.stream().filter(entry -> entry.rows() + entry.dropped() > 0).toList();
  }

  private @NotNull Moved moveCrewPlaces(@NotNull UUID source, @NotNull UUID target) {
    int moved = participations.moveCrewPlaces(source, target);
    participations.dropJobsOfRemainingCrewPlaces(source, target);
    int dropped = participations.dropRemainingCrewPlaces(source, target);
    return new Moved("mission_crew.mission_participant_id", moved, dropped);
  }

  /** Runs before the attendances are united, which can copy a choice of the emptied account. */
  private @NotNull Moved settleChoices(@NotNull UUID source, @NotNull UUID target) {
    int givingWay = choices.countChoicesGivingWay(source, target);
    choices.withdrawDonations(source, target);
    return new Moved("mission_participant.payout_preference", 0, givingWay);
  }

  /**
   * Leaves one attendance per shared mission. The order matters: a statement must not meet a window
   * an earlier one already copied from the emptied participation.
   */
  private @NotNull List<Moved> uniteAttendances(@NotNull UUID source, @NotNull UUID target) {
    int joined = attendances.joinAttendances(source, target);
    int apart = attendances.countAttendancesApart(source, target);
    int longer = attendances.takeLongerAttendances(source, target);
    int carried = attendances.carryAttendances(source, target);
    return List.of(
        new Moved(ATTENDANCE, longer + carried, apart), new Moved(ATTENDANCE + ".joined", joined));
  }

  private @NotNull Moved carryPlannedJobs(@NotNull UUID source, @NotNull UUID target) {
    List<UUID> leading = participations.findKeptTakingTheLead(source, target);
    int dropped = participations.countPlannedJobsOnBoth(source, target);
    int moved = participations.carryPlannedJobs(source, target);
    if (!leading.isEmpty()) {
      participations.clearLead(source, leading);
      participations.giveLead(leading);
    }
    return new Moved("mission_participant.planned_task_job_type_id", moved, dropped);
  }

  private @NotNull Moved carryComments(@NotNull UUID source, @NotNull UUID target) {
    int dropped = participations.countCommentsOnBoth(source, target);
    int moved = participations.carryComments(source, target);
    return new Moved("mission_participant.comment", moved, dropped);
  }
}
