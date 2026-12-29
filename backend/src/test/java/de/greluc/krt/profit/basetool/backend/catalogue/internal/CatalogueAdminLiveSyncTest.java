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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncFanout;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The admin starmap, shops, items, P4K import and loaner matrix pages hear of a change through the
 * admin catalogue room, in the section of the page that lists it (REQ-FE-010, REQ-FE-015).
 */
class CatalogueAdminLiveSyncTest {

  private static final LiveSyncTopic ROOM =
      LiveSyncTopic.global(LiveSyncTopicClass.CATALOGUE_ADMIN);

  private static final LiveSyncTopic MEMBERS_ROOM =
      LiveSyncTopic.global(LiveSyncTopicClass.CATALOGUE);

  private LiveSyncPublisher publisher;
  private CatalogueAdminLiveSync liveSync;

  @BeforeEach
  void setUp() {
    publisher = mock(LiveSyncPublisher.class);
    liveSync = new CatalogueAdminLiveSync(publisher, new CatalogueLiveSync(publisher));
  }

  @Test
  void aStarmapChange_announcesTheStarmapSectionToAdminsAndMembersAfterCommit() {
    liveSync.starmapChanged();

    verify(publisher).publishAfterCommit(ROOM, List.of("starmap"));
    verify(publisher).publishAfterCommit(MEMBERS_ROOM, List.of("starmap"));
    verifyNoMoreInteractions(publisher);
  }

  @Test
  void aPlaceLinkChange_announcesTheReviewSectionToAdminsAndTheStarmapToMembersToo() {
    liveSync.starmapLinksChanged();

    verify(publisher).publishAfterCommit(ROOM, List.of("starmap", "review"));
    verify(publisher).publishAfterCommit(MEMBERS_ROOM, List.of("starmap"));
    verifyNoMoreInteractions(publisher);
  }

  @Test
  void aDismissedStorageProposal_staysWithTheAdmins() {
    liveSync.storageProposalsChanged();

    verify(publisher).publishAfterCommit(ROOM, List.of("starmap"));
    verifyNoMoreInteractions(publisher);
  }

  @Test
  void aStarmapChange_reachesTheMembersRoomUnclipped() {
    LiveSyncFanout fanout = mock(LiveSyncFanout.class);

    new CatalogueLiveSync(new LiveSyncPublisher(fanout, new SimpleMeterRegistry()))
        .starmapChanged();

    verify(fanout).publish(MEMBERS_ROOM, List.of("starmap"));
  }

  @Test
  void aShopLinkChange_announcesTheShopsAndReviewSectionsToAdminsAndTheStarmapToMembers() {
    liveSync.shopsChanged();

    verify(publisher).publishAfterCommit(ROOM, List.of("shops", "review"));
    verify(publisher).publishAfterCommit(MEMBERS_ROOM, List.of("starmap"));
  }

  @Test
  void anItemsChange_announcesTheItemsSectionAfterCommit() {
    liveSync.itemsChanged();

    verify(publisher).publishAfterCommit(ROOM, List.of("items"));
    verifyNoMoreInteractions(publisher);
  }

  @Test
  void anItemsChange_reachesTheFanoutUnclipped() {
    LiveSyncFanout fanout = mock(LiveSyncFanout.class);
    LiveSyncPublisher toFanout = new LiveSyncPublisher(fanout, new SimpleMeterRegistry());
    CatalogueAdminLiveSync realPublishing =
        new CatalogueAdminLiveSync(toFanout, new CatalogueLiveSync(toFanout));

    realPublishing.itemsChanged();

    verify(fanout).publish(ROOM, List.of("items"));
    verifyNoMoreInteractions(fanout);
  }

  @Test
  void aFactionLinkChange_announcesTheFactionsAndReviewSectionsAfterCommit() {
    liveSync.factionsChanged();

    verify(publisher).publishAfterCommit(ROOM, List.of("factions", "review"));
  }

  @Test
  void anApply_announcesTheStarmapShopsFactionsRunsReviewScmdbAndCorrectionsSectionsInOneFrame() {
    liveSync.applied();

    verify(publisher)
        .publishAfterCommit(
            ROOM,
            List.of("starmap", "shops", "factions", "runs", "review", "scmdb", "corrections"));
    verifyNoMoreInteractions(publisher);
  }

  @Test
  void anScmdbChange_announcesTheScmdbAndCorrectionsSectionsAfterCommit() {
    liveSync.scmdbChanged();

    verify(publisher).publishAfterCommit(ROOM, List.of("scmdb", "corrections"));
    verifyNoMoreInteractions(publisher);
  }

  @Test
  void aCorrectionChange_announcesTheCorrectionsSectionAfterCommit() {
    liveSync.correctionsChanged();

    verify(publisher).publishAfterCommit(ROOM, List.of("corrections"));
    verifyNoMoreInteractions(publisher);
  }

  @Test
  void onlyAnAppliedMarkerReachesTheMemberCatalogue() {
    P4kCorrection item =
        P4kTestCorrections.curators(P4kKind.ITEM, UUID.randomUUID(), "grade", null, "2");
    liveSync.markerChanged(item);
    item.setLastAppliedRunId(UUID.randomUUID());
    liveSync.markerChanged(item);
    item.setLastSeenRawValue("3");
    liveSync.markerChanged(item);
    item.setKind(P4kKind.CONTRACT);
    liveSync.markerChanged(item);

    verify(publisher).publishAfterCommit(MEMBERS_ROOM, List.of("catalogue"));
    verifyNoMoreInteractions(publisher);
  }

  @Test
  void aReviewResolution_announcesTheReviewSectionAfterCommit() {
    liveSync.reviewChanged();

    verify(publisher).publishAfterCommit(ROOM, List.of("review"));
    verifyNoMoreInteractions(publisher);
  }

  @Test
  void theRoomAdmitsExactlyThePageSections() {
    assertThat(LiveSyncTopicClass.CATALOGUE_ADMIN.allowedSections())
        .containsExactlyInAnyOrder(
            CatalogueAdminLiveSync.STARMAP,
            CatalogueAdminLiveSync.SHOPS,
            CatalogueAdminLiveSync.FACTIONS,
            CatalogueAdminLiveSync.ITEMS,
            CatalogueAdminLiveSync.RUNS,
            CatalogueAdminLiveSync.REVIEW,
            CatalogueAdminLiveSync.SCMDB,
            CatalogueAdminLiveSync.CORRECTIONS,
            "blueprint-aliases",
            CatalogueAdminLiveSync.LOANER_REVISIONS,
            CatalogueAdminLiveSync.LOANER_TEXTS,
            CatalogueAdminLiveSync.LOANER_PAIRS);
  }

  @Test
  void aLoanerMatrixChange_announcesEveryTabOfTheMatrixPageInOneFrame() {
    liveSync.loanerMatrixChanged();

    verify(publisher)
        .publishAfterCommit(ROOM, List.of("loaner-revisions", "loaner-texts", "loaner-pairs"));
    verifyNoMoreInteractions(publisher);
  }
}
