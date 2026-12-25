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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteJobDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteRequestDto;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RoutePlanning;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

/** Starts, reads and stops the route jobs of a client (REQ-TXCH-009 to REQ-TXCH-012). */
@Service
@RequiredArgsConstructor
public class ExchangeTradeRouteJobService {

  private final RoutePlanning planning;
  private final TradeRouteReferenceReader references;
  private final TradeRouteRequestMapper requests;
  private final TradeRouteJobAnswers answers;

  /**
   * Starts a search.
   *
   * @param asked what the client asks for
   * @param caller the acting member and client
   * @param authentication the same caller with its capabilities
   * @return the job, waiting, running or answered
   */
  @NotNull
  public ExchangeTradeRouteJobDto search(
      @NotNull ExchangeTradeRouteRequestDto asked,
      @NotNull ExchangeCaller caller,
      @NotNull Authentication authentication) {
    requests.requireShips(asked.ships(), authentication);
    TradeRouteReferenceReader.Resolved<RouteRequest> request =
        references.resolve(known -> requests.request(asked, "", known));
    return answers.job(
        request.calling(
            () -> planning.search(caller.member(), TradeRouteChannel.of(caller), request.value())));
  }

  /**
   * Reads a job.
   *
   * @param jobId the job
   * @param caller the acting member and client
   * @param authentication the same caller with its capabilities
   * @return the job as it stands
   */
  @NotNull
  public ExchangeTradeRouteJobDto read(
      @NotNull UUID jobId, @NotNull ExchangeCaller caller, @NotNull Authentication authentication) {
    return answers.job(readable(jobId, caller, authentication));
  }

  /**
   * Stops a job, which keeps the best route it found.
   *
   * @param jobId the job
   * @param caller the acting member and client
   * @param authentication the same caller with its capabilities
   * @return the job as it stands
   */
  @NotNull
  public ExchangeTradeRouteJobDto stop(
      @NotNull UUID jobId, @NotNull ExchangeCaller caller, @NotNull Authentication authentication) {
    RouteJob job = readable(jobId, caller, authentication);
    return answers.job(planning.stop(caller.member(), TradeRouteChannel.of(caller), job.id()));
  }

  @NotNull
  private RouteJob readable(
      @NotNull UUID jobId, @NotNull ExchangeCaller caller, @NotNull Authentication authentication) {
    RouteJob job = planning.read(caller.member(), TradeRouteChannel.of(caller), jobId);
    answers.requireReadable(job, authentication);
    return job;
  }
}
