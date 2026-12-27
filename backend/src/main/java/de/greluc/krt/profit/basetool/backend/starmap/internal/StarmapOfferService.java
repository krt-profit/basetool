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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapGoodOffers;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapOffer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapOfferReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MapTradeSide;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceAge;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceLimits;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Finds the places that trade a commodity or sell an item, best price first (REQ-MAP-024). */
@Service
@RequiredArgsConstructor
public class StarmapOfferService {

  private final MapOfferReader offers;
  private final TradePriceLimits limits;
  private final StarmapProperties properties;
  private final Clock clock;

  /**
   * Finds where a member buys or sells a commodity.
   *
   * @param id the commodity
   * @param side whether to buy or to sell it
   * @return the places, or empty for an unknown commodity
   */
  @NotNull
  public Optional<StarmapOffersDto> commodity(@NotNull UUID id, @NotNull MapTradeSide side) {
    Instant now = clock.instant();
    return offers
        .commodity(id, side)
        .map(good -> ranked(good, good.offers().stream(), side, time -> limits.ageOf(time, now)));
  }

  /**
   * Finds the places with a shop that sells an item.
   *
   * @param id the item
   * @return the places, or empty for an unknown item
   */
  @NotNull
  public Optional<StarmapOffersDto> item(@NotNull UUID id) {
    Instant oldBefore = clock.instant().minus(properties.shops().oldAfter());
    return offers
        .item(id)
        .map(good ->
            ranked(
                good,
                good.offers().stream()
                    .filter(offer -> StarmapShop.listsItems(offer.terminalKind())),
                MapTradeSide.BUY,
                time -> itemAge(time, oldBefore)));
  }

  @NotNull
  private static StarmapOffersDto ranked(
      @NotNull MapGoodOffers good,
      @NotNull Stream<MapOffer> found,
      @NotNull MapTradeSide side,
      @NotNull Function<Instant, TradePriceAge> ageOf) {
    Comparator<StarmapOfferDto> bestFirst = bestFirst(side);
    return new StarmapOffersDto(
        good.name(),
        good.nameDe(),
        found
            .map(offer ->
                new StarmapOfferDto(
                    offer.placeId(),
                    offer.price(),
                    offer.lastPrice(),
                    offer.reportedAt(),
                    ageOf.apply(offer.reportedAt())))
            .collect(
                Collectors.toMap(
                    StarmapOfferDto::placeId, Function.identity(), BinaryOperator.minBy(bestFirst)))
            .values()
            .stream()
            .sorted(bestFirst)
            .toList());
  }

  /**
   * Orders offers from the best to the worst: prices that count, then expired ones, then unknown
   * ones; of equal prices the later report first.
   *
   * @param side whether a low or a high price is best
   * @return the order
   */
  @NotNull
  private static Comparator<StarmapOfferDto> bestFirst(@NotNull MapTradeSide side) {
    Comparator<BigDecimal> byPrice =
        switch (side) {
          case BUY -> Comparator.naturalOrder();
          case SELL -> Comparator.reverseOrder();
        };
    return Comparator.comparing((StarmapOfferDto offer) -> !offer.counts())
        .thenComparing(StarmapOfferDto::price, Comparator.nullsLast(byPrice))
        .thenComparing(StarmapOfferDto::reportedAt, Comparator.nullsLast(Comparator.reverseOrder()))
        .thenComparing(StarmapOfferDto::placeId);
  }

  @NotNull
  private static TradePriceAge itemAge(@Nullable Instant reportedAt, @NotNull Instant oldBefore) {
    return reportedAt == null || reportedAt.isBefore(oldBefore)
        ? TradePriceAge.EXPIRED
        : TradePriceAge.FRESH;
  }
}
