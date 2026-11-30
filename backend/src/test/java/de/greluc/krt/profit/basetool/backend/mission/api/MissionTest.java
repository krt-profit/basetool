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

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Pins the collection contract of {@link Mission}: every getter is a read-only view, and each
 * mutator keeps the child's back-reference in step with the collection.
 */
class MissionTest {

  @Test
  void addParticipant_pointsTheParticipantAtTheMission_andRemoveDropsItById() {
    Mission mission = new Mission();
    MissionParticipant participant = new MissionParticipant();
    participant.setId(UUID.randomUUID());

    mission.addParticipant(participant);

    assertThat(participant.getMission()).isSameAs(mission);
    assertThat(mission.getParticipants()).containsExactly(participant);
    assertThat(mission.removeParticipant(UUID.randomUUID())).isFalse();
    assertThat(mission.removeParticipant(participant.getId())).isTrue();
    assertThat(mission.getParticipants()).isEmpty();
  }

  @Test
  void addAssignedUnit_pointsTheUnitAtTheMission_andRemoveDropsItById() {
    Mission mission = new Mission();
    MissionUnit unit = new MissionUnit();
    unit.setId(UUID.randomUUID());

    mission.addAssignedUnit(unit);

    assertThat(unit.getMission()).isSameAs(mission);
    assertThat(mission.removeAssignedUnit(unit.getId())).isTrue();
    assertThat(mission.getAssignedUnits()).isEmpty();
  }

  @Test
  void removeFrequency_neverMatchesAFrequencyWithoutAnId() {
    Mission mission = new Mission();
    MissionFrequency unsaved = new MissionFrequency();
    MissionFrequency saved = new MissionFrequency();
    saved.setId(UUID.randomUUID());

    mission.addFrequency(unsaved);
    mission.addFrequency(saved);

    assertThat(unsaved.getMission()).isSameAs(mission);
    assertThat(mission.removeFrequency(saved.getId())).isTrue();
    assertThat(mission.getFrequencies()).containsExactly(unsaved);
  }

  @Test
  void detachSubMissions_clearsEveryParentAndEmptiesTheCollection() {
    Mission mission = new Mission();
    Mission sub = new Mission();

    mission.addSubMission(sub);
    assertThat(sub.getParent()).isSameAs(mission);

    mission.detachSubMissions();

    assertThat(sub.getParent()).isNull();
    assertThat(mission.getSubMissions()).isEmpty();
  }

  @Test
  void managers_areAddedOnceAndRemovedByUserId() {
    Mission mission = new Mission();
    User manager = new User();
    manager.setId(UUID.randomUUID());

    assertThat(mission.addManager(manager)).isTrue();
    assertThat(mission.addManager(manager)).isFalse();
    assertThat(mission.removeManager(manager.getId())).isTrue();
    assertThat(mission.getManagers()).isEmpty();
  }

  @Test
  void everyCollectionGetter_refusesAWriteThroughTheView() {
    Mission mission = new Mission();

    assertThatThrownBy(() -> mission.getParticipants().add(new MissionParticipant()))
        .isInstanceOf(UnsupportedOperationException.class);
    assertThatThrownBy(() -> mission.getAssignedUnits().add(new MissionUnit()))
        .isInstanceOf(UnsupportedOperationException.class);
    assertThatThrownBy(() -> mission.getFrequencies().add(new MissionFrequency()))
        .isInstanceOf(UnsupportedOperationException.class);
    assertThatThrownBy(() -> mission.getSubMissions().add(new Mission()))
        .isInstanceOf(UnsupportedOperationException.class);
    assertThatThrownBy(() -> mission.getManagers().add(new User()))
        .isInstanceOf(UnsupportedOperationException.class);
  }
}
