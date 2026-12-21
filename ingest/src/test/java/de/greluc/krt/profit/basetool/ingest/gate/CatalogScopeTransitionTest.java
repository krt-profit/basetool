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

package de.greluc.krt.profit.basetool.ingest.gate;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.ingest.config.ExchangeScopeTransitionProperties;
import de.greluc.krt.profit.basetool.ingest.contract.ExchangeRoutes;
import de.greluc.krt.profit.basetool.ingest.observability.MetricNames;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

/** The catalogue scope transition of {@code resolve} and {@code locations} (REQ-CATX-028). */
class CatalogScopeTransitionTest {

  private static final Instant END = Instant.parse("2027-03-21T00:00:00Z");
  private static final String STARMAP = "exchange.catalog.starmap.read";

  private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();

  @Test
  void registersBothRoutesAtZeroAndPublishesTheEnd() {
    at(END.minusSeconds(1));

    for (String route : CatalogScopeTransition.ROUTE_LABELS) {
      assertThat(
              meterRegistry
                  .get(MetricNames.EXCHANGE_SCOPE_TRANSITION_USES)
                  .tag(MetricNames.TAG_CLIENT_ID, MetricNames.EXCHANGE_CLIENT_NONE)
                  .tag(MetricNames.TAG_ROUTE, route)
                  .counter()
                  .count())
          .isZero();
    }
    assertThat(meterRegistry.get(MetricNames.EXCHANGE_SCOPE_TRANSITION_END).gauge().value())
        .isEqualTo(END.getEpochSecond());
  }

  @Test
  void theDomainScopeIsAdmittedAndNotCountedOnEitherSideOfTheEnd() {
    for (Instant now : new Instant[] {END.minusSeconds(1), END, END.plusSeconds(86_400)}) {
      CatalogScopeTransition transition = at(now);

      assertThat(
              transition.admit(
                  STARMAP,
                  Set.of("exchange.connect", STARMAP),
                  "versekit",
                  CatalogScopeTransition.ROUTE_LOCATIONS))
          .isEqualTo(CatalogScopeTransition.Admission.DOMAIN);
    }
    assertThat(uses("versekit", CatalogScopeTransition.ROUTE_LOCATIONS)).isZero();
  }

  @Test
  void beforeTheEndAnyOtherUsableScopeIsAdmittedAndCountedPerClientAndRoute() {
    CatalogScopeTransition transition = at(END.minusSeconds(1));

    assertThat(
            transition.admit(
                STARMAP,
                Set.of("exchange.connect"),
                "versekit",
                CatalogScopeTransition.ROUTE_LOCATIONS))
        .isEqualTo(CatalogScopeTransition.Admission.TRANSITION);
    assertThat(
            transition.admit(
                "exchange.catalog.items.read",
                Set.of("exchange.stock.read"),
                "versekit",
                CatalogScopeTransition.ROUTE_RESOLVE))
        .isEqualTo(CatalogScopeTransition.Admission.TRANSITION);
    assertThat(
            transition.admit(
                STARMAP,
                Set.of("exchange.connect"),
                "sx-tool",
                CatalogScopeTransition.ROUTE_LOCATIONS))
        .isEqualTo(CatalogScopeTransition.Admission.TRANSITION);

    assertThat(uses("versekit", CatalogScopeTransition.ROUTE_LOCATIONS)).isEqualTo(1.0);
    assertThat(uses("versekit", CatalogScopeTransition.ROUTE_RESOLVE)).isEqualTo(1.0);
    assertThat(uses("sx-tool", CatalogScopeTransition.ROUTE_LOCATIONS)).isEqualTo(1.0);
    assertThat(transition.open()).isTrue();
  }

  @Test
  void fromTheEndOnAClientWithoutTheDomainScopeIsRefusedAndNotCounted() {
    for (Instant now : new Instant[] {END, END.plusSeconds(1)}) {
      CatalogScopeTransition transition = at(now);

      assertThat(transition.open()).isFalse();
      assertThat(
              transition.admit(
                  STARMAP,
                  Set.of("exchange.connect"),
                  "versekit",
                  CatalogScopeTransition.ROUTE_LOCATIONS))
          .isEqualTo(CatalogScopeTransition.Admission.REFUSED);
    }
    assertThat(uses("versekit", CatalogScopeTransition.ROUTE_LOCATIONS)).isZero();
  }

  @Test
  void noUsableScopeIsRefusedEvenBeforeTheEnd() {
    CatalogScopeTransition transition = at(END.minusSeconds(1));

    assertThat(
            transition.admit(STARMAP, Set.of(), "versekit", CatalogScopeTransition.ROUTE_LOCATIONS))
        .isEqualTo(CatalogScopeTransition.Admission.REFUSED);
  }

  @Test
  void theGateLetsATransitionRouteThroughOnAnyUsableScopeOnlyBeforeTheEnd() {
    ExchangeRoutes.Route locations =
        ExchangeRoutes.find("GET", "/exchange/v1/catalog/locations").orElseThrow();
    ExchangeRoutes.Route stock = ExchangeRoutes.find("GET", "/exchange/v1/me/stock").orElseThrow();

    assertThat(at(END.minusSeconds(1)).passesGate(locations, Set.of("exchange.connect"))).isTrue();
    assertThat(at(END.minusSeconds(1)).passesGate(locations, Set.of())).isFalse();
    assertThat(at(END.minusSeconds(1)).passesGate(stock, Set.of("exchange.connect"))).isFalse();
    assertThat(at(END).passesGate(locations, Set.of("exchange.connect"))).isFalse();
    assertThat(at(END).passesGate(locations, Set.of(STARMAP))).isTrue();
    assertThat(uses("none", CatalogScopeTransition.ROUTE_LOCATIONS)).isZero();
  }

  /**
   * Builds the transition on a clock fixed at the given instant and registers its meters.
   *
   * @param now the instant the clock reads
   * @return the transition
   */
  private @NotNull CatalogScopeTransition at(@NotNull Instant now) {
    CatalogScopeTransition transition =
        new CatalogScopeTransition(
            new ExchangeScopeTransitionProperties(END),
            meterRegistry,
            Clock.fixed(now, ZoneOffset.UTC));
    transition.register();
    return transition;
  }

  /**
   * Reads the transition counter of one client and route.
   *
   * @param client the {@code client_id} label
   * @param route the {@code route} label
   * @return the count, {@code 0} when the counter does not exist
   */
  private double uses(@NotNull String client, @NotNull String route) {
    Counter counter =
        meterRegistry
            .find(MetricNames.EXCHANGE_SCOPE_TRANSITION_USES)
            .tag(MetricNames.TAG_CLIENT_ID, client)
            .tag(MetricNames.TAG_ROUTE, route)
            .counter();
    return counter == null ? 0.0 : counter.count();
  }
}
