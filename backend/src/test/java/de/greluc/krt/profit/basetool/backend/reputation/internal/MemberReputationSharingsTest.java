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

import static de.greluc.krt.profit.basetool.backend.reputation.internal.ReputationUnitRoomFrames.UNITS_ROOM;
import static de.greluc.krt.profit.basetool.backend.reputation.internal.ReputationUnitRoomFrames.atCommit;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doNothing;

import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * A member's Kartell-wide reputation sharing against Postgres (REQ-REP-008): off without a row,
 * stored, audited and announced to the unit room after the commit on a change, untouched by a write
 * that keeps the value, and guarded by its version.
 */
@SpringBootTest
@Transactional
class MemberReputationSharingsTest {

  private static final UUID MEMBER = UUID.fromString("7e5b0000-0000-4000-8000-0000000000c1");
  private static final String EVENT = "REPUTATION_SHARING_CHANGED";

  @Autowired private ApplicationContext context;
  @Autowired private MemberReputationSharings sharings;
  @Autowired private MemberReputationSharingRepository repository;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  @MockitoSpyBean private LiveSyncPublisher publisher;

  @BeforeEach
  void seed() {
    ReputationFixtures.of(context).user(MEMBER);
    doNothing().when(publisher).publish(any(), anyList());
    clearInvocations(publisher);
  }

  @Test
  void aMemberWithoutARow_readsOff_andAnOffWriteStoresNothing() {
    assertThat(sharings.view(MEMBER)).isEqualTo(new MemberReputationSharingDto(false, 0L));

    MemberReputationSharingDto kept =
        sharings.update(MEMBER, new MemberReputationSharingRequest(false, 0L));

    assertThat(kept).isEqualTo(new MemberReputationSharingDto(false, 0L));
    assertThat(repository.findById(MEMBER)).isEmpty();
    assertThat(events()).isZero();
    assertThat(atCommit(entityManager, publisher)).isEmpty();
  }

  @Test
  void aChange_isStoredAndAudited_andAnnouncesTheUnitRoomOnce_afterTheCommit() {
    MemberReputationSharingDto stored =
        sharings.update(MEMBER, new MemberReputationSharingRequest(true, 0L));

    assertThat(stored.shareGlobally()).isTrue();
    assertThat(sharings.view(MEMBER)).isEqualTo(stored);
    assertThat(sharings.userIdsSharingGlobally()).contains(MEMBER);
    assertThat(events()).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT details FROM audit_event WHERE target_user_id = ? AND event_type = ?",
                String.class,
                MEMBER,
                EVENT))
        .contains("enabled")
        .contains("true");
    assertThat(atCommit(entityManager, publisher)).containsExactly(UNITS_ROOM);
  }

  @Test
  void aWriteThatKeepsTheValue_storesAuditsAndAnnouncesNothing() {
    MemberReputationSharing row = stored(true);
    long version = row.getVersion();

    MemberReputationSharingDto kept =
        sharings.update(MEMBER, new MemberReputationSharingRequest(true, version));

    assertThat(kept).isEqualTo(new MemberReputationSharingDto(true, version));
    assertThat(events()).isZero();
    assertThat(atCommit(entityManager, publisher)).isEmpty();
  }

  @Test
  void aStaleVersion_conflicts_andLeavesTheChoiceAsItWas() {
    MemberReputationSharing row = stored(true);
    long stale = row.getVersion() + 1;

    assertThatThrownBy(
            () -> sharings.update(MEMBER, new MemberReputationSharingRequest(false, stale)))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);

    assertThat(sharings.userIdsSharingGlobally()).contains(MEMBER);
    assertThat(events()).isZero();
  }

  @Test
  void aSwitchOff_dropsTheMemberFromTheSharers() {
    long before = stored(true).getVersion();

    MemberReputationSharingDto off =
        sharings.update(MEMBER, new MemberReputationSharingRequest(false, before));

    assertThat(off.shareGlobally()).isFalse();
    assertThat(off.version()).isGreaterThan(before);
    assertThat(sharings.userIdsSharingGlobally()).doesNotContain(MEMBER);
    assertThat(events()).isEqualTo(1);
  }

  /**
   * Stores the member's choice past the service, so it audits and announces nothing.
   *
   * @param shareGlobally the stored value
   * @return the stored, flushed row
   */
  private @NotNull MemberReputationSharing stored(boolean shareGlobally) {
    MemberReputationSharing row = new MemberReputationSharing();
    row.setId(MEMBER);
    row.setShareGlobally(shareGlobally);
    return repository.saveAndFlush(row);
  }

  /**
   * Counts the member's sharing audit rows.
   *
   * @return the number of {@code REPUTATION_SHARING_CHANGED} rows targeting the member
   */
  private int events() {
    entityManager.flush();
    Integer count =
        jdbc.queryForObject(
            "SELECT count(*) FROM audit_event WHERE target_user_id = ? AND event_type = ?",
            Integer.class,
            MEMBER,
            EVENT);
    return count == null ? 0 : count;
  }
}
