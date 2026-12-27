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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.choice;

import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpConnection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCatalogueLabels;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeTerminalLabel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequestLimits;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteCatalogue;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteData;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteDataSource;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.choice.RouteChoicesResponse.CommodityChoice;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.choice.RouteChoicesResponse.ConnectionChoice;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.choice.RouteChoicesResponse.RatingLimits;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.choice.RouteChoicesResponse.StarSystemChoice;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.choice.RouteChoicesResponse.TerminalChoice;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteCommodity;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteRatings;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteService;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lists what the current route data lets a request name (REQ-TRADE-073). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RouteChoices {

  private final RouteDataSource data;
  private final TradeCatalogueReader catalogue;
  private final TradeCatalogueLabels labels;
  private final TradeRouteProperties properties;

  /**
   * Lists the choices.
   *
   * @return the choices of the current data version
   */
  @NotNull
  public RouteChoicesResponse list() {
    RouteData current = data.current();
    return new RouteChoicesResponse(
        current.version(),
        limits(),
        byName(
            catalogue.starSystemNames(current.catalogue().starSystemIds()).entrySet().stream()
                .map(system -> new StarSystemChoice(system.getKey(), system.getValue())),
            StarSystemChoice::name,
            StarSystemChoice::id),
        current.geometry().systemGraph().connections().stream()
            .map(RouteChoices::connection)
            .sorted(
                Comparator.comparing(ConnectionChoice::starSystemName)
                    .thenComparing(ConnectionChoice::otherStarSystemName)
                    .thenComparing(ConnectionChoice::gatewayOrbitId))
            .toList(),
        catalogue.tradingCategories(),
        terminals(current.catalogue(), current.ratings()),
        commodities(current.catalogue()));
  }

  @NotNull
  private RouteChoicesResponse.Limits limits() {
    return new RouteChoicesResponse.Limits(
        properties.limits().search(),
        RouteRequestLimits.SHORT_SEARCH_STOPS,
        properties.limits().route(),
        RouteRequestLimits.MAX_TIME_LIMIT_MINUTES,
        RouteRequestLimits.MAX_SHIPS,
        SavedRouteService.MAX_PER_MEMBER,
        properties.edit().historySteps(),
        properties.jobs().deadline().toSeconds(),
        new RatingLimits(
            new BigDecimal(RouteRequestLimits.LOWEST_MEAN),
            new BigDecimal(RouteRequestLimits.HIGHEST_MEAN),
            new BigDecimal(RouteRequestLimits.MEAN_STEP)),
        new RatingLimits(
            BigDecimal.valueOf(RouteRequestLimits.LOWEST_PERCENT),
            BigDecimal.valueOf(RouteRequestLimits.HIGHEST_PERCENT),
            BigDecimal.valueOf(RouteRequestLimits.PERCENT_STEP)));
  }

  @NotNull
  private static ConnectionChoice connection(@NotNull JumpConnection connection) {
    return new ConnectionChoice(
        connection.first().orbitId(),
        connection.first().starSystemName(),
        connection.second().orbitId(),
        connection.second().starSystemName());
  }

  @NotNull
  private List<TerminalChoice> terminals(
      @NotNull RouteCatalogue offered, @NotNull RouteRatings ratings) {
    Map<UUID, RouteTerminal> terminals = offered.terminals();
    return byName(
        labels.terminalLabels(terminals.keySet()).entrySet().stream()
            .map(label ->
                terminal(
                    Objects.requireNonNull(terminals.get(label.getKey())),
                    label.getValue(),
                    ratings)),
        TerminalChoice::name,
        TerminalChoice::id);
  }

  @NotNull
  private static TerminalChoice terminal(
      @NotNull RouteTerminal terminal,
      @NotNull TradeTerminalLabel label,
      @NotNull RouteRatings ratings) {
    return new TerminalChoice(
        terminal.id(),
        label.name(),
        terminal.placeId(),
        label.placeName(),
        label.bodyName(),
        terminal.starSystemId(),
        label.starSystemName(),
        terminal.locationKind(),
        terminal.loadingModes(),
        terminal.refuelling(),
        terminal.armistice(),
        terminal.monitored(),
        ratings.dangerAt(terminal),
        ratings.bugsOf(terminal.id()));
  }

  @NotNull
  private List<CommodityChoice> commodities(@NotNull RouteCatalogue offered) {
    return byName(
        labels.commodityNames(offered.commodities().keySet()).entrySet().stream()
            .map(name -> {
              RouteCommodity commodity =
                  Objects.requireNonNull(offered.commodities().get(name.getKey()));
              return new CommodityChoice(
                  name.getKey(), name.getValue(), commodity.illegal(), commodity.warnings());
            }),
        CommodityChoice::name,
        CommodityChoice::id);
  }

  @NotNull
  private static <T> List<T> byName(
      @NotNull Stream<T> choices,
      @NotNull Function<T, String> name,
      @NotNull Function<T, UUID> id) {
    return choices
        .sorted(Comparator.comparing(name, String.CASE_INSENSITIVE_ORDER).thenComparing(id))
        .toList();
  }
}
