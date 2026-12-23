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

package de.greluc.krt.profit.basetool.backend.service.scwiki;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ScWikiClient;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ScWikiProperties;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ScWikiVehicleSyncService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ShipTypeRedirectRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncChunkWriter;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncReportService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncRunProgress;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.scwiki.ScWikiVehicleDto;
import de.greluc.krt.profit.basetool.backend.service.RecordingTransactionManager;
import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Unit tests for {@link ScWikiVehicleSyncService} — the R4 Wiki vehicle fill. */
@ExtendWith(MockitoExtension.class)
class ScWikiVehicleSyncServiceTest {

  @Mock private ScWikiClient scWikiClient;
  @Mock private ShipTypeRepository shipTypeRepository;
  @Mock private ShipTypeRedirectRepository shipTypeRedirects;
  @Mock private SyncReportService syncReportService;

  private ScWikiProperties properties;

  /** The configured keys, relative to the record's prefix; {@link #rebuild()} binds them. */
  private final Map<String, Object> config = new HashMap<>();

  private ScWikiVehicleSyncService service;

  @BeforeEach
  void setUp() {
    config.putAll(Map.of("vehicle-sync-enabled", true));
    rebuild();
    lenient().when(syncReportService.beginRun()).thenReturn(UUID.randomUUID());
  }

  /**
   * Binds the properties record from {@link #config} and builds the object under test over it. The
   * record is immutable (BE-MOD-04), so a test that changes a key rebuilds.
   */
  private void rebuild() {
    properties = BoundProperties.bind(ScWikiProperties.class, config);
    service =
        new ScWikiVehicleSyncService(
            scWikiClient,
            properties,
            shipTypeRepository,
            shipTypeRedirects,
            syncReportService,
            new SyncChunkWriter(new RecordingTransactionManager(), new SyncRunProgress()));
  }

  @Test
  void syncVehicles_isNoOp_whenFeatureFlagOff() {
    config.put("vehicle-sync-enabled", false);
    rebuild();

    service.syncVehicles();

    verifyNoInteractions(scWikiClient, shipTypeRepository);
  }

  @Test
  void syncVehicles_requestsTheVehicleSpecificPageSize() {
    config.put("vehicles-page-size", 50);
    rebuild();
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(ScWikiClient.FetchResult.of(List.of()));

    service.syncVehicles();

    verify(scWikiClient)
        .fetchAllPagesResult(any(), any(), eq("vehicles"), isNull(), isNull(), eq(50));
  }

