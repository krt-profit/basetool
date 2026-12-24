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

import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeProblemException;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteListDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteListDto.ExchangeSavedTradeRouteItemDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteListDto.ExchangeSavedTradeShipsDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteListDto.ExchangeSavedTradeStopDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteWriteDto.ExchangeSavedTradeRouteContentDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteWriteDto.ExchangeSavedTradeRouteCreateDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteWriteDto.ExchangeSavedTradeRouteDeletedDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteWriteDto.ExchangeSavedTradeRouteLabelDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeSavedTradeRouteWriteDto.ExchangeSavedTradeRouteWrittenDto;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberSavedRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.SavedRouteVersions;
import de.greluc.krt.profit.basetool.backend.traderoute.api.SavedRouteView;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Serves the member's saved trade routes to a client (REQ-TXCH-017). Every rule is the route
 * tool's; a route in which a loadout counts that the client may not read is only listed.
 */
@Service
@RequiredArgsConstructor
public class ExchangeSavedTradeRouteService {

  private final MemberSavedRoutes routes;
  private final TradeRouteLoadouts loadouts;
  private final TradeRouteRequestMapper requests;
  private final TradeRouteNameReader names;

  /**
   * Lists the member's saved routes.
   *
   * @param caller the acting member and client
   * @return the routes, last opened first
   */
  @NotNull
  @Transactional(readOnly = true)
  public ExchangeSavedTradeRouteListDto list(@NotNull ExchangeCaller caller) {
    List<SavedRouteView> saved = routes.list(caller.member());
    return names.named(known ->
        new ExchangeSavedTradeRouteListDto(
            saved.stream().map(route -> item(route, known)).toList()));
  }

  /**
   * Reads one saved route.
   *
   * @param caller the acting member and client
   * @param routeId the route
   * @return the route with its content
   */
  @NotNull
  @Transactional(readOnly = true)
  public ExchangeSavedTradeRouteDto read(@NotNull ExchangeCaller caller, @NotNull UUID routeId) {
    SavedRouteView route =
        loadouts.requireShowable(found(() -> routes.read(caller.member(), routeId)));
    return names.named(known ->
        new ExchangeSavedTradeRouteDto(
            route.id(),
            route.name(),
            route.note(),
            route.labelVersion(),
            route.contentVersion(),
            route.lastOpenedAt(),
            route.dataVersion(),
            requests.shown(route.request()),
            TradeRouteJobAnswers.ships(route.ships()),
            new TradeRouteMapper(known).route(0, route.route())));
  }

  /**
   * Saves a route a job of the client found.
   *
   * @param caller the acting member and client
   * @param body the job's route and the label
   * @return the saved route
   */
  @NotNull
  @Transactional
  public ExchangeSavedTradeRouteWrittenDto save(
      @NotNull ExchangeCaller caller, @NotNull ExchangeSavedTradeRouteCreateDto body) {
    return written(
        routes.save(
            caller.member(),
            TradeRouteChannel.of(caller),
            new RouteBase(body.jobId(), body.routeIndex()),
            body.name(),
            body.note()));
  }

  /**
   * Replaces the name and the note of a saved route.
   *
   * @param caller the acting member and client
   * @param routeId the route
   * @param body the label and the counter it is based on
   * @return the route after the change
   */
  @NotNull
  @Transactional
  public ExchangeSavedTradeRouteWrittenDto changeLabel(
      @NotNull ExchangeCaller caller,
      @NotNull UUID routeId,
      @NotNull ExchangeSavedTradeRouteLabelDto body) {
    requireWritable(caller, routeId);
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
   * @return the route after the change
   */
  @NotNull
  @Transactional
  public ExchangeSavedTradeRouteWrittenDto replaceContent(
      @NotNull ExchangeCaller caller,
      @NotNull UUID routeId,
      @NotNull ExchangeSavedTradeRouteContentDto body) {
    requireWritable(caller, routeId);
    return written(
        routes.replaceContent(
            caller.member(),
            TradeRouteChannel.of(caller),
            routeId,
            new RouteBase(body.jobId(), body.routeIndex()),
            body.contentVersion()));
  }

  /**
   * Deletes a saved route for good.
   *
   * @param caller the acting member and client
   * @param routeId the route
   * @param contentVersion the counter of the content the client last read
   * @return the id it had
   */
  @NotNull
  @Transactional
  public ExchangeSavedTradeRouteDeletedDto delete(
      @NotNull ExchangeCaller caller, @NotNull UUID routeId, long contentVersion) {
    requireWritable(caller, routeId);
    routes.delete(caller.member(), routeId, contentVersion);
    return new ExchangeSavedTradeRouteDeletedDto(routeId);
  }

  /** Locks the route first, so the loadout check holds until the write is committed. */
  private void requireWritable(@NotNull ExchangeCaller caller, @NotNull UUID routeId) {
    SavedRouteView _ = loadouts.requireShowable(found(() -> routes.lock(caller.member(), routeId)));
  }

  /**
   * Reads a saved route and names a missing one by the family's code.
   *
   * @param read the read
   * @return the route
   */
  @NotNull
  static SavedRouteView found(@NotNull Supplier<SavedRouteView> read) {
    try {
      return read.get();
    } catch (NotFoundException _) {
      throw ExchangeProblemException.tradeRouteNotFound();
    }
  }

  @NotNull
  private ExchangeSavedTradeRouteItemDto item(
      @NotNull SavedRouteView saved, @NotNull TradeRouteNames known) {
    TradeRoute route = saved.route();
    TradeRouteMapper mapper = new TradeRouteMapper(known);
    boolean shown = loadouts.isShowable(saved);
    return new ExchangeSavedTradeRouteItemDto(
        saved.id(),
        saved.name(),
        saved.note(),
        saved.labelVersion(),
        saved.contentVersion(),
        saved.lastOpenedAt(),
        saved.dataVersion(),
        route.stops().stream()
            .map(stop -> new ExchangeSavedTradeStopDto(mapper.terminal(stop), mapper.placeOf(stop)))
            .toList(),
        shipsOf(saved.ships()),
        !shown,
        shown ? TradeRouteMapper.auec(route.profit()) : null,
        shown ? TradeRouteMapper.duration(route) : null,
        shown ? TradeRouteMapper.auecOrNull(route.profitPerHour()) : null);
  }

  @NotNull
  @Unmodifiable
  private static List<ExchangeSavedTradeShipsDto> shipsOf(@NotNull List<RouteJobShip> ships) {
    Map<UUID, Integer> counts = new LinkedHashMap<>();
    ships.forEach(ship -> counts.merge(ship.shipTypeId(), 1, Integer::sum));
    return counts.entrySet().stream()
        .map(type -> new ExchangeSavedTradeShipsDto(type.getKey(), type.getValue()))
        .toList();
  }

  @NotNull
  private static ExchangeSavedTradeRouteWrittenDto written(@NotNull SavedRouteVersions saved) {
    return new ExchangeSavedTradeRouteWrittenDto(
        saved.id(), saved.labelVersion(), saved.contentVersion());
  }
}
