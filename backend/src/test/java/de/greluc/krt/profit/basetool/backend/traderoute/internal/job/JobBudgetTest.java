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

import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.metrics.RouteJobMetrics;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.metrics.TradeRouteMetricNames;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The member's budget for route jobs (REQ-TRADE-042). */
class JobBudgetTest {

  private static final UUID MEMBER = UUID.randomUUID();

  private final MovingClock clock = new MovingClock();
  private final SharedStore store = new LocalSharedStore(clock);
  private final TradeRouteProperties properties =
      BoundProperties.defaults(TradeRouteProperties.class);

  @Test
  void theJobBeyondTheBudgetIsRefusedUntilTheNextMinuteOnEveryReplica() {
    MeterRegistry registry = new SimpleMeterRegistry();
    RouteJobMetrics metrics = new RouteJobMetrics(registry, properties);
    JobBudget here = new JobBudget(store, properties, metrics, clock);
    JobBudget there = new JobBudget(store, properties, metrics, clock);
    clock.pass(Duration.ofSeconds(48));
    for (int job = 0; job < properties.jobs().budget(); job++) {
      (job % 2 == 0 ? here : there).spend(MEMBER);
    }

    assertThatThrownBy(() -> there.spend(MEMBER))
        .isInstanceOfSatisfying(
            TradeRouteProblemException.class,
            refusal -> {
              assertThat(refusal.code()).isEqualTo("TRADE_ROUTE_BUDGET_EXCEEDED");
              assertThat(refusal.responseHeaders()).isEqualTo(Map.of("Retry-After", "12"));
            });
    assertThat(
            registry
                .get(TradeRouteMetricNames.JOB_REFUSALS)
                .tag("reason", "budget")
                .counter()
                .count())
        .isEqualTo(1);
    here.spend(UUID.randomUUID());
    clock.pass(Duration.ofSeconds(12));
    here.spend(MEMBER);
  }
}
