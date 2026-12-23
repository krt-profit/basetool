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

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.PriceRules;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * The settings of the trade-route module and what startup refuses (REQ-TRADE-004, REQ-TRADE-005,
 * REQ-TRADE-033).
 */
class TradeRoutePropertiesTest {

  private final ApplicationContextRunner startup =
      new ApplicationContextRunner().withUserConfiguration(BoundTradeRouteProperties.class);

  @Test
  @DisplayName("both limits are ten stops by default")
  void bothLimitsDefaultToTenStops() {
    TradeRouteProperties defaults = BoundProperties.defaults(TradeRouteProperties.class);

    assertThat(defaults.limits()).isEqualTo(new TradeRouteProperties.Limits(10, 10));
  }

  @Test
  @DisplayName("startup refuses a search limit above the route limit")
  void startupRefusesASearchLimitAboveTheRouteLimit() {
    startup
        .withPropertyValues("traderoute.limits.search=6", "traderoute.limits.route=5")
        .run(context ->
            assertThat(context)
                .getFailure()
                .rootCause()
                .hasMessageContaining(
                    "traderoute.limits.search must not exceed traderoute.limits.route"));
  }

  @Test
  @DisplayName("startup refuses a limit below two stops")
  void startupRefusesALimitBelowTwoStops() {
    startup
        .withPropertyValues("traderoute.limits.search=1")
        .run(context -> assertThat(context).hasFailed());
  }

  @Test
  @DisplayName("a search limit up to the route limit starts")
  void aSearchLimitUpToTheRouteLimitStarts() {
    startup
        .withPropertyValues("traderoute.limits.search=5", "traderoute.limits.route=5")
        .run(context ->
            assertThat(context.getBean(TradeRouteProperties.class).limits())
                .isEqualTo(new TradeRouteProperties.Limits(5, 5)));
  }

  @Test
  @DisplayName("prices are fresh for a week and used for fifteen days by default")
  void thePriceRulesHaveTheirDefaults() {
    TradeRouteProperties defaults = BoundProperties.defaults(TradeRouteProperties.class);

    assertThat(defaults.priceRules())
        .isEqualTo(new PriceRules(Duration.ofDays(7), Duration.ofDays(15), 3, 5));
  }

  @Test
  @DisplayName("startup refuses a price that expires before it turns stale")
  void startupRefusesAnExpiryBelowTheFreshLimit() {
    startup
        .withPropertyValues("traderoute.prices.fresh-days=8", "traderoute.prices.expire-days=7")
        .run(context ->
            assertThat(context)
                .getFailure()
                .rootCause()
                .hasMessageContaining(
                    "traderoute.prices.fresh-days must not exceed traderoute.prices.expire-days"));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "traderoute.availability.min-buy-grade=0",
        "traderoute.availability.max-sell-grade=8",
      })
  @DisplayName("startup refuses a grade UEX does not report")
  void startupRefusesAGradeOffTheScale(String property) {
    startup.withPropertyValues(property).run(context -> assertThat(context).hasFailed());
  }

  /** Binds the properties the way the application does. */
  @EnableConfigurationProperties(TradeRouteProperties.class)
  static class BoundTradeRouteProperties {}
}
