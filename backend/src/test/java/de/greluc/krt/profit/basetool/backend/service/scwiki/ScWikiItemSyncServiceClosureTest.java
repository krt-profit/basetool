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
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueMetricNames;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStat;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipComponentClass;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.GameItemStatWriter;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ItemClassResolver;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ItemReconciliationService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ItemSelectabilityAnnouncer;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ManufacturerRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ManufacturerScwikiIdentityRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ScWikiClient;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ScWikiItemFieldWriter;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ScWikiItemStatFollowUp;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ScWikiItemSyncService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.ScWikiProperties;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SourceIdentityMismatchException;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncReportService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.scwiki.ScWikiDimensionDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.scwiki.ScWikiItemDto;
import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Unit tests for {@link ScWikiItemSyncService} — the R4 closure-mode item fill. */
@ExtendWith(MockitoExtension.class)
class ScWikiItemSyncServiceClosureTest {

  @Mock private ScWikiClient scWikiClient;
  @Mock private GameItemRepository gameItemRepository;
  @Mock private BlueprintRepository blueprintRepository;
  @Mock private ManufacturerRepository manufacturerRepository;
  @Mock private ManufacturerScwikiIdentityRepository manufacturerIdentityRepository;
  @Mock private SyncReportService syncReportService;
  @Mock private ItemReconciliationService itemReconciliationService;
  @Mock private GameItemStatRepository gameItemStatRepository;
  @Mock private ObjectProvider<ScWikiItemSyncService> self;

  /**
   * Real registry rather than a mock: {@code @InjectMocks} cannot wire a plain {@code
   * MeterRegistry}, and the sweep-stand-down assertions read counter values back out of it.
   */
  private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();

  private ScWikiProperties properties;

  /** The configured keys, relative to the record's prefix; {@link #rebuild()} binds them. */
  private final Map<String, Object> config = new HashMap<>();

  private ScWikiItemSyncService service;

  @BeforeEach
  void setUp() {
    lenient().when(gameItemRepository.findBySourceUuid(any())).thenCallRealMethod();
    config.putAll(Map.of("item-sync-enabled", true));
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
        new ScWikiItemSyncService(
            scWikiClient,
            properties,
            gameItemRepository,
            blueprintRepository,
            manufacturerRepository,
            manufacturerIdentityRepository,
            syncReportService,
            new GameItemStatWriter(gameItemStatRepository, syncReportService),
            new ScWikiItemStatFollowUp(
                scWikiClient, properties, gameItemStatRepository, syncReportService),
            itemReconciliationService,
            new ScWikiItemFieldWriter(new ItemClassResolver(meterRegistry), syncReportService),
            mock(ItemSelectabilityAnnouncer.class),
            meterRegistry,
            self);
    lenient().when(self.getObject()).thenReturn(service);
  }

  @Test
  void fillClosureItem_storesTheStatBaseValuesOfACraftableItem() {
    UUID uuid = UUID.fromString("26838ca7-418a-47d2-8429-7339ebbb8993");
    GameItem existing = new GameItem();
    existing.setId(UUID.randomUUID());
    existing.setExternalUuid(uuid);
    existing.setSourceSystems(GameItemSourceSystem.BOTH);
    when(gameItemRepository.findByExternalUuid(uuid)).thenReturn(Optional.of(existing));
    when(gameItemStatRepository.findByGameItemId(existing.getId())).thenReturn(List.of());
    ScWikiItemDto dto =
        JsonMapper.builder()
            .build()
            .readValue(
                "{\"uuid\":\""
                    + uuid
                    + "\",\"name\":\"Omnisky III Cannon\",\"is_craftable\":true,"
                    + "\"durability\":{\"health\":550}}",
                ScWikiItemDto.class);

    service.fillClosureItemWithinTransaction(UUID.randomUUID(), uuid, dto, Instant.now());

    ArgumentCaptor<GameItemStat> stat = ArgumentCaptor.forClass(GameItemStat.class);
    verify(gameItemStatRepository).save(stat.capture());
    assertEquals(BlueprintStatProperty.HEALTH_MAX_HEALTH, stat.getValue().getProperty());
    assertEquals(550.0, stat.getValue().getBaseValue());
    assertSame(existing, stat.getValue().getGameItem());
  }

