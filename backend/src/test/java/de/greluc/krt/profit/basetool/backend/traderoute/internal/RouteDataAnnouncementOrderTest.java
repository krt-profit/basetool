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
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipVehicleKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceLimits;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelCatalogueFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TravelCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TradeCatalogueChangedEvent;
import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TravelDataChangedEvent;
import de.greluc.krt.profit.basetool.backend.service.RecordingTransactionManager;
import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCatalogue;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQueries;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteRatings;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometry;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometrySource;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Whoever reads the route data because its change was announced gets the changed data
 * (REQ-DATA-011, REQ-TRADE-043).
 */
class RouteDataAnnouncementOrderTest {

  private static final Duration LIMIT = Duration.ofSeconds(30);

  @AutoClose
  private final AnnotationConfigApplicationContext context =
      new AnnotationConfigApplicationContext(Data.class);

  private final RouteDataSource data = context.getBean(RouteDataSource.class);
  private final StoredTradeRouteCatalogue catalogue =
      context.getBean(StoredTradeRouteCatalogue.class);
  private final RouteCatalogueReader reader = context.getBean(RouteCatalogueReader.class);
  private final ShipTypeRepository shipTypes = context.getBean(ShipTypeRepository.class);

  private static List<Record> announcements() {
    return List.of(new TradeCatalogueChangedEvent(), new TravelDataChangedEvent());
  }

  @ParameterizedTest
  @MethodSource("announcements")
  @DisplayName("the engine's data")
  void theRouteData(Record event) {
    assertThat(data.current().catalogue().starSystemIds()).isEmpty();
    UUID system = UUID.randomUUID();
    RouteCatalogue changed = systems(system);

    Set<UUID> read =
        readAtTheAnnouncement(
            event,
            () -> when(reader.read()).thenReturn(changed),
            () -> data.current().catalogue().starSystemIds());

    assertThat(read).containsExactly(system);
  }

  @ParameterizedTest
  @MethodSource("announcements")
  @DisplayName("the catalogue partners get")
  void theOfferedCatalogue(Record event) {
    assertThat(catalogue.current().shipTypes()).isEmpty();
    ShipType hauler = hauler();

    List<TradeRouteCatalogue.OfferedShipType> read =
        readAtTheAnnouncement(
            event,
            () -> when(shipTypes.findAll()).thenReturn(List.of(hauler)),
            () -> catalogue.current().shipTypes());

    assertThat(read).hasSize(1);
  }

  @ParameterizedTest
  @MethodSource("announcements")
  @DisplayName("a job that holds no transaction finds both replaced once it has announced")
  void aJobWithoutATransaction(Record event) {
    data.current();
    catalogue.current();
    UUID system = UUID.randomUUID();
    doReturn(systems(system)).when(reader).read();
    doReturn(List.of(hauler())).when(shipTypes).findAll();
    clearInvocations(reader);
    TransactionTemplate job =
        new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
    job.setPropagationBehavior(TransactionDefinition.PROPAGATION_NOT_SUPPORTED);

    job.executeWithoutResult(_ -> {
      context.publishEvent(event);

      verify(reader).read();
      assertThat(data.current().catalogue().starSystemIds()).containsExactly(system);
      assertThat(catalogue.current().shipTypes()).hasSize(1);
    });
  }

  /** Commits an announced change and reads on another thread when the commit tells of it. */
  private <T> T readAtTheAnnouncement(Record event, Runnable change, Supplier<T> read) {
    CompletableFuture<T> answer = new CompletableFuture<>();
    new TransactionTemplate(context.getBean(PlatformTransactionManager.class))
        .executeWithoutResult(_ -> {
          change.run();
          TransactionSynchronizationManager.registerSynchronization(
              new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                  answer.complete(
                      CompletableFuture.supplyAsync(read)
                          .orTimeout(LIMIT.toSeconds(), TimeUnit.SECONDS)
                          .join());
                }
              });
          context.publishEvent(event);
        });
    assertThat(answer).isCompleted();
    return answer.join();
  }

  private static RouteCatalogue systems(UUID... ids) {
    return new RouteCatalogue(
        Set.of(ids), Map.of(), Set.of(), Map.of(), RouteQueries.LOADING, List.of());
  }

  private static ShipType hauler() {
    ShipType type = new ShipType();
    type.setId(UUID.randomUUID());
    type.setP4kUuid(UUID.randomUUID());
    type.setVehicleKind(ShipVehicleKind.SPACESHIP);
    type.setScu(BigDecimal.TEN);
    type.setIsQuantumCapable(true);
    return type;
  }

  /** The keepers of the route data over an empty catalogue. */
  @Configuration
  @Import({RouteDataKeeper.class, StoredTradeRouteCatalogue.class})
  @ImportAutoConfiguration(TransactionAutoConfiguration.class)
  static class Data {

    @Bean
    PlatformTransactionManager transactionManager() {
      return new RecordingTransactionManager();
    }

    @Bean
    RouteCatalogueReader routeCatalogueReader() {
      RouteCatalogueReader reader = mock();
      when(reader.read()).thenReturn(systems());
      return reader;
    }

    @Bean
    RouteRatingSource routeRatingSource() {
      return _ -> RouteRatings.NONE;
    }

    @Bean
    TravelGeometrySource travelGeometrySource() {
      TravelGeometry geometry = mock(TravelGeometry.class, RETURNS_DEEP_STUBS);
      when(geometry.version()).thenReturn("g1");
      when(geometry.systemGraph().connections()).thenReturn(List.of());
      return () -> geometry;
    }

    @Bean
    TradeRouteSwitch tradeRouteSwitch() {
      TradeRouteSwitch tool = mock();
      when(tool.isEnabled()).thenReturn(true);
      return tool;
    }

    @Bean
    TradeRouteLiveSync tradeRouteLiveSync() {
      return mock();
    }

    @Bean
    TradeRouteProperties tradeRouteProperties() {
      return BoundProperties.defaults(TradeRouteProperties.class);
    }

    @Bean
    TradePriceLimits tradePriceLimits() {
      return new TradePriceLimits(7, 15);
    }

    @Bean
    Clock clock() {
      return Clock.systemUTC();
    }

    @Bean
    TravelCatalogueReader travelCatalogueReader() {
      TravelCatalogueReader travel = mock();
      TravelCatalogueFacts facts = mock();
      when(travel.read()).thenReturn(facts);
      return travel;
    }

    @Bean
    ShipTypeRepository shipTypeRepository() {
      return mock();
    }

    @Bean
    QuantumDriveCatalogue quantumDriveCatalogue() {
      return mock();
    }
  }
}
