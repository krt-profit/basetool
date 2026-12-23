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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

/** A member's stop overheads on PostgreSQL, with committed transactions (REQ-TRADE-027). */
@SpringBootTest
class MemberStopOverheadsIntegrationTest {

  private static final KindMinutes NOTHING = new KindMinutes(null, null, null, null);

  @Autowired private MemberStopOverheadsService service;
  @Autowired private UserRepository users;

  /** Removes the accounts each test commits, with their overheads. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  @Test
  @DisplayName(
      "an override counts for its member only and leaves the other kinds at their defaults")
  void anOverrideCountsForItsMemberOnly() {
    UUID member = member();
    UUID other = member();

    service.replace(member, request(0, new KindMinutes(null, null, 3, null)));

    assertThat(service.effective(member).overheadSeconds(LocationKind.CITY)).isEqualTo(180);
    assertThat(service.effective(member).overheadSeconds(LocationKind.OUTPOST)).isEqualTo(300);
    assertThat(service.effective(other).overheadSeconds(LocationKind.CITY)).isEqualTo(600);
  }

  @Test
  @DisplayName("clearing every override brings the defaults back")
  void clearingBringsTheDefaultsBack() {
    UUID member = member();
    StopOverheadsResponse stored = service.replace(member, request(0, new KindMinutes(1, 2, 3, 4)));

    StopOverheadsResponse cleared = service.replace(member, request(stored.version(), NOTHING));

    assertThat(cleared.version()).isEqualTo(stored.version() + 1);
    assertThat(service.read(member).stopOverheads()).isEqualTo(NOTHING);
    assertThat(service.effective(member).overheadSeconds(LocationKind.CITY)).isEqualTo(600);
  }

  @Test
  @DisplayName("of two first writes at once one is stored and the other is refused")
  void racingFirstWritesStoreOne() throws Exception {
    UUID member = member();
    CyclicBarrier start = new CyclicBarrier(2);
    try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
      Future<Boolean> first = pool.submit(() -> stores(start, member, 7));
      Future<Boolean> second = pool.submit(() -> stores(start, member, 8));

      assertThat(first.get(30, TimeUnit.SECONDS)).isNotEqualTo(second.get(30, TimeUnit.SECONDS));
    }
    assertThat(service.read(member).version()).isEqualTo(1);
  }

  @Test
  @DisplayName("reading stores nothing")
  void readingStoresNothing() {
    UUID member = member();

    assertThat(service.read(member).version()).isZero();
    assertThat(service.read(member).stopOverheads()).isEqualTo(NOTHING);
  }

  private boolean stores(CyclicBarrier start, UUID member, int minutes) throws Exception {
    start.await();
    try {
      service.replace(member, request(0, new KindMinutes(minutes, null, null, null)));
      return true;
    } catch (ObjectOptimisticLockingFailureException _) {
      return false;
    }
  }

  private static StopOverheadsUpdateRequest request(long version, KindMinutes overheads) {
    return new StopOverheadsUpdateRequest(version, overheads, NOTHING);
  }

  private UUID member() {
    User user = new User();
    user.setId(UUID.randomUUID());
    user.setUsername("overheads-" + UUID.randomUUID());
    user.setRank(1);
    user.setInKeycloak(false);
    return committed.user(users.saveAndFlush(user).getId());
  }
}
