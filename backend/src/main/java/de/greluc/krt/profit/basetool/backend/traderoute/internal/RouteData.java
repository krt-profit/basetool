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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceAge;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteMark;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteRatings;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometry;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One data version: everything a computation reads (REQ-TRADE-043). It never changes, so a job that
 * holds it finishes on the data it started with.
 *
 * @param catalogue the terminals, commodities and prices as stored
 * @param geometry the distances between the terminals
 * @param priceRules by which a price's age and grade are judged
 * @param ratings what the members report, as of the last full hour
 * @param version a digest that is equal exactly for equal data, on every replica
 * @param pricesSyncedAt when its prices were last synced, or {@code null} when no successful sync
 *     is recorded; no part of the version, because a sync can confirm every price
 */
public record RouteData(
    @NotNull RouteCatalogue catalogue,
    @NotNull TravelGeometry geometry,
    @NotNull PriceRules priceRules,
    @NotNull RouteRatings ratings,
    @NotNull String version,
    @With @Nullable Instant pricesSyncedAt) {

  /**
   * Tells until when every one of some offers keeps its age band, so that what was computed on them
   * stays right (REQ-TRADE-040).
   *
   * @param offers the offers
   * @return the last instant, {@link Instant#MAX} without an offer
   */
  @NotNull
  public Instant currentUntil(@NotNull Stream<RouteOffer> offers) {
    return offers
        .map(offer -> priceRules.limits().until(offer.reportedAt(), offer.age()))
        .min(Comparator.naturalOrder())
        .orElse(Instant.MAX);
  }

  /**
   * Judges the prices by their age and leaves out what no route may use.
   *
   * @param now the time to judge by
   * @return the data of one computation
   */
  @NotNull
  public RouteSnapshot snapshotAt(@NotNull Instant now) {
    return new RouteSnapshot(
        catalogue.starSystemIds(),
        catalogue.terminals(),
        catalogue.categoryIds(),
        catalogue.commodities(),
        catalogue.loading(),
        new RouteOffers(priceRules, now).of(catalogue.prices()),
        ratings);
  }

  /**
   * Lists the terminals whose every price is too old for a route (REQ-TRADE-004).
   *
   * @param now the time to judge the prices by
   * @return their ids, without a terminal that offers nothing at all
   */
  @NotNull
  @Unmodifiable
  public Set<UUID> expiredTerminalsAt(@NotNull Instant now) {
    List<RouteOffer> offers = everyOfferAt(now, List.of());
    Set<UUID> current =
        offers.stream()
            .filter(offer -> offer.age() != TradePriceAge.EXPIRED)
            .map(RouteOffer::terminalId)
            .collect(Collectors.toSet());
    return offers.stream()
        .map(RouteOffer::terminalId)
        .filter(terminal -> !current.contains(terminal))
        .collect(Collectors.toUnmodifiableSet());
  }

  /**
   * Lists what the terminals offer, too old prices included, less what a member found missing.
   *
   * @param now the time to judge the prices by
   * @param marks what the member found sold out or unwanted
   * @return the offers something is left of
   */
  @NotNull
  @Unmodifiable
  public List<RouteOffer> everyOfferAt(@NotNull Instant now, @NotNull List<RouteMark> marks) {
    return MarkedOffers.of(new RouteOffers(priceRules, now).withExpired(catalogue.prices()), marks);
  }
}
