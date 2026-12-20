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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

/** Work that only runs while no catalogue sync or import holds the sync lock (REQ-CATX-006). */
class CatalogueQuietRunnerServiceTest {

  private static final long MAX_WAIT_MILLIS = 1_000L;

  private final SyncCoordinator coordinator = new SyncCoordinator(MAX_WAIT_MILLIS);

  private final CatalogueQuietRunnerService runner = new CatalogueQuietRunnerService(coordinator);

  @Test
  void theTaskRunsWhileTheCatalogueIsQuiet() {
    AtomicBoolean ran = new AtomicBoolean();

    assertThat(runner.runWhileQuiet("test", () -> ran.set(true))).isTrue();
    assertThat(ran).isTrue();
  }

  @Test
  void theTaskIsSkippedWithoutWaitingWhileASyncHoldsTheLock() throws Exception {
    CountDownLatch holding = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    AtomicBoolean ran = new AtomicBoolean();
    try (var pool = Executors.newSingleThreadExecutor()) {
      Future<Boolean> sync =
          pool.submit(() ->
              coordinator.runExclusively(
                  "UEX",
                  () -> {
                    holding.countDown();
                    awaitQuietly(release);
                  }));
      assertThat(holding.await(5, TimeUnit.SECONDS)).isTrue();

      assertThat(runner.runWhileQuiet("test", () -> ran.set(true))).isFalse();

      release.countDown();
      assertThat(sync.get(5, TimeUnit.SECONDS)).isTrue();
    }
    assertThat(ran).isFalse();
  }

  private static void awaitQuietly(CountDownLatch latch) {
    try {
      latch.await(5, TimeUnit.SECONDS);
    } catch (InterruptedException _) {
      Thread.currentThread().interrupt();
    }
  }
}
