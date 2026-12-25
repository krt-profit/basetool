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
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobStatus;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobsUnavailableException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteLiveSync;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.TestTasks.Held;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.TroubledStore.Trouble;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** When a job writes what it found to its target, and that its answer never differs from it. */
class RouteJobTargetTest {

  private static final JobOwner MEMBER = new JobOwner(new UUID(7, 1), RouteJobChannel.WEB);

  private final MovingClock clock = new MovingClock();
  private final LocalSharedStore shared = new LocalSharedStore(clock);
  private final CountedTarget target = new CountedTarget();
  private final JobReplica here = replica(Duration.ofMinutes(1));
  private final JobReplica there = replica(Duration.ofMinutes(1));

  @AfterEach
  void stopReplicas() {
    here.runner.stop();
    there.runner.stop();
  }

  @Test
  void aFinishedEditIsWritten() {
    RouteJob job = here.jobs.start(edit("a", TestTasks.answers("v1", TestTasks.NEVER)), MEMBER);

    assertThat(awaitEnd(job).status()).isEqualTo(RouteJobStatus.COMPLETED);
    assertThat(target.written).containsExactly(TestTasks.result("v1"));
  }

  @Test
  void aReplacedEditWritesNothing_andTheNewOneIsWritten() {
    CountDownLatch letGo = new CountDownLatch(1);
    RouteJob older = there.jobs.start(edit("a", finishingAnyway(letGo)), MEMBER);

    RouteJob newer = here.jobs.start(edit("b", new Held()), MEMBER);
    letGo.countDown();
    await().until(() -> target.asked == 1);
    assertThat(target.written).isEmpty();
    assertThat(here.jobs.read(older.id(), MEMBER).status()).isEqualTo(RouteJobStatus.DISCARDED);
    here.jobs.stop(newer.id(), MEMBER);
    RouteJob last = here.jobs.start(edit("c", TestTasks.answers("v3", TestTasks.NEVER)), MEMBER);

    assertThat(awaitEnd(last).result()).isEqualTo(TestTasks.result("v3"));
    assertThat(target.written).containsExactly(TestTasks.result("v3"));
  }

  @Test
  void aStoppedEditWritesExactlyWhatItShows() {
    Held held = new Held();
    RouteJob job = here.jobs.start(edit("a", held), MEMBER);
    improve(held, "best");
    beat();

    RouteJob stopped = there.jobs.stop(job.id(), MEMBER);

    assertThat(stopped.status()).isEqualTo(RouteJobStatus.STOPPED);
    assertThat(stopped.result()).isEqualTo(TestTasks.result("best"));
    beat();
    await().untilTrue(held.stoppedEarly);
    assertThat(target.written).containsExactly(TestTasks.result("best"));
    assertThat(here.jobs.read(job.id(), MEMBER)).isEqualTo(stopped);
  }

  @Test
  void aStoppedEditThatFoundNothingWritesNothing() {
    RouteJob job = here.jobs.start(edit("a", new Held()), MEMBER);

    assertThat(here.jobs.stop(job.id(), MEMBER).result()).isNull();

    assertThat(target.written).isEmpty();
  }

  @Test
  void aStopAfterAnotherChangeAnswersThatTheTargetChanged() {
    Held held = new Held();
    RouteJob job = here.jobs.start(edit("a", held), MEMBER);
    improve(held, "best");
    target.counter++;

    RouteJob stopped = here.jobs.stop(job.id(), MEMBER);

    assertThat(stopped.result()).isEqualTo(CountedTarget.CHANGED);
    assertThat(here.jobs.read(job.id(), MEMBER)).isEqualTo(stopped);
    assertThat(target.written).isEmpty();
  }

  @Test
  void aStopThatComesWhileAnotherOneWritesAnswersTheSameJob() {
    Held held = new Held();
    RouteJob job = here.jobs.start(edit("a", held), MEMBER);
    improve(held, "best");
    beat();
    AtomicReference<RouteJob> second = new AtomicReference<>();
    target.beforeTheWrite(() -> second.set(there.jobs.stop(job.id(), MEMBER)));

    RouteJob first = here.jobs.stop(job.id(), MEMBER);

    assertThat(second.get().result()).isEqualTo(TestTasks.result("best"));
    assertThat(first.status()).isEqualTo(RouteJobStatus.STOPPED);
    assertThat(first.result()).isEqualTo(TestTasks.result("best"));
    assertThat(there.jobs.read(job.id(), MEMBER)).isEqualTo(first);
    assertThat(target.asked).isEqualTo(1);
    assertThat(target.written).containsExactly(TestTasks.result("best"));
  }

