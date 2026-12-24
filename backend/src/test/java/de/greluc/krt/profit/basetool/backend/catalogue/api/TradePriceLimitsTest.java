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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** The age bands of a commodity price (REQ-TRADE-004). */
class TradePriceLimitsTest {

  private static final Instant NOW = Instant.parse("2953-06-20T12:00:00Z");

  private final TradePriceLimits limits = new TradePriceLimits(7, 15);

  @Test
  @DisplayName("each limit still belongs to the younger band")
  void theLimitsBelongToTheYoungerBand() {
    assertThat(after(Duration.ZERO)).isEqualTo(TradePriceAge.FRESH);
    assertThat(after(Duration.ofDays(7))).isEqualTo(TradePriceAge.FRESH);
    assertThat(after(Duration.ofDays(7).plusSeconds(1))).isEqualTo(TradePriceAge.STALE);
    assertThat(after(Duration.ofDays(15))).isEqualTo(TradePriceAge.STALE);
    assertThat(after(Duration.ofDays(15).plusSeconds(1))).isEqualTo(TradePriceAge.EXPIRED);
    assertThat(limits.ageOf(null, NOW)).isEqualTo(TradePriceAge.EXPIRED);
  }

  @Test
  @DisplayName("a price must not expire before it turns stale")
  void theLimitsKeepTheirOrder() {
    assertThat(limits.isFreshBeforeExpiry()).isTrue();
    assertThat(new TradePriceLimits(16, 15).isFreshBeforeExpiry()).isFalse();
  }

  @Test
  @DisplayName("a report from the future is fresh")
  void aReportFromTheFutureIsFresh() {
    assertThat(after(Duration.ofSeconds(-90))).isEqualTo(TradePriceAge.FRESH);
  }

  @Test
  @DisplayName("a band ends at the last instant that still belongs to it")
  void aBandEndsAtTheLastInstantThatBelongsToIt() {
    for (TradePriceAge age : List.of(TradePriceAge.FRESH, TradePriceAge.STALE)) {
      Instant end = limits.until(NOW, age);

      assertThat(limits.ageOf(NOW, end)).isEqualTo(age);
      assertThat(limits.ageOf(NOW, end.plusNanos(1))).isNotEqualTo(age);
    }
    assertThatThrownBy(() -> limits.until(NOW, TradePriceAge.EXPIRED))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  @DisplayName("startup refuses a price that expires before it turns stale")
  void startupRefusesAnExpiryBelowTheFreshLimit() {
    new ApplicationContextRunner()
        .withUserConfiguration(BoundLimits.class)
        .withPropertyValues("traderoute.prices.fresh-days=8", "traderoute.prices.expire-days=7")
        .run(context ->
            assertThat(context)
                .getFailure()
                .rootCause()
                .hasMessageContaining(
                    "traderoute.prices.fresh-days must not exceed traderoute.prices.expire-days"));
  }

  private TradePriceAge after(Duration age) {
    return limits.ageOf(NOW.minus(age), NOW);
  }

  /** Binds the limits the way the application does. */
  @EnableConfigurationProperties(TradePriceLimits.class)
  static class BoundLimits {}
}