  @Test
  void syncVehicles_fillsWikiColumns_flipsUexOnlyToBoth_andLeavesUexFieldsUntouched() {
    UUID uuid = UUID.randomUUID();
    ShipType uexShip = new ShipType();
    uexShip.setId(UUID.randomUUID());
    uexShip.setName("100i");
    uexShip.setExternalUuid(uuid);
    uexShip.setSourceSystems(GameItemSourceSystem.UEX_ONLY);
    uexShip.setIsBomber(true);
    uexShip.setDescriptionEn("UEX English desc");

    ScWikiVehicleDto dto =
        new ScWikiVehicleDto(
            uuid,
            "orig-100i",
            "100i",
            "Origin 100i game",
            "ORIG_100i",
            2_000_000.0,
            Map.of("en_EN", "Wiki English desc", "de_DE", "Wiki Deutsch"),
            null,
            null,
            null,
            null,
            null);

    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(ScWikiClient.FetchResult.of(List.of(dto)));
    when(shipTypeRepository.findByExternalUuid(uuid)).thenReturn(Optional.of(uexShip));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));
    when(shipTypeRepository.markScwikiDeletedExcept(any(), any())).thenReturn(0);

    service.syncVehicles();

    ArgumentCaptor<ShipType> saved = ArgumentCaptor.forClass(ShipType.class);
    verify(shipTypeRepository).save(saved.capture());
    ShipType result = saved.getValue();
    assertEquals(GameItemSourceSystem.BOTH, result.getSourceSystems());
    assertEquals("orig-100i", result.getScwikiSlug());
    assertEquals("Origin 100i game", result.getGameName());
    assertEquals("ORIG_100i", result.getClassName());
    assertEquals(2.0, result.getVehicleInventoryScu());
    assertEquals("Wiki Deutsch", result.getDescriptionDe());
    assertEquals("UEX English desc", result.getDescriptionEn());
    assertTrue(result.getIsBomber());
  }

  @Test
  void aMarkerOfTheGameFilesIsNoDescription_andKeepsAStoredGermanText() {
    UUID uuid = UUID.randomUUID();
    ShipType ship = new ShipType();
    ship.setId(UUID.randomUUID());
    ship.setName("Bengal");
    ship.setExternalUuid(uuid);
    ship.setSourceSystems(GameItemSourceSystem.BOTH);
    ship.setDescriptionDe("Vom P4K gefüllt");
    ScWikiVehicleDto dto =
        new ScWikiVehicleDto(
            uuid,
            "bengal",
            "Bengal",
            null,
            null,
            null,
            Map.of(
                "en_EN",
                "<-=MISSING=->",
                "de_DE",
                "! GERMAN_(GERMANY) TRANSLATION NOT FOUND FOR LOCID: vehicle_DescBengal !"),
            null,
            null,
            null,
            null,
            null);
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(ScWikiClient.FetchResult.of(List.of(dto)));
    when(shipTypeRepository.findByExternalUuid(uuid)).thenReturn(Optional.of(ship));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));
    when(shipTypeRepository.markScwikiDeletedExcept(any(), any())).thenReturn(0);

    service.syncVehicles();

    assertNull(ship.getDescriptionEn());
    assertEquals("Vom P4K gefüllt", ship.getDescriptionDe());
  }

  @Test
  void aVehicleWhoseShipTypeWasMergedAwaySeedsNoRowAndKeepsTheCensusComplete() {
    UUID edition = UUID.fromString("daf936a1-689f-4edb-980a-96947e2727c4");
    ScWikiVehicleDto dto =
        new ScWikiVehicleDto(
            edition,
            "constellation-phoenix-emerald",
            "Constellation Mk IV Phoenix Emerald",
            "RSI Constellation Mk IV Phoenix Emerald",
            "RSI_Constellation_Phoenix_Emerald",
            0.0,
            Map.of(),
            null,
            null,
            null,
            null,
            null);
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(ScWikiClient.FetchResult.of(List.of(dto)));
    when(shipTypeRedirects.isMergedWikiUuid(edition)).thenReturn(true);
    when(shipTypeRepository.markScwikiDeletedExcept(any(), any())).thenReturn(0);

    service.syncVehicles();

    verify(shipTypeRepository, never()).save(any());
    verify(syncReportService)
        .logScwikiEvent(
            any(),
            eq(SyncEventType.SOURCE_IDENTITY_CONFLICT),
            eq("ship_type"),
            eq(edition),
            eq("Constellation Mk IV Phoenix Emerald"),
            eq("Vehicle belongs to the ship type its row was merged into."));
    verify(syncReportService, never()).recordIncomplete();
    verify(shipTypeRepository).markScwikiDeletedExcept(any(), any());
  }

  @Test
  void syncVehicles_linksTheAliasedUexRow_insteadOfCreatingAWikiOnlyTwin() {
    UUID uuid = UUID.randomUUID();
    ShipType uexShip = new ShipType();
    uexShip.setId(UUID.randomUUID());
    uexShip.setName("San tok.Yai");
    uexShip.setUexVehicleId(173);
    uexShip.setSourceSystems(GameItemSourceSystem.UEX_ONLY);
    ScWikiVehicleDto dto =
        new ScWikiVehicleDto(
            uuid,
            "xnaa-santokyai",
            "San'tok.yai",
            null,
            "XNAA_SanTokYai",
            null,
            null,
            null,
            null,
            null,
            null,
            null);
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(ScWikiClient.FetchResult.of(List.of(dto)));
    when(shipTypeRepository.findByExternalUuid(uuid)).thenReturn(Optional.empty());
    when(shipTypeRepository.findByUexAliasOfClassName("XNAA_SanTokYai"))
        .thenReturn(Optional.of(uexShip));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));
    when(shipTypeRepository.markScwikiDeletedExcept(any(), any())).thenReturn(0);

    service.syncVehicles();

    ArgumentCaptor<ShipType> saved = ArgumentCaptor.forClass(ShipType.class);
    verify(shipTypeRepository).save(saved.capture());
    ShipType result = saved.getValue();
    assertSame(uexShip, result);
    assertEquals(uuid, result.getExternalUuid());
    assertEquals("XNAA_SanTokYai", result.getClassName());
    assertEquals(GameItemSourceSystem.BOTH, result.getSourceSystems());
    assertEquals("San tok.Yai", result.getName());
    verify(shipTypeRepository, never()).findByNameIgnoreCase(any());
  }

  @Test
  void syncVehicles_createsWikiOnly_whenNoLocalMatch() {
    UUID uuid = UUID.randomUUID();
    ScWikiVehicleDto dto =
        new ScWikiVehicleDto(
            uuid,
            "wiki-only-ship",
            "Wiki Only Ship",
            null,
            null,
            null,
            Map.of("en_EN", "x"),
            null,
            null,
            null,
            null,
            null);
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(ScWikiClient.FetchResult.of(List.of(dto)));
    when(shipTypeRepository.findByExternalUuid(uuid)).thenReturn(Optional.empty());
    when(shipTypeRepository.findByNameIgnoreCase("Wiki Only Ship")).thenReturn(Optional.empty());
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));
    when(shipTypeRepository.markScwikiDeletedExcept(any(), any())).thenReturn(0);

    service.syncVehicles();

    ArgumentCaptor<ShipType> saved = ArgumentCaptor.forClass(ShipType.class);
    verify(shipTypeRepository).save(saved.capture());
    assertEquals(GameItemSourceSystem.WIKI_ONLY, saved.getValue().getSourceSystems());
    assertEquals(uuid, saved.getValue().getExternalUuid());
  }

  @Test
  void syncVehicles_nameFallback_backfillsExternalUuid() {
    UUID uuid = UUID.randomUUID();
    ShipType legacy = new ShipType();
    legacy.setId(UUID.randomUUID());
    legacy.setName("Cutlass Black");
    legacy.setSourceSystems(GameItemSourceSystem.UEX_ONLY);
    ScWikiVehicleDto dto =
        new ScWikiVehicleDto(
            uuid,
            "drake-cutlass",
            "Cutlass Black",
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null);
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(ScWikiClient.FetchResult.of(List.of(dto)));
    when(shipTypeRepository.findByExternalUuid(uuid)).thenReturn(Optional.empty());
    when(shipTypeRepository.findByNameIgnoreCase("Cutlass Black")).thenReturn(Optional.of(legacy));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));
    when(shipTypeRepository.markScwikiDeletedExcept(any(), any())).thenReturn(0);

    service.syncVehicles();

    ArgumentCaptor<ShipType> saved = ArgumentCaptor.forClass(ShipType.class);
    verify(shipTypeRepository).save(saved.capture());
    assertEquals(
        uuid, saved.getValue().getExternalUuid(), "name match must backfill external_uuid");
    assertEquals(GameItemSourceSystem.BOTH, saved.getValue().getSourceSystems());
  }

  @Test
  void syncVehicles_emptyResponse_skipsOrphanSweep() {
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(ScWikiClient.FetchResult.of(List.of()));

    int written = service.syncVehicles();

    verify(shipTypeRepository, never()).markScwikiDeletedExcept(any(), any());
    verify(shipTypeRepository, never()).save(any());
    assertEquals(0, written, "an empty Wiki response must report zero written rows");
  }

  @Test
  void repeatedVehiclePayloadsApplyCurrentUnitsAgain() {
    UUID uuid = UUID.randomUUID();
    ShipType existing = new ShipType();
    existing.setExternalUuid(uuid);
    existing.setName("Avenger Stalker");
    var dto =
        ScWikiVehicleDto.builder()
            .uuid(uuid)
            .name("Avenger Stalker")
            .vehicleInventory(710000.0)
            .build();
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(ScWikiClient.FetchResult.of(List.of(dto)));
    when(shipTypeRepository.findByExternalUuid(uuid)).thenReturn(Optional.of(existing));
    when(shipTypeRepository.save(any(ShipType.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    assertEquals(1, service.syncVehicles());
    existing.setVehicleInventoryScu(710000.0);
    assertEquals(1, service.syncVehicles());

    assertEquals(0.71, existing.getVehicleInventoryScu());
    verify(shipTypeRepository, times(2)).save(existing);
  }

  @Test
  void syncVehicles_incompletePageWalk_upsertsTheRows_butSkipsOrphanSweep() {
    UUID uuid = UUID.randomUUID();
    ScWikiVehicleDto dto =
        new ScWikiVehicleDto(
            uuid,
            "drake-caterpillar",
            "Caterpillar",
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null);
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(ScWikiClient.FetchResult.partial(List.of(dto)));
    when(shipTypeRepository.findByExternalUuid(uuid)).thenReturn(Optional.empty());
    when(shipTypeRepository.findByNameIgnoreCase("Caterpillar")).thenReturn(Optional.empty());
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));

    int written = service.syncVehicles();

    verify(shipTypeRepository).save(any(ShipType.class));
    verify(shipTypeRepository, never()).markScwikiDeletedExcept(any(), any());
    assertEquals(1, written, "the rows that arrived are still written");
  }

  @Test
  void syncVehicles_refreshesPreviouslyMisinterpretedInventoryFromCurrentPayload() {
    UUID uuid = UUID.fromString("3e4de942-5611-4f88-a151-89fb6bf6cd26");
    ShipType existing = new ShipType();
    existing.setId(UUID.randomUUID());
    existing.setName("Avenger Stalker");
    existing.setExternalUuid(uuid);
    existing.setVehicleInventoryScu(710000.0);
    var dto =
        ScWikiVehicleDto.builder()
            .uuid(uuid)
            .name("Avenger Stalker")
            .vehicleInventory(710000.0)
            .oreCapacity(12.5)
            .maxMedicalTier("T2")
            .health(11900.5)
            .shieldHp(4488.25)
            .build();
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(ScWikiClient.FetchResult.of(List.of(dto)));
    when(shipTypeRepository.findByExternalUuid(uuid)).thenReturn(Optional.of(existing));
    when(shipTypeRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    assertEquals(1, service.syncVehicles());

    assertEquals(0.71, existing.getVehicleInventoryScu(), 0.000000001);
    assertEquals(12.5, existing.getOreCapacity());
    assertEquals(2, existing.getMaxMedicalTier());
    assertEquals(11900.5, existing.getHealth());
    assertEquals(4488.25, existing.getShieldHp());
  }

  @Test
  void syncVehicles_rejectsNameMatchWithDifferentUuidAndDoesNotSweep() {
    UUID incomingUuid = UUID.randomUUID();
    UUID storedUuid = UUID.randomUUID();
    ShipType existing = new ShipType();
    existing.setExternalUuid(storedUuid);
    existing.setName("Distinct variant");
    var dto = ScWikiVehicleDto.builder().uuid(incomingUuid).name("Distinct variant").build();
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(ScWikiClient.FetchResult.of(List.of(dto)));
    when(shipTypeRepository.findByNameIgnoreCase("Distinct variant"))
        .thenReturn(Optional.of(existing));

    assertEquals(0, service.syncVehicles());

    assertEquals(storedUuid, existing.getExternalUuid());
    verify(shipTypeRepository, never()).save(any());
    verify(shipTypeRepository, never()).markScwikiDeletedExcept(any(), any());
  }

  @Test
  void aVariantWhoseSharedNameASiblingHoldsIsCoveredAndTheSweepRuns() {
    UUID baseUuid = UUID.randomUUID();
    UUID variantUuid = UUID.randomUUID();
    ShipType base = new ShipType();
    base.setName("Hammerhead");
    base.setExternalUuid(baseUuid);
    var baseDto =
        ScWikiVehicleDto.builder()
            .uuid(baseUuid)
            .name("Hammerhead")
            .className("AEGS_Hammerhead")
            .build();
    var variantDto =
        ScWikiVehicleDto.builder()
            .uuid(variantUuid)
            .name("Hammerhead")
            .className("AEGS_Hammerhead_GS")
            .build();
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(ScWikiClient.FetchResult.of(List.of(baseDto, variantDto)));
    when(shipTypeRepository.findByExternalUuid(baseUuid)).thenReturn(Optional.of(base));
    when(shipTypeRepository.findByExternalUuid(variantUuid)).thenReturn(Optional.empty());
    when(shipTypeRepository.findByNameIgnoreCase("Hammerhead")).thenReturn(Optional.of(base));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));

    assertEquals(1, service.syncVehicles());

    verify(shipTypeRepository, times(1)).save(base);
    assertEquals(baseUuid, base.getExternalUuid());
    verify(syncReportService)
        .logScwikiEvent(
            any(),
            eq(SyncEventType.SOURCE_IDENTITY_CONFLICT),
            eq("ship_type"),
            eq(variantUuid),
            eq("Hammerhead"),
            eq("Name is held by a sibling Wiki vehicle of this census."));
    verify(syncReportService, never()).recordIncomplete();
    verify(shipTypeRepository).markScwikiDeletedExcept(eq(Set.of(baseUuid, variantUuid)), any());
  }

  @Test
  void aSharedNameHeldByARowOutsideTheCensusStaysAConflictAndBlocksTheSweep() {
    UUID foreignUuid = UUID.randomUUID();
    UUID firstUuid = UUID.randomUUID();
    UUID secondUuid = UUID.randomUUID();
    ShipType holder = new ShipType();
    holder.setName("Polaris");
    holder.setExternalUuid(foreignUuid);
    var firstDto = ScWikiVehicleDto.builder().uuid(firstUuid).name("Polaris").build();
    var secondDto = ScWikiVehicleDto.builder().uuid(secondUuid).name("Polaris").build();
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(ScWikiClient.FetchResult.of(List.of(firstDto, secondDto)));
    when(shipTypeRepository.findByNameIgnoreCase("Polaris")).thenReturn(Optional.of(holder));

    assertEquals(0, service.syncVehicles());

    verify(shipTypeRepository, never()).save(any());
    verify(syncReportService, times(2))
        .logScwikiEvent(
            any(),
            eq(SyncEventType.SOURCE_IDENTITY_CONFLICT),
            eq("ship_type"),
            any(),
            eq("Polaris"),
            eq("Name is shared by several Wiki vehicles."));
    verify(syncReportService, times(2)).recordIncomplete();
    verify(shipTypeRepository, never()).markScwikiDeletedExcept(any(), any());
  }

  @Test
  void theBaseOfASharedNameLinksTheStoredRowAndItsVariantsCountAsCovered() {
    UUID medical = UUID.randomUUID();
    UUID cargo = UUID.randomUUID();
    UUID base = UUID.randomUUID();
    ShipType galaxy = new ShipType();
    galaxy.setName("Galaxy");
    galaxy.setSourceSystems(GameItemSourceSystem.UEX_ONLY);
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(
            ScWikiClient.FetchResult.of(
                List.of(
                    galaxyDto(medical, "RSI_Galaxy_TEMP_Medical"),
                    galaxyDto(cargo, "RSI_Galaxy_TEMP_Cargo"),
                    galaxyDto(base, "RSI_Galaxy"))));
    when(shipTypeRepository.findByNameIgnoreCase("Galaxy")).thenReturn(Optional.of(galaxy));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));

    assertEquals(1, service.syncVehicles());

    verify(shipTypeRepository, times(1)).save(galaxy);
    assertEquals(base, galaxy.getExternalUuid());
    assertEquals(GameItemSourceSystem.BOTH, galaxy.getSourceSystems());
    verify(syncReportService, times(2))
        .logScwikiEvent(
            any(),
            eq(SyncEventType.SOURCE_IDENTITY_CONFLICT),
            eq("ship_type"),
            any(),
            eq("Galaxy"),
            eq("Name is held by a sibling Wiki vehicle of this census."));
    verify(syncReportService, never()).recordIncomplete();
    verify(shipTypeRepository).markScwikiDeletedExcept(eq(Set.of(medical, cargo, base)), any());
  }

  @Test
  void aSharedNameWithoutABaseAmongItsCarriersStaysAConflict() {
    ShipType galaxy = new ShipType();
    galaxy.setName("Galaxy");
    galaxy.setSourceSystems(GameItemSourceSystem.UEX_ONLY);
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(
            ScWikiClient.FetchResult.of(
                List.of(
                    galaxyDto(UUID.randomUUID(), "RSI_Galaxy_TEMP_Medical"),
                    galaxyDto(UUID.randomUUID(), "RSI_Galaxy_TEMP_Cargo"))));
    when(shipTypeRepository.findByNameIgnoreCase("Galaxy")).thenReturn(Optional.of(galaxy));

    assertEquals(0, service.syncVehicles());

    verify(shipTypeRepository, never()).save(any());
    verify(syncReportService, times(2))
        .logScwikiEvent(
            any(),
            eq(SyncEventType.SOURCE_IDENTITY_CONFLICT),
            eq("ship_type"),
            any(),
            eq("Galaxy"),
            eq("Name is shared by several Wiki vehicles."));
    verify(shipTypeRepository, never()).markScwikiDeletedExcept(any(), any());
  }

  /**
   * Builds a Wiki vehicle named {@code Galaxy}, as the Wiki lists the base and its module variants.
   *
   * @param uuid the vehicle's UUID
   * @param className its class name
   * @return the vehicle
   */
  private static ScWikiVehicleDto galaxyDto(UUID uuid, String className) {
    return ScWikiVehicleDto.builder()
        .uuid(uuid)
        .name("Galaxy")
        .gameName("RSI Galaxy")
        .className(className)
        .build();
  }

  @Test
  void ofTwoUnstoredVariantsSharingANameOnlyTheFirstIsCreated() {
    UUID first = UUID.randomUUID();
    UUID second = UUID.randomUUID();
    var firstDto = ScWikiVehicleDto.builder().uuid(first).name("Skylark").build();
    var secondDto = ScWikiVehicleDto.builder().uuid(second).name("Skylark").build();
    ShipType[] stored = new ShipType[1];
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(ScWikiClient.FetchResult.of(List.of(firstDto, secondDto)));
    when(shipTypeRepository.findByNameIgnoreCase("Skylark"))
        .thenAnswer(inv -> Optional.ofNullable(stored[0]));
    when(shipTypeRepository.save(any(ShipType.class)))
        .thenAnswer(inv -> {
          stored[0] = inv.getArgument(0);
          return stored[0];
        });

    assertEquals(1, service.syncVehicles());

    verify(shipTypeRepository, times(1)).save(any(ShipType.class));
    assertEquals(first, stored[0].getExternalUuid());
    assertEquals(GameItemSourceSystem.WIKI_ONLY, stored[0].getSourceSystems());
    verify(syncReportService)
        .logScwikiEvent(
            any(),
            eq(SyncEventType.SOURCE_IDENTITY_CONFLICT),
            eq("ship_type"),
            eq(second),
            eq("Skylark"),
            eq("Name is held by a sibling Wiki vehicle of this census."));
    verify(shipTypeRepository).markScwikiDeletedExcept(eq(Set.of(first, second)), any());
  }

  @ParameterizedTest(name = "display listed first: {0}")
  @ValueSource(booleans = {true, false})
  void theBaseOfASharedNameTakesTheRowOverFromTheVariantHoldingIt(boolean displayFirst) {
    UUID display = UUID.randomUUID();
    UUID base = UUID.randomUUID();
    ShipType skylark = new ShipType();
    skylark.setName("Skylark");
    skylark.setClassName("RSI_Skylark_Display");
    skylark.setExternalUuid(display);
    skylark.setSourceSystems(GameItemSourceSystem.WIKI_ONLY);
    var displayDto = skylarkDto(display, "RSI_Skylark_Display");
    var baseDto = skylarkDto(base, "RSI_Skylark");
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(
            ScWikiClient.FetchResult.of(
                displayFirst ? List.of(displayDto, baseDto) : List.of(baseDto, displayDto)));
    when(shipTypeRepository.findByExternalUuid(any()))
        .thenAnswer(inv -> {
          UUID requested = inv.getArgument(0);
          return Optional.of(skylark).filter(row -> requested.equals(row.getExternalUuid()));
        });
    when(shipTypeRepository.findByNameIgnoreCase("Skylark")).thenReturn(Optional.of(skylark));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));

    service.syncVehicles();
    service.syncVehicles();

    assertEquals(base, skylark.getExternalUuid());
    assertEquals("RSI_Skylark", skylark.getClassName());
    assertEquals("rsi-skylark", skylark.getScwikiSlug());
    verify(syncReportService, times(1))
        .logScwikiEvent(
            any(),
            eq(SyncEventType.VEHICLE_RELINKED),
            eq("ship_type"),
            eq(base),
            eq("Skylark"),
            eq("previousUuid=" + display));
    verify(syncReportService, never()).recordIncomplete();
    verify(shipTypeRepository, times(2)).markScwikiDeletedExcept(eq(Set.of(display, base)), any());
  }

  @ParameterizedTest(name = "display listed first: {0}")
  @ValueSource(booleans = {true, false})
  void aVariantNeverSeedsTheRowOfANameItsBaseCarries(boolean displayFirst) {
    UUID display = UUID.randomUUID();
    UUID base = UUID.randomUUID();
    var displayDto = skylarkDto(display, "RSI_Skylark_Display");
    var baseDto = skylarkDto(base, "RSI_Skylark");
    ShipType[] stored = new ShipType[1];
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(
            ScWikiClient.FetchResult.of(
                displayFirst ? List.of(displayDto, baseDto) : List.of(baseDto, displayDto)));
    when(shipTypeRepository.findByNameIgnoreCase(anyString()))
        .thenAnswer(inv -> {
          String name = inv.getArgument(0);
          return Optional.ofNullable(stored[0]).filter(row -> row.getName().equalsIgnoreCase(name));
        });
    when(shipTypeRepository.save(any(ShipType.class)))
        .thenAnswer(inv -> {
          stored[0] = inv.getArgument(0);
          return stored[0];
        });

    assertEquals(1, service.syncVehicles());

    verify(shipTypeRepository, times(1)).save(any(ShipType.class));
    assertEquals(base, stored[0].getExternalUuid());
    assertEquals("RSI_Skylark", stored[0].getClassName());
    assertEquals(GameItemSourceSystem.WIKI_ONLY, stored[0].getSourceSystems());
    verify(syncReportService)
        .logScwikiEvent(
            any(),
            eq(SyncEventType.SOURCE_IDENTITY_CONFLICT),
            eq("ship_type"),
            eq(display),
            eq("Skylark"),
            eq(
                displayFirst
                    ? "Name goes to the base Wiki vehicle of this census."
                    : "Name is held by a sibling Wiki vehicle of this census."));
    verify(syncReportService, never())
        .logScwikiEvent(any(), eq(SyncEventType.VEHICLE_RELINKED), any(), any(), any(), any());
    verify(syncReportService, never()).recordIncomplete();
    verify(shipTypeRepository).markScwikiDeletedExcept(eq(Set.of(display, base)), any());
  }

  @Test
  void aRowTheP4kTiesToAVariantStaysWithItAndTheBaseCountsAsCovered() {
    UUID display = UUID.randomUUID();
    UUID base = UUID.randomUUID();
    ShipType skylark = new ShipType();
    skylark.setName("Skylark");
    skylark.setClassName("RSI_Skylark_Display");
    skylark.setExternalUuid(display);
    skylark.setP4kUuid(display);
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(
            ScWikiClient.FetchResult.of(
                List.of(
                    skylarkDto(base, "RSI_Skylark"), skylarkDto(display, "RSI_Skylark_Display"))));
    when(shipTypeRepository.findByExternalUuid(base)).thenReturn(Optional.empty());
    when(shipTypeRepository.findByExternalUuid(display)).thenReturn(Optional.of(skylark));
    when(shipTypeRepository.findByNameIgnoreCase("Skylark")).thenReturn(Optional.of(skylark));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));

    assertEquals(1, service.syncVehicles());

    assertEquals(display, skylark.getExternalUuid());
    assertEquals("RSI_Skylark_Display", skylark.getClassName());
    verify(syncReportService)
        .logScwikiEvent(
            any(),
            eq(SyncEventType.SOURCE_IDENTITY_CONFLICT),
            eq("ship_type"),
            eq(base),
            eq("Skylark"),
            eq("Name is held by a sibling Wiki vehicle of this census."));
    verify(syncReportService, never())
        .logScwikiEvent(any(), eq(SyncEventType.VEHICLE_RELINKED), any(), any(), any(), any());
    verify(syncReportService, never()).recordIncomplete();
  }

  /**
   * Builds a Wiki vehicle named {@code Skylark}, as the Wiki lists the ship and its showroom
   * display.
   *
   * @param uuid the vehicle's UUID
   * @param className its class name
   * @return the vehicle
   */
  private static ScWikiVehicleDto skylarkDto(UUID uuid, String className) {
    return ScWikiVehicleDto.builder()
        .uuid(uuid)
        .slug(className.toLowerCase(Locale.ROOT).replace('_', '-'))
        .name("Skylark")
        .gameName("RSI Skylark")
        .className(className)
        .build();
  }

  @Test
  void aVariantOfAShipTypeTheP4kRenamedIsCoveredThroughTheInGameNameInsteadOfSeedingATwin() {
    UUID baseUuid = UUID.randomUUID();
    UUID variantUuid = UUID.randomUUID();
    ShipType base = new ShipType();
    base.setName("Anvil Carrack");
    base.setClassName("ANVL_Carrack");
    base.setExternalUuid(baseUuid);
    var baseDto =
        ScWikiVehicleDto.builder()
            .uuid(baseUuid)
            .name("Carrack")
            .gameName("Anvil Carrack")
            .className("ANVL_Carrack")
            .build();
    var variantDto =
        ScWikiVehicleDto.builder()
            .uuid(variantUuid)
            .name("Carrack")
            .gameName("Anvil Carrack")
            .className("ANVL_Carrack_BIS2950")
            .build();
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(ScWikiClient.FetchResult.of(List.of(baseDto, variantDto)));
    when(shipTypeRepository.findByExternalUuid(baseUuid)).thenReturn(Optional.of(base));
    when(shipTypeRepository.findByExternalUuid(variantUuid)).thenReturn(Optional.empty());
    when(shipTypeRepository.findByNameIgnoreCase("Carrack")).thenReturn(Optional.empty());
    when(shipTypeRepository.findByNameIgnoreCase("Anvil Carrack")).thenReturn(Optional.of(base));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));

    assertEquals(1, service.syncVehicles());

    verify(shipTypeRepository, times(1)).save(any(ShipType.class));
    verify(shipTypeRepository).save(base);
    assertEquals("Anvil Carrack", base.getName());
    verify(syncReportService)
        .logScwikiEvent(
            any(),
            eq(SyncEventType.SOURCE_IDENTITY_CONFLICT),
            eq("ship_type"),
            eq(variantUuid),
            eq("Carrack"),
            eq("Name is held by a sibling Wiki vehicle of this census."));
    verify(syncReportService, never()).recordIncomplete();
    verify(shipTypeRepository).markScwikiDeletedExcept(eq(Set.of(baseUuid, variantUuid)), any());
  }

  @Test
  void aVehicleWhoseNameNoRowCarriesLinksTheShipTypeHoldingItsInGameName() {
    UUID uuid = UUID.randomUUID();
    ShipType p4kSeeded = new ShipType();
    p4kSeeded.setName("Drake Clipper");
    p4kSeeded.setSourceSystems(GameItemSourceSystem.P4K);
    var dto =
        ScWikiVehicleDto.builder()
            .uuid(uuid)
            .name("Clipper")
            .gameName("Drake Clipper")
            .className("DRAK_Clipper")
            .build();
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(ScWikiClient.FetchResult.of(List.of(dto)));
    when(shipTypeRepository.findByNameIgnoreCase("Clipper")).thenReturn(Optional.empty());
    when(shipTypeRepository.findByNameIgnoreCase("Drake Clipper"))
        .thenReturn(Optional.of(p4kSeeded));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));

    assertEquals(1, service.syncVehicles());

    verify(shipTypeRepository).save(p4kSeeded);
    assertEquals(uuid, p4kSeeded.getExternalUuid());
    assertEquals("Drake Clipper", p4kSeeded.getName());
    assertEquals("DRAK_Clipper", p4kSeeded.getClassName());
  }

  @Test
  void syncVehicles_rejectsAliasedRowWithDifferentUuid() {
    ShipType existing = new ShipType();
    UUID original = UUID.randomUUID();
    existing.setExternalUuid(original);
    var dto =
        ScWikiVehicleDto.builder()
            .uuid(UUID.randomUUID())
            .name("Utility")
            .className("ESPR_Prowler_Utility")
            .build();
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(ScWikiClient.FetchResult.of(List.of(dto)));
    when(shipTypeRepository.findByUexAliasOfClassName(dto.className()))
        .thenReturn(Optional.of(existing));

    assertEquals(0, service.syncVehicles());

    assertEquals(original, existing.getExternalUuid());
    verify(shipTypeRepository, never()).save(any());
    verify(shipTypeRepository, never()).findByNameIgnoreCase(any());
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void anEditionWhoseAliasedClassLeadsToTheRowOfItsBaseIsCoveredAndTheSweepRuns(
      boolean editionFirst) {
    UUID base = UUID.randomUUID();
    UUID edition = UUID.randomUUID();
    ShipType stingray = new ShipType();
    stingray.setName("Kruger S-65 Stingray");
    stingray.setClassName("KRIG_S65_Stingray");
    stingray.setExternalUuid(base);
    stingray.setP4kUuid(base);
    stingray.setUexVehicleId(274);
    var baseDto = stingrayDto(base, "KRIG_S65_Stingray");
    var editionDto = stingrayDto(edition, "KRIG_S65_Stingray_BALLISTIC");
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(
            ScWikiClient.FetchResult.of(
                editionFirst ? List.of(editionDto, baseDto) : List.of(baseDto, editionDto)));
    when(shipTypeRepository.findByExternalUuid(base)).thenReturn(Optional.of(stingray));
    when(shipTypeRepository.findByExternalUuid(edition)).thenReturn(Optional.empty());
    when(shipTypeRepository.findByUexAliasOfClassName("KRIG_S65_Stingray_BALLISTIC"))
        .thenReturn(Optional.of(stingray));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));

    assertEquals(1, service.syncVehicles());

    verify(shipTypeRepository, times(1)).save(stingray);
    assertEquals(base, stingray.getExternalUuid());
    assertEquals("KRIG_S65_Stingray", stingray.getClassName());
    verify(syncReportService)
        .logScwikiEvent(
            any(),
            eq(SyncEventType.SOURCE_IDENTITY_CONFLICT),
            eq("ship_type"),
            eq(edition),
            eq("S-65 Stingray"),
            eq(
                "Aliased class name leads to the ship type of its base Wiki vehicle in this"
                    + " census."));
    verify(syncReportService, never()).recordIncomplete();
    verify(shipTypeRepository).markScwikiDeletedExcept(eq(Set.of(base, edition)), any());
  }

  @Test
  void anAliasedRowTheCensusLinksToAVehicleOfAnUnrelatedClassStaysAConflict() {
    UUID holder = UUID.randomUUID();
    UUID incoming = UUID.randomUUID();
    ShipType stingray = new ShipType();
    stingray.setName("Kruger S-65 Stingray");
    stingray.setClassName("KRIG_S65_Stingray");
    stingray.setExternalUuid(holder);
    var holderDto = stingrayDto(holder, "KRIG_S65_Stingray");
    var incomingDto = stingrayDto(incoming, "KRIG_S65_StingrayMk2");
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(ScWikiClient.FetchResult.of(List.of(holderDto, incomingDto)));
    when(shipTypeRepository.findByExternalUuid(holder)).thenReturn(Optional.of(stingray));
    when(shipTypeRepository.findByExternalUuid(incoming)).thenReturn(Optional.empty());
    when(shipTypeRepository.findByUexAliasOfClassName("KRIG_S65_StingrayMk2"))
        .thenReturn(Optional.of(stingray));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));

    assertEquals(1, service.syncVehicles());

    assertEquals(holder, stingray.getExternalUuid());
    verify(syncReportService)
        .logScwikiEvent(
            any(),
            eq(SyncEventType.SOURCE_IDENTITY_CONFLICT),
            eq("ship_type"),
            eq(incoming),
            eq("S-65 Stingray"),
            eq("Existing vehicle has another game UUID."));
    verify(syncReportService).recordIncomplete();
    verify(shipTypeRepository, never()).markScwikiDeletedExcept(any(), any());
  }

  /**
   * Builds a Wiki vehicle named {@code S-65 Stingray}, as the Wiki lists the ship and its editions.
   *
   * @param uuid the vehicle's UUID
   * @param className its class name
   * @return the vehicle
   */
  private static ScWikiVehicleDto stingrayDto(UUID uuid, String className) {
    return ScWikiVehicleDto.builder()
        .uuid(uuid)
        .slug(className.toLowerCase(Locale.ROOT).replace('_', '-'))
        .name("S-65 Stingray")
        .gameName("Kruger S-65 Stingray")
        .className(className)
        .build();
  }

  @Test
  void allAssetCensusRestoresExcludedExistingVehiclesWithoutImportingTheirMetadata() {
    UUID relevant = UUID.randomUUID();
    UUID excluded = UUID.randomUUID();
    UUID absent = UUID.randomUUID();
    singleVehicleCensus(relevant);
    when(shipTypeRepository.findWikiLinkedVehicleUuids())
        .thenReturn(List.of(relevant, excluded, absent));
    when(scWikiClient.fetchExistenceCensus("/api/vehicles", "vehicle existence", 50))
        .thenReturn(new ScWikiClient.ExistenceCensus(Set.of(relevant, excluded), true));
    when(shipTypeRepository.restoreWikiPresentVehicles(eq(List.of(excluded)), any())).thenReturn(1);

    assertEquals(2, service.syncVehicles());

    verify(shipTypeRepository).restoreWikiPresentVehicles(eq(List.of(excluded)), any());
    verify(shipTypeRepository)
        .markScwikiDeletedExcept(
            argThat(ids ->
                ids.size() == 2
                    && ids.contains(relevant)
                    && ids.contains(excluded)
                    && !ids.contains(absent)),
            any());
    verify(shipTypeRepository, times(1)).save(any());
    verify(shipTypeRepository, never()).findByExternalUuid(excluded);
    verify(shipTypeRepository, never()).findByExternalUuid(absent);
  }

  @Test
  void incompleteAllAssetCensusCannotRestoreOrTombstoneExcludedVehicles() {
    UUID relevant = UUID.randomUUID();
    UUID excluded = UUID.randomUUID();
    singleVehicleCensus(relevant);
    when(shipTypeRepository.findWikiLinkedVehicleUuids()).thenReturn(List.of(relevant, excluded));
    when(scWikiClient.fetchExistenceCensus("/api/vehicles", "vehicle existence", 50))
        .thenReturn(new ScWikiClient.ExistenceCensus(Set.of(relevant), false));

    assertEquals(1, service.syncVehicles());

    verify(shipTypeRepository, never()).restoreWikiPresentVehicles(any(), any());
    verify(shipTypeRepository, never()).markScwikiDeletedExcept(any(), any());
    verify(syncReportService).recordIncomplete();
    verify(syncReportService).recordSweep(false);
  }

  @Test
  void allAssetCensusMustContainEveryRelevantVehicleBeforeItCanProveAnAbsence() {
    UUID relevant = UUID.randomUUID();
    UUID excluded = UUID.randomUUID();
    singleVehicleCensus(relevant);
    when(shipTypeRepository.findWikiLinkedVehicleUuids()).thenReturn(List.of(relevant, excluded));
    when(scWikiClient.fetchExistenceCensus("/api/vehicles", "vehicle existence", 50))
        .thenReturn(new ScWikiClient.ExistenceCensus(Set.of(excluded), true));

    assertEquals(1, service.syncVehicles());

    verify(shipTypeRepository, never()).restoreWikiPresentVehicles(any(), any());
    verify(shipTypeRepository, never()).markScwikiDeletedExcept(any(), any());
    verify(syncReportService).recordIncomplete();
  }

  @Test
  void relevantCensusNeedsNoBroaderFetchWhenItContainsEveryPreviouslyLinkedVehicle() {
    UUID relevant = UUID.randomUUID();
    singleVehicleCensus(relevant);
    when(shipTypeRepository.findWikiLinkedVehicleUuids()).thenReturn(List.of(relevant));

    assertEquals(1, service.syncVehicles());

    verify(scWikiClient, never()).fetchExistenceCensus(any(), any(), anyInt());
    verify(shipTypeRepository).markScwikiDeletedExcept(eq(Set.of(relevant)), any());
  }

  @Test
  void failedVehicleFetchStillClosesItsVersionScope() {
    ScWikiClient.SyncRun scope = mock(ScWikiClient.SyncRun.class);
    when(scWikiClient.openSyncRun()).thenReturn(scope);
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenThrow(new IllegalStateException("source unavailable"));

    assertThrows(IllegalStateException.class, service::syncVehicles);

    verify(scope).close();
    verifyNoInteractions(shipTypeRepository);
  }

  @Test
  void aP4kKnownShipKeepsItsHullHealthAndClassName_andTheDisagreementIsReported() {
    UUID uuid = UUID.randomUUID();
    ShipType p4kKnown = new ShipType();
    p4kKnown.setId(UUID.randomUUID());
    p4kKnown.setName("Aegis Avenger Titan");
    p4kKnown.setExternalUuid(uuid);
    p4kKnown.setP4kUuid(UUID.randomUUID());
    p4kKnown.setClassName("AEGS_Avenger_Titan");
    p4kKnown.setHealth(11_900.0);
    ScWikiVehicleDto dto =
        ScWikiVehicleDto.builder()
            .uuid(uuid)
            .name("Avenger Titan")
            .className("AEGS_Avenger_Titan_Wiki")
            .health(12_500.5)
            .shieldHp(3_000.0)
            .build();
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(ScWikiClient.FetchResult.of(List.of(dto)));
    when(shipTypeRepository.findByExternalUuid(uuid)).thenReturn(Optional.of(p4kKnown));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));

    service.syncVehicles();

    assertEquals(11_900.0, p4kKnown.getHealth());
    assertEquals("AEGS_Avenger_Titan", p4kKnown.getClassName());
    assertEquals(3_000.0, p4kKnown.getShieldHp());
    ArgumentCaptor<String> detail = ArgumentCaptor.forClass(String.class);
    verify(syncReportService)
        .logScwikiEvent(
            any(),
            eq(SyncEventType.P4K_DISAGREEMENT),
            eq("ship_type"),
            eq(uuid),
            eq("Avenger Titan"),
            detail.capture());
    assertTrue(detail.getValue().contains("column=health;stored=11900.0;source=12500.5"));
    assertTrue(detail.getValue().contains("column=class_name;stored=AEGS_Avenger_Titan;"));
  }

  @Test
  void aP4kKnownShipWithoutHullHealthTakesTheWikiValue() {
    UUID uuid = UUID.randomUUID();
    ShipType p4kKnown = new ShipType();
    p4kKnown.setId(UUID.randomUUID());
    p4kKnown.setName("Aegis Javelin");
    p4kKnown.setExternalUuid(uuid);
    p4kKnown.setP4kUuid(UUID.randomUUID());
    ScWikiVehicleDto dto =
        ScWikiVehicleDto.builder().uuid(uuid).name("Javelin").health(7_852_400.0).build();
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(ScWikiClient.FetchResult.of(List.of(dto)));
    when(shipTypeRepository.findByExternalUuid(uuid)).thenReturn(Optional.of(p4kKnown));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));

    service.syncVehicles();

    assertEquals(7_852_400.0, p4kKnown.getHealth());
    verify(syncReportService, never())
        .logScwikiEvent(any(), eq(SyncEventType.P4K_DISAGREEMENT), any(), any(), any(), any());
  }

  @Test
  void aShipTypeWhoseGameUuidLeftTheCensusFollowsTheVehicleCarryingItsP4kGuid() {
    UUID departed = UUID.randomUUID();
    UUID current = UUID.randomUUID();
    UUID variant = UUID.randomUUID();
    ShipType galaxy = new ShipType();
    galaxy.setName("Galaxy");
    galaxy.setClassName("RSI_Galaxy");
    galaxy.setExternalUuid(departed);
    galaxy.setP4kUuid(current);
    var variantDto =
        ScWikiVehicleDto.builder()
            .uuid(variant)
            .name("Galaxy")
            .className("RSI_Galaxy_Refinery")
            .build();
    var currentDto =
        ScWikiVehicleDto.builder().uuid(current).name("Galaxy").className("RSI_Galaxy").build();
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(ScWikiClient.FetchResult.of(List.of(variantDto, currentDto)));
    when(shipTypeRepository.findByNameIgnoreCase("Galaxy")).thenReturn(Optional.of(galaxy));
    when(shipTypeRepository.findByP4kUuid(variant)).thenReturn(Optional.empty());
    when(shipTypeRepository.findByP4kUuid(current)).thenReturn(Optional.of(galaxy));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));

    assertEquals(1, service.syncVehicles());

    assertEquals(current, galaxy.getExternalUuid());
    verify(shipTypeRepository, times(1)).save(galaxy);
    verify(syncReportService)
        .logScwikiEvent(
            any(),
            eq(SyncEventType.VEHICLE_RELINKED),
            eq("ship_type"),
            eq(current),
            eq("Galaxy"),
            eq("previousUuid=" + departed));
    verify(syncReportService)
        .logScwikiEvent(
            any(),
            eq(SyncEventType.SOURCE_IDENTITY_CONFLICT),
            eq("ship_type"),
            eq(variant),
            eq("Galaxy"),
            eq("Name is held by a sibling Wiki vehicle of this census."));
    verify(syncReportService, never()).recordIncomplete();
    verify(shipTypeRepository).markScwikiDeletedExcept(eq(Set.of(variant, current)), any());
  }

  @Test
  void aP4kGuidMatchDoesNotMoveAGameUuidTheCensusStillCarries() {
    UUID linked = UUID.randomUUID();
    UUID p4kGuid = UUID.randomUUID();
    ShipType ship = new ShipType();
    ship.setName("Carrack");
    ship.setExternalUuid(linked);
    ship.setP4kUuid(p4kGuid);
    var linkedDto = ScWikiVehicleDto.builder().uuid(linked).name("Carrack").build();
    var p4kDto = ScWikiVehicleDto.builder().uuid(p4kGuid).name("Carrack Expedition").build();
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(ScWikiClient.FetchResult.of(List.of(linkedDto, p4kDto)));
    when(shipTypeRepository.findByExternalUuid(linked)).thenReturn(Optional.of(ship));
    when(shipTypeRepository.findByP4kUuid(p4kGuid)).thenReturn(Optional.of(ship));
    when(shipTypeRepository.save(any(ShipType.class))).thenAnswer(inv -> inv.getArgument(0));

    assertEquals(1, service.syncVehicles());

    assertEquals(linked, ship.getExternalUuid());
    verify(syncReportService)
        .logScwikiEvent(
            any(),
            eq(SyncEventType.SOURCE_IDENTITY_CONFLICT),
            eq("ship_type"),
            eq(p4kGuid),
            eq("Carrack Expedition"),
            eq("Existing vehicle has another game UUID."));
    verify(syncReportService).recordIncomplete();
    verify(shipTypeRepository, never()).markScwikiDeletedExcept(any(), any());
  }

  @Test
  void aNameHeldByADepartedVehicleOfAnotherClassIsReportedWithoutBlockingTheSweep() {
    UUID departed = UUID.randomUUID();
    UUID variant = UUID.randomUUID();
    ShipType hammerhead = new ShipType();
    hammerhead.setName("Hammerhead");
    hammerhead.setClassName("AEGS_Hammerhead");
    hammerhead.setExternalUuid(departed);
    var dto =
        ScWikiVehicleDto.builder()
            .uuid(variant)
            .name("Hammerhead")
            .className("AEGS_Hammerhead_GS")
            .build();
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(ScWikiClient.FetchResult.of(List.of(dto)));
    when(shipTypeRepository.findByNameIgnoreCase("Hammerhead")).thenReturn(Optional.of(hammerhead));
    when(shipTypeRepository.findWikiLinkedVehicleUuids()).thenReturn(List.of(departed));
    when(scWikiClient.fetchExistenceCensus("/api/vehicles", "vehicle existence", 50))
        .thenReturn(new ScWikiClient.ExistenceCensus(Set.of(variant), true));

    assertEquals(0, service.syncVehicles());

    assertEquals(departed, hammerhead.getExternalUuid());
    verify(shipTypeRepository, never()).save(any());
    verify(syncReportService)
        .logScwikiEvent(
            any(),
            eq(SyncEventType.SOURCE_IDENTITY_CONFLICT),
            eq("ship_type"),
            eq(variant),
            eq("Hammerhead"),
            eq("Name is held by a ship type of another class that this census no longer carries."));
    verify(syncReportService, never()).recordIncomplete();
    verify(shipTypeRepository).markScwikiDeletedExcept(eq(Set.of(variant)), any());
  }

  @Test
  void aNameHeldByADepartedVehicleOfTheSameClassStaysAConflict() {
    UUID departed = UUID.randomUUID();
    UUID incoming = UUID.randomUUID();
    ShipType holder = new ShipType();
    holder.setName("Reclaimer");
    holder.setClassName("AEGS_Reclaimer");
    holder.setExternalUuid(departed);
    var dto =
        ScWikiVehicleDto.builder()
            .uuid(incoming)
            .name("Reclaimer")
            .className("AEGS_Reclaimer")
            .build();
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(ScWikiClient.FetchResult.of(List.of(dto)));
    when(shipTypeRepository.findByNameIgnoreCase("Reclaimer")).thenReturn(Optional.of(holder));

    assertEquals(0, service.syncVehicles());

    assertEquals(departed, holder.getExternalUuid());
    verify(shipTypeRepository, never()).save(any());
    verify(syncReportService).recordIncomplete();
    verify(shipTypeRepository, never()).markScwikiDeletedExcept(any(), any());
  }

  /** Supplies one relevant vehicle row that can be written without any prior local match. */
  private void singleVehicleCensus(UUID uuid) {
    ScWikiVehicleDto dto = ScWikiVehicleDto.builder().uuid(uuid).name("Relevant " + uuid).build();
    when(scWikiClient.fetchAllPagesResult(any(), any(), eq("vehicles"), any(), any(), any()))
        .thenReturn(ScWikiClient.FetchResult.of(List.of(dto)));
    when(shipTypeRepository.save(any(ShipType.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
  }
}