  @Test
  void fillClosureItem_fillsTheRowTheP4kSeededUnderTheSameGuid() {
    UUID guid = UUID.randomUUID();
    GameItem seeded = new GameItem();
    seeded.setId(UUID.randomUUID());
    seeded.setP4kUuid(guid);
    seeded.setName("P4K Seeded Item");
    seeded.setSourceSystems(GameItemSourceSystem.P4K);
    when(gameItemRepository.findByP4kUuidAndExternalUuidIsNull(guid))
        .thenReturn(Optional.of(seeded));
    ScWikiItemDto dto =
        JsonMapper.builder()
            .build()
            .readValue(
                "{\"uuid\":\"" + guid + "\",\"name\":\"P4K Seeded Item\"}", ScWikiItemDto.class);

    ScWikiItemSyncService.ClosureOutcome outcome =
        service.fillClosureItemWithinTransaction(UUID.randomUUID(), guid, dto, Instant.now());

    assertEquals(ScWikiItemSyncService.ClosureOutcome.FILLED, outcome);
    verify(gameItemRepository).save(seeded);
    assertEquals(guid, seeded.getExternalUuid());
    assertEquals(GameItemSourceSystem.P4K, seeded.getSourceSystems());
  }

  @Test
  void fillClosureItem_namesANewRowByItsGuid_whenTheWikiNameIsAGameMarker() {
    UUID guid = UUID.randomUUID();
    ScWikiItemDto dto =
        JsonMapper.builder()
            .build()
            .readValue("{\"uuid\":\"" + guid + "\",\"name\":\"PLACEHOLDER\"}", ScWikiItemDto.class);

    ScWikiItemSyncService.ClosureOutcome outcome =
        service.fillClosureItemWithinTransaction(UUID.randomUUID(), guid, dto, Instant.now());

    assertEquals(ScWikiItemSyncService.ClosureOutcome.CREATED, outcome);
    ArgumentCaptor<GameItem> created = ArgumentCaptor.forClass(GameItem.class);
    verify(gameItemRepository).save(created.capture());
    assertEquals(guid.toString(), created.getValue().getName());
  }

  @Test
  void fillClosureItem_rejectsAnotherAssetsPayloadBeforeAnyReadOrWrite() {
    UUID requested = UUID.randomUUID();
    UUID served = UUID.randomUUID();

    SourceIdentityMismatchException failure =
        assertThrows(
            SourceIdentityMismatchException.class,
            () ->
                service.fillClosureItemWithinTransaction(
                    UUID.randomUUID(), requested, itemDto(served), Instant.now()));

    assertEquals(requested, failure.getRequestedUuid());
    assertEquals(served, failure.getServedUuid());
    verifyNoInteractions(gameItemRepository, gameItemStatRepository, manufacturerRepository);
  }

  @Test
  void syncItems_rejectsMismatchedMockedDetailAndReportsOneFailedWrite() {
    UUID requested = UUID.randomUUID();
    when(gameItemRepository.findAllExternalUuids()).thenReturn(List.of(requested));
    when(scWikiClient.fetchOneResult(any(), eq(requested), eq(ScWikiItemDto.class), any()))
        .thenReturn(found(itemDto(UUID.randomUUID())));

    assertEquals(0, service.syncItems());

    verify(syncReportService).recordFailed(1);
    verify(syncReportService).recordIncomplete();
    verify(syncReportService)
        .logScwikiEvent(
            any(),
            eq(SyncEventType.SOURCE_IDENTITY_CONFLICT),
            eq("game_item"),
            eq(requested),
            isNull(),
            any());
    verify(syncReportService, never())
        .logScwikiEvent(any(), eq(SyncEventType.WIKI_MISSING), any(), any(), any(), any());
    verify(gameItemRepository, never()).findByExternalUuid(any());
    verify(gameItemRepository, never()).save(any());
    verify(gameItemStatRepository, never()).findByGameItemId(any());
    verify(gameItemStatRepository, never()).save(any());
    verifyNoInteractions(manufacturerRepository);
  }

