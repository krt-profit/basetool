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
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobStatus;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobsUnavailableException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteLiveSync;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.TestTasks.Held;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.TroubledStore.Trouble;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** What a route job survives while its store does not answer (REQ-TRADE-039, REQ-TRADE-041). */
class RouteJobsOutageTest {

  private static final JobOwner MEMBER = new JobOwner(new UUID(7, 1), RouteJobChannel.WEB);

  private final MovingClock clock = new MovingClock();
  private final SharedStore shared = new LocalSharedStore(clock);
  private final TroubledStore redis = new TroubledStore(shared);
  private final TradeRouteLiveSync liveSync = mock(TradeRouteLiveSync.class);
  private final JobReplica here = replica(redis.store());
  private final JobReplica there = replica(shared);
  private final Held held = new Held();

  @AfterEach
  void stopReplicas() {
    redis.recover();
    here.runner.stop();
    there.runner.stop();
  }

  @Test
  void aResultIsStoredOnceTheStoreAnswersAgain() {
    RouteJob job = begun();
    redis.fail(Trouble.LOST, (_, _) -> true);
    held.letGo.set(true);
    await().until(() -> redis.refused.size() > 1);
    assertThat(seen(job).status()).isEqualTo(RouteJobStatus.RUNNING);

    redis.recover();

    await().until(() -> seen(job).status().isEnded());
    assertThat(seen(job).status()).isEqualTo(RouteJobStatus.COMPLETED);
    assertThat(seen(job).result()).isEqualTo(TestTasks.result("nothing"));
  }

  @Test
  void nothingFollowsAnEndWhoseAnswerDidNotArrive() {
    RouteJob job = begun();
    held.improvement.set("better");
    await().until(() -> held.improvement.get() == null);
    redis.fail(Trouble.UNANSWERED, (command, _) -> command.equals("write"));
    held.letGo.set(true);
    await().until(() -> !redis.refused.isEmpty());

    here.beat();

    assertThat(seen(job).status()).isEqualTo(RouteJobStatus.COMPLETED);
    redis.recover();
    await().until(() -> shared.read("lease:" + runId()).isEmpty());
    assertThat(seen(job).status()).isEqualTo(RouteJobStatus.COMPLETED);
    assertThat(seen(job).result()).isEqualTo(TestTasks.result("better"));
  }

  @Test
  void aComputationWhoseStartCannotBeStoredStartsLater() {
    redis.fail(
        Trouble.LOST, (command, key) -> command.equals("prolong") && key.startsWith("lease:"));
    RouteJob job = here.jobs.start(TestTasks.search("a", held), MEMBER);
    held.letGo.set(true);
    await().until(() -> redis.refused.size() > 1);
    assertThat(held.runs).hasValue(0);

    redis.recover();

    await().until(() -> seen(job).status() == RouteJobStatus.COMPLETED);
  }

  @Test
  void anEndAfterTheLeaseIsNotStoredAndTheAbortIsAnnounced() {
    RouteJob job = begun();
    redis.fail(Trouble.LOST, (_, _) -> true);
    held.letGo.set(true);
    await().until(() -> redis.refused.size() > 1);
    clock.pass(RouteJobStore.LEASE);
    RouteJob aborted = seen(job);
    clearInvocations(liveSync);

    redis.recover();
    await()
        .untilAsserted(() -> {
          here.beat();
          verify(liveSync).jobsChanged(MEMBER.memberId());
        });

    assertThat(aborted.status()).isEqualTo(RouteJobStatus.ABORTED);
    assertThat(seen(job)).isEqualTo(aborted);
  }

  @Test
  void anEndAfterAnAbortSomeoneSawIsNotStored() {
    RouteJob job = begun();
    clock.pass(RouteJobStore.LEASE);
    RouteJob aborted = seen(job);
    clearInvocations(liveSync);

    held.letGo.set(true);
    await()
        .untilAsserted(() -> {
          here.runner.report();
          verify(liveSync).jobsChanged(MEMBER.memberId());
        });

    assertThat(aborted.status()).isEqualTo(RouteJobStatus.ABORTED);
    assertThat(seen(job)).isEqualTo(aborted);
  }

