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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeOfferFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePrice;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceLimits;
import de.greluc.krt.profit.basetool.backend.service.RecordingTransactionManager;
import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingAggregate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQueries;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteRatings;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometry;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometrySource;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** When a replica builds, keeps, replaces and drops its route data (REQ-TRADE-043). */
class RouteDataKeeperTest {

  private static final Instant START = Instant.parse("2954-06-15T12:00:00Z");
  private static final RouteCatalogue BEFORE = catalogue("100");
  private static final RouteCatalogue AFTER = catalogue("200");

  private final RouteCatalogueReader reader = mock(RouteCatalogueReader.class);
  private RouteRatings rated = RouteRatings.NONE;
  private final RouteRatingSource ratings = _ -> rated;
  private final TravelGeometrySource geometries = mock(TravelGeometrySource.class);
  private final TradeRouteSwitch tool = mock(TradeRouteSwitch.class);
  private final TradeRouteLiveSync liveSync = mock(TradeRouteLiveSync.class);
  private final Clock clock = mock(Clock.class);
  private final TradeRouteProperties properties =
      BoundProperties.defaults(TradeRouteProperties.class);
  private final RouteDataKeeper keeper =
      new RouteDataKeeper(
          reader,
          ratings,
          geometries,
          tool,
          liveSync,
          properties,
          new TradePriceLimits(7, 15),
          clock,
          new RecordingTransactionManager());

  @BeforeEach
  void setUp() {
    TravelGeometry geometry = geometry("g1");
    when(clock.instant()).thenReturn(START);
    when(tool.isEnabled()).thenReturn(true);
    when(geometries.current()).thenReturn(geometry);
    when(reader.read()).thenReturn(BEFORE);
  }

  @Test
  void theDataIsBuiltByTheFirstCallerAndShared() {
    RouteData first = keeper.current();

    assertThat(keeper.current()).isSameAs(first);
    verify(reader, times(1)).read();
  }

  @Test
  void aPriceSyncReplacesTheDataAndLeavesTheOneInUseAsItWas() {
    RouteData inUse = keeper.current();
    final String version = inUse.version();
    when(reader.read()).thenReturn(AFTER);

    announceChange();

    assertThat(keeper.current().catalogue()).isEqualTo(AFTER);
    assertThat(keeper.current().version()).isNotEqualTo(version);
    assertThat(inUse.version()).isEqualTo(version);
    assertThat(inUse.catalogue()).isEqualTo(BEFORE);
    verify(liveSync, times(1)).dataVersionBuilt();
  }

  @Test
  void ratingsBelongToTheDataVersion() {
    final String unrated = keeper.current().version();
    RatingObject place = RatingObject.danger(new UUID(1, 1));
    rated = new RouteRatings(Map.of(place, new RatingAggregate(place, BigDecimal.ONE, 3, 0, null)));

    assertThat(keeper.current().ratings()).isEqualTo(RouteRatings.NONE);
    announceChange();

    assertThat(keeper.current().ratings()).isEqualTo(rated);
    assertThat(keeper.current().version()).isNotEqualTo(unrated);
  }

  @Test
  void unchangedDataKeepsItsVersionAndIsNotAnnounced() {
    RouteData first = keeper.current();
    when(reader.read()).thenReturn(catalogue("100"));

    announceChange();

    assertThat(keeper.current()).isSameAs(first);
    verify(liveSync, never()).dataVersionBuilt();
  }

  @Test
  void equalDataHasTheSameVersionOnEveryReplica() {
    assertThat(replica().current().version()).isEqualTo(keeper.current().version());
  }

  @Test
  void theTimeOfThePricesOutlivesARestart() {
    when(reader.pricesSyncedAt()).thenReturn(START.minus(Duration.ofHours(1)));
    final RouteData before = keeper.current();
    when(clock.instant()).thenReturn(START.plus(Duration.ofHours(1)));

    RouteData restarted = replica().current();

    assertThat(restarted.version()).isEqualTo(before.version());
    assertThat(restarted.pricesSyncedAt())
        .isEqualTo(before.pricesSyncedAt())
        .isEqualTo(START.minus(Duration.ofHours(1)));
  }

  @Test
  void aSyncThatConfirmsEveryPriceMovesTheirTimeOnEveryReplicaAndIsNoNewVersion() {
    when(reader.pricesSyncedAt()).thenReturn(START.minus(Duration.ofHours(1)));
    RouteDataKeeper other = replica();
    final RouteData before = keeper.current();
    other.current();
    when(reader.pricesSyncedAt()).thenReturn(START);

    assertThat(List.of(keeper.current(), other.current()))
        .allSatisfy(data -> {
          assertThat(data.version()).isEqualTo(before.version());
          assertThat(data.pricesSyncedAt()).isEqualTo(START);
        });
    verify(liveSync, never()).dataVersionBuilt();
  }

