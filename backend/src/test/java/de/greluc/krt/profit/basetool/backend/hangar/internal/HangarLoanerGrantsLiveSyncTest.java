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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantOutcome;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantTrigger;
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
 * A catalogue trigger that may have changed what concept ships grant refreshes the open unit
 * overviews whose box „Nicht flugbereit" names those loaners (REQ-HANGAR-013): each unit holding a
 * concept ship and the all-units room, once per trigger.
 */
@ExtendWith(MockitoExtension.class)
class HangarLoanerGrantsLiveSyncTest {

  private static final UUID UNIT_A = UUID.fromString("5e1f0000-0000-4000-8000-00000000010a");
  private static final UUID UNIT_B = UUID.fromString("5e1f0000-0000-4000-8000-00000000010b");

  @Mock private ShipRepository shipRepository;
  @Mock private LiveSyncPublisher publisher;

  private HangarLoanerGrantsLiveSync liveSync;

  @BeforeEach
  void setUp() {
    liveSync = new HangarLoanerGrantsLiveSync(shipRepository, new HangarUnitLiveSync(publisher));
  }

  @Test
  void aTriggerAnnouncesEveryUnitHoldingAConceptShipAndTheAllUnitsRoom() {
    when(shipRepository.findOrgUnitIdsOfConceptShips())
        .thenReturn(Arrays.asList(UNIT_A, null, UNIT_B));

    LoanerGrantOutcome outcome =
        liveSync.loanerGrantsChanged(LoanerGrantTrigger.MAPPING, List.of());

    assertThat(publishedTopics())
        .containsExactly("hangar-unit:" + UNIT_A, "hangar-unit:" + UNIT_B, "hangar-units");
    assertThat(outcome).as("it changes no loaner").isEqualTo(LoanerGrantOutcome.NONE);
  }

  @Test
  void conceptShipsWithoutAUnitAnnounceTheAllUnitsRoom() {
    when(shipRepository.findOrgUnitIdsOfConceptShips()).thenReturn(Arrays.asList((UUID) null));

    liveSync.loanerGrantsChanged(LoanerGrantTrigger.REVISION, List.of());

    assertThat(publishedTopics()).containsExactly("hangar-units");
  }

  @Test
  void withoutAHeldConceptShipNothingIsAnnounced() {
    when(shipRepository.findOrgUnitIdsOfConceptShips()).thenReturn(List.of());

    liveSync.loanerGrantsChanged(LoanerGrantTrigger.OVERRIDE, List.of());

    verifyNoInteractions(publisher);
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
