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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.rating;

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeOfferFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePrice;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.PriceRules;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteCatalogue;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import java.util.Arrays;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Checks what a report rates against the terminals of the route tool (REQ-TRADE-115,
 * REQ-TRADE-116).
 *
 * @param catalogue the terminals and prices
 */
record StopRatingRules(@NotNull RouteCatalogue catalogue) {

  /**
   * Requires that a member can rate an object.
   *
   * @param object the object
   * @throws TradeRouteProblemException when the place, terminal or commodity is unknown
   * @throws BadRequestException when the terminal does not trade the commodity on that side
   */
  void require(@NotNull RatingObject object) {
    switch (object.scale()) {
      case DANGER -> requirePlace(Objects.requireNonNull(object.placeId()));
      case BUGS -> requireTerminal(Objects.requireNonNull(object.terminalId()));
      case AVAILABILITY -> {
        requireTerminal(Objects.requireNonNull(object.terminalId()));
        requireCommodity(Objects.requireNonNull(object.commodityId()));
        requireTraded(object);
      }
      case null -> throw new IllegalArgumentException("A rated object has a scale");
    }
  }

  /**
   * Lists the places whose danger a member can report (REQ-TRADE-116).
   *
   * @return the starmap objects of the terminals' places, each once
   */
  @NotNull
  @Unmodifiable
  Set<UUID> places() {
    return catalogue.terminals().values().stream()
        .map(RouteTerminal::placeId)
        .filter(Objects::nonNull)
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Picks the terminals a member can report on.
   *
   * @param terminals some terminals
   * @return those the route tool knows
   */
  @NotNull
  @Unmodifiable
  Set<UUID> terminalsAmong(@NotNull Set<UUID> terminals) {
    return terminals.stream().filter(this::isKnown).collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Lists the commodity sides whose availability a member can report.
   *
   * @param terminals the terminals
   * @return the sides they trade, each once
   */
  @NotNull
  @Unmodifiable
  Set<RatingObject> tradedAt(@NotNull Set<UUID> terminals) {
    return catalogue.prices().stream()
        .filter(row -> terminals.contains(row.terminalId()))
        .flatMap(row ->
            Arrays.stream(TradeSide.values())
                .filter(side -> trades(row, side))
                .map(side -> RatingObject.availability(row.terminalId(), row.commodityId(), side)))
        .collect(Collectors.toUnmodifiableSet());
  }

  private boolean isKnown(@NotNull UUID terminalId) {
    return catalogue.terminals().containsKey(terminalId);
  }

  private void requirePlace(@NotNull UUID placeId) {
    if (!places().contains(placeId)) {
      throw TradeRouteProblemException.unknownReference(
          "error.traderoute.unknown.place", "/object/placeId", placeId);
    }
  }

  private void requireTerminal(@NotNull UUID terminalId) {
    if (!isKnown(terminalId)) {
      throw TradeRouteProblemException.unknownReference(
          "error.traderoute.unknown.terminal", "/object/terminalId", terminalId);
    }
  }

  private void requireCommodity(@NotNull UUID commodityId) {
    if (!catalogue.commodities().containsKey(commodityId)) {
      throw TradeRouteProblemException.unknownReference(
          "error.traderoute.unknown.commodity", "/object/commodityId", commodityId);
    }
  }

  private void requireTraded(@NotNull RatingObject object) {
    if (catalogue.prices().stream()
        .filter(row -> row.terminalId().equals(object.terminalId()))
        .filter(row -> row.commodityId().equals(object.commodityId()))
        .noneMatch(row -> trades(row, Objects.requireNonNull(object.side())))) {
      throw new BadRequestException("error.traderoute.rating.notTraded");
    }
  }

  private static boolean trades(@NotNull TradeOfferFacts row, @NotNull TradeSide side) {
    return switch (side) {
      case PURCHASE -> isTraded(row.purchasePrice(), row.stockGrade());
      case SALE -> isTraded(row.salePrice(), row.saleGrade());
    };
  }

  private static boolean isTraded(@Nullable TradePrice price, @Nullable Integer grade) {
    return price != null && (grade == null || grade != PriceRules.NOT_TRADED);
  }
}
