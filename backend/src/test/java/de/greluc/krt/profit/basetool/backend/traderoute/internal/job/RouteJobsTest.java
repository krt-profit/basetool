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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobStatus;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteLiveSync;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteSettings;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.TestTasks.Held;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** The life of a route job on two replicas that share a store (REQ-TRADE-039 to REQ-TRADE-042). */
class RouteJobsTest {

  private static final JobOwner MEMBER = new JobOwner(new UUID(7, 1), RouteJobChannel.WEB);
  private static final JobOwner OTHER = new JobOwner(new UUID(7, 2), RouteJobChannel.WEB);
  private static final JobOwner CLIENT =
      new JobOwner(MEMBER.memberId(), new RouteJobChannel("some-client"));

  private final MovingClock clock = new MovingClock();
  private final SharedStore shared = new LocalSharedStore(clock);
  private final TradeRouteLiveSync liveSync = mock(TradeRouteLiveSync.class);
  private final Replica here = new Replica(Duration.ofMinutes(1));
  private final Replica there = new Replica(Duration.ofMinutes(1));

  @AfterEach
  void stopReplicas() {
    here.runner.stop();
    there.runner.stop();
  }

  @Test
  void aJobEndsWithItsResultAndIsReadableOnEveryReplicaForThirtyMinutes() {
    RouteJob job =
        here.jobs.start(TestTasks.search("a", TestTasks.answers("v1", TestTasks.NEVER)), MEMBER);

    await().until(() -> there.jobs.read(job.id(), MEMBER).status().isEnded());
    RouteJob ended = there.jobs.read(job.id(), MEMBER);
    assertThat(ended.status()).isEqualTo(RouteJobStatus.COMPLETED);
    assertThat(ended.result()).isEqualTo(TestTasks.result("v1"));
    assertThat(ended.request()).isEqualTo(TestTasks.request());
    verify(liveSync, times(2)).jobsChanged(MEMBER.memberId());

    clock.pass(Duration.ofMinutes(30).minusSeconds(1));
    assertThat(there.jobs.read(job.id(), MEMBER)).isEqualTo(ended);
    clock.pass(Duration.ofSeconds(1));
    isExpired(() -> there.jobs.read(job.id(), MEMBER));
  }

  @Test
  void aJobAnswersNeitherAnotherMemberNorAnotherChannel() {
    RouteJob job =
        here.jobs.start(TestTasks.search("a", TestTasks.answers("v1", TestTasks.NEVER)), MEMBER);

    isExpired(() -> here.jobs.read(job.id(), OTHER));
    isExpired(() -> here.jobs.read(job.id(), CLIENT));
    isExpired(() -> here.jobs.stop(job.id(), CLIENT));
    isExpired(() -> here.jobs.read(UUID.randomUUID(), MEMBER));
  }

  @Test
  void aJobWhoseReplicaDiedEndsAsAborted() {
    Held held = new Held();
    RouteJob job = here.jobs.start(TestTasks.search("a", held), MEMBER);
    awaitBegin(held);
    clock.pass(Duration.ofSeconds(14));
    here.runner.beat();
    clock.pass(Duration.ofSeconds(14));
    assertThat(there.jobs.read(job.id(), MEMBER).status()).isEqualTo(RouteJobStatus.RUNNING);

    clock.pass(Duration.ofSeconds(1));

    RouteJob aborted = there.jobs.read(job.id(), MEMBER);
    assertThat(aborted.status()).isEqualTo(RouteJobStatus.ABORTED);
    assertThat(aborted.result()).isNull();
    here.runner.beat();
    await().untilTrue(held.stoppedEarly);
    assertThat(there.jobs.read(job.id(), MEMBER)).isEqualTo(aborted);
  }

  @Test
  void aReplicaThatShutsDownEndsItsJobsAtOnce() {
    Held held = new Held();
    RouteJob running = here.jobs.start(TestTasks.search("a", held), MEMBER);
    awaitBegin(held);

    here.runner.stop();

    assertThat(there.jobs.read(running.id(), MEMBER).status()).isEqualTo(RouteJobStatus.ABORTED);
    await().untilTrue(held.stoppedEarly);
  }

  @Test
  void aReplicaTakesJobsOnAgainOnceItIsStartedAgain() {
    here.runner.stop();
    refuses(
        "TRADE_ROUTE_SEARCH_BUSY",
        TestTasks.search("a", TestTasks.answers("v1", TestTasks.NEVER)),
        MEMBER);

    here.runner.start();

    RouteJob job =
        here.jobs.start(TestTasks.search("a", TestTasks.answers("v1", TestTasks.NEVER)), MEMBER);
    await()
        .untilAsserted(() ->
            assertThat(here.jobs.read(job.id(), MEMBER).status())
                .isEqualTo(RouteJobStatus.COMPLETED));
  }

