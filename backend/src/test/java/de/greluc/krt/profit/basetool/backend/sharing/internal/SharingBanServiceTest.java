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

package de.greluc.krt.profit.basetool.backend.sharing.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.sharing.api.EndedShares;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCode;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCodes;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareLookup;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareTarget;
import de.greluc.krt.profit.basetool.backend.sharing.api.SharingBan;
import de.greluc.krt.profit.basetool.backend.sharing.api.SharingBans;
import de.greluc.krt.profit.basetool.backend.sharing.api.SharingProblemCode;
import de.greluc.krt.profit.basetool.backend.sharing.api.SharingRefusedException;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Covers the sharing ban over every kind of share (REQ-LOADOUT-042, REQ-LOADOUT-050). */
@SpringBootTest
@Transactional
class SharingBanServiceTest {

  @Autowired private SharingBans bans;
  @Autowired private ShareCodes shareCodes;
  @Autowired private ShareLookup lookup;
  @Autowired private SharingBanRepository rows;
  @Autowired private SharingBanUserReassignment reassignment;
  @Autowired private SharingUserReassignment shareReassignment;
  @Autowired private ApplicationContext context;
  @Autowired private JdbcTemplate jdbc;

  private HangarFixtures members;
  private UUID member;

  @BeforeEach
  void seed() {
    members = HangarFixtures.of(context).withTag("SharingBan" + UUID.randomUUID());
    member = members.user("member").getId();
  }

  @Test
  void aBan_endsTheSharesOfBothKinds_andRefusesNewOnes() {
    ShareTarget loadout = target(ShareKind.LOADOUT);
    ShareTarget route = target(ShareKind.ROUTE);
    shareCodes.share(loadout, member);
    shareCodes.share(target(ShareKind.LOADOUT), member);
    shareCodes.share(route, member);
    UUID other = members.user("other").getId();
    ShareTarget foreign = target(ShareKind.LOADOUT);
    ShareCode foreignCode = shareCodes.share(foreign, other);

    assertThat(bans.ban(member))
        .contains(new EndedShares(Map.of(ShareKind.LOADOUT, 2, ShareKind.ROUTE, 1)));

    assertThat(shareCodes.isBanned(member)).isTrue();
    assertThat(shareCodes.codeOf(loadout)).isEmpty();
    assertThat(shareCodes.codeOf(route)).isEmpty();
    for (ShareKind kind : ShareKind.values()) {
      assertThatThrownBy(() -> shareCodes.share(target(kind), member))
          .isInstanceOfSatisfying(
              SharingRefusedException.class,
              refusal ->
                  assertThat(refusal.getProblemCode())
                      .isEqualTo(SharingProblemCode.SHARING_BANNED));
    }
    assertThat(shareCodes.codeOf(foreign)).contains(foreignCode);
    assertThat(shareCodes.isBanned(other)).isFalse();
  }

  @Test
  void aSecondBan_changesNothing() {
    bans.ban(member);
    Instant since = since();

    assertThat(bans.ban(member)).isEmpty();
    assertThat(since()).isEqualTo(since);
  }

  @Test
  void afterLifting_anOldCodeStaysEnded_andANewShareWorks() {
    ShareTarget loadout = target(ShareKind.LOADOUT);
    ShareCode ended = shareCodes.share(loadout, member);
    bans.ban(member);

    assertThat(bans.lift(member)).isTrue();
    assertThat(bans.lift(member)).isFalse();

    assertThat(shareCodes.isBanned(member)).isFalse();
    assertThat(shareCodes.codeOf(loadout)).isEmpty();
    assertThatThrownBy(() -> lookup.open(ended.value(), member)).hasMessage("Share not found");
    assertThat(shareCodes.share(loadout, member)).isNotEqualTo(ended);
  }

  @Test
  void theBans_areListedByPage_theLatestFirst() {
    jdbc.update("DELETE FROM sharing_ban");
    UUID earlier = members.user("earlier").getId();
    ban(earlier, "2026-01-01T00:00:00Z");
    ban(member, "2026-02-01T00:00:00Z");

    assertThat(bans.list(PageRequest.of(0, 1)).getContent())
        .containsExactly(new SharingBan(member, Instant.parse("2026-02-01T00:00:00Z")));
    assertThat(bans.list(PageRequest.of(1, 1)).getContent())
        .extracting(SharingBan::memberId)
        .containsExactly(earlier);
    assertThat(bans.list(PageRequest.of(0, 1)).getTotalElements()).isEqualTo(2);
  }

  @Test
  void mergingABannedAccountIntoAFreeOne_bansTheSurvivor_andEndsWhatItShares() {
    UUID survivor = members.user("survivor").getId();
    ShareTarget shared = target(ShareKind.LOADOUT);
    shareCodes.share(shared, survivor);
    bans.ban(member);

    merge(member, survivor);

    assertThat(shareCodes.isBanned(survivor)).isTrue();
    assertThat(shareCodes.isBanned(member)).isFalse();
    assertThat(shareCodes.codeOf(shared)).isEmpty();
  }

  @Test
  void mergingAFreeAccountIntoABannedOne_endsTheSharesItBrings() {
    UUID survivor = members.user("survivor").getId();
    ShareTarget brought = target(ShareKind.ROUTE);
    shareCodes.share(brought, member);
    bans.ban(survivor);

    merge(member, survivor);

    assertThat(shareCodes.isBanned(survivor)).isTrue();
    assertThat(shareCodes.codeOf(brought)).isEmpty();
  }

  @Test
  void mergingTwoFreeAccounts_keepsTheirShares() {
    UUID survivor = members.user("survivor").getId();
    ShareTarget brought = target(ShareKind.LOADOUT);
    ShareCode code = shareCodes.share(brought, member);

    merge(member, survivor);

    assertThat(shareCodes.isBanned(survivor)).isFalse();
    assertThat(shareCodes.codeOf(brought)).contains(code);
  }

  @Test
  void deletingTheAccount_deletesTheBan() {
    bans.ban(member);

    jdbc.update("DELETE FROM app_user WHERE id = ?", member);

    assertThat(shareCodes.isBanned(member)).isFalse();
  }

  @Test
  void theBans_areCounted_fromZero() {
    jdbc.update("DELETE FROM sharing_ban");
    SimpleMeterRegistry registry = new SimpleMeterRegistry();
    SharingBusinessGauges gauges = new SharingBusinessGauges(rows);
    gauges.register(registry);
    assertThat(registry.get(SharingMetricNames.BANS).gauge().value()).isZero();

    bans.ban(member);
    gauges.sample();

    assertThat(registry.get(SharingMetricNames.BANS).gauge().value()).isEqualTo(1);
  }

  private void merge(UUID source, UUID target) {
    shareReassignment.reassign(source, target);
    reassignment.reassign(source, target);
  }

  private void ban(UUID banned, String since) {
    jdbc.update(
        "INSERT INTO sharing_ban (user_id, banned_at) VALUES (?, ?::timestamptz)", banned, since);
  }

  private Instant since() {
    return bans.list(PageRequest.of(0, 100)).stream()
        .filter(ban -> ban.memberId().equals(member))
        .findFirst()
        .orElseThrow()
        .since();
  }

  private static ShareTarget target(ShareKind kind) {
    return new ShareTarget(kind, UUID.randomUUID());
  }
}
