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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCode;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCodes;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareTarget;
import de.greluc.krt.profit.basetool.backend.sharing.api.SharingBans;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import de.greluc.krt.profit.basetool.backend.support.StatementCounter;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Covers handing out and ending share codes (REQ-TRADE-088, REQ-LOADOUT-037, REQ-LOADOUT-040). */
@SpringBootTest
@Transactional
class ShareCodeServiceTest {

  @Autowired private ShareCodes shareCodes;
  @Autowired private ShareRepository shares;
  @Autowired private SharingBanRepository bans;
  @Autowired private SharingBans sharingBans;
  @Autowired private EntityManager entityManager;
  @Autowired private ApplicationContext context;
  @Autowired private JdbcTemplate jdbc;

  private UUID owner;
  private ShareTarget loadout;

  @BeforeEach
  void seed() {
    owner = HangarFixtures.of(context).withTag("ShareCode").user("owner").getId();
    loadout = new ShareTarget(ShareKind.LOADOUT, UUID.randomUUID());
  }

  @Test
  void sharingASharedTargetAgain_givesTheSameCode() {
    ShareCode code = shareCodes.share(loadout, owner);

    assertThat(shareCodes.share(loadout, owner)).isEqualTo(code);
    assertThat(shareCodes.codeOf(loadout)).contains(code);
  }

  @Test
  void theCodesOfManyTargets_areReadWithOneQuery_andOnlyOfTheirKind() throws Exception {
    ShareTarget other = new ShareTarget(ShareKind.LOADOUT, UUID.randomUUID());
    ShareTarget route = new ShareTarget(ShareKind.ROUTE, UUID.randomUUID());
    ShareCode code = shareCodes.share(loadout, owner);
    ShareCode otherCode = shareCodes.share(other, owner);
    shareCodes.share(route, owner);
    List<UUID> targets = List.of(loadout.id(), other.id(), route.id(), UUID.randomUUID());

    StatementCounter.Measured<Map<UUID, ShareCode>> read =
        StatementCounter.measured(() -> shareCodes.codesOf(ShareKind.LOADOUT, targets));

    assertThat(read.result())
        .containsOnly(Map.entry(loadout.id(), code), Map.entry(other.id(), otherCode));
    assertThat(read.statements()).isEqualTo(1);
    assertThat(shareCodes.codesOf(ShareKind.LOADOUT, List.of())).isEmpty();
  }

  @Test
  void anEndedShare_hasNoCode_andANewShareGetsANewOne() {
    ShareCode first = shareCodes.share(loadout, owner);

    assertThat(shareCodes.end(loadout)).isTrue();

    assertThat(shareCodes.codeOf(loadout)).isEmpty();
    assertThat(shareCodes.end(loadout)).isFalse();
    assertThat(shareCodes.share(loadout, owner)).isNotEqualTo(first);
  }

  @Test
  void aShareHasAnIdOfItsOwn_thatEndsWithIt() {
    ShareTarget route = new ShareTarget(ShareKind.ROUTE, UUID.randomUUID());
    shareCodes.share(loadout, owner);
    shareCodes.share(route, owner);

    Map<UUID, UUID> first = shareCodes.shareIdsOf(ShareKind.LOADOUT, owner);
    assertThat(first).containsOnlyKeys(loadout.id());
    UUID id = first.get(loadout.id());
    assertThat(id).isNotEqualTo(loadout.id());
    assertThat(shareCodes.shareIdsOf(ShareKind.LOADOUT, List.of(loadout.id(), route.id())))
        .isEqualTo(first);
    assertThat(shareCodes.shareIdsOf(ShareKind.LOADOUT, List.of())).isEmpty();
    assertThat(shareCodes.runs(ShareKind.LOADOUT, id)).isTrue();
    assertThat(shareCodes.runs(ShareKind.ROUTE, id)).isFalse();

    shareCodes.end(loadout);
    shareCodes.share(loadout, owner);

    assertThat(shareCodes.runs(ShareKind.LOADOUT, id)).isFalse();
    assertThat(shareCodes.shareIdsOf(ShareKind.LOADOUT, owner)).doesNotContainValue(id);
  }

  @ParameterizedTest
  @EnumSource
  void noStatementOfThisModule_detachesTheEntitiesOfItsCaller(ShareKind kind) {
    HangarFixtures hangar = HangarFixtures.of(context).withTag("ShareManaged" + kind);
    User member = hangar.user("member");
    Ship held = hangar.ship(member, hangar.shipType("Gladius", true));
    UUID id = member.getId();
    ShareTarget target = new ShareTarget(kind, UUID.randomUUID());
    List<Runnable> writes =
        List.of(
            () -> shareCodes.end(target),
            () -> shareCodes.endAll(kind, List.of(target.id())),
            () -> shareCodes.endAll(kind, id),
            () -> sharingBans.ban(id),
            () -> sharingBans.lift(id));

    for (Runnable write : writes) {
      if (!shareCodes.isBanned(id)) {
        shareCodes.share(target, id);
      }
      write.run();
      assertThat(entityManager.contains(held)).isTrue();
    }

    held.setName("Written later");
    entityManager.flush();
    assertThat(
            jdbc.queryForObject("SELECT name FROM ship WHERE id = ?", String.class, held.getId()))
        .isEqualTo("Written later");
  }

  @Test
  void aCodeThatWasEverIssued_isDrawnAgainWithoutBeingUsed() {
    ShareCode ended = shareCodes.share(loadout, owner);
    shareCodes.end(loadout);
    ShareCode running =
        shareCodes.share(new ShareTarget(ShareKind.ROUTE, UUID.randomUUID()), owner);
    ShareCode unused = new ShareCodeGenerator().draw();
    ShareCodeGenerator generator = mock(ShareCodeGenerator.class);
    when(generator.draw()).thenReturn(ended, running, unused);

    assertThat(new ShareCodeService(shares, generator, bans).share(loadout, owner))
        .isEqualTo(unused);
  }

  @Test
  void aSourceThatOnlyRepeatsItself_isGivenUp() {
    ShareCode running =
        shareCodes.share(new ShareTarget(ShareKind.ROUTE, UUID.randomUUID()), owner);
    ShareCodeGenerator generator = mock(ShareCodeGenerator.class);
    when(generator.draw()).thenReturn(running);
    ShareCodeService service = new ShareCodeService(shares, generator, bans);

    assertThatThrownBy(() -> service.share(loadout, owner))
        .isInstanceOf(IllegalStateException.class)
        .message()
        .doesNotContain(running.value());
  }

  @Test
  void deletingTheAccount_endsItsShares_andKeepsTheCodeUsed() {
    ShareCode code = shareCodes.share(loadout, owner);

    jdbc.update("DELETE FROM app_user WHERE id = ?", owner);

    assertThat(count("share_code", code)).isZero();
    assertThat(count("issued_share_code", code)).isEqualTo(1);
  }

  private long count(String table, ShareCode code) {
    return jdbc.queryForObject(
        "SELECT COUNT(*) FROM " + table + " WHERE code = ?", Long.class, code.value());
  }
}
