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
import static org.awaitility.Awaitility.await;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The order and the limits of a lane (REQ-TRADE-042). */
class JobLaneTest {

  private static final int ALL = Integer.MAX_VALUE;

  private final List<String> begun = new CopyOnWriteArrayList<>();
  private final CountDownLatch gate = new CountDownLatch(1);
  private JobLane lane;

  @AfterEach
  void close() {
    gate.countDown();
    lane.close();
  }

  @Test
  void aJobWaitsForASlotAndStartsInTheOrderOfItsArrival() {
    lane = lane(1, 3, ALL, false, false);
    CountDownLatch first = new CountDownLatch(1);
    start(web(), "first", first);
    start(web(), "second", gate);
    start(web(), "third", gate);

    await().untilAsserted(() -> assertThat(begun).containsExactly("first"));
    first.countDown();
    await().untilAsserted(() -> assertThat(begun).containsExactly("first", "second"));
    gate.countDown();
    await().untilAsserted(() -> assertThat(begun).containsExactly("first", "second", "third"));
  }

  @Test
  void aFullQueueTakesNoFurtherJobUntilOneIsGone() {
    lane = lane(1, 1, ALL, false, false);
    start(web(), "running", gate);
    JobLane.Place waiting = start(web(), "waiting", gate);

    assertThat(lane.take(web())).isEqualTo(JobLane.Refusal.FULL);
    assertThat(waiting.giveUp()).isTrue();
    assertThat(lane.take(web())).isInstanceOf(JobLane.Place.class);
  }

  @Test
  void aWaitingJobOfTheWebStartsBeforeAnEarlierOneOfTheExchange() {
    lane = lane(1, 4, ALL, true, true);
    CountDownLatch first = new CountDownLatch(1);
    start(web(), "running", first);
    start(exchange(), "exchange 1", gate);
    start(exchange(), "exchange 2", gate);
    start(web(), "web 1", gate);
    start(web(), "web 2", gate);
    gate.countDown();
    first.countDown();

    await()
        .untilAsserted(() ->
            assertThat(begun)
                .containsExactly("running", "web 1", "web 2", "exchange 1", "exchange 2"));
  }

  @Test
  void aWaitingJobKnowsHowManyRunOrWaitBeforeIt() {
    lane = lane(1, 4, ALL, true, true);
    CountDownLatch first = new CountDownLatch(1);
    JobLane.Place running = start(web(), "running", first);
    JobLane.Place exchange = start(exchange(), "exchange", gate);
    JobLane.Place web = start(web(), "web", gate);

    assertThat(List.of(running.ahead(), web.ahead(), exchange.ahead())).containsExactly(0, 1, 2);
    assertThat(((JobLane.Place) lane.take(web())).ahead()).isEqualTo(2);

    first.countDown();
    await()
        .untilAsserted(
            () -> assertThat(List.of(web.ahead(), exchange.ahead())).containsExactly(0, 1));
  }

  @Test
  void theExchangeHoldsOneJobWhileTheWebStillGetsIn() {
    lane = lane(2, 4, 1, false, true);
    start(exchange(), "exchange", gate);

    assertThat(lane.take(exchange())).isEqualTo(JobLane.Refusal.EXCHANGE_SHARE_USED);
    start(web(), "web", gate);

    await().untilAsserted(() -> assertThat(begun).containsExactlyInAnyOrder("exchange", "web"));
  }

  @Test
  void aFullLaneTellsAnExchangeJobThatItIsFull_andAClosedOneThatItIsClosed() {
    lane = lane(1, 0, 1, false, true);
    start(exchange(), "exchange", gate);

    assertThat(lane.take(exchange())).isEqualTo(JobLane.Refusal.FULL);
    lane.close();
    assertThat(lane.take(web())).isEqualTo(JobLane.Refusal.CLOSED);
  }

  @Test
  void aNewSearchOfAnOwnerTakesTheOlderOnesPlaceAndWaitsForTheShare() {
    lane = lane(2, 0, 1, false, true);
    JobOwner client = exchange();
    CountDownLatch older = new CountDownLatch(1);
    start(client, "older", older);

    start(client, "newer", gate);

    await().untilAsserted(() -> assertThat(begun).containsExactly("older"));
    older.countDown();
    await().untilAsserted(() -> assertThat(begun).containsExactly("older", "newer"));
  }

  @Test
  void aLaneWithoutTheOneEachRuleCountsEveryJobOfAnOwner() {
    lane = lane(1, 0, ALL, false, false);
    JobOwner owner = web();
    start(owner, "only", gate);

    assertThat(lane.take(owner)).isEqualTo(JobLane.Refusal.FULL);
  }

  @Test
  void aMemberAtTheLimitHearsSoOnEveryChannelBeforeAnythingElseIsAsked() {
    lane = new JobLane("test-lane", new JobLane.Rules(1, 2, ALL, false, false, 2));
    JobOwner member = web();
    JobOwner onExchange = new JobOwner(member.memberId(), exchange().channel());
    start(member, "running", gate);
    JobLane.Place waiting = start(onExchange, "waiting", gate);

    assertThat(lane.take(member)).isEqualTo(JobLane.Refusal.MEMBER_LIMIT);
    assertThat(lane.take(onExchange)).isEqualTo(JobLane.Refusal.MEMBER_LIMIT);
    JobLane.Place other = place(web());
    assertThat(lane.take(member)).isEqualTo(JobLane.Refusal.MEMBER_LIMIT);
    assertThat(lane.take(web())).isEqualTo(JobLane.Refusal.FULL);

    other.giveUp();
    waiting.giveUp();
    assertThat(lane.take(member)).isInstanceOf(JobLane.Place.class);
  }

  @Test
  void aRunningJobKeepsItsSlotAndADroppedOneNeverStarts() {
    lane = lane(1, 2, ALL, false, false);
    JobLane.Place running = start(web(), "running", gate);
    JobLane.Place dropped = start(web(), "dropped", gate);
    start(web(), "last", gate);
    await().untilAsserted(() -> assertThat(begun).containsExactly("running"));

    assertThat(running.giveUp()).isFalse();
    assertThat(dropped.giveUp()).isTrue();
    gate.countDown();

    await().untilAsserted(() -> assertThat(begun).containsExactly("running", "last"));
  }

  @Test
  void aJobThatFailsFreesItsSlot() {
    lane = lane(1, 1, ALL, false, false);
    place(web())
        .start(() -> {
          throw new IllegalStateException("on purpose");
        });
    start(web(), "next", gate);

    await()
        .dontCatchUncaughtExceptions()
        .untilAsserted(() -> assertThat(begun).containsExactly("next"));
  }

  private JobLane.Place start(JobOwner owner, String name, CountDownLatch until) {
    JobLane.Place place = place(owner);
    place.start(() -> {
      begun.add(name);
      try {
        until.await();
      } catch (InterruptedException _) {
        Thread.currentThread().interrupt();
      }
    });
    return place;
  }

  private JobLane.Place place(JobOwner owner) {
    return (JobLane.Place) lane.take(owner);
  }

  private static JobLane lane(int slots, int queue, int share, boolean webFirst, boolean oneEach) {
    return new JobLane("test-lane", new JobLane.Rules(slots, queue, share, webFirst, oneEach, ALL));
  }

  private static JobOwner web() {
    return new JobOwner(UUID.randomUUID(), RouteJobChannel.WEB);
  }

  private static JobOwner exchange() {
    return new JobOwner(UUID.randomUUID(), new RouteJobChannel("some-client"));
  }
}