  @Test
  void aLostLeaseIsNotRenewedWhileItCannotBeDropped() {
    RouteJob job = begun();
    redis.fail(
        Trouble.LOST,
        (command, key) ->
            command.equals("write") && key.startsWith("run:")
                || command.equals("remove") && key.startsWith("lease:"));
    held.letGo.set(true);
    await().until(() -> !redis.refused.isEmpty());
    clock.pass(RouteJobStore.LEASE.minusSeconds(1));
    here.runner.renewLeases();
    clock.pass(Duration.ofSeconds(1));
    await()
        .until(() -> {
          here.runner.report();
          return redis.refused.stream().anyMatch(name -> name.startsWith("remove lease:"));
        });

    clock.pass(RouteJobStore.LEASE.minusSeconds(1));
    here.runner.renewLeases();
    clock.pass(Duration.ofSeconds(1));

    assertThat(seen(job).status()).isEqualTo(RouteJobStatus.ABORTED);
  }

  @Test
  void aStateThatNeverGetsStoredEndsAsAbortedAlthoughTheLeaseCouldBeRenewed() {
    RouteJob job = begun();
    redis.fail(Trouble.LOST, (command, key) -> command.equals("write") && key.startsWith("run:"));
    held.letGo.set(true);
    await().until(() -> !redis.refused.isEmpty());
    clock.pass(RouteJobStore.LEASE.minusSeconds(1));
    here.runner.renewLeases();
    clock.pass(Duration.ofSeconds(1));

    await()
        .untilAsserted(() -> {
          here.beat();
          assertThat(seen(job).status()).isEqualTo(RouteJobStatus.ABORTED);
        });
  }

  @Test
  void theBestResultSoFarIsPublishedWithTheNextBeatWhenItCouldNotBeStored() {
    RouteJob job = begun();
    held.improvement.set("better");
    await().until(() -> held.improvement.get() == null);
    redis.fail(Trouble.LOST, (command, key) -> command.equals("write") && key.startsWith("run:"));
    here.runner.report();
    assertThat(seen(job).result()).isNull();
    redis.recover();

    here.runner.report();

    assertThat(seen(job).result()).isEqualTo(TestTasks.result("better"));
  }

  @Test
  void aShutdownWithoutTheStoreAsksItOnceAndStopsEveryComputation() {
    begun();
    Held second = new Held();
    here.jobs.start(TestTasks.search("b", second), new JobOwner(new UUID(7, 2), MEMBER.channel()));
    await().until(() -> second.begun.getCount() == 0);
    redis.fail(Trouble.LOST, (_, _) -> true);

    here.runner.stop();

    assertThat(redis.refused).hasSize(1);
    await().untilTrue(held.stoppedEarly);
    await().untilTrue(second.stoppedEarly);
  }

  @Test
  void aStartThatFailsGivesItsPlaceBack() {
    redis.fail(Trouble.LOST, (command, key) -> command.equals("write") && key.startsWith("job:"));
    for (int attempt = 0; attempt < 30; attempt++) {
      assertThatThrownBy(() -> here.jobs.start(TestTasks.edit("a", held), MEMBER))
          .isInstanceOf(RouteJobsUnavailableException.class);
    }
    redis.recover();

    RouteJob job = here.jobs.start(TestTasks.edit("a", held), MEMBER);

    held.letGo.set(true);
    await().until(() -> seen(job).status() == RouteJobStatus.COMPLETED);
  }

  @Test
  void aStartedReplicaRenewsLeasesWhileAReportHangs() {
    CountDownLatch describing = new CountDownLatch(1);
    CountDownLatch slow = new CountDownLatch(1);
    here.runner.start();
    here.jobs.start(
        TestTasks.search(
            "a",
            (improved, stopped) -> {
              improved.accept(() -> hanging(describing, slow));
              await().until(stopped::getAsBoolean);
              return new RouteWork.Outcome(TestTasks.result("end"), false, TestTasks.NEVER);
            }),
        MEMBER);
    await().until(() -> describing.getCount() == 0);
    long before = renewals();

    await().until(() -> renewals() >= before + 2);

    slow.countDown();
  }

  private static TradeRouteResult hanging(CountDownLatch describing, CountDownLatch slow) {
    describing.countDown();
    await().until(() -> slow.getCount() == 0);
    return TestTasks.result("late");
  }

  private long renewals() {
    return redis.asked.stream().filter(name -> name.startsWith("prolong lease:")).count();
  }

  private RouteJob begun() {
    RouteJob job = here.jobs.start(TestTasks.search("a", held), MEMBER);
    await().until(() -> held.begun.getCount() == 0);
    return job;
  }

  private RouteJob seen(RouteJob job) {
    return there.jobs.read(job.id(), MEMBER);
  }

  private String runId() {
    return shared.read("fingerprint:a").orElseThrow();
  }

  private JobReplica replica(SharedStore store) {
    return new JobReplica(store, clock, liveSync, Duration.ofMinutes(1));
  }
}
