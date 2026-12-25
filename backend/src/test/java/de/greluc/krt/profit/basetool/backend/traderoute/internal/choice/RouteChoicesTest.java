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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.choice;

import static de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteWorld.id;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpEdge;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpGateway;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SystemGraph;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradingCategoryDto;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingAggregate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteData;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteWorld;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteSettings;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteRatings;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometry;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** What a route request can name (REQ-TRADE-073). */
class RouteChoicesTest {

  private static final JumpGateway PYRO =
      new JumpGateway(new UUID(2, 1), "Pyro gateway", new UUID(1, 1), "Pyro");
  private static final JumpGateway STANTON =
      new JumpGateway(new UUID(2, 2), "Stanton gateway", new UUID(1, 2), "Stanton");

  private final TradeCatalogueReader catalogue = mock(TradeCatalogueReader.class);
  private final RouteWorld world =
      new RouteWorld()
          .terminals("b port", "A port")
          .sells("A port", "Tin", 5)
          .buys("b port", "Agricium", 9);

  @Test
  void theChoicesAreWhatTheRouteDataOffersByName() {
    TradingCategoryDto metals = new TradingCategoryDto(new UUID(3, 1), "Metals", 0);
    when(catalogue.starSystemNames(any()))
        .thenReturn(Map.of(new UUID(1, 2), "Stanton", new UUID(1, 1), "Pyro"));
    when(catalogue.tradingCategories()).thenReturn(List.of(metals));

    RouteChoicesResponse choices = choices(world.data(), 8, 10);

    assertThat(choices.dataVersion()).isEqualTo(world.data().version());
    assertThat(choices.limits())
        .isEqualTo(new RouteChoicesResponse.Limits(8, 5, 10, 10, 50, 50, 60));
    assertThat(choices.starSystems())
        .extracting(RouteChoicesResponse.StarSystemChoice::name)
        .containsExactly("Pyro", "Stanton");
    assertThat(choices.categories()).containsExactly(metals);
    assertThat(choices.commodities())
        .extracting(RouteChoicesResponse.CommodityChoice::name)
        .containsExactly("Agricium", "Tin");
    assertThat(choices.terminals())
        .extracting(RouteChoicesResponse.TerminalChoice::name)
        .containsExactly("A port", "b port");
    RouteChoicesResponse.TerminalChoice first = choices.terminals().getFirst();
    assertThat(first.id()).isEqualTo(id("A port"));
    assertThat(first.locationKind()).isEqualTo(LocationKind.CITY);
    assertThat(first.loadingModes()).containsExactly(LoadingMode.LOADING_DOCK);
    assertThat(first.danger()).isNull();
  }

  @Test
  void aTunnelIsOneConnectionWhicheverWayItsEdgesRun() {
    RouteData data = world.data();
    TravelGeometry geometry = mock(TravelGeometry.class);
    when(geometry.systemGraph())
        .thenReturn(
            new SystemGraph(List.of(new JumpEdge(STANTON, PYRO), new JumpEdge(PYRO, STANTON))));

    RouteChoicesResponse choices =
        choices(
            new RouteData(data.catalogue(), geometry, data.priceRules(), data.ratings(), "v"),
            10,
            10);

    assertThat(choices.connections())
        .containsExactly(
            new RouteChoicesResponse.ConnectionChoice(
                PYRO.orbitId(), "Pyro", STANTON.orbitId(), "Stanton"));
  }

  @Test
  void aTerminalCarriesTheReportsOfItsPlaceAndItsOwn() {
    RouteData data = world.data();
    UUID terminal = id("A port");
    UUID place = data.catalogue().terminals().get(terminal).placeId();
    RatingAggregate danger = aggregate(RatingObject.danger(place), "4.0");
    RatingAggregate bugs = aggregate(RatingObject.bugs(terminal), "2.5");
    RouteRatings ratings = new RouteRatings(Map.of(danger.object(), danger, bugs.object(), bugs));

    RouteChoicesResponse choices =
        choices(
            new RouteData(data.catalogue(), data.geometry(), data.priceRules(), ratings, "v"),
            10,
            10);

    assertThat(choices.terminals().getFirst().danger()).isEqualTo(danger);
    assertThat(choices.terminals().getFirst().bugs()).isEqualTo(bugs);
    assertThat(choices.terminals().getLast().bugs()).isNull();
  }

  private static RatingAggregate aggregate(RatingObject object, String mean) {
    return new RatingAggregate(object, new BigDecimal(mean), 3, true, 0, List.of());
  }

  private RouteChoicesResponse choices(RouteData data, int searchLimit, int routeLimit) {
    return new RouteChoices(
            () -> data, catalogue, world, TradeRouteSettings.withLimits(searchLimit, routeLimit))
        .list();
  }
}