  @Test
  void aStopWhoseWriteFailsEndsTheJobAsAborted() {
    Held held = new Held();
    RouteJob job = here.jobs.start(edit("a", held), MEMBER);
    improve(held, "best");
    target.beforeTheWrite(() -> {
      throw new IllegalStateException("the database is away");
    });

    RouteJob stopped = here.jobs.stop(job.id(), MEMBER);

    assertThat(stopped.status()).isEqualTo(RouteJobStatus.ABORTED);
    assertThat(stopped.result()).isNull();
    assertThat(here.jobs.read(job.id(), MEMBER)).isEqualTo(stopped);
    assertThat(target.written).isEmpty();
  }

  @Test
  void aStopThatDiesBeforeItsWriteLeavesNoJobRunningForEver() {
    Held held = new Held();
    RouteJob job = here.jobs.start(edit("a", held), MEMBER);
    improve(held, "best");
    Error death = new Error("the process dies");
    target.beforeTheWrite(() -> {
      throw death;
    });
    assertThatThrownBy(() -> here.jobs.stop(job.id(), MEMBER)).isSameAs(death);
    assertThat(there.jobs.read(job.id(), MEMBER).status()).isEqualTo(RouteJobStatus.RUNNING);
    beat();

    clock.pass(RouteJobStore.LEASE);
    beat();

    assertThat(there.jobs.read(job.id(), MEMBER).status()).isEqualTo(RouteJobStatus.ABORTED);
    assertThat(target.written).isEmpty();
  }

  @Test
  void aStopWhileTheResultIsWrittenLeavesTheJobToThatResult() {
    Held held = new Held();
    RouteJob job = here.jobs.start(edit("a", held), MEMBER);
    improve(held, "best");
    beat();
    AtomicReference<RouteJob> stopped = new AtomicReference<>();
    target.onceWanted(() -> stopped.set(there.jobs.stop(job.id(), MEMBER)));

    held.letGo.set(true);

    RouteJob ended = awaitEnd(job);
    assertThat(stopped.get().status()).isEqualTo(RouteJobStatus.RUNNING);
    assertThat(ended.status()).isEqualTo(RouteJobStatus.COMPLETED);
    assertThat(target.written).containsExactly(ended.result());
  }

  @Test
  void aStopThatIsDecidedAfterTheWorkerLeavesTheJobToItsResult() {
    TroubledStore redis = new TroubledStore(shared);
    JobReplica stopping = replica(redis.store(), Duration.ofMinutes(1));
    Held held = new Held();
    RouteJob job = here.jobs.start(edit("a", held), MEMBER);
    improve(held, "best");
    beat();
    redis.justBefore(
        "claim",
        "decided:" + job.id(),
        () -> {
          held.letGo.set(true);
          awaitEnd(job);
        });

    RouteJob stopped = stopping.jobs.stop(job.id(), MEMBER);

    assertThat(stopped.status()).isEqualTo(RouteJobStatus.COMPLETED);
    assertThat(stopped.result()).isEqualTo(TestTasks.result("best"));
    assertThat(here.jobs.read(job.id(), MEMBER)).isEqualTo(stopped);
    assertThat(target.asked).isEqualTo(1);
    assertThat(target.written).containsExactly(TestTasks.result("best"));
  }

  @Test
  void aWorkerThatIsDecidedAfterTheStopWritesNothing() {
    TroubledStore stopStore = new TroubledStore(shared);
    TroubledStore workStore = new TroubledStore(shared);
    JobReplica stopping = replica(stopStore.store(), Duration.ofMinutes(1));
    JobReplica working = replica(workStore.store(), Duration.ofMinutes(1));
    Held held = new Held();
    RouteJob job = working.jobs.start(edit("a", held), MEMBER);
    improve(held, "best");
    working.beat();
    String decision = "decided:" + job.id();
    CountDownLatch workerSawItsJob = new CountDownLatch(1);
    stopStore.justBefore(
        "claim",
        decision,
        () -> {
          held.letGo.set(true);
          await().until(() -> workerSawItsJob.getCount() == 0);
        });
    workStore.justBefore(
        "claim",
        decision,
        () -> {
          workerSawItsJob.countDown();
          await().until(() -> shared.read(decision).isPresent());
        });

    RouteJob stopped = stopping.jobs.stop(job.id(), MEMBER);

    assertThat(stopped.status()).isEqualTo(RouteJobStatus.STOPPED);
    assertThat(stopped.result()).isEqualTo(TestTasks.result("best"));
    assertThat(here.jobs.read(job.id(), MEMBER)).isEqualTo(stopped);
    assertThat(target.asked).isEqualTo(2);
    assertThat(target.written).containsExactly(TestTasks.result("best"));
    working.runner.stop();
  }

