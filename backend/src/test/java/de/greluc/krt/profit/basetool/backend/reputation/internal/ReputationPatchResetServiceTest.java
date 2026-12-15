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

import static de.greluc.krt.profit.basetool.backend.reputation.internal.ReputationRoomFrames.UNITS_ROOM;
import static de.greluc.krt.profit.basetool.backend.reputation.internal.ReputationRoomFrames.atCommit;
import static de.greluc.krt.profit.basetool.backend.reputation.internal.ReputationRoomFrames.ownRoom;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doNothing;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.FactionReputation;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ReputationScope;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ReputationStanding;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.reputation.api.ReputationPatchReset;
import de.greluc.krt.profit.basetool.backend.reputation.api.ReputationResetCount;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * The reputation reset of a patch change against Postgres (REQ-PATCH-019): only the standings
 * stored before the live time go, one summary event records the reset, and the members' own rooms
 * and the unit room refresh after the commit.
 *
 * <p>The fixture's standings are dated decades back, so rows other classes leave behind, stored
 * when they ran, lie after the live time and stay out of the counts.
 */
@SpringBootTest
@Transactional
class ReputationPatchResetServiceTest {

  private static final Instant BEFORE = Instant.parse("2001-06-01T00:00:00Z");
  private static final Instant LIVE_AT = Instant.parse("2002-01-01T00:00:00Z");
  private static final Instant AFTER = Instant.parse("2003-06-01T00:00:00Z");
  private static final String EVENT = "REPUTATION_STANDINGS_RESET_BY_PATCH";
  private static final String LABEL = "4.4";

  private static final UUID ADA = UUID.fromString("7e5b0000-0000-4000-8000-0000000000d1");
  private static final UUID BOB = UUID.fromString("7e5b0000-0000-4000-8000-0000000000d2");
  private static final UUID CY = UUID.fromString("7e5b0000-0000-4000-8000-0000000000d3");

  @Autowired private ApplicationContext context;
  @Autowired private ReputationPatchReset reset;
  @Autowired private MemberReputationRepository repository;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  @MockitoSpyBean private LiveSyncPublisher publisher;

  private FactionReputation faction;
  private ReputationScope security;
  private ReputationScope hauling;
  private ReputationStanding neutral;

  @BeforeEach
  void seed() {
    ReputationFixtures fixtures = ReputationFixtures.of(context);
    neutral = fixtures.standing("Neutral");
    security = fixtures.scope("Security", neutral);
    hauling = fixtures.scope("Hauling", neutral);
    faction =
        fixtures.faction(
            "Crusader Security",
            fixtures.context(List.of(security.getId(), hauling.getId())),
            List.of());
    List.of(ADA, BOB, CY).forEach(fixtures::user);
    doNothing().when(publisher).publish(any(), anyList());
    clearInvocations(publisher);
  }

  @Test
  void theCount_takesOnlyTheStandingsStoredBeforeTheLiveTime_andWritesNothing() {
    seedStandings();

    assertThat(reset.countResettable(LIVE_AT)).isEqualTo(new ReputationResetCount(3, 2));
    assertThat(standingsOf(ADA, BOB, CY)).isEqualTo(5);
  }

  @Test
  void theReset_clearsTheEarlierStandings_auditsOnce_andRefreshesTheirHoldersAfterTheCommit() {
    seedStandings();
    UUID patchChange = UUID.randomUUID();

    ReputationResetCount cleared = reset.reset(LIVE_AT, patchChange, LABEL);

    assertThat(cleared).isEqualTo(new ReputationResetCount(3, 2));
    assertThat(standingsOf(ADA)).isZero();
    assertThat(standingsOf(BOB)).isEqualTo(1);
    assertThat(standingsOf(CY)).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT details FROM audit_event WHERE event_type = ? AND subject_id = ?",
                String.class,
                EVENT,
                patchChange))
        .contains("cleared")
        .contains("members")
        .contains(patchChange.toString());
    assertThat(atCommit(entityManager, publisher))
        .containsExactlyInAnyOrder(UNITS_ROOM, ownRoom(ADA), ownRoom(CY));
  }

  @Test
  void aResetWithNothingBeforeTheLiveTime_stillAuditsOnce_andAnnouncesNothing() {
    store(BOB, security, AFTER);
    UUID patchChange = UUID.randomUUID();

    assertThat(reset.reset(LIVE_AT, patchChange, LABEL)).isEqualTo(new ReputationResetCount(0, 0));
    assertThat(standingsOf(BOB)).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM audit_event WHERE event_type = ? AND subject_id = ?",
                Long.class,
                EVENT,
                patchChange))
        .isEqualTo(1L);
    assertThat(atCommit(entityManager, publisher)).isEmpty();
  }

  /**
   * Stores Ada's two standings and one of Cy's before the live time, Bob's and Cy's other one after
   * it.
   */
  private void seedStandings() {
    store(ADA, security, BEFORE);
    store(ADA, hauling, BEFORE);
    store(BOB, security, AFTER);
    store(CY, security, BEFORE);
    store(CY, hauling, AFTER);
  }

  /**
   * Stores a standing and dates its last change, past the entity's own timestamp.
   *
   * @param member the holder
   * @param scope the scope of the fixture's faction
   * @param storedAt when the standing was last stored
   */
  private void store(
      @NotNull UUID member, @NotNull ReputationScope scope, @NotNull Instant storedAt) {
    MemberReputation standing = new MemberReputation();
    standing.setUserId(member);
    standing.setFactionReputationId(faction.getId());
    standing.setScopeId(scope.getId());
    standing.setStandingId(neutral.getId());
    UUID id = repository.saveAndFlush(standing).getId();
    jdbc.update(
        "UPDATE member_reputation SET updated_at = ? WHERE id = ?", Timestamp.from(storedAt), id);
    entityManager.clear();
  }

  /**
   * Counts the standings the given members hold now.
   *
   * @param members the members
   * @return their standings in the database
   */
  private long standingsOf(UUID @NotNull ... members) {
    entityManager.flush();
    long total = 0;
    for (UUID member : members) {
      Long count =
          jdbc.queryForObject(
              "SELECT COUNT(*) FROM member_reputation WHERE user_id = ?", Long.class, member);
      total += count == null ? 0 : count;
    }
    return total;
  }
}