  @Test
  void syncItems_unavailableDetailDoesNotClaimSourceAbsenceOrDoubleCountFailure() {
    UUID requested = UUID.randomUUID();
    when(gameItemRepository.findAllExternalUuids()).thenReturn(List.of(requested));
    when(scWikiClient.fetchOneResult(any(), eq(requested), eq(ScWikiItemDto.class), any()))
        .thenReturn(new ScWikiClient.DetailResult<>(ScWikiClient.DetailOutcome.UNAVAILABLE, null));

    assertEquals(0, service.syncItems());

    verify(syncReportService, never()).recordFailed(anyLong());
    verify(syncReportService, never())
        .logScwikiEvent(any(), eq(SyncEventType.WIKI_MISSING), any(), any(), any(), any());
    verify(gameItemRepository, never()).save(any());
  }

  @Test
  void syncItems_isNoOp_whenFeatureFlagOff() {
    config.put("item-sync-enabled", false);
    rebuild();

    int written = service.syncItems();

    verifyNoInteractions(scWikiClient, gameItemRepository, blueprintRepository);
    assertEquals(0, written, "a disabled item sync must report zero written rows");
  }

  @Test
  void syncItems_pullsOnlyExistingUuidsPlusBlueprintRefs_neverEnumeratesFullList() {
    UUID a = UUID.randomUUID();
    UUID b = UUID.randomUUID();
    when(gameItemRepository.findAllExternalUuids()).thenReturn(List.of(a));
    when(blueprintRepository.findReferencedItemUuids()).thenReturn(List.of(b));
    when(scWikiClient.fetchOneResult(any(), any(), eq(ScWikiItemDto.class), any()))
        .thenReturn(new ScWikiClient.DetailResult<>(ScWikiClient.DetailOutcome.MISSING, null));

    service.syncItems();

    verify(scWikiClient).fetchOneResult(eq("/api/items"), eq(a), eq(ScWikiItemDto.class), any());
    verify(scWikiClient).fetchOneResult(eq("/api/items"), eq(b), eq(ScWikiItemDto.class), any());
    verify(scWikiClient, never()).fetchAllPagesResult(any(), any(), any());
  }

  @Test
  void syncItems_fillsWikiColumnsAndFlipsUexOnlyToBoth() {
    UUID uuid = UUID.randomUUID();
    GameItem existing = new GameItem();
    existing.setId(UUID.randomUUID());
    existing.setExternalUuid(uuid);
    existing.setName("Venture Helmet");
    existing.setKind(GameItemKind.ARMOR);
    existing.setSourceSystems(GameItemSourceSystem.UEX_ONLY);

    ScWikiItemDto dto =
        new ScWikiItemDto(
            uuid,
            "venture-helmet-white-2",
            "Venture Helmet White",
            "rsi_explorer_helmet",
            "FPS.Armor.Helmet",
            "Helmet",
            "Char_Armor",
            "Armor",
            "Helmet",
            "Helmet",
            "1",
            "A",
            null,
            "common",
            2.5,
            new ScWikiDimensionDto(0.3, 0.4, 0.35),
            null,
            Map.of("en_EN", "An explorer helmet.", "de_DE", "Ein Forscherhelm."),
            true,
            false,
            "4.8.0-LIVE",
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
            null,
            null,
            null,
            null,
            null);

    when(gameItemRepository.findAllExternalUuids()).thenReturn(List.of(uuid));
    when(blueprintRepository.findReferencedItemUuids()).thenReturn(List.of());
    when(scWikiClient.fetchOneResult(eq("/api/items"), eq(uuid), eq(ScWikiItemDto.class), any()))
        .thenReturn(found(dto));
    when(gameItemRepository.findByExternalUuid(uuid)).thenReturn(Optional.of(existing));
    when(gameItemRepository.save(any(GameItem.class))).thenAnswer(inv -> inv.getArgument(0));

    int written = service.syncItems();

    assertEquals(1, written, "filling one existing row must report one written row");
    ArgumentCaptor<GameItem> saved = ArgumentCaptor.forClass(GameItem.class);
    verify(gameItemRepository).save(saved.capture());
    GameItem result = saved.getValue();
    assertEquals(GameItemSourceSystem.BOTH, result.getSourceSystems());
    assertEquals("venture-helmet-white-2", result.getScwikiSlug());
    assertEquals("FPS.Armor.Helmet", result.getClassification());
    assertEquals(2.5, result.getMass());
    assertEquals(0.3, result.getDimensionX());
    assertEquals(0.4, result.getDimensionY());
    assertEquals(0.35, result.getDimensionZ());
    assertEquals("An explorer helmet.", result.getDescriptionEn());
    assertEquals("Ein Forscherhelm.", result.getDescriptionDe());
    assertEquals(1, result.getSizeClass());
    assertEquals("Venture Helmet White", result.getName(), "the Wiki name leads UEX (REQ-P4K-017)");
    assertEquals(GameItemKind.ARMOR, result.getKind());
  }

