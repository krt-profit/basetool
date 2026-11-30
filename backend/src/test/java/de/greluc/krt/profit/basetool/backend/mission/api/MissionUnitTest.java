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

package de.greluc.krt.profit.basetool.backend.mission.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Pins the crew contract of {@link MissionUnit}: the crew getter is a read-only view, {@link
 * MissionUnit#addCrew} points the row at the unit, and removal works by crew id or by participant.
 */
class MissionUnitTest {

  @Test
  void addCrew_pointsTheRowAtTheUnit_andRemoveCrewDropsItById() {
    MissionUnit unit = new MissionUnit();
    MissionCrew crew = new MissionCrew();
    crew.setId(UUID.randomUUID());

    unit.addCrew(crew);

    assertThat(crew.getMissionUnit()).isSameAs(unit);
    assertThat(unit.removeCrew(UUID.randomUUID())).isFalse();
    assertThat(unit.removeCrew(crew.getId())).isTrue();
    assertThat(unit.getCrew()).isEmpty();
    assertThatThrownBy(() -> unit.getCrew().add(new MissionCrew()))
        .isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void removeCrewOf_dropsOnlyTheParticipantsRows_andKeepsRowsWithoutAParticipant() {
    MissionParticipant leaving = new MissionParticipant();
    leaving.setId(UUID.randomUUID());
    MissionParticipant staying = new MissionParticipant();
    staying.setId(UUID.randomUUID());
    MissionCrew leavingRow = new MissionCrew();
    leavingRow.setParticipant(leaving);
    MissionCrew stayingRow = new MissionCrew();
    stayingRow.setParticipant(staying);
    MissionCrew emptyRow = new MissionCrew();
    MissionUnit unit = new MissionUnit();
    unit.addCrew(leavingRow);
    unit.addCrew(stayingRow);
    unit.addCrew(emptyRow);

    unit.removeCrewOf(leaving.getId());

    assertThat(unit.getCrew()).containsExactlyInAnyOrder(stayingRow, emptyRow);
  }
}