  @Test
  void aComputationThatFailsEndsAsAbortedAndServesNobodyElse() {
    RouteTask failing =
        TestTasks.search(
            "a",
            (_, _) -> {
              throw new IllegalStateException("on purpose");
            });
    RouteJob job = here.jobs.start(failing, MEMBER);
    await().until(() -> here.jobs.read(job.id(), MEMBER).status() == RouteJobStatus.ABORTED);

    RouteJob next =
        here.jobs.start(TestTasks.search("a", TestTasks.answers("v1", TestTasks.NEVER)), OTHER);

    await().until(() -> here.jobs.read(next.id(), OTHER).status() == RouteJobStatus.COMPLETED);
  }

  @Test
  void anEqualRequestJoinsTheRunningComputationWithAJobOfItsOwn() {
    Held held = new Held();
    RouteJob mine = here.jobs.start(TestTasks.search("a", held), MEMBER);
    awaitBegin(held);

    RouteJob theirs = there.jobs.start(TestTasks.search("a", failOnRun()), OTHER);

    assertThat(theirs.id()).isNotEqualTo(mine.id());
    assertThat(theirs.status()).isEqualTo(RouteJobStatus.RUNNING);
    held.letGo.set(true);
    await().until(() -> here.jobs.read(mine.id(), MEMBER).status().isEnded());
    assertThat(there.jobs.read(theirs.id(), OTHER).result())
        .isEqualTo(here.jobs.read(mine.id(), MEMBER).result());
    assertThat(held.runs).hasValue(1);
    verify(liveSync).jobsChanged(OTHER.memberId());
  }

  @Test
  void aFinishedResultAnswersEqualRequestsForTenMinutes() {
    RouteJob first =
        here.jobs.start(TestTasks.search("a", TestTasks.answers("v1", TestTasks.NEVER)), MEMBER);
    await().until(() -> here.jobs.read(first.id(), MEMBER).status().isEnded());
    clock.pass(Duration.ofMinutes(10).minusSeconds(1));

    RouteJob cached = there.jobs.start(TestTasks.search("a", failOnRun()), OTHER);

    assertThat(cached.status()).isEqualTo(RouteJobStatus.COMPLETED);
    assertThat(cached.result()).isEqualTo(TestTasks.result("v1"));
    clock.pass(Duration.ofSeconds(1));
    RouteJob anew =
        there.jobs.start(TestTasks.search("a", TestTasks.answers("v2", TestTasks.NEVER)), OTHER);
    await().until(() -> there.jobs.read(anew.id(), OTHER).status().isEnded());
    assertThat(there.jobs.read(anew.id(), OTHER).result()).isEqualTo(TestTasks.result("v2"));
    clock.pass(Duration.ofMinutes(29));
    assertThat(there.jobs.read(cached.id(), OTHER).result()).isEqualTo(TestTasks.result("v1"));
  }

  @Test
  void aResultAnswersNobodyOnceAPriceItUsesHasAged() {
    Instant aging = clock.instant().plus(Duration.ofMinutes(3));
    RouteJob first = here.jobs.start(TestTasks.search("a", TestTasks.answers("v1", aging)), MEMBER);
    await().until(() -> here.jobs.read(first.id(), MEMBER).status().isEnded());
    clock.pass(Duration.ofMinutes(3).minusNanos(1));
    assertThat(here.jobs.start(TestTasks.search("a", failOnRun()), OTHER).result())
        .isEqualTo(TestTasks.result("v1"));

    clock.pass(Duration.ofNanos(1));

    RouteJob next =
        here.jobs.start(TestTasks.search("a", TestTasks.answers("v2", TestTasks.NEVER)), OTHER);
    await()
        .untilAsserted(() ->
            assertThat(here.jobs.read(next.id(), OTHER).result())
                .isEqualTo(TestTasks.result("v2")));
  }

  @Test
  void aRunningComputationIsNotJoinedOnceAPriceOfItsDataHasAged() {
    Instant aging = clock.instant().plus(Duration.ofSeconds(5));
    Held held = new Held();
    here.jobs.start(TestTasks.task(RouteJobKind.SEARCH, 2, "a", aging, held), MEMBER);
    awaitBegin(held);
    clock.pass(Duration.ofSeconds(5));
    Held newer = new Held();

    here.jobs.start(TestTasks.search("a", newer), OTHER);

    awaitBegin(newer);
  }