  @Test
  void syncItems_createsWikiOnlyRow_forBlueprintRefNotInGameItem() {
    UUID uuid = UUID.randomUUID();
    ScWikiItemDto dto =
        new ScWikiItemDto(
            uuid,
            "hadanite",
            "Hadanite",
            "hadanite_cls",
            "Mineral",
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
            null,
            Map.of("en_EN", "A mineral."),
            false,
            true,
            "4.8",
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
            null,
            null,
            null,
            null,
            null);
    when(gameItemRepository.findAllExternalUuids()).thenReturn(List.of());
    when(blueprintRepository.findReferencedItemUuids()).thenReturn(List.of(uuid));
    when(scWikiClient.fetchOneResult(eq("/api/items"), eq(uuid), eq(ScWikiItemDto.class), any()))
        .thenReturn(found(dto));
    when(gameItemRepository.findByExternalUuid(uuid)).thenReturn(Optional.empty());
    when(gameItemRepository.save(any(GameItem.class))).thenAnswer(inv -> inv.getArgument(0));

    service.syncItems();

    ArgumentCaptor<GameItem> saved = ArgumentCaptor.forClass(GameItem.class);
    verify(gameItemRepository).save(saved.capture());
    GameItem created = saved.getValue();
    assertEquals(uuid, created.getExternalUuid());
    assertEquals("Hadanite", created.getName());
    assertEquals(GameItemKind.GENERIC, created.getKind());
    assertEquals(GameItemSourceSystem.WIKI_ONLY, created.getSourceSystems());
  }

  @Test
  void syncItems_emitsWikiMissing_onlyForConfirmedNotFound() {
    UUID uuid = UUID.randomUUID();
    when(gameItemRepository.findAllExternalUuids()).thenReturn(List.of(uuid));
    when(blueprintRepository.findReferencedItemUuids()).thenReturn(List.of());
    when(scWikiClient.fetchOneResult(any(), any(), eq(ScWikiItemDto.class), any()))
        .thenReturn(new ScWikiClient.DetailResult<>(ScWikiClient.DetailOutcome.MISSING, null));

    service.syncItems();

    verify(syncReportService)
        .logScwikiEvent(
            any(), eq(SyncEventType.WIKI_MISSING), eq("game_item"), eq(uuid), any(), any());
    verify(gameItemRepository, never()).save(any());
  }

  @Test
  void syncItems_noTargets_isNoOp() {
    when(gameItemRepository.findAllExternalUuids()).thenReturn(List.of());
    when(blueprintRepository.findReferencedItemUuids()).thenReturn(List.of());

    service.syncItems();

    verify(scWikiClient, never()).fetchOneResult(any(), any(), any(), any());
  }

  @Test
  void syncItems_closure_isolatesPerItem_oneDeadlockDoesNotAbortTheRest() {
    UUID deadlocked = UUID.randomUUID();
    UUID firstGood = UUID.randomUUID();
    UUID secondGood = UUID.randomUUID();
    when(gameItemRepository.findAllExternalUuids())
        .thenReturn(List.of(deadlocked, firstGood, secondGood));
    when(blueprintRepository.findReferencedItemUuids()).thenReturn(List.of());
    when(scWikiClient.fetchOneResult(any(), any(), eq(ScWikiItemDto.class), any()))
        .thenAnswer(inv -> found(itemDto(inv.getArgument(1))));
    when(gameItemRepository.findByExternalUuid(any())).thenReturn(Optional.empty());
    when(gameItemRepository.save(any(GameItem.class)))
        .thenAnswer(inv -> {
          GameItem candidate = inv.getArgument(0);
          if (deadlocked.equals(candidate.getExternalUuid())) {
            throw new CannotAcquireLockException(
                "deadlock detected while updating tuple in relation \"game_item\"");
          }
          return candidate;
        });

    service.syncItems();

    verify(gameItemRepository, times(3)).save(any(GameItem.class));
    verify(gameItemRepository).save(argThat(g -> firstGood.equals(g.getExternalUuid())));
    verify(gameItemRepository).save(argThat(g -> secondGood.equals(g.getExternalUuid())));
  }

