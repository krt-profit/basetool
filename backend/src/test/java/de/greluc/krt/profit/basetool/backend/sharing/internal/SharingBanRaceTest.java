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
import static org.assertj.core.api.Assertions.catchThrowable;

import de.greluc.krt.profit.basetool.backend.identity.api.RoleRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.privacy.api.UserAccountMergeService;
import de.greluc.krt.profit.basetool.backend.privacy.api.UserDeletionService;
import de.greluc.krt.profit.basetool.backend.privacy.api.UserDeletionService.KeycloakPresenceCheck;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCodes;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareTarget;
import de.greluc.krt.profit.basetool.backend.sharing.api.SharingBans;
import de.greluc.krt.profit.basetool.backend.sharing.api.SharingRefusedException;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A share and a ban at the same time never leave a banned member with a running share, and neither
 * blocks a merge or a deletion of the member's account.
 */
@SpringBootTest
class SharingBanRaceTest {

  /** What a member or an administrator does about the member's sharing. */
  private enum SharingWrite {
    SHARE,
    BAN,
    LIFT
  }

  /** What happens to the member's account meanwhile. */
  private enum AccountChange {
    MERGED_AWAY,
    MERGED_INTO,
    DELETED
  }

  private static final int TIMEOUT_SECONDS = 30;

  @Autowired private ShareCodes shareCodes;
  @Autowired private SharingBans bans;
  @Autowired private SharingBanRepository banRows;
  @Autowired private UserRepository users;
  @Autowired private RoleRepository roles;
  @Autowired private UserAccountMergeService accountMerge;
  @Autowired private UserDeletionService accountDeletion;
  @Autowired private PlatformTransactionManager transactions;
  @Autowired private ApplicationContext context;
  @Autowired private JdbcTemplate jdbc;

  /** Removes the member with the share and the ban. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private final ShareTarget target = new ShareTarget(ShareKind.ROUTE, UUID.randomUUID());
  private UUID member;
  private UUID other;
  private UUID admin;

  @BeforeEach
  void seed() {
    HangarFixtures members =
        HangarFixtures.of(context)
            .withTag("BanRace" + UUID.randomUUID())
            .withCommitted(committed);
    member = members.user("member", user -> user.setInKeycloak(false)).getId();
    other = members.user("other").getId();
    admin =
        members
            .user("admin", user -> user.addRole(roles.findByCode(Roles.ADMIN).orElseThrow()))
            .getId();
  }

  @AfterEach
  void forgetTheDeletion() {
    jdbc.update("DELETE FROM erased_account WHERE id = ?", member);
  }

  @Test
  void aBanWaitsForAShareThatIsNotCommitted_andEndsIt() throws Exception {
    first(() -> shareCodes.share(target, member), () -> bans.ban(member));

    assertThat(shareCodes.isBanned(member)).isTrue();
    assertThat(shareCodes.codeOf(target)).isEmpty();
  }

  @Test
  void aShareWaitsForABanThatIsNotCommitted_andIsRefused() throws Exception {
    Throwable refusal = first(() -> bans.ban(member), () -> shareCodes.share(target, member));

    assertThat(refusal).isInstanceOf(SharingRefusedException.class);
    assertThat(shareCodes.codeOf(target)).isEmpty();
  }

  @ParameterizedTest
  @MethodSource("everyWriteWithEveryAccountChange")
  void aMergeOrDeletionWaitsForASharingWrite_andBothComplete(
      SharingWrite write, AccountChange change) throws Exception {
    if (write == SharingWrite.LIFT) {
      bans.ban(member);
    }

    Throwable failure = first(() -> lock(write), () -> apply(change), () -> write(write));

    assertThat(failure).isNull();
    boolean remains = change != AccountChange.DELETED;
    UUID survivor = change == AccountChange.MERGED_AWAY ? other : member;
    assertThat(shareCodes.codeOf(target).isPresent())
        .isEqualTo(remains && write == SharingWrite.SHARE);
    assertThat(shareCodes.isBanned(survivor)).isEqualTo(remains && write == SharingWrite.BAN);
    assertThat(users.existsById(member)).isEqualTo(remains);
  }

  private static Stream<Arguments> everyWriteWithEveryAccountChange() {
    return Arrays.stream(SharingWrite.values())
        .flatMap(write ->
            Arrays.stream(AccountChange.values()).map(change -> Arguments.of(write, change)));
  }

  /** Takes the lock a sharing write starts with, so that the write itself can follow later. */
  private void lock(SharingWrite write) {
    if (write == SharingWrite.SHARE) {
      shareCodes.lockForShare(member);
    } else {
      banRows.lockForBan(member.hashCode());
    }
  }

  private void write(SharingWrite write) {
    switch (write) {
      case SHARE -> shareCodes.share(target, member);
      case BAN -> bans.ban(member);
      case LIFT -> bans.lift(member);
      case null -> throw new IllegalArgumentException("no write");
    }
  }

  private void apply(AccountChange change) {
    switch (change) {
      case MERGED_AWAY -> accountMerge.merge(member, other, admin);
      case MERGED_INTO -> accountMerge.merge(other, member, admin);
      case DELETED ->
          accountDeletion.deleteUser(
              member, KeycloakPresenceCheck.WAIVED_CALLER_REMOVES_THE_KEYCLOAK_USER);
      case null -> throw new IllegalArgumentException("no change");
    }
  }

  private Throwable first(Runnable holder, Runnable waiter) throws Exception {
    return first(holder, waiter, () -> {});
  }

  /**
   * Runs two writes whose second starts while the first is not committed yet.
   *
   * @param holder the write that is held open until the other one waits for it
   * @param waiter the write that starts meanwhile
   * @param rest what the first write does once the other one waits
   * @return what the second write threw, or {@code null}
   */
  private Throwable first(Runnable holder, Runnable waiter, Runnable rest) throws Exception {
    CountDownLatch written = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
      Future<?> holding =
          pool.submit(() ->
              new TransactionTemplate(transactions)
                  .executeWithoutResult(_ -> {
                    holder.run();
                    written.countDown();
                    await(release);
                    rest.run();
                  }));
      try {
        assertThat(written.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
        Future<Throwable> waiting = pool.submit(() -> catchThrowable(waiter::run));
        Awaitility.await().atMost(TIMEOUT_SECONDS, TimeUnit.SECONDS).until(this::someoneWaits);
        release.countDown();
        holding.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        return waiting.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
      } finally {
        release.countDown();
      }
    }
  }

  private boolean someoneWaits() {
    Long waiting =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM pg_locks WHERE locktype = 'advisory' AND NOT granted"
                + " AND classid = ? AND objid::bigint = ?",
            Long.class,
            SharingBanRepository.MEMBER_SHARING_LOCK_SPACE,
            Integer.toUnsignedLong(member.hashCode()));
    return waiting != null && waiting > 0;
  }

  private static void await(CountDownLatch latch) {
    try {
      assertThat(latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(interrupted);
    }
  }
}
