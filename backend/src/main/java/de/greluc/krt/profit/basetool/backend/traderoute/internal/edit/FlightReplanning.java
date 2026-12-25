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
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.FlightBase;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobBudget;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import java.time.Duration;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Plans the rest of a flight anew in the request that changed what is done, since both are one step
 * (REQ-TRADE-140). It counts as a job of the member.
 */
@Component
@RequiredArgsConstructor
public class FlightReplanning {

  /** After this time cargo that does not pay may stay; the flight is locked that long. */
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
    budget.spend(owner.memberId());
    PreparedEdit edit;
    try {
      edit = preparation.replanFlight(flight, owner);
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
