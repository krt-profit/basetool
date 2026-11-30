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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatus;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeStatusChange;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * A ship type's concept mark set or lifted by a catalogue trigger refreshes the open unit overviews
 * that count its ships (REQ-HANGAR-013): each touched unit's room and the all-units room once per
 * trigger, however many types it moved.
 */
@ExtendWith(MockitoExtension.class)
class HangarTypeStatusLiveSyncTest {

  private static final UUID TYPE = UUID.fromString("5e1f0000-0000-4000-8000-0000000c0001");
  private static final UUID OTHER_TYPE = UUID.fromString("5e1f0000-0000-4000-8000-0000000c0002");
  private static final UUID UNIT_A = UUID.fromString("5e1f0000-0000-4000-8000-00000000000a");
  private static final UUID UNIT_B = UUID.fromString("5e1f0000-0000-4000-8000-00000000000b");

  @Mock private ShipRepository shipRepository;
  @Mock private LiveSyncPublisher publisher;

  private HangarTypeStatusLiveSync liveSync;

  @BeforeEach
  void setUp() {
    liveSync = new HangarTypeStatusLiveSync(shipRepository, new HangarUnitLiveSync(publisher));
  }

  @Test
  void aMarkSetAnnouncesEveryUnitHoldingTheTypeAndTheAllUnitsRoom() {
    when(shipRepository.findOrgUnitIdsByShipTypeId(TYPE))
        .thenReturn(Arrays.asList(UNIT_A, null, UNIT_B));

    liveSync.typeStatusesChanged(
        changed(TYPE, ShipTypeStatus.FLIGHT_READY, ShipTypeStatus.CONCEPT_SHIP));

    assertThat(publishedTopics())
        .containsExactly("hangar-unit:" + UNIT_A, "hangar-unit:" + UNIT_B, "hangar-units");
  }

  @Test
  void oneTriggerMovingTwoTypesAnnouncesEachUnitAndTheAllUnitsRoomOnce() {
    when(shipRepository.findOrgUnitIdsByShipTypeId(TYPE)).thenReturn(List.of(UNIT_A, UNIT_B));
    when(shipRepository.findOrgUnitIdsByShipTypeId(OTHER_TYPE)).thenReturn(List.of(UNIT_B));

    liveSync.typeStatusesChanged(
        List.of(
            new ShipTypeStatusChange(TYPE, ShipTypeStatus.NOT_IN_GAME, ShipTypeStatus.CONCEPT_SHIP),
            new ShipTypeStatusChange(
                OTHER_TYPE, ShipTypeStatus.NOT_IN_GAME, ShipTypeStatus.CONCEPT_SHIP)));

    assertThat(publishedTopics())
        .containsExactly("hangar-unit:" + UNIT_A, "hangar-unit:" + UNIT_B, "hangar-units");
  }

  @Test
  void aMarkLiftedFromTypesOfShipsWithoutAUnitAnnouncesTheAllUnitsRoom() {
    when(shipRepository.findOrgUnitIdsByShipTypeId(TYPE)).thenReturn(Arrays.asList((UUID) null));

    liveSync.typeStatusesChanged(
        changed(TYPE, ShipTypeStatus.CONCEPT_SHIP, ShipTypeStatus.NOT_IN_GAME));

    assertThat(publishedTopics()).containsExactly("hangar-units");
  }

  @Test
  void aTypeNoShipHoldsAnnouncesNothing() {
    when(shipRepository.findOrgUnitIdsByShipTypeId(TYPE)).thenReturn(List.of());

    liveSync.typeStatusesChanged(
        changed(TYPE, ShipTypeStatus.FLIGHT_READY, ShipTypeStatus.CONCEPT_SHIP));

    verifyNoInteractions(publisher);
  }

  /**
   * Builds the changes of a trigger that moved one type.
   *
   * @param type the moved type's id
   * @param from its status before
   * @param to its status after
   * @return the trigger's changes
   */
  private static List<ShipTypeStatusChange> changed(
      UUID type, ShipTypeStatus from, ShipTypeStatus to) {
    return List.of(new ShipTypeStatusChange(type, from, to));
  }

  /**
   * Reads the canonical topics the publisher was handed, in order.
   *
   * @return the topics
   */
  private List<String> publishedTopics() {
    ArgumentCaptor<LiveSyncTopic> topics = ArgumentCaptor.forClass(LiveSyncTopic.class);
    verify(publisher, atLeastOnce()).publishAfterCommit(topics.capture(), eq(List.of("ships")));
    return topics.getAllValues().stream().map(LiveSyncTopic::canonical).toList();
  }
}
