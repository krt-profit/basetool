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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.edit;

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightBase;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobBudget;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Plans the cargo of a flight anew within the request that needs it: its rest once what is done
 * changed (REQ-TRADE-140), or its whole route to store it. Each plan counts as a job of the member.
 */
@Component
@RequiredArgsConstructor
public class FlightReplanning {

  /**
   * After this time cargo that does not pay may stay; a flight's rest keeps it locked that long.
   */
  private static final Duration DEADLINE = Duration.ofSeconds(5);

  private final JobBudget budget;
  private final EditPreparation preparation;
  private final RouteEditComputation computation;

  /**
   * Plans the cargo of the stops that are still open.
   *
   * @param flight the flight as it stands now
   * @param owner who changed it
   * @return the whole route with the difference to the one before, or nothing when today's data
   *     cannot plan it
   * @throws TradeRouteProblemException when the member's job budget is used up
   */
  @NotNull
  public Optional<TradeRouteResult> replan(@NotNull FlightBase flight, @NotNull JobOwner owner) {
    return planned(() -> preparation.replanFlight(flight, owner), owner);
  }

  /**
   * Plans the cargo of all stops of a flown route as if nothing had been loaded, with the ships and
   * the starting capital it was flown with (REQ-TRADE-148). No transaction is open meanwhile, so
   * that nothing stays locked for the length of a plan.
   *
   * @param flown the route
   * @param owner who asks
   * @return the route with today's cargo, or nothing when today's data cannot plan it
   * @throws TradeRouteProblemException when the member's job budget is used up
   */
  @NotNull
  @Transactional(propagation = Propagation.NEVER)
  public Optional<TradeRouteResult> planWhole(
      @NotNull RouteContent flown, @NotNull JobOwner owner) {
    return planned(
        () ->
            preparation.recheck(flown.frozenRequest(), flown.getRoute(), Set.of(), Map.of(), owner),
        owner);
  }

  @NotNull
  private Optional<TradeRouteResult> planned(
      @NotNull Supplier<PreparedEdit> prepared, @NotNull JobOwner owner) {
    budget.spend(owner.memberId());
    PreparedEdit edit;
    try {
      edit = prepared.get();
    } catch (TradeRouteProblemException _) {
      return Optional.empty();
    }
    long start = System.nanoTime();
    return Optional.of(
            computation
                .replan(edit, () -> System.nanoTime() - start >= DEADLINE.toNanos())
                .result())
        .filter(result -> !result.routes().isEmpty());
  }
}
