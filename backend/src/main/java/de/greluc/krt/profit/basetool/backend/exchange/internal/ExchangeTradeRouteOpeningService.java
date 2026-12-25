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
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteOpenDto.ExchangeTradeRouteOpenSavedDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteOpenDto.ExchangeTradeRouteOpenSharedDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteRequestDto.ExchangeTradeShipEntryDto;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberSavedRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RoutePlanning;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.SavedRouteView;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

/** Opens the member's saved routes and shared ones for a client as route jobs (REQ-TXCH-014). */
@Service
@RequiredArgsConstructor
public class ExchangeTradeRouteOpeningService {

  private static final String SHIPS = "/ships";

  private final ExchangeGate gate;
  private final RoutePlanning planning;
  private final MemberSavedRoutes savedRoutes;
  private final TradeRouteLoadouts loadouts;
  private final TradeRouteRequestMapper requests;
  private final TradeRouteReferenceReader references;
  private final TradeRouteJobAnswers answers;

  /**
   * Computes a saved route anew on its stops.
   *
   * @param asked the route and, if the client brings some, the ships
   * @param caller the acting member and client
   * @param authentication the same caller with its capabilities
   * @return the job
   */
  @NotNull
  public ExchangeTradeRouteJobDto openSaved(
      @NotNull ExchangeTradeRouteOpenSavedDto asked,
      @NotNull ExchangeCaller caller,
      @NotNull Authentication authentication) {
    gate.requireFurther(ExchangeCapability.TRADE_ROUTES_READ, authentication);
    requests.requireShips(asked.ships(), authentication);
    SavedRouteView route =
        loadouts.requireShowable(
            TradeRouteLookups.saved(() -> savedRoutes.read(caller.member(), asked.savedRouteId())));
    if (asked.ships() == null) {
      requests.requireShipsOf(route.request(), authentication);
    }
    TradeRouteReferenceReader.Resolved<List<RouteShipEntry>> ships = shipsOf(asked.ships());
    return answers.job(
        TradeRouteLookups.saved(() ->
            ships.calling(() ->
                planning.openSaved(
                    caller.member(),
                    TradeRouteChannel.of(caller),
                    route.id(),
                    ships.value(),
                    job -> answers.requireReadable(job, authentication)))));
  }

  /**
   * Computes a shared route anew on its stops; nothing is stored.
   *
   * @param asked the code and, if the client brings some, the ships
   * @param caller the acting member and client
   * @param authentication the same caller with its capabilities
   * @return the job
   */
  @NotNull
  public ExchangeTradeRouteJobDto openShared(
      @NotNull ExchangeTradeRouteOpenSharedDto asked,
      @NotNull ExchangeCaller caller,
      @NotNull Authentication authentication) {
    requests.requireShips(asked.ships(), authentication);
    TradeRouteReferenceReader.Resolved<List<RouteShipEntry>> ships = shipsOf(asked.ships());
    return answers.job(
        TradeRouteLookups.shared(() ->
            ships.calling(() ->
                planning.openShared(
                    caller.member(), TradeRouteChannel.of(caller), asked.code(), ships.value()))));
  }

  @NotNull
  private TradeRouteReferenceReader.Resolved<List<RouteShipEntry>> shipsOf(
      @Nullable List<ExchangeTradeShipEntryDto> asked) {
    return references.resolve(
        known -> asked == null ? List.of() : requests.ships(asked, SHIPS, known));
  }
}
