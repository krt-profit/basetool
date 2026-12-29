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
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeTerminalFacts;
import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.api.CommodityWarning;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteCommodity;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** The route data as read from the catalogue. */
class RouteCatalogueReaderTest {

  private static final Instant NOW = Instant.parse("2954-06-15T12:00:00Z");
  private static final UUID SYSTEM = UUID.randomUUID();
  private static final UUID GROUP = UUID.randomUUID();
  private static final UUID ID = UUID.randomUUID();
  private static final UUID PLACE = UUID.randomUUID();

  private static final TradeRouteProperties PROPERTIES =
      BoundProperties.defaults(TradeRouteProperties.class);

  private final TradeCatalogueReader catalogue = mock(TradeCatalogueReader.class);
  private final RouteCatalogueReader reader =
      new RouteCatalogueReader(catalogue, new CatalogueLoadingRules(PROPERTIES));

  @BeforeEach
  void noLoadingValuesAreImported() {
    when(catalogue.cargoLoading())
        .thenReturn(new CargoLoadingFacts(null, null, null, null, null, null));
  }

  @Test
  @DisplayName("a terminal keeps its place and offers the loading modes the catalogue states")
  void aTerminalKeepsItsFacts() {
    when(catalogue.liveStarSystemIds()).thenReturn(Set.of(SYSTEM));
    when(catalogue.terminals())
        .thenReturn(
            List.of(
                new TradeTerminalFacts(
                    ID,
                    SYSTEM,
                    PLACE,
                    TradePlaceKind.CITY,
                    24,
                    true,
                    false,
                    true,
                    true,
                    null,
                    false)));

    RouteCatalogue read = reader.read();

    assertThat(read.starSystemIds()).containsExactly(SYSTEM);
    assertThat(read.terminals())
        .containsEntry(
            ID,
            new RouteTerminal(
                ID,
                SYSTEM,
                PLACE,
                LocationKind.CITY,
                Set.of(LoadingMode.AUTO_LOAD, LoadingMode.FREIGHT_ELEVATOR),
                24,
                true,
                null,
                false));
  }

  @Test
  @DisplayName("a commodity keeps its groups and carries every warning the catalogue states")
  void aCommodityKeepsItsFacts() {
    when(catalogue.resourceGroupIds()).thenReturn(Set.of(GROUP));
    when(catalogue.commodities())
        .thenReturn(
            List.of(new TradeCommodityFacts(ID, Set.of(GROUP), true, true, true, true, true)));

    RouteCatalogue read = reader.read();

    assertThat(read.categoryIds()).containsExactly(GROUP);
    assertThat(read.commodities())
        .containsEntry(
            ID, new RouteCommodity(ID, Set.of(GROUP), true, Set.of(CommodityWarning.values())));
  }

  @Test
  @DisplayName("only offers of a stop and of a tradable commodity enter")
  void offersOfUnofferedRowsAreLeftOut() {
    UUID commodity = UUID.randomUUID();
    when(catalogue.terminals())
        .thenReturn(
            List.of(
                new TradeTerminalFacts(
                    ID,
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
                new TradeCommodityFacts(commodity, Set.of(), false, false, false, false, false)));
    when(catalogue.offers())
        .thenReturn(
            List.of(
                offer(ID, commodity),
                offer(UUID.randomUUID(), commodity),
                offer(ID, UUID.randomUUID())));

    assertThat(reader.read().prices())
        .singleElement()
        .extracting(TradeOfferFacts::terminalId, TradeOfferFacts::commodityId)
        .containsExactly(ID, commodity);
  }

  private static TradeOfferFacts offer(UUID terminal, UUID commodity) {
    return new TradeOfferFacts(
        terminal,
        commodity,
        TradePrice.of(BigDecimal.TEN, null),
        5L,
        4,
        null,
        null,
        null,
        null,
        NOW);
  }

  @ParameterizedTest
  @EnumSource(TradePlaceKind.class)
  @DisplayName("every place kind has the location kind of the same name")
  void everyPlaceKindHasItsLocationKind(TradePlaceKind kind) {
    when(catalogue.terminals())
        .thenReturn(
            List.of(
                new TradeTerminalFacts(
                    ID, null, null, kind, null, false, false, false, false, null, null)));

    assertThat(reader.read().terminals().get(ID).locationKind().name()).isEqualTo(kind.name());
  }
}
