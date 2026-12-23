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

import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCode;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareCodes;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareKind;
import de.greluc.krt.profit.basetool.backend.sharing.api.ShareTarget;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

/** Races committed requests that share one target: all get its one code (REQ-LOADOUT-037). */
@SpringBootTest
class ShareCodeConcurrencyTest {

  private static final int WRITERS = 6;
  private static final int TIMEOUT_SECONDS = 30;

  @Autowired private ShareCodes shareCodes;
  @Autowired private ApplicationContext context;

  /** Removes the member with the share. */
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  @Test
  void racingShares_ofOneTarget_giveOneCode() throws Exception {
    UUID owner =
        HangarFixtures.of(context)
            .withTag("ShareRace")
            .withCommitted(committed)
            .user("owner")
            .getId();
    ShareTarget target = new ShareTarget(ShareKind.LOADOUT, UUID.randomUUID());
    CyclicBarrier start = new CyclicBarrier(WRITERS);
    Set<ShareCode> codes = new HashSet<>();

    try (ExecutorService pool = Executors.newFixedThreadPool(WRITERS)) {
      List<Future<ShareCode>> shares =
          IntStream.range(0, WRITERS)
              .mapToObj(_ ->
                  pool.submit(() -> {
                    start.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
                    return shareCodes.share(target, owner);
                  }))
              .toList();
      for (Future<ShareCode> share : shares) {
        codes.add(share.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
      }
    }

    assertThat(codes).hasSize(1);
    assertThat(shareCodes.codeOf(target)).isEqualTo(codes.stream().findFirst());
  }
}