  @Test
  void syncItems_closure_defersOnOptimisticLock_oneCollisionDoesNotAbortTheRest() {
    UUID collided = UUID.randomUUID();
    UUID firstGood = UUID.randomUUID();
    UUID secondGood = UUID.randomUUID();
    when(gameItemRepository.findAllExternalUuids())
        .thenReturn(List.of(collided, firstGood, secondGood));
    when(blueprintRepository.findReferencedItemUuids()).thenReturn(List.of());
    when(scWikiClient.fetchOneResult(any(), any(), eq(ScWikiItemDto.class), any()))
        .thenAnswer(inv -> found(itemDto(inv.getArgument(1))));
    when(gameItemRepository.findByExternalUuid(any())).thenReturn(Optional.empty());
    when(gameItemRepository.save(any(GameItem.class)))
        .thenAnswer(inv -> {
          GameItem candidate = inv.getArgument(0);
          if (collided.equals(candidate.getExternalUuid())) {
            throw new ObjectOptimisticLockingFailureException(GameItem.class, collided);
          }
          return candidate;
        });

    service.syncItems();

    verify(gameItemRepository, times(3)).save(any(GameItem.class));
    verify(gameItemRepository).save(argThat(g -> firstGood.equals(g.getExternalUuid())));
    verify(gameItemRepository).save(argThat(g -> secondGood.equals(g.getExternalUuid())));
  }

  @Test
  void syncItems_closure_fetchesBeforeOpeningTheWriteTransaction() {
    UUID uuid = UUID.randomUUID();
    when(gameItemRepository.findAllExternalUuids()).thenReturn(List.of(uuid));
    when(blueprintRepository.findReferencedItemUuids()).thenReturn(List.of());
    when(scWikiClient.fetchOneResult(any(), any(), eq(ScWikiItemDto.class), any()))
        .thenReturn(found(itemDto(uuid)));
    when(gameItemRepository.findByExternalUuid(uuid)).thenReturn(Optional.empty());
    when(gameItemRepository.save(any(GameItem.class))).thenAnswer(inv -> inv.getArgument(0));

    service.syncItems();

    InOrder ordered = inOrder(scWikiClient, gameItemRepository);
    ordered
        .verify(scWikiClient)
        .fetchOneResult(eq("/api/items"), eq(uuid), eq(ScWikiItemDto.class), any());
    ordered.verify(gameItemRepository).save(any(GameItem.class));
  }

  @Test
  void fillClosureItemWithinTransaction_opensItsOwnTransaction() throws NoSuchMethodException {
    Transactional tx =
        ScWikiItemSyncService.class
            .getMethod(
                "fillClosureItemWithinTransaction",
                UUID.class,
                UUID.class,
                ScWikiItemDto.class,
                Instant.class)
            .getAnnotation(Transactional.class);

    assertNotNull(tx, "the per-item DB write must be transactional");
    assertEquals(
        Propagation.REQUIRES_NEW,
        tx.propagation(),
        "the per-item write must run in its own transaction so a deadlock isolates to one item");
  }

  @Test
  void fillClosureItem_bindsTheWikiClass() {
    UUID uuid = UUID.randomUUID();
    GameItem existing = existingShield(uuid);
    when(gameItemRepository.findByExternalUuid(uuid)).thenReturn(Optional.of(existing));

    service.fillClosureItemWithinTransaction(
        UUID.randomUUID(), uuid, componentDto(uuid, "1", "A", "Military"), Instant.now());

    assertEquals(ShipComponentClass.MILITARY, existing.getItemClass());
    assertEquals(1, existing.getSizeClass());
    assertEquals("A", existing.getGrade());
    assertEquals(0.0, unknownClassCount(), "a known class must not count as unknown");
  }

