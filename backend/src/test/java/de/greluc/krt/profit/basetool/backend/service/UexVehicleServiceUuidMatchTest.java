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

package de.greluc.krt.profit.basetool.backend.service;

import static de.greluc.krt.profit.basetool.backend.service.UexFetchResults.fetched;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ManufacturerRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ManufacturerUexCompanyRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ShipTypeRedirectRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ShipTypeRsiIdentityRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncChunkWriter;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncReportService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncRunProgress;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.UexClient;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.UexVehicleService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexVehicleDto;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Pins the §8.5 UUID-first resolution chain in the R2-hardened {@link UexVehicleService}. Critical
 * behaviours: name-fallback hits backfill {@code external_uuid} + {@code uex_vehicle_id} on the
 * matched row (R2's substitute for the planned V112 data migration); the 36 capability flags get
 * copied onto {@code ship_type}; UEX_ONLY rows are stamped on new inserts.
 */
@ExtendWith(MockitoExtension.class)
class UexVehicleServiceUuidMatchTest {

  /** UEX's listing of the Constellation Mk IV Phoenix. */
  private static final int PHOENIX_UEX_ID = 47;

  /** UEX's listing of the Phoenix Emerald edition the P4K merged into the Phoenix. */
  private static final int EMERALD_UEX_ID = 48;

  /** The P4K GUID of the Phoenix's {@code _GS} record. */
  private static final UUID PHOENIX_GUID = UUID.fromString("1e26a179-45cf-4541-ade6-0f0daf7c372b");

  /** UEX's listing of the Ironclad Assault. */
  private static final int IRONCLAD_UEX_ID = 301;

  /** The lower-cased last path segment of the Ironclad Assault's store URL. */
  private static final String IRONCLAD_SLUG = "ironclad-assault";

  @Mock private UexClient uexClient;
  @Mock private ShipTypeRepository shipTypeRepository;
  @Mock private ShipTypeRedirectRepository shipTypeRedirects;
  @Mock private ShipTypeRsiIdentityRepository rsiIdentities;
  @Mock private ManufacturerRepository manufacturerRepository;
  @Mock private ManufacturerUexCompanyRepository manufacturerAliasRepository;
  @Mock private SyncReportService syncReportService;

  /** A real chunk writer, so the rows are actually written through its callbacks (BE-PERF-09). */
  @Spy
  private SyncChunkWriter chunkWriter =
      new SyncChunkWriter(new RecordingTransactionManager(), new SyncRunProgress());

  @InjectMocks private UexVehicleService service;

  private Manufacturer origin;
  private UUID externalUuid;

  @BeforeEach
  void setUp() {
    origin = new Manufacturer();
    origin.setId(UUID.randomUUID());
    origin.setName("Origin Jumpworks");
    externalUuid = UUID.fromString("6135a874-0000-0000-0000-000000000001");
  }

  @Test
  void matchByExternalUuid_shortCircuitsTheChain() {
    UexVehicleDto dto = vehicleDto(1, externalUuid.toString(), "100i");
    ShipType existing = new ShipType();
    existing.setId(UUID.randomUUID());
    existing.setName("100i");
    existing.setExternalUuid(externalUuid);
    when(uexClient.getVehicles()).thenReturn(fetched(List.of(dto)));
    when(shipTypeRepository.findByExternalUuid(externalUuid)).thenReturn(Optional.of(existing));
    when(manufacturerRepository.findByNameIgnoreCase("Origin Jumpworks"))
        .thenReturn(Optional.of(origin));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));
    when(shipTypeRepository.markUexDeletedExcept(any(), any())).thenReturn(0);

    service.syncVehicles();

    verify(shipTypeRepository).findByExternalUuid(externalUuid);
    verify(shipTypeRepository).findByUexVehicleId(1);
    verify(shipTypeRepository, never()).findByNameIgnoreCase(any());
  }

  @Test
  void anUpdate_keepsTheFuelCapacityOnlyTheP4kImportWrites() {
    UexVehicleDto dto = vehicleDto(1, externalUuid.toString(), "100i");
    ShipType existing = new ShipType();
    existing.setId(UUID.randomUUID());
    existing.setName("100i");
    existing.setExternalUuid(externalUuid);
    existing.setFuelHydrogen(3.2);
    existing.setFuelQuantum(1.4);
    when(uexClient.getVehicles()).thenReturn(fetched(List.of(dto)));
    when(shipTypeRepository.findByExternalUuid(externalUuid)).thenReturn(Optional.of(existing));
    when(manufacturerRepository.findByNameIgnoreCase("Origin Jumpworks"))
        .thenReturn(Optional.of(origin));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));
    when(shipTypeRepository.markUexDeletedExcept(any(), any())).thenReturn(0);

    service.syncVehicles();

    assertEquals(3.2, existing.getFuelHydrogen());
    assertEquals(1.4, existing.getFuelQuantum());
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      nullValues = "null",
      value = {"8,1,32|8 1 32", "1,two|null", "''|null", "null|null"})
  void containerSizes_areStoredAsAList_inUexOrder(String listed, String stored) {
    ShipType existing = new ShipType();
    existing.setId(UUID.randomUUID());
    existing.setUexVehicleId(5);
    existing.setContainerSizes(List.of(4));
    inMemory(existing);
    when(uexClient.getVehicles()).thenReturn(fetched(List.of(cargoListing(5, listed))));

    service.syncVehicles();

    assertEquals(
        stored == null ? null : Stream.of(stored.split(" ")).map(Integer::valueOf).toList(),
        existing.getContainerSizes());
  }

  @Test
  void matchByUexVehicleId_whenUuidIsEmpty() {
    UexVehicleDto dto = vehicleDto(5, "", "Aurora Mk I CL");
    ShipType existing = new ShipType();
    existing.setId(UUID.randomUUID());
    existing.setName("Aurora Mk I CL");
    existing.setUexVehicleId(5);
    when(uexClient.getVehicles()).thenReturn(fetched(List.of(dto)));
    when(shipTypeRepository.findByUexVehicleId(5)).thenReturn(Optional.of(existing));
    when(manufacturerRepository.findByNameIgnoreCase("Origin Jumpworks"))
        .thenReturn(Optional.of(origin));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));
    when(shipTypeRepository.markUexDeletedExcept(any(), any())).thenReturn(0);

    service.syncVehicles();

    verify(shipTypeRepository, never()).findByExternalUuid(any());
    verify(shipTypeRepository).findByUexVehicleId(5);
    verify(shipTypeRepository, never()).findByNameIgnoreCase(any());
  }

  @Test
  void nameFallback_backfillsExternalUuidAndUexVehicleId_onHit() {
    UexVehicleDto dto = vehicleDto(7, externalUuid.toString(), "100i");
    ShipType legacy = new ShipType();
    legacy.setId(UUID.randomUUID());
    legacy.setName("100i");
    when(uexClient.getVehicles()).thenReturn(fetched(List.of(dto)));
    when(shipTypeRepository.findByExternalUuid(externalUuid)).thenReturn(Optional.empty());
    when(shipTypeRepository.findByUexVehicleId(7)).thenReturn(Optional.empty());
    when(shipTypeRepository.findByNameIgnoreCase("100i")).thenReturn(Optional.of(legacy));
    when(manufacturerRepository.findByNameIgnoreCase("Origin Jumpworks"))
        .thenReturn(Optional.of(origin));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));
    when(shipTypeRepository.markUexDeletedExcept(any(), any())).thenReturn(0);

    service.syncVehicles();

    ArgumentCaptor<ShipType> saved = ArgumentCaptor.forClass(ShipType.class);
    verify(shipTypeRepository).save(saved.capture());
    assertEquals(
        externalUuid,
        saved.getValue().getExternalUuid(),
        "name-fallback must backfill external_uuid");
    assertEquals(
        7, saved.getValue().getUexVehicleId(), "name-fallback must backfill uex_vehicle_id");
  }

  @Test
  void aliasedClassName_linksTheWikiRow_beforeTheNameFallback() {
    UexVehicleDto dto = vehicleDto(173, "", "San tok.Yai");
    ShipType wikiRow = new ShipType();
    wikiRow.setId(UUID.randomUUID());
    wikiRow.setName("San'tok.yai");
    wikiRow.setClassName("XNAA_SanTokYai");
    wikiRow.setSourceSystems(GameItemSourceSystem.WIKI_ONLY);
    when(uexClient.getVehicles()).thenReturn(fetched(List.of(dto)));
    when(shipTypeRepository.findByUexVehicleId(173)).thenReturn(Optional.empty());
    when(shipTypeRepository.findByUexAliasOfVehicleId(173)).thenReturn(List.of(wikiRow));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));
    when(shipTypeRepository.markUexDeletedExcept(any(), any())).thenReturn(0);

    service.syncVehicles();

    ArgumentCaptor<ShipType> saved = ArgumentCaptor.forClass(ShipType.class);
    verify(shipTypeRepository).save(saved.capture());
    assertSame(wikiRow, saved.getValue());
    assertEquals(173, wikiRow.getUexVehicleId());
    assertEquals("San'tok.yai", wikiRow.getName(), "the matched row keeps its own name");
    assertEquals(GameItemSourceSystem.BOTH, wikiRow.getSourceSystems());
    verify(shipTypeRepository, never()).findByNameIgnoreCase(any());
  }

  @Test
  void aPartialFeedCannotReassignAnAbsentSourceIdThroughACuratedAlias() {
    UexVehicleDto dto = vehicleDto(173, "", "San tok.Yai");
    ShipType claimed = new ShipType();
    claimed.setId(UUID.randomUUID());
    claimed.setUexVehicleId(100);
    claimed.setName("Claimed source row");
    when(uexClient.getVehicles()).thenReturn(UexClient.FetchResult.partial(List.of(dto)));
    when(shipTypeRepository.findByUexAliasOfVehicleId(173)).thenReturn(List.of(claimed));

    service.syncVehicles();

    assertEquals(100, claimed.getUexVehicleId());
    assertEquals("Claimed source row", claimed.getName());
    verify(shipTypeRepository, never()).save(any());
    verify(shipTypeRepository, never()).markUexDeletedExcept(any(), any());
    verify(syncReportService).recordIncomplete();
  }

  @Test
  void aliasedClassName_onSeveralRows_fallsThroughToTheName() {
    UexVehicleDto dto = vehicleDto(174, "", "Twin");
    ShipType first = new ShipType();
    first.setClassName("DUP_Class");
    ShipType second = new ShipType();
    second.setClassName("DUP_Class");
    when(uexClient.getVehicles()).thenReturn(fetched(List.of(dto)));
    when(shipTypeRepository.findByUexVehicleId(174)).thenReturn(Optional.empty());
    when(shipTypeRepository.findByUexAliasOfVehicleId(174)).thenReturn(List.of(first, second));
    when(shipTypeRepository.findByNameIgnoreCase("Twin")).thenReturn(Optional.empty());
    when(shipTypeRepository.findByNameIgnoreCase("Twin Full")).thenReturn(Optional.empty());
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));
    when(shipTypeRepository.markUexDeletedExcept(any(), any())).thenReturn(0);

    service.syncVehicles();

    ArgumentCaptor<ShipType> saved = ArgumentCaptor.forClass(ShipType.class);
    verify(shipTypeRepository).save(saved.capture());
    assertEquals(GameItemSourceSystem.UEX_ONLY, saved.getValue().getSourceSystems());
    assertNull(saved.getValue().getClassName());
  }

  @Test
  void createsNewRowAsUexOnly_whenNoMatchFound() {
    UexVehicleDto dto = vehicleDto(9, externalUuid.toString(), "Custom Ship");
    when(uexClient.getVehicles()).thenReturn(fetched(List.of(dto)));
    when(shipTypeRepository.findByExternalUuid(any())).thenReturn(Optional.empty());
    when(shipTypeRepository.findByUexVehicleId(any())).thenReturn(Optional.empty());
    when(shipTypeRepository.findByNameIgnoreCase(any())).thenReturn(Optional.empty());
    when(manufacturerRepository.findByNameIgnoreCase("Origin Jumpworks"))
        .thenReturn(Optional.of(origin));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));
    when(shipTypeRepository.markUexDeletedExcept(any(), any())).thenReturn(0);

    service.syncVehicles();

    ArgumentCaptor<ShipType> saved = ArgumentCaptor.forClass(ShipType.class);
    verify(shipTypeRepository).save(saved.capture());
    assertEquals(GameItemSourceSystem.UEX_ONLY, saved.getValue().getSourceSystems());
    assertEquals("Custom Ship", saved.getValue().getName());
  }

  @Test
  void copies47Flags_ontoShipType_fromDto() {
    UexVehicleDto dto =
        new UexVehicleDto(
            12,
            externalUuid.toString(),
            "Hercules A2",
            "Crusader A2 Hercules Starlifter",
            "a2-hercules",
            "Crusader Industries",
            new BigDecimal("120"),
            "8",
            5_000_000.0,
            123.4,
            45.6,
            78.9,
            "L",
            "1,2",
            "store",
            "brochure",
            "hotsite",
            "photo",
            "video",
            0,
            0,
            1,
            1,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            1,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            0,
            1,
            0,
            0,
            0,
            0);
    when(uexClient.getVehicles()).thenReturn(fetched(List.of(dto)));
    when(shipTypeRepository.findByExternalUuid(externalUuid)).thenReturn(Optional.empty());
    when(shipTypeRepository.findByUexVehicleId(12)).thenReturn(Optional.empty());
    when(shipTypeRepository.findByNameIgnoreCase("Hercules A2")).thenReturn(Optional.empty());
    when(shipTypeRepository.findByNameIgnoreCase("Crusader A2 Hercules Starlifter"))
        .thenReturn(Optional.empty());
    when(manufacturerRepository.findByNameIgnoreCase("Crusader Industries"))
        .thenReturn(Optional.empty());
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));
    when(shipTypeRepository.markUexDeletedExcept(any(), any())).thenReturn(0);

    service.syncVehicles();

    ArgumentCaptor<ShipType> saved = ArgumentCaptor.forClass(ShipType.class);
    verify(shipTypeRepository).save(saved.capture());
    ShipType persisted = saved.getValue();
    assertTrue(persisted.getIsBomber());
    assertTrue(persisted.getIsCargo());
    assertTrue(persisted.getIsMilitary());
    assertTrue(persisted.getIsSpaceship());
    assertFalse(persisted.getIsAddon());
    assertEquals(5_000_000.0, persisted.getMass());
    assertEquals(123.4, persisted.getWidth());
    assertEquals("L", persisted.getPadType());
    assertEquals(8, persisted.getCrewMin());
    assertEquals(8, persisted.getCrewMax());
    assertNull(persisted.getDescriptionEn());
    assertNull(persisted.getDescriptionDe());
    assertNull(persisted.getVehicleInventoryScu());
    assertNull(persisted.getMassTotal());
    assertNull(persisted.getOreCapacity());
    assertNull(persisted.getMaxMedicalTier());
    assertNull(persisted.getHealth());
    assertNull(persisted.getShieldHp());
    assertNull(persisted.getUrlWiki());
  }

  @Test
  void crewRange_isParsedFromTheCompactCrewString() {
    UexVehicleDto pair = vehicleDto(21, externalUuid.toString(), "Freelancer");
    when(uexClient.getVehicles()).thenReturn(fetched(List.of(pair)));
    when(shipTypeRepository.findByExternalUuid(externalUuid)).thenReturn(Optional.empty());
    when(shipTypeRepository.findByUexVehicleId(21)).thenReturn(Optional.empty());
    when(shipTypeRepository.findByNameIgnoreCase("Freelancer")).thenReturn(Optional.empty());
    when(shipTypeRepository.findByNameIgnoreCase("Freelancer Full")).thenReturn(Optional.empty());
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));
    when(shipTypeRepository.markUexDeletedExcept(any(), any())).thenReturn(0);

    service.syncVehicles();

    ArgumentCaptor<ShipType> saved = ArgumentCaptor.forClass(ShipType.class);
    verify(shipTypeRepository).save(saved.capture());
    assertEquals(1, saved.getValue().getCrewMin());
    assertEquals(1, saved.getValue().getCrewMax());
  }

  @Test
  void orphanSweep_skipped_whenNoVehicleProcessed() {
    when(uexClient.getVehicles()).thenReturn(fetched(List.of()));

    service.syncVehicles();

    verify(shipTypeRepository, never()).markUexDeletedExcept(any(), any());
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void duplicateGameUuidsNeverCollapseDistinctUexVehicles(boolean reverse) {
    UUID shared = UUID.fromString("087b2253-2fc7-4fae-9f9d-97f64b7c43db");
    ShipType prowler = new ShipType();
    prowler.setId(UUID.randomUUID());
    prowler.setName("Prowler");
    prowler.setUexVehicleId(149);
    prowler.setExternalUuid(shared);
    List<ShipType> rows = new ArrayList<>(List.of(prowler));
    when(shipTypeRepository.findByUexVehicleId(any()))
        .thenAnswer(inv ->
            rows.stream()
                .filter(row -> inv.getArgument(0).equals(row.getUexVehicleId()))
                .findFirst());
    when(shipTypeRepository.findByNameIgnoreCase(any()))
        .thenAnswer(inv ->
            rows.stream()
                .filter(row -> inv.<String>getArgument(0).equalsIgnoreCase(row.getName()))
                .findFirst());
    when(shipTypeRepository.save(any()))
        .thenAnswer(inv -> {
          ShipType row = inv.getArgument(0);
          if (row.getId() == null) {
            row.setId(UUID.randomUUID());
            rows.add(row);
          }
          return row;
        });
    UexVehicleDto base = vehicleDto(149, shared.toString(), "Prowler");
    UexVehicleDto utility = vehicleDto(262, shared.toString(), "Prowler Utility");
    when(uexClient.getVehicles())
        .thenReturn(fetched(reverse ? List.of(utility, base) : List.of(base, utility)));

    service.syncVehicles();

    assertEquals(2, rows.size());
    assertEquals(149, prowler.getUexVehicleId());
    assertEquals("Prowler", prowler.getName());
    ShipType sibling =
        rows.stream()
            .filter(row -> Integer.valueOf(262).equals(row.getUexVehicleId()))
            .findFirst()
            .orElseThrow();
    assertEquals("Prowler Utility", sibling.getName());
    assertNull(sibling.getExternalUuid());
    verify(shipTypeRepository, never()).findByExternalUuid(any());
  }

  @Test
  void aShipTypeTheP4kRenamedToTheInGameNameIsFoundByTheFullName() {
    UexVehicleDto dto = vehicleDto(239, "", "Guardian QI", "Mirai Guardian QI", "1");
    ShipType renamed = new ShipType();
    renamed.setId(UUID.randomUUID());
    renamed.setName("Mirai Guardian QI");
    renamed.setP4kUuid(UUID.randomUUID());
    renamed.setSourceSystems(GameItemSourceSystem.BOTH);
    when(uexClient.getVehicles()).thenReturn(fetched(List.of(dto)));
    when(shipTypeRepository.findByUexVehicleId(239)).thenReturn(Optional.empty());
    when(shipTypeRepository.findByNameIgnoreCase("Guardian QI")).thenReturn(Optional.empty());
    when(shipTypeRepository.findByNameIgnoreCase("Mirai Guardian QI"))
        .thenReturn(Optional.of(renamed));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));

    service.syncVehicles();

    ArgumentCaptor<ShipType> saved = ArgumentCaptor.forClass(ShipType.class);
    verify(shipTypeRepository).save(saved.capture());
    assertSame(renamed, saved.getValue());
    assertEquals(239, renamed.getUexVehicleId());
    assertEquals("Mirai Guardian QI", renamed.getName());
  }

  @Test
  void aSecondListingOfANameTheRowOfTheFirstCarriesCreatesNoRow() {
    ShipType linked = new ShipType();
    linked.setId(UUID.randomUUID());
    linked.setName("Aegis Sabre Raven EX");
    linked.setUexVehicleId(291);
    List<ShipType> rows = inMemory(linked);
    when(uexClient.getVehicles())
        .thenReturn(
            fetched(
                List.of(
                    vehicleDto(290, "", "Sabre Raven EX", "Aegis Sabre Raven EX", "1"),
                    vehicleDto(291, "", "Sabre Raven EX", "Aegis Sabre Raven EX", "1"))));
    when(shipTypeRepository.markUexDeletedExcept(any(), any())).thenReturn(0);

    service.syncVehicles();

    assertEquals(1, rows.size());
    assertEquals(291, linked.getUexVehicleId());
    verify(syncReportService, never()).recordIncomplete();
    verify(shipTypeRepository).markUexDeletedExcept(any(), any());
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void aListingWhoseFullNameIsTheRowsNameTakesItFromAnotherShipsListing(boolean reverse) {
    UUID shared = UUID.fromString("087b2253-2fc7-4fae-9f9d-97f64b7c43db");
    ShipType prowler = new ShipType();
    prowler.setId(UUID.randomUUID());
    prowler.setName("Esperia Prowler");
    prowler.setP4kUuid(shared);
    prowler.setExternalUuid(shared);
    prowler.setUexVehicleId(262);
    ShipType utility = new ShipType();
    utility.setId(UUID.randomUUID());
    utility.setName("Esperia Prowler Utility");
    utility.setP4kUuid(UUID.fromString("528fdddc-c97f-4ae8-a00e-11a59fc3662d"));
    utility.setExternalUuid(utility.getP4kUuid());
    List<ShipType> rows = inMemory(prowler, utility);
    UexVehicleDto base = vehicleDto(149, shared.toString(), "Prowler", "Esperia Prowler", "1");
    UexVehicleDto other =
        vehicleDto(262, shared.toString(), "Prowler Utility", "Esperia Prowler Utility", "1");
    when(uexClient.getVehicles())
        .thenReturn(fetched(reverse ? List.of(other, base) : List.of(base, other)));
    when(shipTypeRepository.markUexDeletedExcept(any(), any())).thenReturn(0);

    service.syncVehicles();

    assertEquals(2, rows.size());
    assertEquals(149, prowler.getUexVehicleId());
    if (!reverse) {
      assertEquals(262, utility.getUexVehicleId());
    }
    verify(syncReportService, never())
        .logUexEvent(any(), eq(SyncEventType.SOURCE_IDENTITY_CONFLICT), any(), any(), any(), any());
    verify(shipTypeRepository).markUexDeletedExcept(any(), any());
  }

  @Test
  void aListingAMergeLeftBehindCreatesNoRow() {
    List<ShipType> rows = inMemory();
    when(uexClient.getVehicles())
        .thenReturn(
            fetched(
                List.of(
                    vehicleDto(
                        48,
                        "",
                        "Constellation Mk IV Phoenix Emerald",
                        "RSI Constellation Mk IV Phoenix Emerald",
                        "1"))));
    when(shipTypeRepository.isMergedUexVehicleId(48)).thenReturn(true);
    when(shipTypeRepository.markUexDeletedExcept(any(), any())).thenReturn(0);

    service.syncVehicles();

    assertTrue(rows.isEmpty());
    verify(syncReportService, never()).recordIncomplete();
    verify(shipTypeRepository).markUexDeletedExcept(any(), any());
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void aListingAMergeLeftBehindTakesTheSurvivorBackFromTheEditionsListing(boolean reverse) {
    ShipType phoenix = mergedPhoenix();
    List<ShipType> rows = inMemory(phoenix);
    AtomicReference<Integer> leftBehind = new AtomicReference<>(PHOENIX_UEX_ID);
    when(shipTypeRedirects.existsByCanonicalShipTypeIdAndUexVehicleId(eq(phoenix.getId()), any()))
        .thenAnswer(inv -> leftBehind.get().equals(inv.getArgument(1)));
    when(shipTypeRedirects.handOverUexVehicleId(phoenix.getId(), PHOENIX_UEX_ID, EMERALD_UEX_ID))
        .thenAnswer(inv -> {
          leftBehind.set(EMERALD_UEX_ID);
          return 1;
        });
    lenient()
        .when(shipTypeRepository.isMergedUexVehicleId(anyInt()))
        .thenAnswer(inv -> leftBehind.get().equals(inv.getArgument(0)));
    when(uexClient.getVehicles())
        .thenReturn(
            fetched(
                reverse
                    ? List.of(emeraldListing(), phoenixListing())
                    : List.of(phoenixListing(), emeraldListing())));
    when(shipTypeRepository.markUexDeletedExcept(any(), any())).thenReturn(0);

    service.syncVehicles();

    assertEquals(1, rows.size());
    assertEquals(PHOENIX_UEX_ID, phoenix.getUexVehicleId());
    assertEquals(PHOENIX_GUID, phoenix.getExternalUuid());
    assertEquals(EMERALD_UEX_ID, leftBehind.get());
    verify(syncReportService, never())
        .logUexEvent(any(), eq(SyncEventType.SOURCE_IDENTITY_CONFLICT), any(), any(), any(), any());
    verify(syncReportService, never()).recordIncomplete();
    verify(shipTypeRepository).markUexDeletedExcept(any(), any());
  }

  @Test
  void aListingNoMergeLeftBehindStillCannotTakeARowWhoseP4kGuidItsUuidContradicts() {
    ShipType phoenix = mergedPhoenix();
    inMemory(phoenix);
    when(uexClient.getVehicles()).thenReturn(fetched(List.of(phoenixListing(), emeraldListing())));

    service.syncVehicles();

    assertEquals(EMERALD_UEX_ID, phoenix.getUexVehicleId());
    verify(syncReportService)
        .logUexEvent(
            any(),
            eq(SyncEventType.SOURCE_IDENTITY_CONFLICT),
            eq("ship_type"),
            any(),
            eq("Constellation Mk IV Phoenix"),
            any());
    verify(shipTypeRedirects, never()).handOverUexVehicleId(any(), anyInt(), any());
    verify(shipTypeRepository, never()).markUexDeletedExcept(any(), any());
  }

  @Test
  void aStaleUexGameUuidNeverBlocksAP4kConfirmedRowItsFullNameFindsUnheld() {
    ShipType phoenix = mergedPhoenix();
    phoenix.setUexVehicleId(null);
    List<ShipType> rows = inMemory(phoenix);
    when(uexClient.getVehicles()).thenReturn(fetched(List.of(phoenixListing())));
    when(shipTypeRepository.markUexDeletedExcept(any(), any())).thenReturn(0);

    service.syncVehicles();

    assertEquals(1, rows.size());
    assertEquals(PHOENIX_UEX_ID, phoenix.getUexVehicleId());
    assertEquals(PHOENIX_GUID, phoenix.getExternalUuid());
    assertStaleUuidReportedNotRefused();
  }

  @Test
  void aRenumberedListingWithAStaleUuidTakesItsRowBackFromItsVanishedId() {
    ShipType phoenix = mergedPhoenix();
    phoenix.setUexVehicleId(PHOENIX_UEX_ID + 1000);
    List<ShipType> rows = inMemory(phoenix);
    when(uexClient.getVehicles()).thenReturn(fetched(List.of(phoenixListing())));
    when(shipTypeRepository.markUexDeletedExcept(any(), any())).thenReturn(0);

    service.syncVehicles();

    assertEquals(1, rows.size());
    assertEquals(PHOENIX_UEX_ID, phoenix.getUexVehicleId());
    assertEquals(PHOENIX_GUID, phoenix.getExternalUuid());
    assertStaleUuidReportedNotRefused();
  }

  @Test
  void aPartialFeedStillCannotMoveAP4kConfirmedRowOffAnUnlistedIdThroughACuratedAlias() {
    ShipType phoenix = mergedPhoenix();
    phoenix.setUexVehicleId(PHOENIX_UEX_ID + 1000);
    inMemory(phoenix);
    when(shipTypeRepository.findByUexAliasOfVehicleId(PHOENIX_UEX_ID)).thenReturn(List.of(phoenix));
    when(uexClient.getVehicles())
        .thenReturn(UexClient.FetchResult.partial(List.of(phoenixListing())));

    service.syncVehicles();

    assertEquals(PHOENIX_UEX_ID + 1000, phoenix.getUexVehicleId());
    verify(syncReportService)
        .logUexEvent(any(), eq(SyncEventType.SOURCE_IDENTITY_CONFLICT), any(), any(), any(), any());
  }

  @Test
  void theStoreSlugFindsTheOneTypeHoldingItAsAnRsiIdentity_afterTheNameSteps() {
    ShipType pledged = new ShipType();
    pledged.setId(UUID.randomUUID());
    pledged.setName("Drake Ironclad Assault");
    List<ShipType> rows = inMemory(pledged);
    when(rsiIdentities.findShipTypeIdsBySlug(IRONCLAD_SLUG)).thenReturn(List.of(pledged.getId()));
    when(shipTypeRepository.findById(pledged.getId())).thenReturn(Optional.of(pledged));
    when(uexClient.getVehicles()).thenReturn(fetched(List.of(ironcladListing())));
    when(shipTypeRepository.markUexDeletedExcept(any(), any())).thenReturn(0);

    service.syncVehicles();

    assertEquals(1, rows.size());
    assertEquals(IRONCLAD_UEX_ID, pledged.getUexVehicleId());
    assertEquals("Drake Ironclad Assault", pledged.getName(), "the matched row keeps its name");
    InOrder order = inOrder(shipTypeRepository, rsiIdentities);
    order.verify(shipTypeRepository).findByNameIgnoreCase("Ironclad Assault Full");
    order.verify(rsiIdentities).findShipTypeIdsBySlug(IRONCLAD_SLUG);
  }

  @Test
  void aRowTheNameFindsIsTakenBeforeTheStoreSlugIsAsked() {
    ShipType named = new ShipType();
    named.setId(UUID.randomUUID());
    named.setName("Ironclad Assault");
    inMemory(named);
    when(uexClient.getVehicles()).thenReturn(fetched(List.of(ironcladListing())));
    when(shipTypeRepository.markUexDeletedExcept(any(), any())).thenReturn(0);

    service.syncVehicles();

    assertEquals(IRONCLAD_UEX_ID, named.getUexVehicleId());
    verify(rsiIdentities, never()).findShipTypeIdsBySlug(any());
  }

  @Test
  void aStoreSlugTwoTypesHoldFindsNone_andTheVehicleGetsARowOfItsOwn() {
    ShipType first = new ShipType();
    first.setId(UUID.randomUUID());
    first.setName("Drake Ironclad Assault");
    ShipType second = new ShipType();
    second.setId(UUID.randomUUID());
    second.setName("Drake Ironclad Assault Edition");
    List<ShipType> rows = inMemory(first, second);
    when(rsiIdentities.findShipTypeIdsBySlug(IRONCLAD_SLUG))
        .thenReturn(List.of(first.getId(), second.getId()));
    when(uexClient.getVehicles()).thenReturn(fetched(List.of(ironcladListing())));
    when(shipTypeRepository.markUexDeletedExcept(any(), any())).thenReturn(0);

    service.syncVehicles();

    assertEquals(3, rows.size());
    assertNull(first.getUexVehicleId());
    assertNull(second.getUexVehicleId());
    ShipType created = rows.getLast();
    assertEquals(IRONCLAD_UEX_ID, created.getUexVehicleId());
    assertEquals(GameItemSourceSystem.UEX_ONLY, created.getSourceSystems());
    verify(shipTypeRepository, never()).findById(any());
  }

  @Test
  void aStoreSlugAnotherListingOfTheFeedCarriesFindsNone_andTheVehicleGetsARowOfItsOwn() {
    String tacStore = "https://robertsspaceindustries.com/pledge/ships/starlancer/Starlancer-TAC";
    ShipType tac = new ShipType();
    tac.setId(UUID.randomUUID());
    tac.setName("MISC Starlancer TAC");
    tac.setUexVehicleId(241);
    List<ShipType> rows = inMemory(tac);
    lenient()
        .when(rsiIdentities.findShipTypeIdsBySlug("starlancer-tac"))
        .thenReturn(List.of(tac.getId()));
    lenient().when(shipTypeRepository.findById(tac.getId())).thenReturn(Optional.of(tac));
    when(uexClient.getVehicles())
        .thenReturn(
            fetched(
                List.of(
                    storeListing(241, "Starlancer TAC", tacStore),
                    storeListing(243, "Starlancer BLD", tacStore))));
    when(shipTypeRepository.markUexDeletedExcept(any(), any())).thenReturn(0);

    service.syncVehicles();

    assertEquals(2, rows.size());
    assertEquals(241, tac.getUexVehicleId());
    ShipType created = rows.getLast();
    assertEquals("Starlancer BLD", created.getName());
    assertEquals(243, created.getUexVehicleId());
    assertEquals(GameItemSourceSystem.UEX_ONLY, created.getSourceSystems());
  }

  /**
   * Builds UEX's listing of the Ironclad Assault, whose store URL ends in a mixed-case slug.
   *
   * @return the listing
   */
  private UexVehicleDto ironcladListing() {
    return storeListing(
        IRONCLAD_UEX_ID,
        "Ironclad Assault",
        "https://robertsspaceindustries.com/pledge/ships/drake-ironclad/Ironclad-Assault/");
  }

  /** Asserts the Phoenix listing's stale game UUID was reported as a disagreement, not refused. */
  private void assertStaleUuidReportedNotRefused() {
    ArgumentCaptor<String> detail = ArgumentCaptor.forClass(String.class);
    verify(syncReportService)
        .logUexEvent(
            any(),
            eq(SyncEventType.P4K_DISAGREEMENT),
            eq("ship_type"),
            eq(PHOENIX_GUID),
            eq("Constellation Mk IV Phoenix"),
            detail.capture());
    assertTrue(detail.getValue().contains("column=external_uuid;stored=" + PHOENIX_GUID));
    verify(syncReportService, never())
        .logUexEvent(any(), eq(SyncEventType.SOURCE_IDENTITY_CONFLICT), any(), any(), any(), any());
    verify(syncReportService, never()).recordIncomplete();
    verify(shipTypeRepository).markUexDeletedExcept(any(), any());
  }

  @Test
  void aSecondListingOfARowTheOtherListingsUuidConfirmsStaysOff() {
    UUID confirmed = UUID.fromString("93e1a434-f4fa-43ee-a40c-71bcae5073bc");
    ShipType retaliator = new ShipType();
    retaliator.setId(UUID.randomUUID());
    retaliator.setName("Aegis Retaliator");
    retaliator.setP4kUuid(confirmed);
    retaliator.setExternalUuid(confirmed);
    retaliator.setUexVehicleId(167);
    List<ShipType> rows = inMemory(retaliator);
    when(uexClient.getVehicles())
        .thenReturn(
            fetched(
                List.of(
                    vehicleDto(166, "", "Retaliator", "Aegis Retaliator", "1"),
                    vehicleDto(
                        167,
                        confirmed.toString(),
                        "Retaliator Bomber",
                        "Aegis Retaliator Bomber",
                        "1"))));
    when(shipTypeRepository.markUexDeletedExcept(any(), any())).thenReturn(0);

    service.syncVehicles();

    assertEquals(1, rows.size());
    assertEquals(167, retaliator.getUexVehicleId());
    verify(syncReportService, never()).recordIncomplete();
    verify(shipTypeRepository).markUexDeletedExcept(any(), any());
  }

  @Test
  void aGameUuidSeveralUexVehiclesCarryIsNoConflictForTheRowOfEitherId() {
    UUID shared = UUID.fromString("087b2253-2fc7-4fae-9f9d-97f64b7c43db");
    ShipType prowler = new ShipType();
    prowler.setId(UUID.randomUUID());
    prowler.setName("Esperia Prowler");
    prowler.setUexVehicleId(149);
    prowler.setExternalUuid(shared);
    ShipType utility = new ShipType();
    utility.setId(UUID.randomUUID());
    utility.setName("Esperia Prowler Utility");
    utility.setUexVehicleId(262);
    utility.setExternalUuid(UUID.fromString("528fdddc-0000-0000-0000-000000000001"));
    when(uexClient.getVehicles())
        .thenReturn(
            fetched(
                List.of(
                    vehicleDto(149, shared.toString(), "Prowler"),
                    vehicleDto(262, shared.toString(), "Prowler Utility"))));
    when(shipTypeRepository.findByUexVehicleId(149)).thenReturn(Optional.of(prowler));
    when(shipTypeRepository.findByUexVehicleId(262)).thenReturn(Optional.of(utility));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));
    when(shipTypeRepository.markUexDeletedExcept(any(), any())).thenReturn(0);

    service.syncVehicles();

    verify(shipTypeRepository).save(prowler);
    verify(shipTypeRepository).save(utility);
    verify(syncReportService, never())
        .logUexEvent(any(), eq(SyncEventType.SOURCE_IDENTITY_CONFLICT), any(), any(), any(), any());
    verify(shipTypeRepository).markUexDeletedExcept(any(), any());
  }

  @Test
  void aStaleUexGameUuidNeverReplacesTheOneTheP4kGuidConfirmsAndIsReported() {
    UUID confirmed = UUID.fromString("c984fac2-06c0-4776-8f93-07ebd2c26ad3");
    UUID stale = UUID.fromString("7cab9bbc-3d67-4ee7-99ef-fe41991f8a3b");
    ShipType aurora = new ShipType();
    aurora.setId(UUID.randomUUID());
    aurora.setName("RSI Aurora Mk I CL");
    aurora.setUexVehicleId(21);
    aurora.setP4kUuid(confirmed);
    aurora.setExternalUuid(confirmed);
    when(uexClient.getVehicles())
        .thenReturn(fetched(List.of(vehicleDto(21, stale.toString(), "Aurora Mk I CL"))));
    when(shipTypeRepository.findByUexVehicleId(21)).thenReturn(Optional.of(aurora));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));
    when(shipTypeRepository.markUexDeletedExcept(any(), any())).thenReturn(0);

    service.syncVehicles();

    verify(shipTypeRepository).save(aurora);
    assertEquals(confirmed, aurora.getExternalUuid());
    ArgumentCaptor<String> detail = ArgumentCaptor.forClass(String.class);
    verify(syncReportService)
        .logUexEvent(
            any(),
            eq(SyncEventType.P4K_DISAGREEMENT),
            eq("ship_type"),
            eq(confirmed),
            eq("Aurora Mk I CL"),
            detail.capture());
    assertTrue(
        detail
            .getValue()
            .contains("column=external_uuid;stored=" + confirmed + ";source=" + stale));
    verify(syncReportService, never())
        .logUexEvent(any(), eq(SyncEventType.SOURCE_IDENTITY_CONFLICT), any(), any(), any(), any());
    verify(shipTypeRepository).markUexDeletedExcept(any(), any());
  }

  @Test
  void aGameUuidTheP4kDoesNotConfirmStillBlocksTheRowItsUexIdFinds() {
    ShipType row = new ShipType();
    row.setId(UUID.randomUUID());
    row.setName("Aurora Mk I CL");
    row.setUexVehicleId(21);
    row.setExternalUuid(UUID.randomUUID());
    when(uexClient.getVehicles())
        .thenReturn(fetched(List.of(vehicleDto(21, externalUuid.toString(), "Aurora Mk I CL"))));
    when(shipTypeRepository.findByUexVehicleId(21)).thenReturn(Optional.of(row));

    service.syncVehicles();

    verify(shipTypeRepository, never()).save(any());
    verify(syncReportService)
        .logUexEvent(any(), eq(SyncEventType.SOURCE_IDENTITY_CONFLICT), any(), any(), any(), any());
  }

  @Test
  void incompleteVehicleFetchKeepsEveryLocalOrphanUntouched() {
    UexVehicleDto row = vehicleDto(149, "", "Prowler");
    when(uexClient.getVehicles()).thenReturn(UexClient.FetchResult.partial(List.of(row)));
    when(shipTypeRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    service.syncVehicles();

    verify(shipTypeRepository, never()).markUexDeletedExcept(any(), any());
    verify(syncReportService).recordSweep(false);
  }

  @Test
  void aP4kKnownShipKeepsItsLedValuesAndTheDisagreementIsReported() {
    UexVehicleDto dto = vehicleDto(5, "", "Avenger Titan");
    Manufacturer aegis = new Manufacturer();
    aegis.setId(UUID.randomUUID());
    aegis.setName("Aegis Dynamics");
    ShipType p4kKnown = new ShipType();
    p4kKnown.setId(UUID.randomUUID());
    p4kKnown.setName("Aegis Avenger Titan");
    p4kKnown.setUexVehicleId(5);
    p4kKnown.setP4kUuid(UUID.randomUUID());
    p4kKnown.setManufacturer(aegis);
    p4kKnown.setCrewMax(2);
    p4kKnown.setMass(48_986.68);
    p4kKnown.setScu(new BigDecimal("8.000"));
    p4kKnown.setRole("Light Freight");
    when(uexClient.getVehicles()).thenReturn(fetched(List.of(dto)));
    when(shipTypeRepository.findByUexVehicleId(5)).thenReturn(Optional.of(p4kKnown));
    when(manufacturerRepository.findByNameIgnoreCase("Origin Jumpworks"))
        .thenReturn(Optional.of(origin));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));

    service.syncVehicles();

    assertEquals(aegis, p4kKnown.getManufacturer());
    assertEquals(2, p4kKnown.getCrewMax());
    assertEquals(1, p4kKnown.getCrewMin());
    assertEquals(48_986.68, p4kKnown.getMass());
    assertEquals(0, new BigDecimal("8").compareTo(p4kKnown.getScu()));
    assertEquals("Light Freight", p4kKnown.getRole());
    assertEquals("Aegis Avenger Titan", p4kKnown.getName());
    ArgumentCaptor<String> detail = ArgumentCaptor.forClass(String.class);
    verify(syncReportService)
        .logUexEvent(
            any(),
            eq(SyncEventType.P4K_DISAGREEMENT),
            eq("ship_type"),
            eq(p4kKnown.getP4kUuid()),
            eq("Avenger Titan"),
            detail.capture());
    assertTrue(detail.getValue().contains("column=manufacturer_id;stored=Aegis Dynamics"));
    assertTrue(detail.getValue().contains("column=crew_max;stored=2;source=1"));
    assertTrue(detail.getValue().contains("column=scu"));
    assertTrue(detail.getValue().contains("column=mass"));
  }

  @Test
  void aP4kKnownShipWhoseCargoIsOnlyTheInstalledTotal_takesTheUexCargo() {
    UexVehicleDto dto = vehicleDto(5, "", "Avenger Titan");
    ShipType open = new ShipType();
    open.setId(UUID.randomUUID());
    open.setName("Avenger Titan");
    open.setUexVehicleId(5);
    open.setP4kUuid(UUID.randomUUID());
    open.setScu(new BigDecimal("14.000"));
    open.setInstalledScu(new BigDecimal("14.000"));
    open.setFreightComplete(false);
    when(uexClient.getVehicles()).thenReturn(fetched(List.of(dto)));
    when(shipTypeRepository.findByUexVehicleId(5)).thenReturn(Optional.of(open));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));

    service.syncVehicles();

    assertEquals(dto.scu(), open.getScu());
    assertEquals(dto.scu(), open.cargoCapacityScu());
  }

  @Test
  void aShipWithoutAP4kGuidTakesTheUexValues() {
    UexVehicleDto dto = vehicleDto(5, "", "Avenger Titan");
    ShipType uexOnly = new ShipType();
    uexOnly.setId(UUID.randomUUID());
    uexOnly.setName("Avenger Titan");
    uexOnly.setUexVehicleId(5);
    uexOnly.setCrewMax(2);
    when(uexClient.getVehicles()).thenReturn(fetched(List.of(dto)));
    when(shipTypeRepository.findByUexVehicleId(5)).thenReturn(Optional.of(uexOnly));
    when(manufacturerRepository.findByNameIgnoreCase("Origin Jumpworks"))
        .thenReturn(Optional.of(origin));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));

    service.syncVehicles();

    assertEquals(origin, uexOnly.getManufacturer());
    assertEquals(1, uexOnly.getCrewMax());
    verify(syncReportService, never())
        .logUexEvent(any(), eq(SyncEventType.P4K_DISAGREEMENT), any(), any(), any(), any());
  }

  @Test
  void aUexMinimumCrewAboveTheKeptP4kMaximumIsLoweredToIt() {
    UexVehicleDto dto = vehicleDto(5, "", "Avenger Titan", "2,4");
    ShipType p4kKnown = new ShipType();
    p4kKnown.setId(UUID.randomUUID());
    p4kKnown.setName("Aegis Avenger Titan");
    p4kKnown.setUexVehicleId(5);
    p4kKnown.setP4kUuid(UUID.randomUUID());
    p4kKnown.setCrewMax(1);
    when(uexClient.getVehicles()).thenReturn(fetched(List.of(dto)));
    when(shipTypeRepository.findByUexVehicleId(5)).thenReturn(Optional.of(p4kKnown));
    when(manufacturerRepository.findByNameIgnoreCase("Origin Jumpworks"))
        .thenReturn(Optional.of(origin));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));

    service.syncVehicles();

    assertEquals(1, p4kKnown.getCrewMax());
    assertEquals(1, p4kKnown.getCrewMin());
  }

  /**
   * Builds the survivor of the two Phoenix merges: the row of the P4K record whose UEX listing the
   * edition merged into it first handed over.
   *
   * @return the row holding the edition's UEX id
   */
  private static ShipType mergedPhoenix() {
    ShipType phoenix = new ShipType();
    phoenix.setId(UUID.randomUUID());
    phoenix.setName("RSI Constellation Mk IV Phoenix");
    phoenix.setP4kUuid(PHOENIX_GUID);
    phoenix.setExternalUuid(PHOENIX_GUID);
    phoenix.setUexVehicleId(EMERALD_UEX_ID);
    return phoenix;
  }

  private UexVehicleDto phoenixListing() {
    return vehicleDto(
        PHOENIX_UEX_ID,
        "ecadf2b2-a404-4776-9289-04af91538d76",
        "Constellation Mk IV Phoenix",
        "RSI Constellation Mk IV Phoenix",
        "1");
  }

  private UexVehicleDto emeraldListing() {
    return vehicleDto(
        EMERALD_UEX_ID,
        "daf936a1-689f-4edb-980a-96947e2727c4",
        "Constellation Mk IV Phoenix Emerald",
        "RSI Constellation Mk IV Phoenix Emerald",
        "1");
  }

  /**
   * Backs the repository's id and name lookups and its saves with a list of rows; a lookup a test
   * never reaches is no failure.
   *
   * @param stored the rows stored before the sync
   * @return the live list of rows, new ones included
   */
  private List<ShipType> inMemory(ShipType... stored) {
    List<ShipType> rows = new ArrayList<>(List.of(stored));
    lenient()
        .when(shipTypeRepository.findByUexVehicleId(any()))
        .thenAnswer(inv ->
            rows.stream()
                .filter(row -> inv.getArgument(0).equals(row.getUexVehicleId()))
                .findFirst());
    lenient()
        .when(shipTypeRepository.findByNameIgnoreCase(any()))
        .thenAnswer(inv ->
            rows.stream()
                .filter(row -> inv.<String>getArgument(0).equalsIgnoreCase(row.getName()))
                .findFirst());
    lenient()
        .when(shipTypeRepository.save(any()))
        .thenAnswer(inv -> {
          ShipType row = inv.getArgument(0);
          if (row.getId() == null) {
            row.setId(UUID.randomUUID());
            rows.add(row);
          }
          return row;
        });
    return rows;
  }

  private UexVehicleDto vehicleDto(int id, String uuid, String name) {
    return vehicleDto(id, uuid, name, "1");
  }

  private UexVehicleDto vehicleDto(int id, String uuid, String name, String crew) {
    return vehicleDto(id, uuid, name, name + " Full", crew);
  }

  private UexVehicleDto vehicleDto(int id, String uuid, String name, String nameFull, String crew) {
    return storeListing(id, uuid, name, nameFull, crew, null);
  }

  /**
   * Builds a UEX vehicle with a store URL.
   *
   * @param id the UEX vehicle id
   * @param name the short name
   * @param urlStore the pledge store URL
   * @return the vehicle, with its full name and no game UUID
   */
  private UexVehicleDto storeListing(int id, String name, String urlStore) {
    return storeListing(id, "", name, name + " Full", "1", urlStore);
  }

  private UexVehicleDto storeListing(
      int id, String uuid, String name, String nameFull, String crew, String urlStore) {
    return listing(id, uuid, name, nameFull, crew, "1", urlStore);
  }

  /**
   * Builds a UEX vehicle with a container-size list.
   *
   * @param id the UEX vehicle id
   * @param containerSizes the comma-separated sizes
   * @return the vehicle, without a game UUID and a store URL
   */
  private UexVehicleDto cargoListing(int id, String containerSizes) {
    return listing(id, "", "Caterpillar", "Drake Caterpillar", "1", containerSizes, null);
  }

  private UexVehicleDto listing(
      int id,
      String uuid,
      String name,
      String nameFull,
      String crew,
      String containerSizes,
      String urlStore) {
    return new UexVehicleDto(
        id,
        uuid,
        name,
        nameFull,
        name.toLowerCase().replace(' ', '-'),
        "Origin Jumpworks",
        new BigDecimal("50"),
        crew,
        100_000.0,
        10.0,
        5.0,
        15.0,
        "S",
        containerSizes,
        urlStore,
        null,
        null,
        null,
        null,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0);
  }
}
