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
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteLiveSync;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.TestTasks.Held;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.TroubledStore.Trouble;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.metrics.TradeRouteMetricNames;
import io.micrometer.core.instrument.Meter;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Every route job is counted once, whichever replicas write its end (REQ-TRADE-178). */
class RouteJobsCountedTest {

  private static final JobOwner MEMBER = new JobOwner(new UUID(7, 1), RouteJobChannel.WEB);
  private static final JobOwner OTHER = new JobOwner(new UUID(7, 2), RouteJobChannel.WEB);
  private static final RouteWork ANSWER = TestTasks.answers("v1", TestTasks.NEVER);

  private final MovingClock clock = new MovingClock();
  private final SharedStore shared = new LocalSharedStore(clock);
  private final TroubledStore redis = new TroubledStore(shared);
  private final TradeRouteLiveSync liveSync = mock(TradeRouteLiveSync.class);
  private final JobReplica here =
      new JobReplica(redis.store(), clock, liveSync, Duration.ofMinutes(1));
  private final JobReplica there = new JobReplica(shared, clock, liveSync, Duration.ofMinutes(1));
  private final JobReplica hurried = new JobReplica(shared, clock, liveSync, Duration.ofMillis(50));

  @AfterEach
  void stopReplicas() {
    redis.recover();
    Stream.of(here, there, hurried).forEach(replica -> replica.runner.stop());
  }

  @Test
  void aWebSearchCutByTheDeadlineCountsOnceAsAShortOne() {
    RouteJob job = hurried.jobs.start(TestTasks.search("a", new Held()), MEMBER);
    awaitEnd(job);
    there.jobs.stop(job.id(), MEMBER);

    awaitCounted("web search search short deadline");
    assertThat(timed(hurried)).containsExactly("search search short");
  }

  @Test
  void anExchangeSearchOverSixStopsCountsAsALongOneOfTheExchange() {
    JobOwner client = new JobOwner(MEMBER.memberId(), new RouteJobChannel("some-client"));
    here.jobs.start(TestTasks.task(RouteJobKind.OPTIMISE, 6, "a", TestTasks.NEVER, ANSWER), client);

    awaitCounted("exchange search optimise_pinned long completed");
  }

  @Test
  void anEditThatFitsNowhereAndAComputationThatFailsCountApart() {
    TradeRouteResult refused =
        TradeRouteResult.refused("v1", Instant.EPOCH, TradeRouteProblemCode.values()[0]);
    here.jobs.start(
        TestTasks.edit("a", (_, _) -> new RouteWork.Outcome(refused, true, TestTasks.NEVER)),
        MEMBER);
    here.jobs.start(
        TestTasks.edit(
            "b",
            (_, _) -> {
              throw new IllegalStateException("on purpose");
            }),
        MEMBER);

    awaitCounted("web fast replan_cargo short failed", "web fast replan_cargo short not_fitting");
    assertThat(timed(here)).containsExactly("fast replan_cargo short");
  }

  @Test
  void aStoppedJobCountsOnceAndItsComputationIsNotTimed() {
    Held held = new Held();
    RouteJob job = begun(held);

    there.jobs.stop(job.id(), MEMBER);
    there.jobs.stop(job.id(), MEMBER);
    here.beat();

    await().untilTrue(held.stoppedEarly);
    awaitCounted("web search search short stopped");
    assertThat(timed(here)).isEmpty();
  }

  @Test
  void aStopThatMeetsTheEndCountsOnce() {
    Held held = new Held();
    RouteJob job = begun(held);
    String lease = "lease:" + here.store.find(job.id(), MEMBER).orElseThrow().runId();
    AtomicBoolean ended = new AtomicBoolean();
    redis.fail(
        Trouble.LOST,
        (command, _) -> {
          if (command.equals("take") && !ended.getAndSet(true)) {
            held.letGo.set(true);
            await().until(() -> shared.read(lease).isEmpty());
          }
          return false;
        });

    RouteJob stopped = here.jobs.stop(job.id(), MEMBER);

    assertThat(ended).isTrue();
    assertThat(stopped.status()).isEqualTo(RouteJobStatus.STOPPED);
    assertThat(counted()).containsExactly("web search search short stopped");
  }

