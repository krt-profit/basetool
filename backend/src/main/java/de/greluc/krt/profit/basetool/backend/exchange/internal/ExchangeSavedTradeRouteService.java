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

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteListDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteListDto.ExchangeSavedTradeRouteItemDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteWriteDto.ExchangeSavedTradeRouteContentDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteWriteDto.ExchangeSavedTradeRouteCreateDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteWriteDto.ExchangeSavedTradeRouteDeletedDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteWriteDto.ExchangeSavedTradeRouteLabelDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteWriteDto.ExchangeSavedTradeRouteWrittenDto;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberSavedRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.PriceSync;
import de.greluc.krt.profit.basetool.backend.traderoute.api.PriceSyncReader;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.SavedRouteVersions;
import de.greluc.krt.profit.basetool.backend.traderoute.api.SavedRouteView;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Serves the member's saved trade routes to a client (REQ-TXCH-017). Every rule is the route
 * tool's; a route with a loadout or a hangar ship the client may not read is only listed.
 */
@Service
@RequiredArgsConstructor
public class ExchangeSavedTradeRouteService {

  private final MemberSavedRoutes routes;
  private final TradeRouteHoldings holdings;
  private final TradeRouteLoadouts loadouts;
  private final TradeRouteRequestMapper requests;
  private final TradeRouteNameReader names;
  private final PriceSyncReader syncs;

  /**
   * Lists the member's saved routes.
   *
   * @param caller the acting member and client
   * @param authentication the same caller with its capabilities
   * @return the routes, last opened first
   */
  @NotNull
  @Transactional(readOnly = true)
  public ExchangeSavedTradeRouteListDto list(
      @NotNull ExchangeCaller caller, @NotNull Authentication authentication) {
    List<TradeRouteHoldings.Listed<SavedRouteView>> saved =
        holdings.savedRoutes(caller, authentication);
    PriceSync sync = syncs.current();
    return names.named(known ->
        new ExchangeSavedTradeRouteListDto(
            saved.stream().map(route -> item(route, known, sync)).toList()));
  }

  /**
   * Reads one saved route.
   *
   * @param caller the acting member and client
   * @param routeId the route
   * @param authentication the same caller with its capabilities
   * @return the route with its content
   */
  @NotNull
  @Transactional(readOnly = true)
  public ExchangeSavedTradeRouteDto read(
      @NotNull ExchangeCaller caller,
      @NotNull UUID routeId,
      @NotNull Authentication authentication) {
    SavedRouteView route = holdings.saved(routeId, caller, authentication);
    TradeRouteLoadoutAccess access = loadouts.of(authentication);
    PriceSync sync = syncs.current();
    return names.named(known ->
        new ExchangeSavedTradeRouteDto(
            route.id(),
            route.name(),
            route.note(),
            route.labelVersion(),
            route.contentVersion(),
            route.lastOpenedAt(),
            route.dataVersion(),
            sync.of(route.dataVersion()),
            requests.shown(route.request(), access),
            TradeRouteJobAnswers.ships(route.ships()),
            TradeRouteRequestMapper.hasFrozenShips(route.request()),
            new TradeRouteMapper(known).route(0, route.route(), route.ships())));
  }

  /**
   * Saves a route a job of the client found.
   *
   * @param caller the acting member and client
   * @param body the job's route and the label
   * @param authentication the same caller with its capabilities
   * @return the saved route
   */
  @NotNull
  @Transactional
  public ExchangeSavedTradeRouteWrittenDto save(
      @NotNull ExchangeCaller caller,
      @NotNull ExchangeSavedTradeRouteCreateDto body,
      @NotNull Authentication authentication) {
    RouteBase source = new RouteBase(body.jobId(), body.routeIndex());
    RouteRequest _ = holdings.requestOf(source, caller, authentication);
    return written(
        routes.save(
            caller.member(), TradeRouteChannel.of(caller), source, body.name(), body.note()));
  }

  /**
   * Replaces the name and the note of a saved route.
   *
   * @param caller the acting member and client
   * @param routeId the route
   * @param body the label and the counter it is based on
   * @param authentication the same caller with its capabilities
   * @return the route after the change
   */
  @NotNull
  @Transactional
  public ExchangeSavedTradeRouteWrittenDto changeLabel(
      @NotNull ExchangeCaller caller,
      @NotNull UUID routeId,
      @NotNull ExchangeSavedTradeRouteLabelDto body,
      @NotNull Authentication authentication) {
    holdings.lockSaved(routeId, caller, authentication);
    return written(
        routes.changeLabel(
            caller.member(), routeId, body.name(), body.note(), body.labelVersion()));
  }

  /**
   * Replaces the content of a saved route by a route a job of the client found.
   *
   * @param caller the acting member and client
   * @param routeId the route
   * @param body the job's route and the counter the change is based on
   * @param authentication the same caller with its capabilities
   * @return the route after the change
   */
  @NotNull
  @Transactional
  public ExchangeSavedTradeRouteWrittenDto replaceContent(
      @NotNull ExchangeCaller caller,
      @NotNull UUID routeId,
      @NotNull ExchangeSavedTradeRouteContentDto body,
      @NotNull Authentication authentication) {
    holdings.lockSaved(routeId, caller, authentication);
    RouteBase source = new RouteBase(body.jobId(), body.routeIndex());
    RouteRequest _ = holdings.requestOf(source, caller, authentication);
    return written(
        routes.replaceContent(
            caller.member(), TradeRouteChannel.of(caller), routeId, source, body.contentVersion()));
  }

  /**
   * Deletes a saved route for good.
   *
   * @param caller the acting member and client
   * @param routeId the route
   * @param contentVersion the counter of the content the client last read
   * @param authentication the same caller with its capabilities
   * @return the id it had
   */
  @NotNull
  @Transactional
  public ExchangeSavedTradeRouteDeletedDto delete(
      @NotNull ExchangeCaller caller,
      @NotNull UUID routeId,
      long contentVersion,
      @NotNull Authentication authentication) {
    holdings.lockSaved(routeId, caller, authentication);
    routes.delete(caller.member(), routeId, contentVersion);
    return new ExchangeSavedTradeRouteDeletedDto(routeId);
  }

  @NotNull
  private ExchangeSavedTradeRouteItemDto item(
      @NotNull TradeRouteHoldings.Listed<SavedRouteView> listed,
      @NotNull TradeRouteNames known,
      @NotNull PriceSync sync) {
    SavedRouteView saved = listed.held();
    TradeRoute route = saved.route();
    TradeRouteMapper mapper = new TradeRouteMapper(known);
    boolean shown = listed.readable();
    return new ExchangeSavedTradeRouteItemDto(
        saved.id(),
        saved.name(),
        saved.note(),
        saved.labelVersion(),
        saved.contentVersion(),
        saved.lastOpenedAt(),
        saved.dataVersion(),
        sync.of(saved.dataVersion()),
        mapper.sequence(route),
        TradeRouteMapper.shipsByType(saved.ships()),
        !shown,
        shown ? TradeRouteMapper.auec(route.profit()) : null,
        shown ? TradeRouteMapper.duration(route, saved.ships()) : null,
        shown ? TradeRouteMapper.auecOrNull(route.profitPerHour()) : null,
        shown ? TradeRouteMapper.cautious(route.cautious()) : null);
  }

  @NotNull
  private static ExchangeSavedTradeRouteWrittenDto written(@NotNull SavedRouteVersions saved) {
    return new ExchangeSavedTradeRouteWrittenDto(
        saved.id(), saved.labelVersion(), saved.contentVersion());
  }
}
