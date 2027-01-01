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

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import java.util.EnumMap;
import java.util.Map;
import lombok.AccessLevel;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;

/** Additive totals for a single market, patch, side and age band. */
@Getter
final class MarketScore {
  /** Eligible plans on this side of the market, including plans without an outcome. */
  private long offers;

  /** Sale plans with no positive demand forecast at planning time. */
  private long demandUnconfirmed;

  /** Plans with fewer than three usable prices among the last five reports. */
  private long sparsePrices;

  /** Purchase plans with fewer than three known stock levels among the last five reports. */
  private long sparseSupply;

  /** Plans with a later report in the matching window, even if it lacks the relevant side. */
  private long matched;

  /** Matched price forecasts whose later report lacks a usable price. */
  private long missingPrice;

  /** Matched purchase quantities whose later report leaves stock unknown. */
  private long missingSupply;

  /** Later reports matched to one or more plans, counting each report once within this group. */
  private long distinctReports;

  @Getter(AccessLevel.NONE)
  private long lastTarget;

  /** Price totals by rule, omitting rules with no scored prices. */
  private final Map<MarketForecast.PriceRule, PriceErrors> priceErrors =
      new EnumMap<>(MarketForecast.PriceRule.class);

  /** Stock totals by rule for scored purchases, empty for sales. */
  private final Map<MarketForecast.SupplyRule, SupplyErrors> supplyErrors =
      new EnumMap<>(MarketForecast.SupplyRule.class);

  void plan(@NotNull MarketForecast plan, @NotNull MarketObservation source) {
    offers++;
    if (plan.prices().isEmpty()) {
      sparsePrices++;
    }
    if (plan.side() == TradeSide.PURCHASE && plan.loads().isEmpty()) {
      sparseSupply++;
    }
    if (plan.side() == TradeSide.SALE && (source.scuSell() == null || source.scuSell() <= 0)) {
      demandUnconfirmed++;
    }
  }

  void measure(@NotNull MarketForecast plan, @NotNull MarketObservation target, int hold) {
    matched++;
    if (lastTarget != target.observationId()) {
      distinctReports++;
      lastTarget = target.observationId();
    }
    Long price = target.price(plan.side());
    if (price != null) {
      plan.prices()
          .forEach((rule, estimate) ->
              priceErrors
                  .computeIfAbsent(rule, _ -> new PriceErrors())
                  .measure(plan.side(), estimate, price));
    } else if (!plan.prices().isEmpty()) {
      missingPrice++;
    }
    Long stock = target.supply();
    if (stock != null) {
      plan.loads()
          .forEach((rule, quantity) ->
              supplyErrors
                  .computeIfAbsent(rule, _ -> new SupplyErrors())
                  .measure(quantity, stock, hold));
    } else if (!plan.loads().isEmpty()) {
      missingSupply++;
    }
  }

  /** Equal weight per eligible decision, with downside measured separately for each side. */
  @Getter
  static final class PriceErrors {
    /** Forecasts scored against a usable later price, one sample per plan. */
    private long samples;

    /** Sum of absolute price errors in hundredths of an aUEC per SCU. */
    private long absoluteCents;

    /** Sum of absolute errors as percentages of the respective later prices. */
    private double absolutePercentSum;

    /** Sum of purchase increases or sale decreases in hundredths of an aUEC per SCU. */
    private long adverseCents;

    /** Later prices worse than the estimate including its safety margin. */
    private long marginBreaches;

    private void measure(
        @NotNull TradeSide side, @NotNull MarketForecast.Estimate forecast, long actual) {
      samples++;
      long error = Math.abs(forecast.price() - actual);
      absoluteCents = Math.addExact(absoluteCents, error);
      absolutePercentSum += 100.0 * error / actual;
      if (worse(side, actual, forecast.price())) {
        adverseCents = Math.addExact(adverseCents, error);
      }
      if (worse(side, actual, forecast.cautious())) {
        marginBreaches++;
      }
    }

    private static boolean worse(@NotNull TradeSide side, long actual, long forecast) {
      return switch (side) {
        case SALE -> actual < forecast;
        case PURCHASE -> actual > forecast;
      };
    }
  }

  /** Supply covered by the later quote and room lost to smaller plans. */
  @Getter
  static final class SupplyErrors {
    /** Purchase plans scored against known later stock, including zero loads. */
    private long samples;

    /** Total SCU planned under this rule. */
    private long plannedScu;

    /** Planned SCU covered by the later reported stock. */
    private long coveredScu;

    /** Planned SCU exceeding later stock, summed across shortfalls. */
    private long missingScu;

    /** Additional SCU that later stock and hold capacity would have allowed. */
    private long unusedScu;

    /** Plans exceeding the later reported stock by at least one SCU. */
    private long shortfalls;

    /** Scored purchases for which the rule planned no cargo. */
    private long zeroPlans;

    private void measure(long planned, long stock, int hold) {
      samples++;
      long covered = Math.min(planned, stock);
      plannedScu += planned;
      coveredScu += covered;
      missingScu += planned - covered;
      unusedScu += Math.min(hold, stock) - covered;
      if (planned > stock) {
        shortfalls++;
      }
      if (planned == 0) {
        zeroPlans++;
      }
    }
  }
}