  @Test
  void fillClosureItem_storesNoClassAndCounts_whenTheWikiClassIsUnknown() {
    UUID first = UUID.randomUUID();
    UUID second = UUID.randomUUID();
    GameItem firstItem = existingShield(first);
    firstItem.setItemClass(ShipComponentClass.CIVILIAN);
    GameItem secondItem = existingShield(second);
    when(gameItemRepository.findByExternalUuid(first)).thenReturn(Optional.of(firstItem));
    when(gameItemRepository.findByExternalUuid(second)).thenReturn(Optional.of(secondItem));

    ScWikiItemSyncService.ClosureOutcome outcome =
        service.fillClosureItemWithinTransaction(
            UUID.randomUUID(), first, componentDto(first, "1", "A", "Prototype"), Instant.now());
    service.fillClosureItemWithinTransaction(
        UUID.randomUUID(), second, componentDto(second, "2", "B", "Prototype"), Instant.now());

    assertEquals(ScWikiItemSyncService.ClosureOutcome.FILLED, outcome);
    assertNull(firstItem.getItemClass(), "an unknown upstream class is stored as no class");
    assertNull(secondItem.getItemClass());
    assertEquals(2.0, unknownClassCount(), "every item with an unknown class is counted");
  }

  @Test
  void fillClosureItem_keepsStoredSizeGradeAndClass_whenThePayloadOmitsThem() {
    UUID uuid = UUID.randomUUID();
    GameItem existing = existingShield(uuid);
    existing.setSizeClass(1);
    existing.setGrade("A");
    existing.setItemClass(ShipComponentClass.MILITARY);
    when(gameItemRepository.findByExternalUuid(uuid)).thenReturn(Optional.of(existing));

    service.fillClosureItemWithinTransaction(
        UUID.randomUUID(), uuid, componentDto(uuid, null, " ", null), Instant.now());

    assertEquals(1, existing.getSizeClass());
    assertEquals("A", existing.getGrade());
    assertEquals(ShipComponentClass.MILITARY, existing.getItemClass());
    assertEquals(0.0, unknownClassCount(), "an absent class is not an unknown one");
  }

  @Test
  void syncItems_registersTheUnknownClassCounterAtZero() {
    when(gameItemRepository.findAllExternalUuids()).thenReturn(List.of());
    when(blueprintRepository.findReferencedItemUuids()).thenReturn(List.of());

    service.syncItems();

    Counter counter =
        meterRegistry.find(CatalogueMetricNames.CATALOGUE_ITEM_CLASS_UNKNOWN).counter();
    assertNotNull(counter, "an enabled run must register the counter so increase() sees it rise");
    assertEquals(0.0, counter.count());
  }

  private double unknownClassCount() {
    Counter counter =
        meterRegistry.find(CatalogueMetricNames.CATALOGUE_ITEM_CLASS_UNKNOWN).counter();
    return counter == null ? 0.0 : counter.count();
  }

  private static ScWikiClient.DetailResult<ScWikiItemDto> found(ScWikiItemDto dto) {
    return new ScWikiClient.DetailResult<>(ScWikiClient.DetailOutcome.FOUND, dto);
  }

  private static GameItem existingShield(UUID uuid) {
    GameItem item = new GameItem();
    item.setId(UUID.randomUUID());
    item.setExternalUuid(uuid);
    item.setName("FR-66");
    item.setKind(GameItemKind.VEHICLE_ITEM);
    item.setSourceSystems(GameItemSourceSystem.BOTH);
    return item;
  }

  private static ScWikiItemDto componentDto(
      UUID uuid, String size, String grade, String itemClass) {
    return new ScWikiItemDto(
        uuid,
        "fr-66",
        "FR-66",
        "SHLD_GODI_S01_FR66",
        "Ship.Shield",
        "Shield",
        "Shield",
        "Shield",
        "UNDEFINED",
        "Undefined",
        size,
        grade,
        itemClass,
        "common",
        1.0,
        null,
        null,
        Map.of("en_EN", "desc"),
        Boolean.TRUE,
        Boolean.FALSE,
        "4.8.0-LIVE",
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
        null,
        null,
        null,
        null,
        null);
  }

  private static ScWikiItemDto itemDto(UUID uuid) {
    return new ScWikiItemDto(
        uuid,
        "slug-" + uuid,
        "Item " + uuid,
        "class_name",
        "classif",
        "classifLabel",
        "Cargo",
        "typeLabel",
        "subType",
        "subTypeLabel",
        "1",
        "A",
        null,
        "common",
        1.0,
        null,
        null,
        Map.of("en_EN", "desc"),
        Boolean.TRUE,
        Boolean.FALSE,
        "4.8.0-LIVE",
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
        null,
        null,
        null,
        null,
        null);
  }
}