  @Test
  void aStoppedJobWhoseResultCannotBeWrittenCountsAsFailed() {
    JobReplica writing =
        new JobReplica(
            shared,
            clock,
            liveSync,
            Duration.ofMinutes(1),
            (_, _, _) -> {
              throw new IllegalStateException("on purpose");
            });
    Held held = new Held();
    held.improvement.set("best");
    RouteJob job = writing.jobs.start(TestTasks.search("a", held).withTarget("the target"), MEMBER);
    await().until(() -> held.improvement.get() == null);

    assertThat(writing.jobs.stop(job.id(), MEMBER).status()).isEqualTo(RouteJobStatus.ABORTED);
    writing.runner.stop();

    assertThat(countedBy(writing)).containsExactly("web search search short failed");
  }

  @Test
  void aStarterThatLeftIsNotCountedAgainAtTheEndOfTheOthers() {
    Held held = new Held();
    RouteJob mine = begun(held);
    RouteJob theirs = there.jobs.start(TestTasks.search("a", ANSWER), OTHER);
    here.jobs.stop(mine.id(), MEMBER);

    held.letGo.set(true);
    await().until(() -> there.jobs.read(theirs.id(), OTHER).status().isEnded());
    here.runner.stop();

    assertThat(counted())
        .containsExactly("web search search short joined", "web search search short stopped");
  }

  @Test
  void aJobThatJoinedIsNotCountedAgainWhenItStops() {
    Held held = new Held();
    begun(held);
    RouteJob theirs = there.jobs.start(TestTasks.search("a", ANSWER), OTHER);
    there.jobs.stop(theirs.id(), OTHER);
    held.letGo.set(true);

    awaitCounted("web search search short completed", "web search search short joined");
  }

  @Test
  void aFinishedEqualComputationCountsAsACacheHit() {
    awaitEnd(here.jobs.start(TestTasks.search("a", ANSWER), MEMBER));

    there.jobs.start(TestTasks.search("a", ANSWER), OTHER);

    awaitCounted("web search search short cache_hit", "web search search short completed");
  }

  @Test
  void aSearchThatANewerOneReplacesCountsAsDiscarded() {
    begun(new Held());

    there.jobs.start(TestTasks.search("b", new Held()), MEMBER);

    awaitCounted("web search search short discarded");
  }

  @Test
  void aRunningJobThatNewerOnesPushOutCountsAsDiscarded() {
    begun(new Held());

    pushOut();

    awaitCountedBesideCompleted("web search search short discarded");
  }

  @Test
  void aJobWhoseReplicaDiedCountsOnceHoweverManyReadIt() {
    RouteJob job = begun(new Held());
    there.jobs.start(TestTasks.search("a", ANSWER), OTHER);
    clock.pass(RouteJobStore.LEASE);
    assertThat(counted()).containsExactly("web search search short joined");

    assertThat(there.jobs.read(job.id(), MEMBER).status()).isEqualTo(RouteJobStatus.ABORTED);
    hurried.jobs.read(job.id(), MEMBER);
    here.beat();

    assertThat(counted())
        .containsExactly("web search search short joined", "web search search short lease_expired");
  }

  @Test
  void aJobWhoseReplicaShutsDownCountsAsLost() {
    RouteJob job = begun(new Held());

    here.runner.stop();
    there.jobs.read(job.id(), MEMBER);

    assertThat(counted()).containsExactly("web search search short lease_expired");
  }

  @Test
  void aJobWhoseReplicaDiedAndThatNewerOnesPushOutCountsAsLost() {
    begun(new Held());
    clock.pass(RouteJobStore.LEASE);

    pushOut();

    awaitCountedBesideCompleted("web search search short lease_expired");
  }

