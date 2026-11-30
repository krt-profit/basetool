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

import static de.greluc.krt.profit.basetool.backend.support.HangarFixtures.RANKED_OUTSIDE_KEYCLOAK;
import static de.greluc.krt.profit.basetool.backend.support.HangarFixtures.ownedBy;
import static de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures.persistedSquadron;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.privacy.api.UserAccountMergeService;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * The hangar rooms an account merge announces against Postgres (REQ-HANGAR-041, REQ-HANGAR-013,
 * REQ-FE-015): once the merge commits, both accounts' own hangars, the overview of every unit
 * holding a moved ship, whose owner it now names as the target, and the all-units room hear {@code
 * ships} once, while a unit holding only the target's own ships hears nothing.
 *
 * <p>Runs in a rolled-back transaction and plays the commit for the live-sync frames alone, so a
 * frame that went out before the commit, which a rolled-back merge would still have sent, fails.
 */
@SpringBootTest
@Transactional
class AccountMergeHangarLiveSyncIntegrationTest {

  private static final String TAG = "MergeRooms" + UUID.randomUUID().toString().substring(0, 6);

  /** The rooms that carry the hangar's {@code ships} section. */
  private static final Set<LiveSyncTopicClass> HANGAR_ROOMS =
      Set.of(
          LiveSyncTopicClass.HANGAR_OWN,
          LiveSyncTopicClass.HANGAR_UNIT,
          LiveSyncTopicClass.HANGAR_UNITS);

  @Autowired private ApplicationContext context;
  @Autowired private UserAccountMergeService mergeService;
  @Autowired private SquadronRepository squadronRepository;
  @Autowired private EntityManager entityManager;

  @MockitoSpyBean private LiveSyncPublisher publisher;

  private HangarFixtures seed;
  private ShipType shipType;
  private OrgUnit sourceUnitA;
  private OrgUnit sourceUnitB;
  private OrgUnit targetUnit;
  private User source;
  private User target;
  private User admin;

  @BeforeEach
  void setUp() {
    seed = HangarFixtures.of(context).withTag(TAG);
    shipType = seed.shipType("Cutlass", true);
    sourceUnitA = persistedSquadron(squadronRepository, TAG + "-A", null);
    sourceUnitB = persistedSquadron(squadronRepository, TAG + "-B", null);
    targetUnit = persistedSquadron(squadronRepository, TAG + "-T", null);
    source = seed.user("source", RANKED_OUTSIDE_KEYCLOAK);
    target = seed.user("target", RANKED_OUTSIDE_KEYCLOAK);
    admin = seed.user("admin", RANKED_OUTSIDE_KEYCLOAK);
    doNothing().when(publisher).publish(any(), anyList());
  }

  @Test
  void theMovedShipsUnitsAndBothAccountsHangarsHearTheMergeOnce_afterTheCommit() {
    seed.ship(source, shipType, ownedBy(sourceUnitA));
    seed.ship(source, shipType, ownedBy(sourceUnitA));
    seed.ship(source, shipType, ownedBy(sourceUnitB));
    seed.ship(source, shipType);
    seed.ship(target, shipType, ownedBy(targetUnit));

    List<String> rooms = hangarRoomsAtCommit();

    assertThat(rooms)
        .as("a unit holding only the target's own ships keeps its owner names")
        .containsExactlyInAnyOrder(
            LiveSyncTopic.of(LiveSyncTopicClass.HANGAR_OWN, source.getId()).canonical(),
            LiveSyncTopic.of(LiveSyncTopicClass.HANGAR_OWN, target.getId()).canonical(),
            LiveSyncTopic.of(LiveSyncTopicClass.HANGAR_UNIT, sourceUnitA.getId()).canonical(),
            LiveSyncTopic.of(LiveSyncTopicClass.HANGAR_UNIT, sourceUnitB.getId()).canonical(),
            LiveSyncTopic.global(LiveSyncTopicClass.HANGAR_UNITS).canonical());
  }

  @Test
  void aMergeThatMovesNoShipAnnouncesNoHangarRoom() {
    seed.ship(target, shipType, ownedBy(targetUnit));

    assertThat(hangarRoomsAtCommit()).isEmpty();
  }

  /**
   * Merges the source into the target, checks that no frame left before the commit and then plays
   * the commit of the live-sync frames alone.
   *
   * @return the canonical hangar rooms published with the section {@code ships}, with repeats
   */
  private List<String> hangarRoomsAtCommit() {
    entityManager.flush();
    clearInvocations(publisher);

    mergeService.merge(source.getId(), target.getId(), admin.getId());
    entityManager.flush();

    verify(publisher, never()).publish(any(), anyList());
    TransactionSynchronizationManager.getSynchronizations().stream()
        .filter(sync -> sync.getClass().getEnclosingClass() == LiveSyncPublisher.class)
        .forEach(TransactionSynchronization::afterCommit);
    return publishedHangarRooms();
  }

  /**
   * Reads the canonical hangar rooms the publisher sent the section {@code ships} to.
   *
   * @return the rooms, in order and with repeats
   */
  private List<String> publishedHangarRooms() {
    ArgumentCaptor<LiveSyncTopic> topics = ArgumentCaptor.forClass(LiveSyncTopic.class);
    verify(publisher, atLeast(0)).publish(topics.capture(), eq(List.of(HangarUnitLiveSync.SHIPS)));
    return topics.getAllValues().stream()
        .filter(topic -> HANGAR_ROOMS.contains(topic.topicClass()))
        .map(LiveSyncTopic::canonical)
        .toList();
  }
}