  @ParameterizedTest
  @CsvSource({
    "LOST,read,search:",
    "LOST,swap,search:",
    "UNANSWERED,swap,search:",
    "LOST,add,kept:",
    "UNANSWERED,add,kept:",
    "LOST,claim,fingerprint:",
    "UNANSWERED,claim,fingerprint:"
  })
  void aStartTheStoreInterruptsComputesAndWritesNothing(
      Trouble trouble, String command, String keys) {
    TroubledStore redis = new TroubledStore(shared);
    JobReplica apart = replica(redis.store(), Duration.ofMinutes(1));
    RouteJob older = here.jobs.start(edit("older", new Held()), MEMBER);
    Held never = new Held();
    redis.fail(trouble, (name, key) -> name.equals(command) && key.startsWith(keys));

    assertThatThrownBy(() -> apart.jobs.start(edit("a", never), MEMBER))
        .isInstanceOf(RouteJobsUnavailableException.class);
    redis.recover();
    RouteJob again = apart.jobs.start(edit("a", TestTasks.answers("v2", TestTasks.NEVER)), MEMBER);

    assertThat(awaitEnd(again).result()).isEqualTo(TestTasks.result("v2"));
    assertThat(never.runs).hasValue(0);
    assertThat(target.written).containsExactly(TestTasks.result("v2"));
    assertThat(here.jobs.read(older.id(), MEMBER).status()).isEqualTo(RouteJobStatus.DISCARDED);
    apart.runner.stop();
  }

  @Test
  void aJoinTheStoreInterruptsKeepsNoComputationGoing() {
    TroubledStore redis = new TroubledStore(shared);
    JobReplica apart = replica(redis.store(), Duration.ofMinutes(1));
    Held held = new Held();
    RouteJob job = here.jobs.start(edit("a", held), MEMBER);
    await().until(() -> held.runs.get() == 1);
    JobOwner client = new JobOwner(MEMBER.memberId(), new RouteJobChannel("client"));
    redis.fail(Trouble.LOST, (name, key) -> name.equals("add") && key.startsWith("kept:"));

    assertThatThrownBy(() -> apart.jobs.start(edit("a", new Held()), client))
        .isInstanceOf(RouteJobsUnavailableException.class);
    here.jobs.stop(job.id(), MEMBER);

    await().untilTrue(held.stoppedEarly);
    assertThat(target.written).isEmpty();
    apart.runner.stop();
  }

  @Test
  void aRequestThatFindsAnEqualOneOnlyAtItsEndSharesThatComputation() {
    TroubledStore redis = new TroubledStore(shared);
    JobReplica apart = replica(redis.store(), Duration.ofMinutes(1));
    JobOwner client = new JobOwner(MEMBER.memberId(), new RouteJobChannel("client"));
    Held held = new Held();
    Held spare = new Held();
    redis.justBefore("claim", "fingerprint:a", () -> here.jobs.start(edit("a", held), client));

    RouteJob job = apart.jobs.start(edit("a", spare), MEMBER);

    held.letGo.set(true);
    assertThat(awaitEnd(job).status()).isEqualTo(RouteJobStatus.COMPLETED);
    assertThat(spare.runs).hasValue(0);
    assertThat(target.written).hasSize(1);
    apart.runner.stop();
  }

  @Test
  void aRefusedResultIsGivenToNoLaterRequest() {
    Held held = new Held();
    RouteTask before = edit("a", held);
    RouteJob refused = here.jobs.start(before, MEMBER);
    target.counter++;
    held.letGo.set(true);
    assertThat(awaitEnd(refused).result()).isEqualTo(CountedTarget.CHANGED);

    RouteJob again = here.jobs.start(edit("a", TestTasks.answers("v2", TestTasks.NEVER)), MEMBER);

    assertThat(awaitEnd(again).result()).isEqualTo(TestTasks.result("v2"));
  }

  @Test
  void ofTwoJobsOfOneComputationTheStoppedOneIsWritten_andTheOtherFindsTheTargetChanged() {
    Held held = new Held();
    RouteJob first = here.jobs.start(edit("a", held), MEMBER);
    JobOwner client = new JobOwner(MEMBER.memberId(), new RouteJobChannel("client"));
    RouteJob second = here.jobs.start(edit("a", new Held()), client);
    improve(held, "best");

    here.jobs.stop(first.id(), MEMBER);
    held.letGo.set(true);

    await().until(() -> here.jobs.read(second.id(), client).status().isEnded());
    assertThat(here.jobs.read(second.id(), client).result()).isEqualTo(CountedTarget.CHANGED);
    assertThat(target.written).containsExactly(TestTasks.result("best"));
  }

