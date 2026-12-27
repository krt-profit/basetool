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
import static org.mockito.Mockito.mock;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobStatus;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteLiveSync;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** What replicas tell each other about a job (REQ-TRADE-039). */
class RouteJobStoreTest {

  private static final UUID WORKER = new UUID(1, 1);
  private static final UUID OTHER = new UUID(1, 2);

  private final MovingClock clock = new MovingClock();
  private final SharedStore shared = new LocalSharedStore(clock);
  private final JobReplica here = replica();
  private final JobReplica there = replica();
  private final RouteRun run = RouteRun.queued(TestTasks.NEVER, 0).started(clock.instant());

  private final JsonMapper json = JsonMapper.builder().build();

  @AfterEach
  void stopReplicas() {
    here.runner.stop();
    there.runner.stop();
  }

  @Test
  void ofTwoEndsTheFirstTakesEffect_alsoWhenItsWriterRepeatsIt() {
    here.store.lease(run.id());
    here.store.save(run);
    RouteRun completed = ended(RouteJobStatus.COMPLETED);

    assertThat(here.store.saveEnd(completed, WORKER)).isTrue();
    assertThat(there.store.saveEnd(ended(RouteJobStatus.ABORTED), OTHER)).isFalse();
    assertThat(here.store.saveEnd(completed, WORKER)).isTrue();

    assertThat(there.store.find(run.id())).contains(completed);
  }

  @Test
  void anEndDoesNotTakeEffectOnceAnotherReplicaCountedTheRunAsAborted() {
    here.store.lease(run.id());
    here.store.save(run);
    clock.pass(RouteJobStore.LEASE);
    RouteRun aborted = there.store.find(run.id()).orElseThrow();

    assertThat(aborted.status()).isEqualTo(RouteJobStatus.ABORTED);
    assertThat(here.store.saveEnd(ended(RouteJobStatus.COMPLETED), WORKER)).isFalse();
    assertThat(here.store.find(run.id())).contains(aborted);
  }

  @Test
  void anAbortThatAnotherReplicaIsStoringIsShownAndNotStoredAgain() {
    here.store.save(run);
    Optional<String> running = shared.read("run:" + run.id());
    shared.claim("end:" + run.id(), OTHER.toString(), RouteJobStore.LEASE);

    assertThat(here.store.find(run.id()).orElseThrow().status()).isEqualTo(RouteJobStatus.ABORTED);

    assertThat(shared.read("run:" + run.id())).isPresent().isEqualTo(running);
    clock.pass(RouteJobStore.LEASE);
    here.store.find(run.id());
    assertThat(shared.read("run:" + run.id())).isPresent().isNotEqualTo(running);
  }

  @Test
  void anotherReplicaKnowsHowManyStopsAJobPlans() {
    JobOwner owner = new JobOwner(new UUID(7, 1), RouteJobChannel.WEB);
    RouteJob job =
        here.jobs.start(
            TestTasks.task(
                RouteJobKind.SEARCH,
                6,
                "six",
                TestTasks.NEVER,
                TestTasks.answers("v1", TestTasks.NEVER)),
            owner);

    assertThat(there.store.find(job.id(), owner).orElseThrow().stops()).isEqualTo(6);
  }

  @Test
  void aJobStoredWithoutATargetIsStillRead() {
    JobOwner owner = new JobOwner(new UUID(7, 1), RouteJobChannel.WEB);
    RouteTask task = TestTasks.edit("a", TestTasks.answers("v1", TestTasks.NEVER)).withTarget("t");
    String key = "job:" + here.jobs.start(task, owner).id();
    JobTicket ticket = stored(key, JobTicket.class);
    ObjectNode older = stored(key, ObjectNode.class);
    older.remove("target");
    shared.write(key, CompactJson.write(json, older), Duration.ofMinutes(1));

    assertThat(ticket.target()).isEqualTo("t");
    assertThat(there.store.find(ticket.id(), owner).orElseThrow())
        .usingRecursiveComparison()
        .ignoringFields("target")
        .isEqualTo(ticket);
    assertThat(there.store.find(ticket.id(), owner).orElseThrow().target()).isNull();
  }

  private <T> T stored(String key, Class<T> type) {
    return CompactJson.read(json, shared.read(key).orElseThrow(), type).orElseThrow();
  }

  private RouteRun ended(RouteJobStatus how) {
    return run.ended(how, clock.instant(), null, TestTasks.NEVER);
  }

  private JobReplica replica() {
    return new JobReplica(shared, clock, mock(TradeRouteLiveSync.class), Duration.ofMinutes(1));
  }
}
