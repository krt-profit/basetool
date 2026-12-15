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

package de.greluc.krt.profit.basetool.backend.reputation.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.livesync.api.LivesyncMetricNames;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembership;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipId;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitMembershipRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.SquadronRepository;
import de.greluc.krt.profit.basetool.backend.support.OrgUnitFixtures;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The unit reputation room on membership changes against Postgres (REQ-REP-007, REQ-ORG-033): a
 * committed join or leave of an org unit sends the room one frame, a rolled-back join and an edit
 * of a membership's flags send none.
 *
 * <p>Each write commits in a transaction of its own, and the test counts the frames the room
 * accepted, so a frame that left before the commit or for a rolled-back write shows.
 */
@SpringBootTest
class ReputationUnitMembershipLiveSyncIntegrationTest {

  @Autowired private TransactionTemplate transactions;
  @Autowired private UserRepository users;
  @Autowired private SquadronRepository squadrons;
  @Autowired private OrgUnitMembershipRepository memberships;
  @Autowired private MeterRegistry meterRegistry;

  private UUID memberId;
  private UUID unitId;

  @BeforeEach
  void seed() {
    String tag = UUID.randomUUID().toString();
    memberId = UUID.randomUUID();
    transactions.executeWithoutResult(_ -> {
      User user = new User();
      user.setId(memberId);
      user.setUsername("rep-unit-" + tag);
      users.save(user);
      unitId =
          OrgUnitFixtures.persistedSquadron(squadrons, "Rep unit " + tag, "RU" + tag, null).getId();
    });
  }

  @AfterEach
  void removeSeed() {
    transactions.executeWithoutResult(_ -> {
      memberships
          .findById(new OrgUnitMembershipId(memberId, unitId))
          .ifPresent(memberships::delete);
      memberships.flush();
      squadrons.deleteById(unitId);
      users.deleteById(memberId);
    });
  }

  @Test
  void aCommittedJoin_sendsTheUnitRoomOneFrame() {
    double before = unitRoomFrames();

    join();

    assertThat(unitRoomFrames()).isEqualTo(before + 1);
  }

  @Test
  void aCommittedLeave_sendsTheUnitRoomOneFrame() {
    join();
    double before = unitRoomFrames();

    transactions.executeWithoutResult(_ -> memberships.delete(membership()));

    assertThat(unitRoomFrames()).isEqualTo(before + 1);
  }

  @Test
  void aRolledBackJoin_sendsNoFrame() {
    double before = unitRoomFrames();

    transactions.executeWithoutResult(status -> {
      persistMembership();
      status.setRollbackOnly();
    });

    assertThat(unitRoomFrames()).isEqualTo(before);
    assertThat(memberships.findById(new OrgUnitMembershipId(memberId, unitId))).isEmpty();
  }

  @Test
  void anEditOfTheFlags_sendsNoFrame() {
    join();
    double before = unitRoomFrames();

    transactions.executeWithoutResult(_ -> membership().setLogistician(true));

    assertThat(unitRoomFrames()).isEqualTo(before);
    assertThat(membership().isLogistician()).isTrue();
  }

  /** Grants the member the unit in a committed transaction of its own. */
  private void join() {
    transactions.executeWithoutResult(_ -> persistMembership());
  }

  /** Persists the member's plain membership of the unit in the current transaction. */
  private void persistMembership() {
    OrgUnitFixtures.persistedMembership(
        memberships, users.findById(memberId).orElseThrow(), unitId);
  }

  /**
   * Reads the member's membership of the unit.
   *
   * @return the stored membership
   */
  private OrgUnitMembership membership() {
    return memberships.findById(new OrgUnitMembershipId(memberId, unitId)).orElseThrow();
  }

  /**
   * Reads the count of frames the unit reputation room accepted.
   *
   * @return the accepted-publish counter of the unit reputation room
   */
  private double unitRoomFrames() {
    return meterRegistry
        .counter(
            LivesyncMetricNames.LIVESYNC_PUBLISH_ACCEPTED,
            LivesyncMetricNames.TAG_TOPIC_CLASS,
            LiveSyncTopicClass.REPUTATION_UNITS.metricLabel())
        .count();
  }
}