  @Test
  void withoutARecordedSyncNobodyKnowsTheTimeOfThePrices() {
    assertThat(keeper.current().pricesSyncedAt()).isNull();
  }

  /** Calls the listeners in the order of a committed change. */
  private void announceChange() {
    keeper.onDataChanging();
    keeper.onDataChanged();
  }

  private RouteDataKeeper replica() {
    return new RouteDataKeeper(
        reader,
        ratings,
        geometries,
        tool,
        liveSync,
        properties,
        new TradePriceLimits(7, 15),
        clock,
        new RecordingTransactionManager());
  }

  @Test
  void aNewGeometryIsANewDataVersion() {
    RouteData first = keeper.current();
    TravelGeometry rebuilt = geometry("g2");
    when(geometries.current()).thenReturn(rebuilt);

    assertThat(keeper.current().geometry()).isSameAs(rebuilt);
    assertThat(keeper.current().version()).isNotEqualTo(first.version());
  }

  @Test
  void dataPastItsAgeIsReadAgain() {
    keeper.current();
    when(clock.instant()).thenReturn(START.plus(Duration.ofMinutes(15)));

    keeper.current();

    verify(reader, times(2)).read();
  }

  @Test
  void aChangeDuringTheReadLeadsToAnotherRead() {
    when(reader.read())
        .thenAnswer(_ -> {
          announceChange();
          return BEFORE;
        })
        .thenReturn(AFTER);

    keeper.current();

    assertThat(keeper.current().catalogue()).isEqualTo(AFTER);
  }

  @Test
  void aFailedRebuildFailsNoChangeAndTheNextCallerReadsAgain() {
    keeper.current();
    when(reader.read()).thenThrow(new IllegalStateException("down")).thenReturn(AFTER);

    announceChange();

    assertThat(keeper.current().catalogue()).isEqualTo(AFTER);
  }

  @Test
  void aCallerGetsTheErrorOfAFailedBuild() {
    when(reader.read()).thenThrow(new IllegalStateException("down"));

    assertThatThrownBy(keeper::current).hasMessage("down");
  }

  @Test
  void theCheckBuildsTheFirstDataOnceTheToolIsOn() {
    keeper.check();

    verify(reader, times(1)).read();
  }

  @Test
  void nothingIsBuiltByAChangeOrTheCheckWhileTheToolIsOff() {
    when(tool.isEnabled()).thenReturn(false);

    announceChange();
    keeper.check();

    verify(reader, never()).read();
  }

  @Test
  void switchingTheToolOffDropsTheData() {
    keeper.current();
    when(tool.isEnabled()).thenReturn(false);

    keeper.check();
    when(tool.isEnabled()).thenReturn(true);
    keeper.current();

    verify(reader, times(2)).read();
  }

  @Test
  void theReadTimeIsThatOfTheLastReadAndGoesWithTheData() {
    assertThat(keeper.readAt()).isEmpty();
    keeper.current();
    assertThat(keeper.readAt()).contains(START);

    Instant later = START.plus(Duration.ofMinutes(15));
    when(clock.instant()).thenReturn(later);
    keeper.current();
    assertThat(keeper.readAt()).contains(later);

    when(tool.isEnabled()).thenReturn(false);
    keeper.check();
    assertThat(keeper.readAt()).isEmpty();
  }

  @Test
  void aFailedReadLeavesTheReadTimeOfTheDataInUse() {
    keeper.current();
    when(clock.instant()).thenReturn(START.plus(Duration.ofHours(3)));
    when(reader.read()).thenThrow(new IllegalStateException("down"));

    keeper.check();

    assertThat(keeper.readAt()).contains(START);
  }

  @Test
  void aCallWhileTheToolIsOffKeepsNothing() {
    when(tool.isEnabled()).thenReturn(false);

    keeper.current();
    keeper.current();

    verify(reader, times(2)).read();
  }

  private static TravelGeometry geometry(String version) {
    TravelGeometry geometry = mock(TravelGeometry.class);
    when(geometry.version()).thenReturn(version);
    return geometry;
  }

  private static RouteCatalogue catalogue(String price) {
    return new RouteCatalogue(
        Set.of(),
        Map.of(),
        Set.of(),
        Map.of(),
        RouteQueries.LOADING,
        List.of(
            new TradeOfferFacts(
                new UUID(0, 1),
                new UUID(0, 2),
                TradePrice.of(new BigDecimal(price), null),
                10L,
                4,
                null,
                null,
                null,
                null,
                START)));
  }
}