  @Test
  void aJobWhoseReplicaShutsDownWhileItsResultIsWrittenCountsAsLost() {
    Map<UUID, Thread> writers = new ConcurrentHashMap<>();
    JobReplica writing =
        new JobReplica(
            redis.store(),
            clock,
            liveSync,
            Duration.ofMinutes(1),
            (ticket, found, wanted) -> {
              writers.put(ticket.runId(), Thread.currentThread());
              while (wanted.getAsBoolean()) {
                Thread.onSpinWait();
              }
              return Optional.empty();
            });
    writing.jobs.start(TestTasks.edit("a", ANSWER), MEMBER);
    writing.jobs.start(TestTasks.edit("b", ANSWER), OTHER);
    await().until(() -> writers.size() == 2);
    Thread stopping = Thread.currentThread();
    AtomicBoolean waited = new AtomicBoolean();
    redis.fail(
        Trouble.LOST,
        (command, key) -> {
          if (Thread.currentThread() == stopping
              && command.equals("prolong")
              && key.startsWith("lease:")
              && !waited.getAndSet(true)) {
            Thread other =
                writers.entrySet().stream()
                    .filter(writer -> !key.endsWith(writer.getKey().toString()))
                    .map(Map.Entry::getValue)
                    .findFirst()
                    .orElseThrow();
            await().until(() -> other.getState() == Thread.State.WAITING);
          }
          return false;
        });

    writing.runner.stop();

    assertThat(waited).isTrue();
    assertThat(countedBy(writing))
        .containsExactly(
            "web fast replan_cargo short lease_expired",
            "web fast replan_cargo short lease_expired");
  }

  @Test
  void aJobWhoseEndCannotBeToldAtTheShutdownIsCountedAllTheSame() {
    begun(new Held());
    redis.fail(Trouble.LOST, (command, key) -> command.equals("prolong") && key.startsWith("job:"));

    here.runner.stop();

    assertThat(redis.refused).isNotEmpty();
    assertThat(counted()).containsExactly("web search search short lease_expired");
  }

  @Test
  void aFinishedJobWhoseEndOnlyTheShutdownCanStoreCountsAsCompleted() {
    Thread stopping = Thread.currentThread();
    redis.fail(
        Trouble.LOST,
        (command, key) ->
            Thread.currentThread() != stopping
                && command.equals("claim")
                && key.startsWith("end:"));
    RouteJob job = here.jobs.start(TestTasks.search("a", ANSWER), MEMBER);
    await().until(() -> !redis.refused.isEmpty());

    here.runner.stop();

    assertThat(there.jobs.read(job.id(), MEMBER).status()).isEqualTo(RouteJobStatus.COMPLETED);
    assertThat(counted()).containsExactly("web search search short completed");
  }

  @Test
  void aCountThatFailsCostsNoResult() {
    redis.fail(Trouble.LOST, (command, key) -> command.equals("claim") && isOwnCount(key));

    RouteJob job = here.jobs.start(TestTasks.search("a", ANSWER), MEMBER);

    awaitEnd(job);
    await().until(() -> !redis.refused.isEmpty());
    assertThat(there.jobs.read(job.id(), MEMBER).status()).isEqualTo(RouteJobStatus.COMPLETED);
    assertThat(counted()).isEmpty();
  }

  @Test
  void aCountThatFailsCostsNoStop() {
    RouteJob job = begun(new Held());
    redis.fail(Trouble.LOST, (command, key) -> command.equals("claim") && isOwnCount(key));

    RouteJob stopped = here.jobs.stop(job.id(), MEMBER);

    assertThat(redis.refused).isNotEmpty();
    assertThat(stopped.status()).isEqualTo(RouteJobStatus.STOPPED);
    assertThat(counted()).isEmpty();
  }

  @Test
  void eachLackOfRoomCountsOnceUnderItsReason() {
    JobOwner client = new JobOwner(UUID.randomUUID(), new RouteJobChannel("some-client"));
    here.jobs.start(TestTasks.search("client", new Held()), client);
    refuses(
        TestTasks.search("client 2", new Held()),
        new JobOwner(UUID.randomUUID(), client.channel()));
    assertThat(refusals()).containsExactly("exchange_slot_busy 1");

    fill(RouteJobKind.SEARCH, 2, 1 + here.properties.jobs().shortQueue());
    fill(RouteJobKind.SEARCH, 6, 1 + here.properties.jobs().longQueue());
    here.jobs.start(TestTasks.edit("one", new Held()), MEMBER);
    here.jobs.start(TestTasks.edit("two", new Held()), MEMBER);
    refuses(TestTasks.edit("three", new Held()), MEMBER);
    fill(RouteJobKind.CANDIDATES, 2, here.properties.jobs().fastQueue());

    assertThat(refusals())
        .containsExactly(
            "edit_limit 1",
            "exchange_slot_busy 1",
            "fast_lane_full 1",
            "long_slot_full 1",
            "search_lane_full 1");
    assertThat(counted()).isEmpty();
  }

