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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.livesync.api.LivesyncMetricNames;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * An open admin items page hears of a P4K APPLY that wrote an item, once and after the commit, and
 * of none that wrote no item (REQ-P4K-048, REQ-FE-015).
 */
@SpringBootTest
@Transactional
class P4kApplyItemsLiveSyncTest {

  private static final LiveSyncTopic ROOM =
      LiveSyncTopic.global(LiveSyncTopicClass.CATALOGUE_ADMIN);

  @Autowired private P4kImportService importService;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private MeterRegistry meterRegistry;

  @MockitoSpyBean private LiveSyncPublisher publisher;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(importService, jobRepository);
    clearInvocations(publisher);
  }

  @Test
  void anApplyThatAddsItems_announcesTheItemsSectionOnce_andTheFrameSurvivesTheWhitelist() {
    P4kImportResultDto result = runs.apply(P4kTestCatalogues.fixtureBytes(), true);

    assertThat(result.items().created()).as("the APPLY adds the fixture's items").isPositive();
    assertThat(itemsAnnouncements()).isEqualTo(1);

    double before = adminRoomFrames();
    TransactionSynchronizationManager.getSynchronizations()
        .forEach(TransactionSynchronization::afterCommit);
    assertThat(adminRoomFrames()).as("the commit publishes the room's frame").isEqualTo(before + 1);
  }

  @Test
  void anApplyThatWritesNoItem_announcesNoItemsSection() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), true);
    clearInvocations(publisher);

    P4kImportResultDto again = runs.apply(P4kTestCatalogues.fixtureBytes(), true);

    assertThat(again.items().created()).as("the second APPLY adds no item").isZero();
    assertThat(again.items().enriched()).as("the second APPLY changes no item").isZero();
    assertThat(itemsAnnouncements()).isZero();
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
