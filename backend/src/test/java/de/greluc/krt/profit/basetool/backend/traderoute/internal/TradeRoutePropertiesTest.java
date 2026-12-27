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

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceLimits;
import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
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

    assertThat(defaults.limits()).isEqualTo(new TradeRouteProperties.StopLimits(10, 10));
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
  @DisplayName("startup refuses more stops than a request can ask for")
  void startupRefusesMoreStopsThanARequestCanAskFor() {
    startup
        .withPropertyValues("traderoute.limits.route=101")
        .run(context -> assertThat(context).hasFailed());
  }

  @Test
  @DisplayName("a search limit up to the route limit starts")
  void aSearchLimitUpToTheRouteLimitStarts() {
    startup
        .withPropertyValues("traderoute.limits.search=5", "traderoute.limits.route=5")
        .run(context ->
            assertThat(context.getBean(TradeRouteProperties.class).limits())
                .isEqualTo(new TradeRouteProperties.StopLimits(5, 5)));
  }

  @Test
  @DisplayName("a grade from 3 on has stock and one up to 5 has demand by default")
  void theGradesHaveTheirDefaults() {
    TradeRouteProperties defaults = BoundProperties.defaults(TradeRouteProperties.class);
    TradePriceLimits limits = new TradePriceLimits(7, 15);

    assertThat(defaults.priceRules(limits)).isEqualTo(new PriceRules(limits, 3, 5));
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

  @ParameterizedTest
  @ValueSource(
      strings = {
        "traderoute.ratings.min-members.value=2",
        "traderoute.ratings.min-members.distribution=4",
      })
  @DisplayName("startup refuses fewer members than the privacy policy names")
  void startupRefusesFewerMembersThanThePolicyNames(String property) {
    startup.withPropertyValues(property).run(context -> assertThat(context).hasFailed());
  }

  @Test
  @DisplayName("a rating takes three members and its distribution five by default")
  void theMemberLimitsStartWithTheirDefaults() {
    startup.run(context ->
        assertThat(context.getBean(TradeRouteProperties.class).ratings().minMembers())
            .isEqualTo(new TradeRouteProperties.MinMembers(3, 5)));
  }

  /** Binds the properties the way the application does. */
  @EnableConfigurationProperties(TradeRouteProperties.class)
  static class BoundTradeRouteProperties {}
}
