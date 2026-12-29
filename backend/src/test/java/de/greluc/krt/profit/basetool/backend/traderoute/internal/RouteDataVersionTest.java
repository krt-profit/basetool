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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoLoadingFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCommodityFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeOfferFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePlaceKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePrice;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceLimits;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeTerminalFacts;
import de.greluc.krt.profit.basetool.backend.service.RecordingTransactionManager;
import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteRatings;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometry;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The data version tells whether the stored data changed, not how old it is (REQ-TRADE-043). */
class RouteDataVersionTest {

  private static final Instant REPORTED = Instant.parse("2954-06-15T12:00:00Z");
  private static final UUID TERMINAL = new UUID(0, 1);
  private static final UUID COMMODITY = new UUID(0, 2);

  private final TradeCatalogueReader catalogue = mock(TradeCatalogueReader.class);
  private final TravelGeometry geometry = mock(TravelGeometry.class);

  @BeforeEach
  void setUp() {
    when(geometry.version()).thenReturn("g1");
    when(catalogue.cargoLoading())
        .thenReturn(new CargoLoadingFacts(null, null, null, null, null, null));
    when(catalogue.terminals())
        .thenReturn(
            List.of(
                new TradeTerminalFacts(
                    TERMINAL,
                    null,
                    null,
                    TradePlaceKind.CITY,
                    null,
                    false,
                    false,
                    false,
                    false,
                    null,
                    null)));
    when(catalogue.commodities())
        .thenReturn(
            List.of(
                new TradeCommodityFacts(COMMODITY, Set.of(), false, false, false, false, false)));
    when(catalogue.offers()).thenReturn(List.of(price(TERMINAL, "10")));
  }

  @Test
  void theVersionStaysTheSameWhileAPriceAges() {
    String fresh = versionAfter(Duration.ofDays(1));

    assertThat(versionAfter(Duration.ofDays(8))).isEqualTo(fresh);
    assertThat(versionAfter(Duration.ofDays(16))).isEqualTo(fresh);
  }

  @Test
  void aNewPriceIsANewVersion() {
    String before = versionAfter(Duration.ofDays(1));
    when(catalogue.offers()).thenReturn(List.of(price(TERMINAL, "11")));

    assertThat(versionAfter(Duration.ofDays(1))).isNotEqualTo(before);
  }

  @Test
  void aPriceOfATerminalNobodyMayStopAtChangesNoVersion() {
    String before = versionAfter(Duration.ofDays(1));
    when(catalogue.offers())
        .thenReturn(List.of(price(TERMINAL, "10"), price(new UUID(0, 3), "12")));

    assertThat(versionAfter(Duration.ofDays(1))).isEqualTo(before);
  }

  @Test
  void anotherAverageAndAnotherLastPriceAreNewVersions() {
    when(catalogue.offers()).thenReturn(List.of(price(TERMINAL, "10", "12")));
    String before = versionAfter(Duration.ofDays(1));
    when(catalogue.offers()).thenReturn(List.of(price(TERMINAL, "10", "13")));
    assertThat(versionAfter(Duration.ofDays(1))).isNotEqualTo(before);
    when(catalogue.offers()).thenReturn(List.of(price(TERMINAL, "11", "12")));
    assertThat(versionAfter(Duration.ofDays(1))).isNotEqualTo(before);
  }

  @Test
  void otherAgeLimitsAreANewVersion() {
    assertThat(versionAfter(Duration.ofDays(1), new TradePriceLimits(6, 15)))
        .isNotEqualTo(versionAfter(Duration.ofDays(1)));
  }

  private String versionAfter(Duration age) {
    return versionAfter(age, new TradePriceLimits(7, 15));
  }

  private String versionAfter(Duration age, TradePriceLimits limits) {
    TradeRouteProperties properties = BoundProperties.defaults(TradeRouteProperties.class);
    TradeRouteSwitch tool = mock(TradeRouteSwitch.class);
    when(tool.isEnabled()).thenReturn(true);
    return new RouteDataKeeper(
            new RouteCatalogueReader(catalogue, new CatalogueLoadingRules(properties)),
            _ -> RouteRatings.NONE,
            () -> geometry,
            tool,
            mock(TradeRouteLiveSync.class),
            properties,
            limits,
            Clock.fixed(REPORTED.plus(age), ZoneOffset.UTC),
            new RecordingTransactionManager())
        .current()
        .version();
  }

  private static TradeOfferFacts price(UUID terminal, String price) {
    return price(terminal, price, null);
  }

  private static TradeOfferFacts price(UUID terminal, String price, @Nullable String average) {
    return new TradeOfferFacts(
        terminal,
        COMMODITY,
        TradePrice.of(new BigDecimal(price), average == null ? null : new BigDecimal(average)),
        5L,
        4,
        null,
        null,
        null,
        null,
        REPORTED);
  }
}
