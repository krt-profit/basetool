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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.livesync.api.LivesyncMetricNames;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * An open admin items page hears of a P4K review that hides an item, once and after the commit, and
 * of no resolution that leaves every item as it was (REQ-P4K-016, REQ-P4K-048, REQ-FE-015).
 */
@SpringBootTest
@Transactional
class P4kReviewItemsLiveSyncTest {

  private static final LiveSyncTopic ROOM =
      LiveSyncTopic.global(LiveSyncTopicClass.CATALOGUE_ADMIN);

  /** The admin who resolves the cases of these tests. */
  private static final UUID ADMIN = UUID.fromString("00000000-0000-0000-0000-00000000a4d3");

  @Autowired private P4kImportService importService;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kReviewService reviewService;
  @Autowired private P4kReviewCaseRepository caseRepository;
  @Autowired private GameItemRepository gameItems;
  @Autowired private ShipTypeRepository shipTypes;
  @Autowired private PlatformTransactionManager transactionManager;
  @Autowired private MeterRegistry meterRegistry;

  @MockitoSpyBean private LiveSyncPublisher publisher;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(importService, jobRepository);
  }

  @Test
  void aHideOfAnItem_announcesTheItemsSectionOnce_andTheFrameGoesOutOnCommit() {
    GameItem item = item();
    P4kReviewCase review = openCase(P4kKind.ITEM, item.getId());
    clearInvocations(publisher);
    double before = adminRoomFrames();

    resolve(review, P4kReviewResolution.HIDE);

    assertThat(item.getP4kHiddenAt()).as("the review hides the item").isNotNull();
    assertThat(itemsAnnouncements()).isEqualTo(1);
    assertThat(adminRoomFrames()).as("nothing goes out before the commit").isEqualTo(before);
    TransactionSynchronizationManager.getSynchronizations()
        .forEach(TransactionSynchronization::afterCommit);
    assertThat(adminRoomFrames()).as("the commit publishes the room's frame").isEqualTo(before + 1);
  }

  @Test
  void aHideOfAnItem_tellsTheMembersCatalogueRoomOnCommit() {
    P4kReviewCase review = openCase(P4kKind.ITEM, item().getId());
    clearInvocations(publisher);

    resolve(review, P4kReviewResolution.HIDE);
    TransactionSynchronizationManager.getSynchronizations()
        .forEach(TransactionSynchronization::afterCommit);

    verify(publisher, atLeast(1))
        .publish(
            LiveSyncTopic.global(LiveSyncTopicClass.CATALOGUE),
            List.of(CatalogueLiveSync.CATALOGUE, CatalogueLiveSync.STARMAP));
  }

  @Test
  void aKeepOfAnItem_announcesNoItemsSection() {
    GameItem item = item();
    P4kReviewCase review = openCase(P4kKind.ITEM, item.getId());
    clearInvocations(publisher);

    resolve(review, P4kReviewResolution.KEEP);

    assertThat(item.getP4kHiddenAt()).isNull();
    assertThat(itemsAnnouncements()).isZero();
  }

  @Test
  void aHideOfAShip_announcesNoItemsSection() {
    ShipType ship = new ShipType();
    ship.setName("Review live-sync ship");
    ship.setClassName("Review_LiveSync_Ship_" + UUID.randomUUID());
    ship.setSourceSystems(GameItemSourceSystem.P4K);
    shipTypes.saveAndFlush(ship);
    P4kReviewCase review = openCase(P4kKind.SHIP, ship.getId());
    clearInvocations(publisher);

    resolve(review, P4kReviewResolution.HIDE);

    assertThat(ship.getP4kHiddenAt()).as("the review hides the ship type").isNotNull();
    assertThat(itemsAnnouncements()).isZero();
  }

  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void aHideThatRollsBack_publishesNothing() {
    TransactionTemplate rolledBack = new TransactionTemplate(transactionManager);
    rolledBack.executeWithoutResult(status -> {
      status.setRollbackOnly();
      P4kReviewCase review = openCase(P4kKind.ITEM, item().getId());
      clearInvocations(publisher);

      resolve(review, P4kReviewResolution.HIDE);

      assertThat(itemsAnnouncements()).as("the hide asked for the items section").isEqualTo(1);
    });

    verify(publisher, never()).publish(eq(ROOM), anyList());
  }

  /**
   * Resolves a case as the admin.
   *
   * @param review the open case
   * @param resolution keep or hide
   */
  private void resolve(@NotNull P4kReviewCase review, @NotNull P4kReviewResolution resolution) {
    reviewService.resolve(review.getId(), resolution, null, null, review.getVersion(), ADMIN);
  }

  /**
   * Stores a live game item.
   *
   * @return the item
   */
  @NotNull
  private GameItem item() {
    GameItem item = new GameItem();
    item.setName("Review live-sync item");
    item.setClassName("Review_LiveSync_Item_" + UUID.randomUUID());
    item.setKind(GameItemKind.GENERIC);
    item.setSourceSystems(GameItemSourceSystem.WIKI_ONLY);
    return gameItems.saveAndFlush(item);
  }

  /**
   * Opens a GUID-conflict case about a row, found by an APPLY of the fixture.
   *
   * @param kind the row's kind
   * @param rowId the row
   * @return the open case
   */
  @NotNull
  private P4kReviewCase openCase(@NotNull P4kKind kind, @NotNull UUID rowId) {
    UUID run = runs.apply(P4kTestCatalogues.fixtureBytes(), false).runId();
    P4kReviewCase review = new P4kReviewCase();
    review.setKind(kind);
    review.setGuid(UUID.randomUUID());
    review.setRowId(rowId);
    review.setReason(P4kReviewReason.GUID_CONFLICT);
    review.setFirstRunId(run);
    review.setLastRunId(run);
    return caseRepository.saveAndFlush(review);
  }

  /**
   * Counts the admin catalogue room's announcements that name the items section.
   *
   * @return the publisher calls for the room whose sections hold {@code items}
   */
  private long itemsAnnouncements() {
    ArgumentCaptor<List<String>> sections = ArgumentCaptor.captor();
    verify(publisher, atLeast(0)).publishAfterCommit(eq(ROOM), sections.capture());
    return sections.getAllValues().stream()
        .filter(named -> named.contains(CatalogueAdminLiveSync.ITEMS))
        .count();
  }

  /**
   * Counts the frames published into the admin catalogue room.
   *
   * @return the accepted publishes of the room so far
   */
  private double adminRoomFrames() {
    return meterRegistry
        .counter(
            LivesyncMetricNames.LIVESYNC_PUBLISH_ACCEPTED,
            LivesyncMetricNames.TAG_TOPIC_CLASS,
            LiveSyncTopicClass.CATALOGUE_ADMIN.metricLabel())
        .count();
  }
}
