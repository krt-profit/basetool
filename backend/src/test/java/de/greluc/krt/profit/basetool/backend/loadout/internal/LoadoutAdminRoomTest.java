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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.loadout.api.LoadoutLabelRequest;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Transactional;

/** Covers what the administrators' page of reports and bans hears (REQ-LOADOUT-048). */
@SpringBootTest
@Transactional
class LoadoutAdminRoomTest {

  private static final LiveSyncTopic ROOM = LiveSyncTopic.global(LiveSyncTopicClass.LOADOUT_ADMIN);
  private static final List<String> REPORTS = List.of("reports");
  private static final List<String> BANS = List.of("bans");

  /** A write that changes what the page shows about a reported loadout. */
  private enum Change {
    SHARE_ENDED,
    DELETED,
    RENAMED,
    SHIP_GONE,
    OWNER_BANNED
  }

  @Autowired private LoadoutService loadouts;
  @Autowired private LoadoutShareService sharing;
  @Autowired private LoadoutRepository rows;
  @Autowired private ShipLoadoutEffects effects;
  @Autowired private SharingBanAdministration banning;
  @Autowired private LoadoutUserErasure erasure;
  @Autowired private LoadoutUserReassignment reassignment;
  @Autowired private ApplicationContext context;
  @MockitoSpyBean private LiveSyncPublisher publisher;

  private ReportableShare share;
  private User reporter;

  @BeforeEach
  void seed() {
    share = ReportableShare.of(context);
    reporter = share.member("reporter");
  }

  @ParameterizedTest
  @EnumSource
  void aChangeOfAReportedLoadout_reachesTheAdministrators(Change change) {
    report();

    apply(change);

    verify(publisher, atLeastOnce()).publishAfterCommit(ROOM, REPORTS);
  }

  @ParameterizedTest
  @EnumSource
  void aChangeOfALoadoutNobodyReported_doesNot(Change change) {
    clearInvocations(publisher);

    apply(change);

    verify(publisher, never()).publishAfterCommit(ROOM, REPORTS);
  }

  @Test
  void aReportedLoadoutWithoutAShare_isAnnouncedWhenItIsDeleted() {
    report();
    sharing.end(share.owner().getId(), share.loadout());
    clearInvocations(publisher);

    apply(Change.DELETED);

    verify(publisher).publishAfterCommit(ROOM, REPORTS);
  }

  @Test
  void theDeletionOfTheOwnerOrTheReporter_reachesTheAdministrators() {
    report();
    erasure.erase(reporter.getId(), UUID.randomUUID());
    verify(publisher).publishAfterCommit(ROOM, REPORTS);

    clearInvocations(publisher);
    erasure.erase(share.owner().getId(), UUID.randomUUID());
    verify(publisher, atLeastOnce()).publishAfterCommit(ROOM, REPORTS);
  }

  @Test
  void theDeletionOfAMemberWithoutReportsAndBan_saysNothing() {
    erasure.erase(reporter.getId(), UUID.randomUUID());

    verify(publisher, never()).publishAfterCommit(eq(ROOM), any());
  }

  @Test
  void theMergeOfAReportedMember_reachesTheAdministrators() {
    report();

    reassignment.reassign(share.owner().getId(), share.member("survivor").getId());

    verify(publisher).publishAfterCommit(ROOM, REPORTS);
    verify(publisher, never()).publishAfterCommit(ROOM, BANS);
  }

  @Test
  void aBanAndItsEnd_reachTheAdministrators() {
    clearInvocations(publisher);
    banning.set(reporter.getId());
    verify(publisher).publishAfterCommit(ROOM, BANS);

    clearInvocations(publisher);
    banning.lift(reporter.getId());
    verify(publisher).publishAfterCommit(ROOM, BANS);
  }

  @Test
  void aBanThatMovesWithAMerge_reachesTheAdministrators_andTheMembersPages() {
    banning.set(reporter.getId());
    clearInvocations(publisher);
    UUID survivor = share.member("survivor").getId();

    reassignment.reassign(reporter.getId(), survivor);

    verify(publisher).publishAfterCommit(ROOM, BANS);
    verify(publisher)
        .publishAfterCommit(
            LiveSyncTopic.of(LiveSyncTopicClass.LOADOUTS_OWN, survivor), List.of("loadouts"));
  }

  @Test
  void aBanThatGoesWithTheAccount_reachesTheAdministrators() {
    banning.set(reporter.getId());
    clearInvocations(publisher);

    erasure.erase(reporter.getId(), UUID.randomUUID());

    verify(publisher).publishAfterCommit(ROOM, BANS);
  }

  private void report() {
    share.report(reporter, null);
    clearInvocations(publisher);
  }

  private void apply(Change change) {
    UUID owner = share.owner().getId();
    UUID loadout = share.loadout();
    switch (change) {
      case SHARE_ENDED -> sharing.end(owner, loadout);
      case DELETED -> loadouts.delete(owner, loadout, null);
      case RENAMED ->
          loadouts.changeLabel(owner, loadout, new LoadoutLabelRequest("Harmless", null, 0L));
      case SHIP_GONE ->
          effects.shipsLeave(List.of(rows.findById(loadout).orElseThrow().getShipId()));
      case OWNER_BANNED -> banning.set(owner);
      case null -> throw new IllegalArgumentException("no change");
    }
  }
}