  @Test
  void theDeadlineEndsAComputationWithTheBestItHas() {
    Replica hurried = new Replica(Duration.ofMillis(50));
    Held held = new Held();
    held.improvement.set("best so far");
    RouteJob job = hurried.jobs.start(TestTasks.search("a", held), MEMBER);

    await().until(() -> hurried.jobs.read(job.id(), MEMBER).status().isEnded());

    RouteJob ended = hurried.jobs.read(job.id(), MEMBER);
    assertThat(ended.status()).isEqualTo(RouteJobStatus.DEADLINE);
    assertThat(ended.result()).isEqualTo(TestTasks.result("best so far"));
    hurried.runner.stop();
  }

  @Test
  void theBestResultSoFarIsPublishedOncePerBeat() {
    Held held = new Held();
    RouteJob job = here.jobs.start(TestTasks.search("a", held), MEMBER);
    awaitBegin(held);
    clearInvocations(liveSync);
    improve(held, "one");
    improve(held, "two");
    assertThat(there.jobs.read(job.id(), MEMBER).result()).isNull();

    here.runner.beat();
    here.runner.beat();

    RouteJob running = there.jobs.read(job.id(), MEMBER);
    assertThat(running.status()).isEqualTo(RouteJobStatus.RUNNING);
    assertThat(running.result()).isEqualTo(TestTasks.result("two"));
    verify(liveSync, times(1)).jobsChanged(MEMBER.memberId());
  }

  @Test
  void aStoppedJobKeepsTheBestFoundSoFarAndItsComputationEnds() {
    Held held = new Held();
    RouteJob job = here.jobs.start(TestTasks.search("a", held), MEMBER);
    awaitBegin(held);
    improve(held, "best");

    RouteJob stopped = here.jobs.stop(job.id(), MEMBER);

    assertThat(stopped.status()).isEqualTo(RouteJobStatus.STOPPED);
    assertThat(stopped.result()).isEqualTo(TestTasks.result("best"));
    await().untilTrue(held.stoppedEarly);
    assertThat(there.jobs.read(job.id(), MEMBER)).isEqualTo(stopped);
    assertThat(there.jobs.stop(job.id(), MEMBER)).isEqualTo(stopped);
  }

  @Test
  void aJobStoppedOnAnotherReplicaEndsWithTheNextBeat() {
    Held held = new Held();
    RouteJob job = here.jobs.start(TestTasks.search("a", held), MEMBER);
    awaitBegin(held);

    there.jobs.stop(job.id(), MEMBER);
    here.runner.beat();

    await().untilTrue(held.stoppedEarly);
  }

  @Test
  void aStoppedJobLeavesTheComputationToTheOthersWhoWaitForIt() {
    Held held = new Held();
    RouteJob mine = here.jobs.start(TestTasks.search("a", held), MEMBER);
    awaitBegin(held);
    RouteJob theirs = here.jobs.start(TestTasks.search("a", failOnRun()), OTHER);

    here.jobs.stop(mine.id(), MEMBER);
    here.runner.beat();
    held.letGo.set(true);

    await().until(() -> here.jobs.read(theirs.id(), OTHER).status() == RouteJobStatus.COMPLETED);
    assertThat(here.jobs.read(mine.id(), MEMBER).status()).isEqualTo(RouteJobStatus.STOPPED);
  }

  @Test
  void aNewSearchDiscardsTheOlderOneOfItsMemberAndChannelOnly() {
    Held older = new Held();
    Held ofClient = new Held();
    RouteJob first = here.jobs.start(TestTasks.search("a", older), MEMBER);
    RouteJob clients = here.jobs.start(TestTasks.search("b", ofClient), CLIENT);
    awaitBegin(older);
    awaitBegin(ofClient);
    Held edit = new Held();
    here.jobs.start(TestTasks.edit("c", edit), MEMBER);
    awaitBegin(edit);
    assertThat(here.jobs.read(first.id(), MEMBER).status()).isEqualTo(RouteJobStatus.RUNNING);

    RouteJob second = there.jobs.start(TestTasks.search("d", new Held()), MEMBER);
    here.runner.beat();

    assertThat(here.jobs.read(first.id(), MEMBER).status()).isEqualTo(RouteJobStatus.DISCARDED);
    await().untilTrue(older.stoppedEarly);
    assertThat(here.jobs.read(clients.id(), CLIENT).status()).isEqualTo(RouteJobStatus.RUNNING);
    assertThat(there.jobs.read(second.id(), MEMBER).status().isEnded()).isFalse();
    assertThat(edit.stoppedEarly).isFalse();
  }

