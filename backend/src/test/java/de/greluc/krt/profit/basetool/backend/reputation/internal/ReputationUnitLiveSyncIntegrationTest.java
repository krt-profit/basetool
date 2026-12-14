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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.FactionReputation;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ReputationScope;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ReputationStanding;
import de.greluc.krt.profit.basetool.backend.identity.api.events.AccountErasedEvent;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopicClass;
import de.greluc.krt.profit.basetool.backend.privacy.api.UserAccountMergeService;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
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
 * The unit reputation room against Postgres (REQ-REP-007): a set, a clear, a merge that moves
 * standings and an erased account each announce {@code standings} once, after the commit, while a
 * write that keeps the standing and a merge without standings announce nothing. Also reads the
 * holdings the overview counts.
 *
 * <p>Runs in a rolled-back transaction and plays the commit for the live-sync frames alone, so a
 * frame that went out before the commit, which a rolled-back write would still have sent, fails.
 * The publisher collects one transaction's frames, so each test runs one announcing action and
 * seeds what it starts from through the repository.
 */
@SpringBootTest
@Transactional
class ReputationUnitLiveSyncIntegrationTest {

  private static final UUID MEMBER = UUID.fromString("7e5b0000-0000-4000-8000-0000000000b1");
  private static final UUID OTHER = UUID.fromString("7e5b0000-0000-4000-8000-0000000000b2");
  private static final UUID ADMIN = UUID.fromString("7e5b0000-0000-4000-8000-0000000000b3");
  private static final String UNITS_ROOM =
      LiveSyncTopic.global(LiveSyncTopicClass.REPUTATION_UNITS).canonical();

  @Autowired private ApplicationContext context;
  @Autowired private MemberReputationService service;
  @Autowired private MemberReputationRepository repository;
  @Autowired private UserAccountMergeService mergeService;
  @Autowired private EntityManager entityManager;

  @MockitoSpyBean private LiveSyncPublisher publisher;

  private ReputationStanding neutral;
  private ReputationStanding friendly;
  private ReputationScope scope;
  private FactionReputation faction;

  @BeforeEach
  void seed() {
    ReputationFixtures fixtures = ReputationFixtures.of(context);
    fixtures.user(MEMBER);
    fixtures.user(OTHER);
    fixtures.user(ADMIN);
    neutral = fixtures.standing("Neutral");
    friendly = fixtures.standing("Friendly");
    scope = fixtures.scope("Rep Room Scope", neutral, friendly);
    faction =
        fixtures.faction("Rep Room Guild", fixtures.context(List.of(scope.getId())), List.of());
    doNothing().when(publisher).publish(any(), anyList());
    clearInvocations(publisher);
  }

  @Test
  void aSet_announcesTheUnitRoomOnce_afterTheCommit() {
    set(MEMBER, neutral, null);

    assertThat(unitRoomsAtCommit()).containsExactly(UNITS_ROOM);
  }

  @Test
  void aClear_announcesTheUnitRoomOnce_afterTheCommit() {
    MemberReputation stored = stored(MEMBER, neutral);

    service.clear(
        MEMBER, faction.getId(), scope.getId(), Objects.requireNonNull(stored.getVersion()));

    assertThat(unitRoomsAtCommit()).containsExactly(UNITS_ROOM);
  }

  @Test
  void aWriteThatKeepsTheStanding_announcesNothing() {
    MemberReputation stored = stored(MEMBER, neutral);

    set(MEMBER, neutral, stored.getVersion());

    assertThat(unitRoomsAtCommit()).isEmpty();
  }

  @Test
  void aMergeThatMovesStandings_announcesTheUnitRoom() {
    stored(OTHER, friendly);

    mergeService.merge(OTHER, MEMBER, ADMIN);

    assertThat(unitRoomsAtCommit()).containsExactly(UNITS_ROOM);
    assertThat(repository.findByUserId(MEMBER))
        .extracting(MemberReputation::getStandingId)
        .containsExactly(friendly.getId());
  }

  @Test
  void aMergeWithoutStandings_announcesNothing() {
    mergeService.merge(OTHER, MEMBER, ADMIN);

    assertThat(unitRoomsAtCommit()).isEmpty();
  }

  @Test
  void anErasedAccount_announcesTheUnitRoom() {
    context.publishEvent(new AccountErasedEvent(MEMBER));

    assertThat(unitRoomsAtCommit()).containsExactly(UNITS_ROOM);
  }

  @Test
  void theHoldingQueries_readTheStandingsAsIds_forTheGivenMembersOrForAll() {
    stored(MEMBER, neutral);
    stored(OTHER, friendly);
    MemberReputationHolding member =
        new MemberReputationHolding(MEMBER, faction.getId(), scope.getId(), neutral.getId());
    MemberReputationHolding other =
        new MemberReputationHolding(OTHER, faction.getId(), scope.getId(), friendly.getId());

    assertThat(repository.findHoldingsByUserIdIn(Set.of(MEMBER))).containsExactly(member);
    assertThat(repository.findAllHoldings()).contains(member, other);
  }

  /**
   * Sets a standing of the guild's scope through the service.
   *
   * @param userId the member
   * @param standing the standing
   * @param version the version last seen, or {@code null}
   */
  private void set(
      @NotNull UUID userId, @NotNull ReputationStanding standing, @Nullable Long version) {
    service.set(
        userId,
        faction.getId(),
        scope.getId(),
        new MemberReputationSetRequest(standing.getId(), version));
  }

  /**
   * Stores a standing of the guild's scope past the service, so it announces nothing.
   *
   * @param userId the member
   * @param standing the standing
   * @return the stored, flushed row
   */
  private @NotNull MemberReputation stored(
      @NotNull UUID userId, @NotNull ReputationStanding standing) {
    MemberReputation row = new MemberReputation();
    row.setUserId(userId);
    row.setFactionReputationId(faction.getId());
    row.setScopeId(scope.getId());
    row.setStandingId(standing.getId());
    return repository.saveAndFlush(row);
  }

  /**
   * Checks that no frame left before the commit, then plays the commit of the live-sync frames
   * alone.
   *
   * @return the canonical unit reputation rooms published with {@code standings}, with repeats
   */
  private @NotNull List<String> unitRoomsAtCommit() {
    entityManager.flush();
    verify(publisher, never()).publish(any(), anyList());
    TransactionSynchronizationManager.getSynchronizations().stream()
        .filter(sync -> sync.getClass().getEnclosingClass() == LiveSyncPublisher.class)
        .forEach(TransactionSynchronization::afterCommit);
    ArgumentCaptor<LiveSyncTopic> topics = ArgumentCaptor.forClass(LiveSyncTopic.class);
    verify(publisher, atLeast(0))
        .publish(topics.capture(), eq(List.of(ReputationUnitLiveSync.STANDINGS)));
    return topics.getAllValues().stream()
        .filter(topic -> topic.topicClass() == LiveSyncTopicClass.REPUTATION_UNITS)
        .map(LiveSyncTopic::canonical)
        .toList();
  }
}
