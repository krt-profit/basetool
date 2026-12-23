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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.MapPriceAge;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The age bands of a commodity price (REQ-TRADE-004). */
class TradePriceLimitsTest {

  private static final Instant NOW = Instant.parse("2953-06-20T12:00:00Z");

  private final TradePriceLimits limits = new TradePriceLimits(7, 15);

  @Test
  @DisplayName("each limit still belongs to the younger band")
  void theLimitsBelongToTheYoungerBand() {
    assertThat(after(Duration.ZERO)).isEqualTo(MapPriceAge.FRESH);
    assertThat(after(Duration.ofDays(7))).isEqualTo(MapPriceAge.FRESH);
    assertThat(after(Duration.ofDays(7).plusSeconds(1))).isEqualTo(MapPriceAge.STALE);
    assertThat(after(Duration.ofDays(15))).isEqualTo(MapPriceAge.STALE);
    assertThat(after(Duration.ofDays(15).plusSeconds(1))).isEqualTo(MapPriceAge.EXPIRED);
    assertThat(limits.ageOf(null, NOW)).isEqualTo(MapPriceAge.EXPIRED);
  }

  @Test
  @DisplayName("a price must not expire before it turns stale")
  void theLimitsKeepTheirOrder() {
    assertThat(limits.isFreshBeforeExpiry()).isTrue();
    assertThat(new TradePriceLimits(16, 15).isFreshBeforeExpiry()).isFalse();
  }

  private MapPriceAge after(Duration age) {
    return limits.ageOf(NOW.minus(age), NOW);
  }
}
