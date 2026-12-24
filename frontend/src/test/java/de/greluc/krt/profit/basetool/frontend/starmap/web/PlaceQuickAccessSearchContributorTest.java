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

package de.greluc.krt.profit.basetool.frontend.starmap.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.frontend.kernel.layout.QuickAccessHit;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.QuickAccessHit.FoundBy;
import de.greluc.krt.profit.basetool.frontend.kernel.layout.QuickAccessSearchKind;
import de.greluc.krt.profit.basetool.frontend.starmap.client.StarmapPageBackendClient;
import de.greluc.krt.profit.basetool.frontend.starmap.model.MapShopFacts;
import de.greluc.krt.profit.basetool.frontend.starmap.model.MapTerminalFacts;
import de.greluc.krt.profit.basetool.frontend.starmap.model.MapUexName;
import de.greluc.krt.profit.basetool.frontend.starmap.model.StarmapObjectDto;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Tests of the quick access's place search over the cached map objects (REQ-UI-033). */
@ExtendWith(MockitoExtension.class)
class PlaceQuickAccessSearchContributorTest {

  private static final StarmapObjectDto LORVILLE =
      StarmapFixtures.place(
          StarmapFixtures.LORVILLE,
          "Lorville",
          "Löwenstadt",
          "Lager Süd",
          List.of(new MapUexName("Lorville City", "LORV", "L-Town")),
          List.of(
              new MapTerminalFacts(UUID.randomUUID(), "TDD Workers District", null, "COMMODITY")),
          List.of(
              new MapShopFacts(
                  UUID.randomUUID(), "Tammany and Sons", "SCShop_Tammany", null, null)));

  @Mock private StarmapPageBackendClient starmapClient;

  @InjectMocks private PlaceQuickAccessSearchContributor contributor;

  @Test
  void searchesPlaces() {
    assertThat(contributor.kind()).isEqualTo(QuickAccessSearchKind.PLACE);
  }

  /** Every name of a place finds it, folded, and opens the map there. */
  @ParameterizedTest
  @ValueSource(strings = {"lorv", "VILLE", "loewen", "lager sued", "city", "l-town"})
  void aPlaceIsFoundByEachOfItsNames(String term) {
    when(starmapClient.starmap()).thenReturn(StarmapFixtures.of(LORVILLE));

    assertThat(contributor.results(term, 5))
        .containsExactly(
            new QuickAccessHit(
                "/starmap?object=" + StarmapFixtures.LORVILLE + "&tab=overview",
                "Lorville",
                null,
                null));
  }

  /** A terminal or shop leads to its place and is named. */
  @Test
  void aTerminalAndAShopLeadToTheirPlace() {
    when(starmapClient.starmap()).thenReturn(StarmapFixtures.of(LORVILLE));

    assertThat(contributor.results("workers", 5))
        .extracting(QuickAccessHit::name, QuickAccessHit::foundBy)
        .containsExactly(
            tuple("Lorville", new FoundBy("starmap.page.by.terminal", "TDD Workers District")));
    for (String term : List.of("tammany and", "scshop_tam")) {
      assertThat(contributor.results(term, 5))
          .as(term)
          .extracting(QuickAccessHit::foundBy)
          .containsExactly(new FoundBy("starmap.page.by.shop", "Tammany and Sons"));
    }
  }

  /** The start of a name comes before its middle, another name and a part, whatever the order. */
  @Test
  void theBetterMatchComesFirstAndTheLimitHolds() {
    when(starmapClient.starmap())
        .thenReturn(
            StarmapFixtures.of(
                named("Alpha", List.of(), "Port Shop"),
                named("Beta", List.of(new MapUexName("Portside", null, null)), "x1"),
                named("New Port", List.of(), "x2"),
                named("Port Tressler", List.of(), "x3"),
                named("Port Olisar", List.of(), "x4")));

    assertThat(contributor.results("port", 5))
        .extracting(QuickAccessHit::name)
        .containsExactly("Port Olisar", "Port Tressler", "New Port", "Beta", "Alpha");
    assertThat(contributor.results("port", 2))
        .extracting(QuickAccessHit::name)
        .containsExactly("Port Olisar", "Port Tressler");
  }

  /** No hit spans two names of a place. */
  @Test
  void namesAreMatchedOneByOne() {
    when(starmapClient.starmap()).thenReturn(StarmapFixtures.of(LORVILLE));

    assertThat(contributor.results("citylorv", 5)).isEmpty();
  }

  /** A newer starmap is searched as soon as the cache holds it. */
  @Test
  void aNewStarmapReplacesTheNamesAtHand() {
    when(starmapClient.starmap())
        .thenReturn(StarmapFixtures.of(LORVILLE))
        .thenReturn(StarmapFixtures.of(named("Area18", List.of(), "x1")));

    assertThat(contributor.results("lorville", 5)).hasSize(1);
    assertThat(contributor.results("lorville", 5)).isEmpty();
  }

  @Test
  void noBodyYieldsNoHit() {
    when(starmapClient.starmap()).thenReturn(null);

    assertThat(contributor.results("lorville", 5)).isEmpty();
  }

  private static StarmapObjectDto named(String name, List<MapUexName> uexNames, String shop) {
    return StarmapFixtures.place(
        UUID.randomUUID(),
        name,
        null,
        null,
        uexNames,
        List.of(),
        List.of(new MapShopFacts(UUID.randomUUID(), shop, shop, null, null)));
  }
}
