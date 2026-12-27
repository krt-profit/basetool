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

import static de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverrideFixtures.withOverride;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptOverride;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Location;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationMapperImpl;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LocationUsage;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ManufacturerMapperImpl;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeMapperImpl;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TradeCatalogueChangedEvent;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncFanout;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncPublisher;
import de.greluc.krt.profit.basetool.backend.livesync.api.LiveSyncTopic;
import de.greluc.krt.profit.basetool.backend.platform.api.CacheConfig;
import de.greluc.krt.profit.basetool.backend.service.RecordingTransactionManager;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Whoever reads a catalogue because its change was announced gets the changed catalogue, through
 * the production cache and transaction proxies (REQ-DATA-011).
 */
class CatalogueAnnouncementOrderTest {

  private static final Duration LIMIT = Duration.ofSeconds(30);

  private static final UUID ID = UUID.fromString("7c0e0000-0000-4000-8000-0000000c0011");

  @AutoClose
  private final AnnotationConfigApplicationContext context =
      new AnnotationConfigApplicationContext(Catalogue.class);

  private final ShipTypeService shipTypes = context.getBean(ShipTypeService.class);
  private final ManufacturerService manufacturers = context.getBean(ManufacturerService.class);
  private final ShipTypeConceptOverrideService overrides =
      context.getBean(ShipTypeConceptOverrideService.class);
  private final LocationService locations = context.getBean(LocationService.class);
  private final TerminalService terminals = context.getBean(TerminalService.class);
  private final StarmapLinkChanger links = context.getBean(StarmapLinkChanger.class);
  private final Reader reader = context.getBean(Reader.class);

  @Test
  void aShipTypesVisibility() {
    reader.readsOnAnnouncement(() -> shipTypes.getShipType(ID).hidden());

    shipTypes.updateShipTypeVisibility(ID, true);

    assertThat(reader.answer).succeedsWithin(LIMIT).isEqualTo(true);
  }

  @Test
  void aManufacturersVisibility() {
    reader.readsOnAnnouncement(() -> manufacturers.getManufacturer(ID).hidden());

    manufacturers.updateManufacturerVisibility(ID, true);

    assertThat(reader.answer).succeedsWithin(LIMIT).isEqualTo(true);
  }

  @Test
  void aShipTypesConceptOverride() {
    reader.readsOnAnnouncement(() -> shipTypes.getShipType(ID).conceptOverride().state());

    overrides.change(ID, ConceptOverride.FLIGHT_READY, 0L);

    assertThat(reader.answer).succeedsWithin(LIMIT).isEqualTo(ConceptOverride.FLIGHT_READY);
  }

  @Test
  void aStoragePlacesName() {
    reader.readsOnAnnouncement(() -> locations.getLocation(ID).name());

    locations.updateLocation(
        ID, new LocationDto(ID, "Lorville", null, false, false, 0L, null, null, null, null));

    assertThat(reader.answer).succeedsWithin(LIMIT).isEqualTo("Lorville");
  }

  @Test
  void aStoragePlacesUexNameAfterALinkChange() {
    reader.readsOnAnnouncement(() -> locations.getLocation(ID).uexName());

    links.change(
        new StarmapLinkChange(
            StarmapPlaceKind.CITY, ID, StarmapLinkAction.RELEASE, null, null, false, null, false));

    assertThat(reader.answer).succeedsWithin(LIMIT).isEqualTo("Lorville");
  }

  @Test
  void aTerminalsVisibility() {
    reader.readsOnAnnouncement(() -> terminals.getTerminal(ID).hidden());

    terminals.updateTerminalVisibility(ID, true);

    assertThat(reader.answer).succeedsWithin(LIMIT).isEqualTo(true);
  }

  /** Reads a catalogue on another thread as soon as an announcement arrives. */
  static class Reader implements LiveSyncFanout {

    private final CompletableFuture<Object> answer = new CompletableFuture<>();
    private Supplier<Object> read;

    /**
     * Fills the cache and keeps the read for the announcement.
     *
     * @param catalogueRead the cached read
     */
    private void readsOnAnnouncement(@NotNull Supplier<Object> catalogueRead) {
      catalogueRead.get();
      read = catalogueRead;
    }

    @Override
    public void publish(@NotNull LiveSyncTopic topic, @NotNull List<String> sections) {
      answer();
    }

    /** Hears that the data of the trade routes changed. */
    @TransactionalEventListener(TradeCatalogueChangedEvent.class)
    public void onTradeCatalogueChanged() {
      answer();
    }