  @Test
  void aComputationWhoseJobAnotherReplicaTookOffWritesNothing() {
    Held held = new Held();
    RouteJob job = here.jobs.start(edit("a", held), MEMBER);
    JobTicket ticket = there.store.find(job.id(), MEMBER).orElseThrow();
    there.store.release(ticket.runId(), JobHolder.of(ticket));

    held.letGo.set(true);

    assertThat(awaitEnd(job).status()).isEqualTo(RouteJobStatus.ABORTED);
    assertThat(target.written).isEmpty();
  }

  @Test
  void aComputationThatCountsAsAbortedWritesNothing() {
    Held held = new Held();
    RouteJob job = here.jobs.start(edit("a", held), MEMBER);
    await().until(() -> held.runs.get() == 1);
    clock.pass(RouteJobStore.LEASE);

    held.letGo.set(true);

    await().until(() -> target.asked == 1);
    assertThat(awaitEnd(job).status()).isEqualTo(RouteJobStatus.ABORTED);
    assertThat(target.written).isEmpty();
  }

  @Test
  void aComputationThatCannotAskTheStoreWritesNothing() {
    TroubledStore redis = new TroubledStore(shared);
    JobReplica apart = replica(redis.store(), Duration.ofMinutes(1));
    Held held = new Held();
    RouteJob job = apart.jobs.start(edit("a", held), MEMBER);
    await().until(() -> held.runs.get() == 1);
    redis.fail(
        TroubledStore.Trouble.LOST,
        (command, key) -> command.equals("members") && key.startsWith("holders:"));

    held.letGo.set(true);

    await().until(() -> !redis.refused.isEmpty());
    redis.recover();
    assertThat(awaitEnd(job).status()).isEqualTo(RouteJobStatus.ABORTED);
    assertThat(target.written).isEmpty();
    apart.runner.stop();
  }

  @Test
  void theBestFoundAtTheDeadlineIsWritten() {
    JobReplica hurried = replica(Duration.ofMillis(50));
    Held held = new Held();
    held.improvement.set("best so far");

    RouteJob job = hurried.jobs.start(edit("a", held), MEMBER);

    assertThat(awaitEnd(job).status()).isEqualTo(RouteJobStatus.DEADLINE);
    assertThat(target.written).containsExactly(TestTasks.result("best so far"));
    hurried.runner.stop();
  }

  private RouteJob awaitEnd(RouteJob job) {
    await().until(() -> here.jobs.read(job.id(), MEMBER).status().isEnded());
    return here.jobs.read(job.id(), MEMBER);
  }

  /** A computation that finds something although it is told to stop. */
  private static RouteWork finishingAnyway(CountDownLatch letGo) {
    return (_, _) -> {
      await().until(() -> letGo.getCount() == 0);
      return new RouteWork.Outcome(TestTasks.result("late"), true, TestTasks.NEVER);
    };
  }

  private static void improve(Held held, String found) {
    held.improvement.set(found);
    await().until(() -> held.improvement.get() == null);
  }

  private void beat() {
    here.beat();
    there.beat();
  }

  private RouteTask edit(String fingerprint, RouteWork work) {
    return TestTasks.task(RouteJobKind.OPTIMISE, 2, fingerprint, TestTasks.NEVER, work)
        .withTarget(Long.toString(target.counter));
  }

  private JobReplica replica(Duration deadline) {
    return replica(shared, deadline);
  }

  private JobReplica replica(SharedStore store, Duration deadline) {
    return new JobReplica(store, clock, mock(TradeRouteLiveSync.class), deadline, target);
  }

  /** A target that takes a result while its counter is the one the job names. */
  private static final class CountedTarget implements ResultWriter {

    private static final TradeRouteResult CHANGED =
        TradeRouteResult.refused(
            "v", Instant.EPOCH, TradeRouteProblemCode.TRADE_ROUTE_FLIGHT_CHANGED);

    private final List<TradeRouteResult> written = new ArrayList<>();
    private volatile long counter;
    private volatile int asked;
    private Runnable before = () -> {};
    private Runnable wantedOnce = () -> {};

    /** Runs something once before the next write asks whether it is wanted. */
    private void beforeTheWrite(Runnable step) {
      before = step;
    }

    /** Runs something once after the next write was told that it is wanted. */
    private void onceWanted(Runnable step) {
      wantedOnce = step;
    }

    @Override
    public synchronized Optional<TradeRouteResult> write(
        JobTicket ticket, TradeRouteResult found, BooleanSupplier wanted) {
      Runnable first = before;
      before = () -> {};
      first.run();
      boolean isWanted = wanted.getAsBoolean();
      asked++;
      Runnable then = wantedOnce;
      wantedOnce = () -> {};
      then.run();
      if (!isWanted) {
        return Optional.empty();
      }
      if (!Long.toString(counter).equals(ticket.target())) {
        return Optional.of(CHANGED);
      }
      counter++;
      written.add(found);
      return Optional.of(found);
    }
  }
}
