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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine;

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCommodityFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteOfferFilters;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;

/** Decides which offers the commodity and offer filters of a request let a route use. */
public final class OfferAdmission {

  private final Set<UUID> commodities;
  private final Set<UUID> aboard;
  private final boolean likelyOnly;
  private final RatingAdmission thresholds;
  private final RouteRatings ratings;

  /**
   * Reads the filters.
   *
   * @param commodityFilters the commodity filters
   * @param offerFilters the offer filters and rating thresholds
   * @param commodities the tradable commodities
   * @param aboard the commodities the ships carry already, which may be sold whatever the commodity
   *     filters
   * @param ratings the aggregates the thresholds are compared with
   */
  public OfferAdmission(
      @NotNull RouteCommodityFilters commodityFilters,
      @NotNull RouteOfferFilters offerFilters,
      @NotNull Collection<RouteCommodity> commodities,
      @NotNull Set<UUID> aboard,
      @NotNull RouteRatings ratings) {
    CommodityAdmission admission = new CommodityAdmission(commodityFilters);
    this.commodities =
        commodities.stream()
            .filter(commodity -> admission.judge(commodity).isAdmitted())
            .map(RouteCommodity::id)
            .collect(Collectors.toUnmodifiableSet());
    this.aboard = Set.copyOf(aboard);
    this.likelyOnly = offerFilters.probablyAvailableOnly();
    this.thresholds = new RatingAdmission(offerFilters);
    this.ratings = ratings;
  }

  /**
   * Whether a route may use an offer.
   *
   * @param offer the offer
   * @return {@code false} when a filter of the request keeps it out
   */
  public boolean admits(@NotNull RouteOffer offer) {
    return isTraded(offer)
        && (offer.likely() || !likelyOnly)
        && thresholds.admitsAvailability(ratings.availabilityOf(offer));
  }

  private boolean isTraded(@NotNull RouteOffer offer) {
    return commodities.contains(offer.commodityId())
        || (offer.side() == TradeSide.SALE && aboard.contains(offer.commodityId()));
  }
}
