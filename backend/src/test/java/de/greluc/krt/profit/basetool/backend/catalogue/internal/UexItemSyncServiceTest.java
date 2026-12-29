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

import static de.greluc.krt.profit.basetool.backend.service.UexRefs.ref;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.UexCategory;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexItemDto;
import de.greluc.krt.profit.basetool.backend.service.RecordingTransactionManager;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Unit tests for {@link UexItemSyncService}. */
@ExtendWith(MockitoExtension.class)
class UexItemSyncServiceTest {

  @Mock private UexClient uexClient;
  @Mock private UexCategoryRefService categoryRefService;
  @Mock private GameItemRepository gameItemRepository;
  @Mock private ManufacturerRepository manufacturerRepository;
  @Mock private ManufacturerUexCompanyRepository manufacturerAliasRepository;
  @Mock private ShipTypeRepository shipTypeRepository;
  @Mock private SyncReportService syncReportService;
  @Mock private ScWikiProperties scWikiProperties;
  @Mock private ObjectProvider<UexItemSyncService> self;
  @Mock private GameItemRedirectRepository redirects;
  @Mock private UexItemTwinMerger twinMerger;
  @Mock private ItemSelectabilityAnnouncer selectability;

  /** A real chunk writer, so the rows are actually written through its callbacks (BE-PERF-09). */
  @Spy
  private SyncChunkWriter chunkWriter =
      new SyncChunkWriter(new RecordingTransactionManager(), new SyncRunProgress());

  @InjectMocks private UexItemSyncService service;

  private UexCategory helmetsCategory;
  private UexCategory liveriesCategory;
  private Manufacturer rsi;

  @BeforeEach
  void setUp() {
    lenient().when(gameItemRepository.findBySourceUuid(any())).thenCallRealMethod();
    lenient().when(self.getObject()).thenReturn(service);
    lenient().when(scWikiProperties.reconcileUuidlessByName()).thenReturn(true);

    helmetsCategory = new UexCategory();
    helmetsCategory.setId(3);
    helmetsCategory.setType("item");
    helmetsCategory.setSection("Armor");
    helmetsCategory.setName("Helmets");
    helmetsCategory.setIsGameRelated(true);
    helmetsCategory.setIsMining(false);

    liveriesCategory = new UexCategory();
    liveriesCategory.setId(75);
    liveriesCategory.setType("item");
    liveriesCategory.setSection("Liveries");
    liveriesCategory.setName("Paints");
    liveriesCategory.setIsGameRelated(true);
    liveriesCategory.setIsMining(false);

    rsi = new Manufacturer();
    rsi.setId(UUID.randomUUID());
    rsi.setName("Roberts Space Industries");
    rsi.setUexCompanyId(1);
  }

