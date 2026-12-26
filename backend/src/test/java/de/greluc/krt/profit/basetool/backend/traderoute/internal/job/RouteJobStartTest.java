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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.mock;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobStatus;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobsUnavailableException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteLiveSync;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.TestTasks.Held;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.TroubledStore.Trouble;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** What a start leaves behind that fails or meets another one (REQ-TRADE-039, REQ-TRADE-042). */
class RouteJobStartTest {

  private static final JobOwner MEMBER = new JobOwner(new UUID(7, 1), RouteJobChannel.WEB);
  private static final JobOwner OTHER = new JobOwner(new UUID(7, 2), RouteJobChannel.WEB);
  private static final String FINGERPRINT = "fingerprint:a";

  private final MovingClock clock = new MovingClock();
  private final SharedStore shared = new LocalSharedStore(clock);
  private final TroubledStore redis = new TroubledStore(shared);
  private final JobReplica here = replica(shared);
  private final JobReplica apart = replica(redis.store());

  @AfterEach
  void stopReplicas() {
    here.runner.stop();
    apart.runner.stop();
  }

  @Test
  void aStartThatFailsTakesNoPlaceAmongTheJobsAMemberKeeps() {
    final RouteJob oldest = answered("oldest");
    clock.pass(Duration.ofMillis(1));
    for (int job = 0; job < here.properties.jobs().kept() - 2; job++) {
      answered("edit " + job);
    }
    redis.fail(Trouble.LOST, (command, key) -> command.equals("claim") && key.equals(FINGERPRINT));
    assertThatThrownBy(() -> apart.jobs.start(TestTasks.edit("a", new Held()), MEMBER))
        .isInstanceOf(RouteJobsUnavailableException.class);
    redis.recover();

    answered("last");

    assertThat(here.jobs.read(oldest.id(), MEMBER).status()).isEqualTo(RouteJobStatus.COMPLETED);
  }

  @Test
  void aSearchOvertakenByANewerOneWhileItLooksForAnEqualOneNeverRuns() {
    Held overtaken = new Held();
    Held newer = new Held();
    AtomicReference<RouteJob> second = new AtomicReference<>();
    redis.justBefore(
        "claim",
        FINGERPRINT,
        () -> {
          RouteJob equal = here.jobs.start(TestTasks.search("a", new Held()), OTHER);
          redis.justBefore(
              "read",
              FINGERPRINT,
              () -> {
                second.set(here.jobs.start(TestTasks.search("b", newer), MEMBER));
                here.jobs.stop(equal.id(), OTHER);
                here.beat();
              });
        });

    RouteJob first = apart.jobs.start(TestTasks.search("a", overtaken), MEMBER);

    await().until(() -> newer.runs.get() == 1);
    assertThat(first.status()).isEqualTo(RouteJobStatus.DISCARDED);
    assertThat(here.jobs.read(first.id(), MEMBER)).isEqualTo(first);
    assertThat(here.jobs.read(second.get().id(), MEMBER).status().isEnded()).isFalse();
    assertThat(overtaken.runs).hasValue(0);
  }

  private RouteJob answered(String fingerprint) {
    RouteJob job =
        here.jobs.start(
            TestTasks.edit(fingerprint, TestTasks.answers("v1", TestTasks.NEVER)), MEMBER);
    await().until(() -> here.jobs.read(job.id(), MEMBER).status().isEnded());
    return job;
  }

  private JobReplica replica(SharedStore store) {
    return new JobReplica(store, clock, mock(TradeRouteLiveSync.class), Duration.ofMinutes(1));
  }
}
