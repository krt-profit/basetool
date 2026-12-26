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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flight;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.backend.support.HeldRows;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightLoadingJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightMarksRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.FlightStepRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import java.util.List;
import java.util.concurrent.Callable;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

/** A step counts only on the steps its caller saw (REQ-TRADE-138, REQ-TRADE-143). */
@SpringBootTest
class FlightStepCounterTest {

  private static final String FLIGHT =
      "SELECT id FROM trade_route_flight WHERE user_id = ? FOR UPDATE";

  @Autowired private ApplicationContext context;
  @Autowired private FlightProgress progress;
  @Autowired private FlightChanges changes;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private FlightWorld world;
  private MemberFlight flight;

  @BeforeEach
  void setUp() {
    world = new FlightWorld(context, committed);
    flight = world.flying(world.market.a, world.market.c);
  }

  @Test
  void aStepThatLandsLateMovesNothing_alsoFromTheStepItNames() {
    MemberFlight moved = step(0, 1, 0);
    assertThat(step(0, 1, 0)).isEqualTo(moved);
    MemberFlight back = step(1, 0, moved.stepCounter());

    assertThatExceptionOfType(ObjectOptimisticLockingFailureException.class)
        .isThrownBy(() -> step(0, 1, 0));

    assertThat(changes.show(world.member())).isEqualTo(back);
    assertThat(back.step()).isZero();
    assertThat(back.stepCounter()).isEqualTo(2);
    assertThat(step(0, 1, 2).stepCounter()).isEqualTo(3);
  }

  @Test
  void aTickAndAStepAtTheSameMomentBothCount() {
    FlightLoadingJob bought = flight.loadingJobs().getFirst();

    together(() -> world.tick(flight, bought), () -> step(0, 1, 0));

    MemberFlight now = changes.show(world.member());
    assertThat(now.step()).isEqualTo(1);
    assertThat(now.stepCounter()).isEqualTo(1);
    assertThat(now.loadingJobs().getFirst().actualScu()).isEqualTo(bought.plannedScu());
  }

  @Test
  void aStepAndAMarkAtTheSameMomentBothCount() {
    together(
        () -> step(0, 1, 0),
        () ->
            changes.mark(
                world.writer,
                flight.id(),
                new FlightMarksRequest(List.of(), flight.routeCounter())));

    MemberFlight now = changes.show(world.member());
    assertThat(now.step()).isEqualTo(1);
    assertThat(now.stepCounter()).isEqualTo(1);
  }

  private void together(
      @NotNull Callable<MemberFlight> first, @NotNull Callable<MemberFlight> second) {
    new HeldRows(context).holding(List.of(first, second), FLIGHT, world.member());
  }

  @NotNull
  private MemberFlight step(int from, int to, int counter) {
    return progress.step(world.writer, flight.id(), new FlightStepRequest(from, to, counter));
  }
}