  @Test
  void aReplicaThatShutsDownRefusesWithoutCountingALackOfRoom() {
    here.runner.stop();

    refuses(TestTasks.search("a", ANSWER), MEMBER);

    assertThat(refusals()).isEmpty();
  }

  /** Takes the last free places of a lane and asks for one more. */
  private void fill(RouteJobKind kind, int stops, int free) {
    for (int job = 0; job < free; job++) {
      here.jobs.start(task(kind, stops, "job " + job), someone());
    }
    refuses(task(kind, stops, "one more"), someone());
  }

  private static RouteTask task(RouteJobKind kind, int stops, String name) {
    return TestTasks.task(kind, stops, kind + " " + stops + name, TestTasks.NEVER, new Held());
  }

  private static JobOwner someone() {
    return new JobOwner(UUID.randomUUID(), RouteJobChannel.WEB);
  }

  private void refuses(RouteTask task, JobOwner owner) {
    assertThatThrownBy(() -> here.jobs.start(task, owner))
        .isInstanceOf(TradeRouteProblemException.class);
  }

  private RouteJob begun(Held held) {
    RouteJob job = here.jobs.start(TestTasks.search("a", held), MEMBER);
    await().until(() -> held.begun.getCount() == 0);
    return job;
  }

  /** Starts as many edit steps as the member keeps jobs, one after the other. */
  private void pushOut() {
    for (int job = 0; job < here.properties.jobs().kept(); job++) {
      clock.pass(Duration.ofMillis(1));
      RouteJob edit = there.jobs.start(TestTasks.edit("edit " + job, ANSWER), MEMBER);
      await().until(() -> there.jobs.read(edit.id(), MEMBER).status().isEnded());
    }
  }

  private void awaitCountedBesideCompleted(String line) {
    await()
        .untilAsserted(() ->
            assertThat(counted())
                .hasSize(here.properties.jobs().kept() + 1)
                .filteredOn(counted -> !counted.endsWith(" completed"))
                .containsExactly(line));
  }

  private void awaitEnd(RouteJob job) {
    await().until(() -> there.jobs.read(job.id(), MEMBER).status().isEnded());
  }

  private static boolean isOwnCount(String key) {
    return key.startsWith("counted:");
  }

  private void awaitCounted(String... jobs) {
    await().untilAsserted(() -> assertThat(counted()).containsExactly(jobs));
  }

  /** One line for every counted job of all replicas. */
  private List<String> counted() {
    return countedBy(here, there, hurried);
  }

  private static List<String> countedBy(JobReplica... replicas) {
    return Stream.of(replicas)
        .flatMap(replica -> replica.registry.find(TradeRouteMetricNames.JOBS).counters().stream())
        .flatMap(counter ->
            Stream.generate(() -> labels(counter, "channel", "lane", "type", "length", "outcome"))
                .limit((long) counter.count()))
        .sorted()
        .toList();
  }

  private List<String> refusals() {
    return here.registry.find(TradeRouteMetricNames.JOB_REFUSALS).counters().stream()
        .filter(counter -> counter.count() > 0)
        .map(counter -> labels(counter, "reason") + " " + (long) counter.count())
        .sorted()
        .toList();
  }

  /** The shapes of the timed computations; each one ran for some time. */
  private static List<String> timed(JobReplica replica) {
    return replica.registry.find(TradeRouteMetricNames.JOB_DURATION).timers().stream()
        .filter(timer -> timer.count() == 1 && timer.totalTime(TimeUnit.NANOSECONDS) > 0)
        .map(timer -> labels(timer, "lane", "type", "length"))
        .toList();
  }

  private static String labels(Meter meter, String... names) {
    return String.join(" ", Stream.of(names).map(meter.getId()::getTag).toList());
  }
}