  @Test
  void syncItems_persistsUexColumnsAndStampsUexOnlySource_whenUUIDPresent() {
    UexItemDto helmet =
        new UexItemDto(
            42,
            0,
            3,
            1,
            0,
            "Venture Helmet White",
            "venture-helmet-white-2",
            "28c76343-8da9-495a-9339-3d5de02e6c3c",
            "1",
            "white",
            null,
            0,
            "https://example.com/store",
            "Armor",
            "Helmets",
            "Roberts Space Industries",
            null,
            "https://example.com/shot.png",
            0,
            0,
            0,
            0,
            0,
            "4.8.0-LIVE",
            123L,
            456L,
            null);

    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3)).thenReturn(fetched(helmet));
    when(gameItemRepository.findByUexItemId(42)).thenReturn(Optional.empty());
    when(gameItemRepository.findByExternalUuid(any())).thenReturn(Optional.empty());
    when(manufacturerAliasRepository.findCompanyRefs()).thenReturn(List.of(ref(1, rsi.getId())));
    when(manufacturerRepository.getReferenceById(rsi.getId())).thenReturn(rsi);
    when(gameItemRepository.save(any(GameItem.class))).thenAnswer(inv -> inv.getArgument(0));

    service.syncItems();

    verify(manufacturerAliasRepository, never()).findManufacturerByUexCompanyId(any());

    ArgumentCaptor<GameItem> saved = ArgumentCaptor.forClass(GameItem.class);
    verify(gameItemRepository).save(saved.capture());
    GameItem persisted = saved.getValue();
    assertEquals(GameItemKind.ARMOR, persisted.getKind());
    assertEquals(GameItemSourceSystem.UEX_ONLY, persisted.getSourceSystems());
    assertEquals(
        UUID.fromString("28c76343-8da9-495a-9339-3d5de02e6c3c"), persisted.getExternalUuid());
    assertEquals(42, persisted.getUexItemId());
    assertEquals("venture-helmet-white-2", persisted.getUexSlug());
    assertSame(rsi, persisted.getManufacturer());
    assertEquals("Venture Helmet White", persisted.getName());
    assertNotNull(persisted.getUexSyncedAt());
    assertNull(persisted.getScwikiSyncedAt());
    assertNull(persisted.getDescriptionEn());
  }

  @Test
  void syncItems_keepsTheNameAndManufacturerTheP4kLeads_andRecordsTheUexName() {
    UUID externalUuid = UUID.randomUUID();
    Manufacturer p4kMaker = new Manufacturer();
    p4kMaker.setId(UUID.randomUUID());
    p4kMaker.setName("Gorgon Defender Industries");
    GameItem matched = storedItem(7, externalUuid);
    matched.setName("AllStop");
    matched.setP4kName("AllStop");
    matched.setManufacturer(p4kMaker);
    matched.setP4kManufacturer(p4kMaker);
    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3))
        .thenReturn(
            fetched(helmetDto(7, "AllStop Shield", externalUuid.toString(), helmetsCategory)));
    when(gameItemRepository.findByUexItemId(7)).thenReturn(Optional.of(matched));
    lenient()
        .when(manufacturerAliasRepository.findCompanyRefs())
        .thenReturn(List.of(ref(1, rsi.getId())));
    lenient().when(manufacturerRepository.getReferenceById(rsi.getId())).thenReturn(rsi);
    when(gameItemRepository.save(any(GameItem.class))).thenAnswer(inv -> inv.getArgument(0));

    service.syncItems();

    assertEquals("AllStop", matched.getName());
    assertEquals("AllStop Shield", matched.getUexName());
    assertSame(p4kMaker, matched.getManufacturer());
  }

  @Test
  void syncItems_neverLetsUexsPlaceholderManufacturerReplaceAKnownOne() {
    UUID externalUuid = UUID.randomUUID();
    Manufacturer known = new Manufacturer();
    known.setId(UUID.randomUUID());
    known.setName("Clark Defense Systems");
    Manufacturer unknown = new Manufacturer();
    unknown.setId(UUID.randomUUID());
    unknown.setName("Unknown");
    unknown.setP4kUuid(UUID.fromString("587a3cae-5e66-4f22-b0fc-1a47d41cafef"));
    GameItem matched = storedItem(7, externalUuid);
    matched.setManufacturer(known);
    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3))
        .thenReturn(fetched(helmetDto(7, "Stored Item", externalUuid.toString(), helmetsCategory)));
    when(gameItemRepository.findByUexItemId(7)).thenReturn(Optional.of(matched));
    when(manufacturerAliasRepository.findCompanyRefs())
        .thenReturn(List.of(ref(1, unknown.getId())));
    when(manufacturerRepository.getReferenceById(unknown.getId())).thenReturn(unknown);
    when(gameItemRepository.save(any(GameItem.class))).thenAnswer(inv -> inv.getArgument(0));

    service.syncItems();

    assertSame(known, matched.getManufacturer());
  }

  @Test
  void syncItems_handlesEmptyUuidByLeavingExternalUuidNull() {
    UexItemDto avionics = helmetDto(99, "Random Flight Blade", "", helmetsCategory);
    helmetsCategory.setSection("Avionics");
    helmetsCategory.setName("Flight Blade");

    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3)).thenReturn(fetched(avionics));
    when(gameItemRepository.findByUexItemId(99)).thenReturn(Optional.empty());
    when(gameItemRepository.save(any(GameItem.class))).thenAnswer(inv -> inv.getArgument(0));

    service.syncItems();

    ArgumentCaptor<GameItem> saved = ArgumentCaptor.forClass(GameItem.class);
    verify(gameItemRepository).save(saved.capture());
    GameItem persisted = saved.getValue();
    assertNull(persisted.getExternalUuid());
    assertEquals(99, persisted.getUexItemId());
    assertEquals(GameItemKind.VEHICLE_ITEM, persisted.getKind());
  }

  @Test
  void syncItems_promotesWikiOnlyToBothWhenUexLandsOnExistingExternalUuid() {
    UUID externalUuid = UUID.randomUUID();
    UexItemDto helmet = helmetDto(7, "Existing Helmet", externalUuid.toString(), helmetsCategory);

    GameItem prior = new GameItem();
    prior.setId(UUID.randomUUID());
    prior.setExternalUuid(externalUuid);
    prior.setName("Existing Helmet");
    prior.setKind(GameItemKind.ARMOR);
    prior.setSourceSystems(GameItemSourceSystem.WIKI_ONLY);
    prior.setScwikiSyncedAt(java.time.Instant.now());

    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3)).thenReturn(fetched(helmet));
    when(gameItemRepository.findByUexItemId(7)).thenReturn(Optional.empty());
    when(gameItemRepository.findByExternalUuid(externalUuid)).thenReturn(Optional.of(prior));
    when(gameItemRepository.save(any(GameItem.class))).thenAnswer(inv -> inv.getArgument(0));

    service.syncItems();

    ArgumentCaptor<GameItem> saved = ArgumentCaptor.forClass(GameItem.class);
    verify(gameItemRepository).save(saved.capture());
    assertEquals(GameItemSourceSystem.BOTH, saved.getValue().getSourceSystems());
    assertNotNull(saved.getValue().getScwikiSyncedAt(), "Wiki timestamp must be preserved");
  }

  @Test
  void syncItems_leavesExternalUuidNull_whenIncomingUuidAlreadyOwnedByAnotherRow() {
    UUID sharedUuid = UUID.randomUUID();
    UexItemDto skin =
        helmetDto(4752, "Pulse Greycat Laser Pistol", sharedUuid.toString(), helmetsCategory);

    GameItem skinRow = new GameItem();
    skinRow.setId(UUID.randomUUID());
    skinRow.setUexItemId(4752);
    skinRow.setExternalUuid(null);
    skinRow.setName("Pulse Greycat Laser Pistol (stale)");
    skinRow.setKind(GameItemKind.GENERIC);
    skinRow.setSourceSystems(GameItemSourceSystem.UEX_ONLY);

    GameItem uuidOwner = new GameItem();
    uuidOwner.setId(UUID.randomUUID());
    uuidOwner.setUexItemId(879);
    uuidOwner.setExternalUuid(sharedUuid);

    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3)).thenReturn(fetched(skin));
    when(gameItemRepository.findByUexItemId(4752)).thenReturn(Optional.of(skinRow));
    when(gameItemRepository.findByExternalUuid(sharedUuid)).thenReturn(Optional.of(uuidOwner));
    when(gameItemRepository.save(any(GameItem.class))).thenAnswer(inv -> inv.getArgument(0));

    assertDoesNotThrow(service::syncItems);

    ArgumentCaptor<GameItem> saved = ArgumentCaptor.forClass(GameItem.class);
    verify(gameItemRepository).save(saved.capture());
    GameItem persisted = saved.getValue();
    assertSame(skinRow, persisted, "must reuse the skin's own row, not the uuid owner's");
    assertNull(
        persisted.getExternalUuid(), "must not claim a uuid another game_item row already owns");
    assertEquals(4752, persisted.getUexItemId());
    assertEquals("Pulse Greycat Laser Pistol", persisted.getName(), "other columns still sync");
    assertEquals(GameItemKind.ARMOR, persisted.getKind());

    verify(syncReportService)
        .logUexEvent(
            any(),
            eq(SyncEventType.SYNC_RUN_SUMMARY),
            eq("game_item"),
            isNull(),
            isNull(),
            contains("sharedUuidDeclined=1"));
  }

  @Test
  void syncItems_adoptsTheRowTheP4kSeededUnderTheSameGuid_insteadOfCreatingASecondRow() {
    UUID guid = UUID.randomUUID();
    GameItem seeded = new GameItem();
    seeded.setId(UUID.randomUUID());
    seeded.setP4kUuid(guid);
    seeded.setName("Seeded Helmet");
    seeded.setP4kName("Seeded Helmet");
    seeded.setKind(GameItemKind.GENERIC);
    seeded.setSourceSystems(GameItemSourceSystem.P4K);
    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3))
        .thenReturn(fetched(helmetDto(8, "UEX Helmet Name", guid.toString(), helmetsCategory)));
    when(gameItemRepository.findByUexItemId(8)).thenReturn(Optional.empty());
    when(gameItemRepository.findByP4kUuidAndExternalUuidIsNull(guid))
        .thenReturn(Optional.of(seeded));
    when(gameItemRepository.save(any(GameItem.class))).thenAnswer(inv -> inv.getArgument(0));

    service.syncItems();

    ArgumentCaptor<GameItem> saved = ArgumentCaptor.forClass(GameItem.class);
    verify(gameItemRepository).save(saved.capture());
    assertSame(seeded, saved.getValue());
    assertEquals(guid, seeded.getExternalUuid());
    assertEquals(8, seeded.getUexItemId());
    assertEquals("Seeded Helmet", seeded.getName());
    assertEquals(GameItemSourceSystem.P4K, seeded.getSourceSystems());
  }

  @Test
  void syncItems_doesNotDowngradeKindToGeneric_whenUexReCataloguesAWikiSpecificRow() {
    UUID externalUuid = UUID.randomUUID();
    UexItemDto paint =
        helmetDto(21, "100i Auspicious Red Dog Livery", externalUuid.toString(), liveriesCategory);

    GameItem prior = new GameItem();
    prior.setId(UUID.randomUUID());
    prior.setExternalUuid(externalUuid);
    prior.setName("100i Auspicious Red Dog Livery");
    prior.setKind(GameItemKind.VEHICLE_ITEM);
    prior.setSourceSystems(GameItemSourceSystem.WIKI_ONLY);
    prior.setScwikiSyncedAt(java.time.Instant.now());

    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(liveriesCategory), true));
    when(uexClient.getItemsForCategory(75)).thenReturn(fetched(paint));
    when(gameItemRepository.findByUexItemId(21)).thenReturn(Optional.empty());
    when(gameItemRepository.findByExternalUuid(externalUuid)).thenReturn(Optional.of(prior));
    when(gameItemRepository.save(any(GameItem.class))).thenAnswer(inv -> inv.getArgument(0));

    service.syncItems();

    ArgumentCaptor<GameItem> saved = ArgumentCaptor.forClass(GameItem.class);
    verify(gameItemRepository).save(saved.capture());
    assertEquals(
        GameItemKind.VEHICLE_ITEM,
        saved.getValue().getKind(),
        "UEX must not downgrade a Wiki-set VEHICLE_ITEM to GENERIC (§6.3.1)");
  }

  @Test
  void syncItems_skipsOrphanSweep_whenNoItemsWereProcessed() {
    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3)).thenReturn(fetched());

    int upserted = service.syncItems();

    verify(gameItemRepository, never()).markUexDeletedExcept(any(), any());
    assertEquals(0, upserted, "an empty UEX catalogue must report zero upserts");
  }

  @Test
  void syncItems_reportsZeroWithoutCatalogueFallback_whenEmpty200Outage() {
    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3)).thenReturn(fetched());

    int reported = service.syncItems();

    assertEquals(
        0, reported, "an empty-200 catalogue outage must report zero, not the catalogue size");
  }

  @Test
  void syncItems_skipsOrphanSweep_whenACategoryFetchFailed_evenWithFreshItems() {
    UexItemDto helmet =
        helmetDto(11, "Venture Helmet", UUID.randomUUID().toString(), helmetsCategory);
    when(categoryRefService.syncCategoriesResult())
        .thenReturn(
            new UexCategoryRefService.CategorySyncResult(
                List.of(helmetsCategory, liveriesCategory), true));
    when(uexClient.getItemsForCategory(3)).thenReturn(fetched(helmet));
    when(uexClient.getItemsForCategory(75)).thenReturn(failed());
    when(gameItemRepository.findByUexItemId(anyInt())).thenReturn(Optional.empty());
    when(gameItemRepository.save(any(GameItem.class))).thenAnswer(inv -> inv.getArgument(0));

    int upserted = service.syncItems();

    verify(gameItemRepository, never()).markUexDeletedExcept(any(), any());
    assertEquals(
        1, upserted, "the fresh item is still ingested; only the orphan sweep stands down");
  }

  @Test
  void syncItems_runsOrphanSweep_whenAnEmptyCategoryAnsweredCompletely() {
    UexItemDto helmet =
        helmetDto(11, "Venture Helmet", UUID.randomUUID().toString(), helmetsCategory);
    when(categoryRefService.syncCategoriesResult())
        .thenReturn(
            new UexCategoryRefService.CategorySyncResult(
                List.of(helmetsCategory, liveriesCategory), true));
    when(uexClient.getItemsForCategory(3)).thenReturn(fetched(helmet));
    when(uexClient.getItemsForCategory(75)).thenReturn(fetched());
    when(gameItemRepository.findByUexItemId(anyInt())).thenReturn(Optional.empty());
    when(gameItemRepository.findByExternalUuid(any())).thenReturn(Optional.empty());
    when(gameItemRepository.save(any(GameItem.class))).thenAnswer(inv -> inv.getArgument(0));
    when(gameItemRepository.markUexDeletedExcept(any(), any())).thenReturn(0);

    service.syncItems();

    verify(gameItemRepository).markUexDeletedExcept(any(), any());
  }

  @Test
  void syncItems_runsOrphanSweep_whenAtLeastOneItemProcessed() {
    UexItemDto helmet =
        helmetDto(11, "Venture Helmet", UUID.randomUUID().toString(), helmetsCategory);
    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3)).thenReturn(fetched(helmet));
    when(gameItemRepository.findByUexItemId(anyInt())).thenReturn(Optional.empty());
    when(gameItemRepository.findByExternalUuid(any())).thenReturn(Optional.empty());
    when(gameItemRepository.save(any(GameItem.class))).thenAnswer(inv -> inv.getArgument(0));
    when(gameItemRepository.markUexDeletedExcept(any(), any())).thenReturn(0);

    int upserted = service.syncItems();

    verify(gameItemRepository).markUexDeletedExcept(any(), any());
    assertEquals(1, upserted, "one processed item must report one upsert");
  }

  @Test
  void syncItems_announcesWhatTheOrphanSweepChanged() {
    Set<UUID> before = Set.of(UUID.randomUUID());
    UexItemDto helmet =
        helmetDto(11, "Venture Helmet", UUID.randomUUID().toString(), helmetsCategory);
    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3)).thenReturn(fetched(helmet));
    when(gameItemRepository.findByUexItemId(anyInt())).thenReturn(Optional.empty());
    when(gameItemRepository.findByExternalUuid(any())).thenReturn(Optional.empty());
    when(gameItemRepository.save(any(GameItem.class))).thenAnswer(inv -> inv.getArgument(0));
    when(selectability.unselectable()).thenReturn(before);

    service.syncItems();

    InOrder sweep = inOrder(selectability, gameItemRepository);
    sweep.verify(selectability).unselectable();
    sweep.verify(gameItemRepository).markUexDeletedExcept(any(), any());
    sweep.verify(selectability).announceChangesSince(before);
  }

  @Test
  void syncItems_writesOneUexRunSummaryEvent_andPrunesUexRuns() {
    UexItemDto helmet =
        helmetDto(11, "Venture Helmet", UUID.randomUUID().toString(), helmetsCategory);
    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3)).thenReturn(fetched(helmet));
    when(gameItemRepository.findByUexItemId(anyInt())).thenReturn(Optional.empty());
    when(gameItemRepository.findByExternalUuid(any())).thenReturn(Optional.empty());
    when(gameItemRepository.save(any(GameItem.class))).thenAnswer(inv -> inv.getArgument(0));
    when(gameItemRepository.markUexDeletedExcept(any(), any())).thenReturn(0);

    service.syncItems();

    verify(syncReportService)
        .logUexEvent(
            any(),
            eq(SyncEventType.SYNC_RUN_SUMMARY),
            eq("game_item"),
            isNull(),
            isNull(),
            contains("created=1"));
    verify(syncReportService).pruneRuns(SyncSourceSystem.UEX);
  }

  @Test
  void deriveKind_armorSection_returnsArmor() {
    UexCategory armor = newCategory("Armor", "Helmets");
    assertEquals(GameItemKind.ARMOR, UexItemSyncService.deriveKind(armor));
  }

  @Test
  void deriveKind_personalWeaponsWithAttachmentsName_returnsWeaponAttachment() {
    UexCategory attachments = newCategory("Personal Weapons", "Attachments");
    assertEquals(GameItemKind.WEAPON_ATTACHMENT, UexItemSyncService.deriveKind(attachments));
  }

  @Test
  void deriveKind_personalWeaponsRifles_returnsWeapon() {
    UexCategory rifles = newCategory("Personal Weapons", "Rifles");
    assertEquals(GameItemKind.WEAPON, UexItemSyncService.deriveKind(rifles));
  }

  @Test
  void deriveKind_vehicleWeapons_returnsVehicleWeapon() {
    UexCategory weapons = newCategory("Vehicle Weapons", "Guns");
    assertEquals(GameItemKind.VEHICLE_WEAPON, UexItemSyncService.deriveKind(weapons));
  }

  @Test
  void deriveKind_systemsAvionicsUtility_returnsVehicleItem() {
    assertEquals(
        GameItemKind.VEHICLE_ITEM,
        UexItemSyncService.deriveKind(newCategory("Systems", "Coolers")));
    assertEquals(
        GameItemKind.VEHICLE_ITEM,
        UexItemSyncService.deriveKind(newCategory("Avionics", "Flight Blade")));
    assertEquals(
        GameItemKind.VEHICLE_ITEM,
        UexItemSyncService.deriveKind(newCategory("Utility", "Quantum Drives")));
  }

  @Test
  void deriveKind_clothingOrUndersuits_returnsClothing() {
    assertEquals(
        GameItemKind.CLOTHING, UexItemSyncService.deriveKind(newCategory("Clothing", "Jackets")));
    assertEquals(
        GameItemKind.CLOTHING,
        UexItemSyncService.deriveKind(newCategory("Undersuits", "Standard")));
  }

  @Test
  void deriveKind_unknownSection_returnsGeneric() {
    assertEquals(
        GameItemKind.GENERIC,
        UexItemSyncService.deriveKind(newCategory("MysterySection", "Whatever")));
  }

  @Test
  void syncItems_isolatesPerItem_oneFailingItemDoesNotAbortTheCategory() {
    UexItemDto colliding = helmetDto(100, "Colliding Helmet", "", helmetsCategory);
    UexItemDto surviving = helmetDto(200, "Surviving Helmet", "", helmetsCategory);

    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3)).thenReturn(fetched(colliding, surviving));
    when(gameItemRepository.findByUexItemId(anyInt())).thenReturn(Optional.empty());
    when(gameItemRepository.save(any(GameItem.class)))
        .thenAnswer(inv -> {
          GameItem candidate = inv.getArgument(0);
          if (Integer.valueOf(100).equals(candidate.getUexItemId())) {
            throw new DataIntegrityViolationException(
                "duplicate key value violates unique constraint"
                    + " \"uk_game_item_external_uuid\"");
          }
          return candidate;
        });

    int upserted = assertDoesNotThrow(service::syncItems);

    verify(gameItemRepository, times(2)).save(any(GameItem.class));
    verify(gameItemRepository).save(argThat(g -> Integer.valueOf(200).equals(g.getUexItemId())));
    assertEquals(1, upserted, "the failing item must not be counted, the surviving one must be");
    verify(gameItemRepository, never()).markUexDeletedExcept(any(), any());
    verify(syncReportService).recordFailed(1);
    verify(syncReportService)
        .logUexEvent(
            any(),
            eq(SyncEventType.SYNC_RUN_SUMMARY),
            eq("game_item"),
            isNull(),
            isNull(),
            contains("upserted=1"));
  }

  @Test
  void upsertItemWithinTransaction_opensItsOwnTransaction() throws NoSuchMethodException {
    Transactional tx =
        UexItemSyncService.class
            .getMethod(
                "upsertItemWithinTransaction", UexItemDto.class, UexCategory.class, Instant.class)
            .getAnnotation(Transactional.class);

    assertNotNull(tx, "the per-item upsert must be transactional");
    assertEquals(
        Propagation.REQUIRES_NEW,
        tx.propagation(),
        "the per-item write must run in its own transaction so a collision isolates to one item");
    Transactional withLookups =
        UexItemSyncService.class
            .getMethod(
                "upsertItemWithinTransaction",
                UexItemDto.class,
                UexCategory.class,
                Instant.class,
                UexItemSyncService.ItemLookups.class)
            .getAnnotation(Transactional.class);
    assertNotNull(withLookups);
    assertEquals(Propagation.REQUIRES_NEW, withLookups.propagation());
  }

  @Test
  void syncItems_keepsExistingExternalUuid_whenUexShipsADifferentUuid() {
    UUID keptUuidA = UUID.randomUUID();
    UUID incomingUuidB = UUID.randomUUID();
    UexItemDto helmet =
        helmetDto(500, "Ballistic Helmet", incomingUuidB.toString(), helmetsCategory);

    GameItem existing = new GameItem();
    existing.setId(UUID.randomUUID());
    existing.setUexItemId(500);
    existing.setExternalUuid(keptUuidA);
    existing.setName("Ballistic Helmet (stale)");
    existing.setKind(GameItemKind.ARMOR);
    existing.setUexSlug("ballistic-helmet-old");
    existing.setSourceSystems(GameItemSourceSystem.BOTH);

    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3)).thenReturn(fetched(helmet));
    when(gameItemRepository.findByUexItemId(500)).thenReturn(Optional.of(existing));
    when(gameItemRepository.save(any(GameItem.class))).thenAnswer(inv -> inv.getArgument(0));

    service.syncItems();

    ArgumentCaptor<GameItem> saved = ArgumentCaptor.forClass(GameItem.class);
    verify(gameItemRepository).save(saved.capture());
    GameItem persisted = saved.getValue();
    assertSame(existing, persisted, "must reuse the row resolved by uex_item_id");
    assertEquals(
        keptUuidA,
        persisted.getExternalUuid(),
        "UEX must not overwrite an existing external_uuid with a different one");
    assertEquals("Ballistic Helmet", persisted.getName(), "name still updates");
    assertEquals("ballistic-helmet", persisted.getUexSlug(), "slug still updates");
    assertEquals(500, persisted.getUexItemId());
    assertNotNull(persisted.getUexSyncedAt(), "uex_synced_at still stamped");
    verify(gameItemRepository, never()).findByExternalUuid(incomingUuidB);
  }

  @Test
  void syncItems_rebindsSwappedUexIdsByUuid() {
    UUID uuidX = UUID.randomUUID();
    UUID uuidY = UUID.randomUUID();
    GameItem rowX = storedItem(5, uuidX);
    GameItem rowY = storedItem(7, uuidY);
    List<GameItem> rows = List.of(rowX, rowY);
    stubRepositoryOver(rows);
    when(gameItemRepository.findExternalUuidRefs())
        .thenReturn(List.of(uuidRef(5, uuidX), uuidRef(7, uuidY)));
    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3))
        .thenReturn(
            fetched(
                helmetDto(5, "Item Y", uuidY.toString(), helmetsCategory),
                helmetDto(7, "Item X", uuidX.toString(), helmetsCategory)));

    service.syncItems();

    assertEquals(7, rowX.getUexItemId(), "the X row follows its UUID to the new id");
    assertEquals(5, rowY.getUexItemId(), "the Y row follows its UUID to the new id");
    assertEquals("Item X", rowX.getName());
    assertEquals("Item Y", rowY.getName());
    verify(gameItemRepository).saveAndFlush(rowX);
  }

  @Test
  void syncItems_keepsTheIdMatch_whenTheIncomingUuidOccursTwiceInTheRun() {
    UUID uuidX = UUID.randomUUID();
    UUID uuidY = UUID.randomUUID();
    GameItem rowX = storedItem(5, uuidX);
    GameItem rowY = storedItem(7, uuidY);
    stubRepositoryOver(List.of(rowX, rowY));
    when(gameItemRepository.findExternalUuidRefs())
        .thenReturn(List.of(uuidRef(5, uuidX), uuidRef(7, uuidY)));
    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3))
        .thenReturn(
            fetched(
                helmetDto(5, "Copy", uuidY.toString(), helmetsCategory),
                helmetDto(7, "Original", uuidY.toString(), helmetsCategory)));

    service.syncItems();

    assertEquals(5, rowX.getUexItemId(), "an ambiguous UUID never moves an id");
    assertEquals(uuidX, rowX.getExternalUuid());
    assertEquals(7, rowY.getUexItemId());
    verify(gameItemRepository, never()).saveAndFlush(any());
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void aNewSharedUuidSiblingNeverTakesTheExistingItemsUexId(boolean reverse) {
    UUID shared = UUID.fromString("091fc83c-aa96-44af-a850-45c381af311b");
    GameItem existing = storedItem(261, shared);
    existing.setName("FBL-8a Arms Arctic Digital");
    List<GameItem> rows = new ArrayList<>(List.of(existing));
    stubMutableRepository(rows);
    List<UexItemDto> source =
        new ArrayList<>(
            List.of(
                helmetDto(261, "FBL-8a Arms Arctic Digital", shared.toString(), helmetsCategory),
                helmetDto(6002, "FBL-8a Arms Righteous", shared.toString(), helmetsCategory)));
    if (reverse) {
      Collections.reverse(source);
    }
    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3)).thenReturn(fetched(source.toArray(UexItemDto[]::new)));

    assertEquals(2, service.syncItems());

    assertEquals(2, rows.size());
    assertEquals(261, existing.getUexItemId());
    assertEquals("FBL-8a Arms Arctic Digital", existing.getName());
    GameItem sibling =
        rows.stream()
            .filter(row -> Integer.valueOf(6002).equals(row.getUexItemId()))
            .findFirst()
            .orElseThrow();
    assertNull(sibling.getExternalUuid());
    assertEquals("FBL-8a Arms Righteous", sibling.getName());
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void sharedUuidClaimsStaySeparateOnAFreshCatalogue(boolean reverse) {
    UUID shared = UUID.randomUUID();
    List<GameItem> rows = new ArrayList<>();
    stubMutableRepository(rows);
    UexItemDto first = helmetDto(41, "Base Item", shared.toString(), helmetsCategory);
    UexItemDto second = helmetDto(42, "Variant Item", shared.toString(), helmetsCategory);
    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3))
        .thenReturn(reverse ? fetched(second, first) : fetched(first, second));

    service.syncItems();

    assertEquals(2, rows.size());
    assertTrue(rows.stream().allMatch(row -> row.getExternalUuid() == null));
    assertEquals(
        java.util.Set.of(41, 42),
        rows.stream().map(GameItem::getUexItemId).collect(java.util.stream.Collectors.toSet()));
    verify(gameItemRepository)
        .markUexDeletedExcept(argThat(ids -> ids.containsAll(List.of(41, 42))), any());
  }

  @Test
  void incompleteCategoryCensusNeverPermitsAnItemOrphanSweep() {
    UexItemDto dto = helmetDto(8, "Known Item", "", helmetsCategory);
    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), false));
    when(uexClient.getItemsForCategory(3)).thenReturn(fetched(dto));
    when(gameItemRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    assertEquals(1, service.syncItems());

    verify(gameItemRepository, never()).markUexDeletedExcept(any(), any());
  }

  @Test
  void aFailedWriteStillCountsAsAnUpstreamIdentity() {
    UexItemDto failed = helmetDto(8, "Failed Item", "", helmetsCategory);
    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3)).thenReturn(fetched(failed));
    when(gameItemRepository.save(any())).thenThrow(new DataIntegrityViolationException("rejected"));

    assertEquals(0, service.syncItems());

    verify(gameItemRepository, never()).markUexDeletedExcept(any(), any());
    verify(syncReportService).recordSweep(false);
    verify(syncReportService).recordFailed(1);
  }

  @Test
  void aUuidlessUexItemAdoptsTheExistingUniqueWikiIdentityWithoutReplacingItsLocalId() {
    UUID wikiUuid = UUID.randomUUID();
    GameItem wiki = new GameItem();
    wiki.setId(UUID.randomUUID());
    wiki.setExternalUuid(wikiUuid);
    wiki.setName("P4K Display Name");
    wiki.setScwikiName("Venture Helmet");
    wiki.setKind(GameItemKind.ARMOR);
    wiki.setSourceSystems(GameItemSourceSystem.WIKI_ONLY);
    when(gameItemRepository.findWikiNameCandidates("Venture Helmet")).thenReturn(List.of(wiki));
    when(gameItemRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3))
        .thenReturn(fetched(helmetDto(88, "Venture Helmet", "", helmetsCategory)));

    assertEquals(1, service.syncItems());

    verify(gameItemRepository).save(wiki);
    assertEquals(wikiUuid, wiki.getExternalUuid());
    assertEquals(88, wiki.getUexItemId());
    assertEquals(GameItemSourceSystem.BOTH, wiki.getSourceSystems());
  }

  @Test
  void aUuidlessUexItemAdoptsTheWikiRowWhoseKindAndGameFileMakerUexFilesDifferently() {
    Manufacturer hardin = new Manufacturer();
    hardin.setId(UUID.randomUUID());
    GameItem wiki = new GameItem();
    wiki.setId(UUID.randomUUID());
    wiki.setExternalUuid(UUID.randomUUID());
    wiki.setName("FBL-8u Undersuit SecondWind");
    wiki.setScwikiName("FBL-8u Undersuit SecondWind");
    wiki.setKind(GameItemKind.ARMOR);
    wiki.setManufacturer(hardin);
    wiki.setP4kManufacturer(hardin);
    wiki.setSourceSystems(GameItemSourceSystem.WIKI_ONLY);
    helmetsCategory.setSection("Undersuits");
    helmetsCategory.setName("Undersuits");
    when(gameItemRepository.findWikiNameCandidates("FBL-8u Undersuit SecondWind"))
        .thenReturn(List.of(wiki));
    when(manufacturerAliasRepository.findCompanyRefs()).thenReturn(List.of(ref(1, rsi.getId())));
    when(manufacturerRepository.getReferenceById(rsi.getId())).thenReturn(rsi);
    when(gameItemRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3))
        .thenReturn(fetched(helmetDto(88, "FBL-8u Undersuit SecondWind", "", helmetsCategory)));

    assertEquals(1, service.syncItems());

    verify(gameItemRepository).save(wiki);
    assertEquals(88, wiki.getUexItemId());
    assertEquals(GameItemKind.ARMOR, wiki.getKind());
    assertSame(hardin, wiki.getManufacturer());
  }

  @Test
  void aUexNameNeverReplacesTheWikiNameOfARowBoundToTheUexId() {
    UUID uuid = UUID.fromString("6c46b8e3-81c8-4018-bce2-740b81174a00");
    GameItem bound = storedItem(5277, uuid);
    bound.setName("AD6B Ballistic Gatling");
    bound.setScwikiName("AD6B Ballistic Gatling");
    bound.setSourceSystems(GameItemSourceSystem.BOTH);
    List<GameItem> rows = new ArrayList<>(List.of(bound));
    stubMutableRepository(rows);
    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3))
        .thenReturn(
            fetched(helmetDto(5277, "Breakneck S4 Gatling", uuid.toString(), helmetsCategory)));

    service.syncItems();

    assertEquals("AD6B Ballistic Gatling", bound.getName());
    assertEquals("Breakneck S4 Gatling", bound.getUexName());
  }

  @Test
  void aUuidlessUexItemNeverChoosesBetweenTwoWikiVariantsWithTheSameSourceName() {
    GameItem first = storedItem(90, UUID.randomUUID());
    GameItem second = storedItem(91, UUID.randomUUID());
    first.setUexItemId(null);
    second.setUexItemId(null);
    when(gameItemRepository.findWikiNameCandidates("Venture Helmet"))
        .thenReturn(List.of(first, second));
    when(gameItemRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3))
        .thenReturn(fetched(helmetDto(88, "Venture Helmet", "", helmetsCategory)));

    service.syncItems();

    verify(gameItemRepository)
        .save(
            argThat(row ->
                row != first
                    && row != second
                    && Integer.valueOf(88).equals(row.getUexItemId())
                    && row.getExternalUuid() == null));
    assertNull(first.getUexItemId());
    assertNull(second.getUexItemId());
  }

  @Test
  void anExistingRowIsReportedAsUpdatedEvenWhenItsAuditTimestampsAreAbsent() {
    GameItem item = storedItem(88, UUID.randomUUID());
    when(gameItemRepository.findByUexItemId(88)).thenReturn(Optional.of(item));
    when(gameItemRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3))
        .thenReturn(
            fetched(
                helmetDto(
                    88, "Existing Helmet", item.getExternalUuid().toString(), helmetsCategory)));

    assertEquals(1, service.syncItems());

    verify(syncReportService)
        .logUexEvent(
            any(),
            eq(SyncEventType.SYNC_RUN_SUMMARY),
            eq("game_item"),
            isNull(),
            isNull(),
            contains("created=0, updated=1"));
  }

  @Test
  void aUuidMismatchNoKnownDefectExplainsIsReportedAsAConflictAndWarnedOncePerRun() {
    UUID local = UUID.randomUUID();
    UUID uexUuid = UUID.randomUUID();
    GameItem first = storedItem(88, local);
    GameItem second = storedItem(89, UUID.randomUUID());
    when(gameItemRepository.findByUexItemId(88)).thenReturn(Optional.of(first));
    when(gameItemRepository.findByUexItemId(89)).thenReturn(Optional.of(second));
    when(gameItemRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3))
        .thenReturn(
            fetched(
                helmetDto(88, "Helmet A", uexUuid.toString(), helmetsCategory),
                helmetDto(89, "Helmet B", UUID.randomUUID().toString(), helmetsCategory)));

    List<ILoggingEvent> events = syncItemsCapturingLog();

    assertEquals(local, first.getExternalUuid());
    List<ILoggingEvent> perItem =
        events.stream()
            .filter(e -> e.getFormattedMessage().contains("local row already has external_uuid"))
            .toList();
    List<ILoggingEvent> warnings = events.stream().filter(e -> e.getLevel() == Level.WARN).toList();
    assertEquals(2, perItem.size());
    assertTrue(perItem.stream().allMatch(e -> e.getLevel() == Level.DEBUG));
    assertEquals(1, warnings.size());
    assertTrue(
        warnings
            .getFirst()
            .getFormattedMessage()
            .startsWith("2 UEX item(s) carry a uuid of their"));
    verify(syncReportService)
        .logUexEvent(
            any(),
            eq(SyncEventType.SOURCE_IDENTITY_CONFLICT),
            eq("game_item"),
            eq(uexUuid),
            eq("Helmet A"),
            contains("UEX item 88 serves this game UUID; its row keeps external_uuid " + local));
    verify(syncReportService, times(2))
        .logUexEvent(
            any(),
            eq(SyncEventType.SOURCE_IDENTITY_CONFLICT),
            eq("game_item"),
            any(),
            any(),
            any());
    verify(syncReportService)
        .logUexEvent(
            any(),
            eq(SyncEventType.SYNC_RUN_SUMMARY),
            eq("game_item"),
            isNull(),
            isNull(),
            contains("uuidMismatches=2, uuidConflicts=2"));
  }

  @Test
  void aUuidUexServesOnSeveralItemsIsAMismatchWithoutConflictOrWarning() {
    UUID copied = UUID.randomUUID();
    GameItem base = storedItem(88, UUID.randomUUID());
    GameItem variant = storedItem(89, UUID.randomUUID());
    when(gameItemRepository.findByUexItemId(88)).thenReturn(Optional.of(base));
    when(gameItemRepository.findByUexItemId(89)).thenReturn(Optional.of(variant));
    when(gameItemRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3))
        .thenReturn(
            fetched(
                helmetDto(88, "Helmet Base", copied.toString(), helmetsCategory),
                helmetDto(89, "Helmet Variant", copied.toString(), helmetsCategory)));

    List<ILoggingEvent> events = syncItemsCapturingLog();

    assertTrue(events.stream().noneMatch(e -> e.getLevel() == Level.WARN));
    verify(syncReportService, never())
        .logUexEvent(any(), eq(SyncEventType.SOURCE_IDENTITY_CONFLICT), any(), any(), any(), any());
    verify(syncReportService)
        .logUexEvent(
            any(),
            eq(SyncEventType.SYNC_RUN_SUMMARY),
            eq("game_item"),
            isNull(),
            isNull(),
            contains("uuidMismatches=2, uuidConflicts=0"));
  }

  @Test
  void aUuidMismatchOnARowWhoseUuidIsItsP4kGuidIsNoConflict() {
    UUID gameGuid = UUID.randomUUID();
    GameItem confirmed = storedItem(88, gameGuid);
    confirmed.setP4kUuid(gameGuid);
    when(gameItemRepository.findByUexItemId(88)).thenReturn(Optional.of(confirmed));
    when(gameItemRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3))
        .thenReturn(
            fetched(helmetDto(88, "Helmet A", UUID.randomUUID().toString(), helmetsCategory)));

    List<ILoggingEvent> events = syncItemsCapturingLog();

    assertEquals(gameGuid, confirmed.getExternalUuid());
    assertTrue(events.stream().noneMatch(e -> e.getLevel() == Level.WARN));
    verify(syncReportService, never())
        .logUexEvent(any(), eq(SyncEventType.SOURCE_IDENTITY_CONFLICT), any(), any(), any(), any());
    verify(syncReportService)
        .logUexEvent(
            any(),
            eq(SyncEventType.SYNC_RUN_SUMMARY),
            eq("game_item"),
            isNull(),
            isNull(),
            contains("uuidMismatches=1, uuidConflicts=0"));
  }

  @Test
  void aListingAnItemMergeLeftBehindWritesNothingAndKeepsTheSweep() {
    UexItemDto merged = helmetDto(77, "Venture Helmet", "", helmetsCategory);
    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3)).thenReturn(fetched(merged));
    when(gameItemRepository.findByUexItemId(77)).thenReturn(Optional.empty());
    when(redirects.isMergedUexItemId(77)).thenReturn(true);
    when(gameItemRepository.markUexDeletedExcept(any(), any())).thenReturn(0);

    assertEquals(0, service.syncItems());

    verify(gameItemRepository, never()).save(any());
    verify(gameItemRepository).markUexDeletedExcept(argThat(ids -> ids.contains(77)), any());
    verify(syncReportService).recordSweep(true);
    verify(syncReportService, never()).recordIncomplete();
    verify(syncReportService)
        .logUexEvent(
            any(),
            eq(SyncEventType.SYNC_RUN_SUMMARY),
            eq("game_item"),
            isNull(),
            isNull(),
            contains("mergedListings=1"));
  }

  @Test
  void aCompleteFetchHandsItsListingsToTheTwinMerge() {
    UexItemDto helmet = helmetDto(11, "Venture Helmet", "", helmetsCategory);
    when(categoryRefService.syncCategoriesResult())
        .thenReturn(new UexCategoryRefService.CategorySyncResult(List.of(helmetsCategory), true));
    when(uexClient.getItemsForCategory(3)).thenReturn(fetched(helmet));
    when(gameItemRepository.save(any(GameItem.class))).thenAnswer(inv -> inv.getArgument(0));
    when(twinMerger.mergeTwins(eq(List.of(helmet)), argThat(UexIdentityCensus::complete), any()))
        .thenReturn(1);

    service.syncItems();

    verify(syncReportService)
        .logUexEvent(
            any(),
            eq(SyncEventType.SYNC_RUN_SUMMARY),
            eq("game_item"),
            isNull(),
            isNull(),
            contains("twinsMerged=1"));
  }

  private void stubMutableRepository(List<GameItem> rows) {
    stubFindersOver(rows);
    when(gameItemRepository.save(any(GameItem.class)))
        .thenAnswer(inv -> {
          GameItem row = inv.getArgument(0);
          if (row.getId() == null) {
            row.setId(UUID.randomUUID());
            rows.add(row);
          }
          return row;
        });
  }

  private GameItem storedItem(int uexItemId, UUID externalUuid) {
    GameItem item = new GameItem();
    item.setId(UUID.randomUUID());
    item.setUexItemId(uexItemId);
    item.setExternalUuid(externalUuid);
    item.setName("stored " + uexItemId);
    item.setKind(GameItemKind.ARMOR);
    item.setSourceSystems(GameItemSourceSystem.BOTH);
    return item;
  }

  /**
   * Backs the id and UUID finders and both saves with {@code rows}, so a release followed by an
   * upsert sees the state the release left behind.
   *
   * @param rows the stored rows the repository answers from
   */
  private void stubRepositoryOver(List<GameItem> rows) {
    stubFindersOver(rows);
    when(gameItemRepository.save(any(GameItem.class))).thenAnswer(inv -> inv.getArgument(0));
    lenient()
        .when(gameItemRepository.saveAndFlush(any(GameItem.class)))
        .thenAnswer(inv -> inv.getArgument(0));
  }

  private void stubFindersOver(List<GameItem> rows) {
    when(gameItemRepository.findByUexItemId(anyInt()))
        .thenAnswer(inv ->
            rows.stream()
                .filter(r -> Integer.valueOf(inv.<Integer>getArgument(0)).equals(r.getUexItemId()))
                .findFirst());
    lenient()
        .when(gameItemRepository.findByExternalUuid(any()))
        .thenAnswer(inv ->
            rows.stream().filter(r -> inv.getArgument(0).equals(r.getExternalUuid())).findFirst());
  }

  private static GameItemRepository.ExternalUuidRef uuidRef(int uexItemId, UUID externalUuid) {
    return new GameItemRepository.ExternalUuidRef() {
      @Override
      public Integer getUexItemId() {
        return uexItemId;
      }

      @Override
      public UUID getExternalUuid() {
        return externalUuid;
      }
    };
  }

  private UexCategory newCategory(String section, String name) {
    UexCategory c = new UexCategory();
    c.setSection(section);
    c.setName(name);
    return c;
  }

  /**
   * Runs {@link UexItemSyncService#syncItems()} with the service's logger at DEBUG.
   *
   * @return every event the service logged during the run
   */
  private List<ILoggingEvent> syncItemsCapturingLog() {
    Logger serviceLog = (Logger) LoggerFactory.getLogger(UexItemSyncService.class);
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    serviceLog.addAppender(appender);
    Level previous = serviceLog.getLevel();
    serviceLog.setLevel(Level.DEBUG);
    try {
      service.syncItems();
    } finally {
      serviceLog.setLevel(previous);
      serviceLog.detachAppender(appender);
    }
    return appender.list;
  }

  /**
   * Wraps the given item DTOs as a normal, complete {@code 200} fetch result — the shape {@link
   * UexClient#getItemsForCategory(int)} returns for a fresh response.
   *
   * @param items the DTOs the category returns (none = an empty-200 response)
   * @return a {@link UexClient.FetchResult} carrying the items
   */
  private static UexClient.FetchResult<UexItemDto> fetched(UexItemDto... items) {
    return UexClient.FetchResult.of(List.of(items));
  }

  /**
   * Returns a swallowed-failure result of {@link UexClient#getItemsForCategory(int)}: empty data,
   * {@code complete = false}.
   *
   * @return an empty {@link UexClient.FetchResult} flagged incomplete
   */
  private static UexClient.FetchResult<UexItemDto> failed() {
    return UexClient.FetchResult.partial(List.of());
  }

  private UexItemDto helmetDto(int id, String name, String uuid, UexCategory cat) {
    return new UexItemDto(
        id,
        0,
        cat.getId() == null ? 3 : cat.getId(),
        1,
        0,
        name,
        name.toLowerCase().replace(' ', '-'),
        uuid,
        "1",
        null,
        null,
        0,
        null,
        cat.getSection(),
        cat.getName(),
        "Roberts Space Industries",
        null,
        null,
        0,
        0,
        0,
        0,
        0,
        "4.8.0-LIVE",
        0L,
        0L,
        null);
  }
}