    private void answer() {
      answer.complete(
          CompletableFuture.supplyAsync(read)
              .orTimeout(LIMIT.toSeconds(), TimeUnit.SECONDS)
              .join());
    }
  }

  /** The catalogue services over one ship type, one manufacturer and one storage place. */
  @Configuration
  @Import({
    CacheConfig.class,
    ShipTypeService.class,
    ManufacturerService.class,
    ShipTypeConceptOverrideService.class,
    CatalogueChange.class,
    CatalogueLiveSync.class,
    CatalogueAdminLiveSync.class,
    LiveSyncPublisher.class,
    LocationService.class,
    LocationMapperImpl.class,
    TerminalService.class,
    TerminalMapperImpl.class,
    StarmapLinkChanger.class,
    ShipTypeMapperImpl.class,
    ManufacturerMapperImpl.class
  })
  @ImportAutoConfiguration(TransactionAutoConfiguration.class)
  static class Catalogue {

    @Bean
    Reader reader() {
      return new Reader();
    }

    @Bean
    MeterRegistry meterRegistry() {
      return new SimpleMeterRegistry();
    }

    @Bean
    PlatformTransactionManager transactionManager() {
      return new RecordingTransactionManager();
    }

    @Bean
    AuditRecorder auditRecorder() {
      return mock();
    }

    @Bean
    LoanerGrantsLock loanerGrantsLock() {
      return mock();
    }

    @Bean
    CatalogueTriggerEffects catalogueTriggerEffects() {
      return mock();
    }

    @Bean
    ShipTypeRepository shipTypeRepository() {
      ShipType shipType = new ShipType();
      shipType.setId(ID);
      ShipTypeRepository repository = mock();
      when(repository.findById(ID)).thenReturn(Optional.of(shipType));
      when(repository.save(shipType)).then(returnsFirstArg());
      when(repository.changeConceptOverrideIfVersionMatches(eq(ID), any(), anyLong()))
          .then(call -> {
            withOverride(shipType, call.getArgument(1));
            return 1;
          });
      return repository;
    }

    @Bean
    LocationRepository locationRepository() {
      Location location = new Location();
      location.setId(ID);
      location.setName("Hurston");
      location.setVersion(0L);
      LocationRepository repository = mock();
      when(repository.findById(ID)).thenReturn(Optional.of(location));
      when(repository.saveAndFlush(location)).then(returnsFirstArg());
      return repository;
    }

    @Bean
    TerminalRepository terminalRepository() {
      Terminal terminal = new Terminal();
      terminal.setId(ID);
      TerminalRepository repository = mock();
      when(repository.findById(ID)).thenReturn(Optional.of(terminal));
      when(repository.save(terminal)).then(returnsFirstArg());
      return repository;
    }

    @Bean
    LocationUsage locationUsage() {
      return mock();
    }

    @Bean
    StarmapObjectRepository starmapObjectRepository() {
      StarmapObjectRepository repository = mock();
      when(repository.findSourceNamesOfLocations(any()))
          .thenReturn(List.of())
          .thenReturn(List.<Object[]>of(new Object[] {ID, null, null, "Lorville"}));
      return repository;
    }

    @Bean
    StarmapPlaceRows starmapPlaceRows() {
      StarmapPlaceRow city =
          StarmapPlaceRow.of(
              StarmapPlaceKind.CITY,
              new Object[] {
                ID,
                null,
                "Lorville",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                false,
                true
              });
      StarmapPlaceRows rows = mock();
      when(rows.row(StarmapPlaceKind.CITY, ID)).thenReturn(Optional.of(city));
      when(rows.manualLink(StarmapPlaceKind.CITY, ID, null, false, null, false)).thenReturn(true);
      return rows;
    }

    @Bean
    StarmapObjectLocks starmapObjectLocks() {
      return mock();
    }

    @Bean
    StarmapVisibility starmapVisibility() {
      return mock();
    }

    @Bean
    UexStoragePlaceRows uexStoragePlaceRows() {
      return mock();
    }

    @Bean
    StarmapStorageProposals starmapStorageProposals() {
      return mock();
    }

    @Bean
    ManufacturerRepository manufacturerRepository() {
      Manufacturer manufacturer = new Manufacturer();
      manufacturer.setId(ID);
      ManufacturerRepository repository = mock();
      when(repository.findById(ID)).thenReturn(Optional.of(manufacturer));
      when(repository.save(manufacturer)).then(returnsFirstArg());
      return repository;
    }
  }
}