  @Test
  void theSameSearchAskedAgainGoesOn() {
    Held held = new Held();
    RouteJob first = here.jobs.start(TestTasks.search("a", held), MEMBER);
    awaitBegin(held);

    RouteJob again = here.jobs.start(TestTasks.search("a", failOnRun()), MEMBER);
    here.runner.beat();
    held.letGo.set(true);

    await().until(() -> here.jobs.read(again.id(), MEMBER).status() == RouteJobStatus.COMPLETED);
    assertThat(here.jobs.read(first.id(), MEMBER).status()).isEqualTo(RouteJobStatus.DISCARDED);
  }

  @Test
  void aSearchBeyondTheQueueIsRefusedWithItsLanesReasonAndLeavesNothingBehind() {
    int room = 2 + here.properties.jobs().shortQueue();
    for (int job = 0; job < room; job++) {
      here.jobs.start(TestTasks.search("short " + job, new Held()), someone());
    }
    refuses("TRADE_ROUTE_SEARCH_BUSY", TestTasks.search("one more", failOnRun()), someone());

    int longRoom = 1 + here.properties.jobs().longQueue();
    for (int job = 0; job < longRoom; job++) {
      here.jobs.start(longSearch("long " + job, new Held()), someone());
    }
    refuses("TRADE_ROUTE_LONG_SLOT_FULL", longSearch("one more long", failOnRun()), someone());

    int fastRoom = 2 + here.properties.jobs().fastQueue();
    for (int job = 0; job < fastRoom; job++) {
      here.jobs.start(TestTasks.edit("edit " + job, new Held()), MEMBER);
    }
    refuses("TRADE_ROUTE_FAST_LANE_BUSY", TestTasks.edit("one more edit", failOnRun()), MEMBER);
  }

  @Test
  void theLongLaneBeginsAboveFiveStops() {
    assertThat(LaneKind.of(RouteJobKind.SEARCH, 5)).isEqualTo(LaneKind.SHORT_SEARCH);
    assertThat(LaneKind.of(RouteJobKind.OPTIMISE, 6)).isEqualTo(LaneKind.LONG_SEARCH);
    assertThat(LaneKind.of(RouteJobKind.REPLAN, 10)).isEqualTo(LaneKind.FAST);
  }

  private void refuses(String code, RouteTask task, JobOwner owner) {
    assertThatThrownBy(() -> here.jobs.start(task, owner))
        .isInstanceOfSatisfying(
            TradeRouteProblemException.class,
            refusal -> {
              assertThat(refusal.code()).isEqualTo(code);
              assertThat(refusal.responseHeaders()).containsKey("Retry-After");
            });
  }

  private static RouteTask longSearch(String fingerprint, RouteWork work) {
    return TestTasks.task(RouteJobKind.SEARCH, 6, fingerprint, TestTasks.NEVER, work);
  }

  private static JobOwner someone() {
    return new JobOwner(UUID.randomUUID(), RouteJobChannel.WEB);
  }

  private static RouteWork failOnRun() {
    return (_, _) -> {
      throw new AssertionError("This computation must not run");
    };
  }

  private static void awaitBegin(Held held) {
    await().until(() -> held.begun.getCount() == 0);
  }

  /** Hands a computation its next find and waits until it reported it. */
  private static void improve(Held held, String result) {
    held.improvement.set(result);
    await().until(() -> held.improvement.get() == null);
  }

  private static void isExpired(ThrowingCallable call) {
    assertThatThrownBy(call)
        .isInstanceOfSatisfying(
            TradeRouteProblemException.class,
            refusal -> assertThat(refusal.code()).isEqualTo("TRADE_ROUTE_JOB_EXPIRED"));
  }

  /** One backend with its own lanes. Its heart beats only when a test says so. */
  private final class Replica {

    private final TradeRouteProperties properties;
    private final RouteRunner runner;
    private final RouteJobs jobs;

    private Replica(Duration deadline) {
      properties = TradeRouteSettings.withDeadline(deadline);
      RouteJobStore store = new RouteJobStore(shared, JsonMapper.builder().build(), clock);
      JobLanes lanes = new JobLanes(properties);
      runner = new RouteRunner(store, lanes, liveSync, properties, clock);
      jobs = new RouteJobs(store, lanes, runner, liveSync, properties, clock);
    }
  }
}
