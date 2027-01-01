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
import static de.greluc.krt.profit.basetool.backend.service.UexRefs.pair;
import static de.greluc.krt.profit.basetool.backend.service.UexRefs.ref;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialPrice;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Terminal;
import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TradeCatalogueChangedEvent;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.LiveGameVersion;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.LiveGameVersionCheck;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.LiveGameVersions;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MasterDataCacheEvictionService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MaterialPriceRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.MaterialRedirectRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncChunkWriter;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncFinding;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncReportService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.SyncRunProgress;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.TerminalRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.TradePriceReports;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.UexClient;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.UexCommodityPriceSyncService;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexCommodityPriceDto;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

/**
 * Unit tests for {@link UexCommodityPriceSyncService}: each listed price becomes the row of its
 * commodity and terminal, and a run that is incomplete keeps the prices it did not see
 * (REQ-TRADE-002).
 */
@ExtendWith(MockitoExtension.class)
class UexCommodityPriceSyncServiceTest {

  @Mock private UexClient uexClient;

  @Mock private MaterialRepository materialRepository;

  @Mock private MaterialPriceRepository materialPriceRepository;

  @Mock private TerminalRepository terminalRepository;

  @Mock private MaterialRedirectRepository redirects;

  /** A real chunk writer, so the rows are actually written through its callbacks (BE-PERF-09). */
  @Spy
  private SyncChunkWriter chunkWriter =
      new SyncChunkWriter(new RecordingTransactionManager(), new SyncRunProgress());

  @Mock private SyncReportService reports;

  @Mock private MasterDataCacheEvictionService caches;

  @Mock private TradePriceReports priceReports;

  @Mock private LiveGameVersionCheck versionCheck;

  @Mock private LiveGameVersions liveVersions;

  @Mock private ApplicationEventPublisher events;

  @InjectMocks private UexCommodityPriceSyncService priceSync;

  @BeforeEach
  void setUp() {
    lenient().when(liveVersions.current()).thenReturn(LiveGameVersion.UNKNOWN);
  }

  @Test
  void shouldProcessCommodityDtoAndCreateNewMaterialAndLocation() {
    UexCommodityPriceDto dto =
        UexCommodityPriceDto.builder()
            .idCommodity(1)
            .commodityName("Laranite")
            .idTerminal(10)
            .terminalName("Area18")
            .priceBuy(BigDecimal.valueOf(25.5))
            .priceSell(BigDecimal.valueOf(30.0))
            .build();

    when(uexClient.getCommoditiesPricesAll()).thenReturn(fetched(List.of(dto)));
    when(materialRepository.findUexCommodityRefs()).thenReturn(List.of());
    when(materialRepository.findByIdCommodity(1)).thenReturn(Optional.empty());
    when(materialRepository.findByName("Laranite")).thenReturn(Optional.empty());

    Material savedMaterial = new Material();
    savedMaterial.setId(UUID.randomUUID());
    when(materialRepository.save(any(Material.class))).thenReturn(savedMaterial);

    Terminal mockTerminal = new Terminal();
    mockTerminal.setId(UUID.randomUUID());
    mockTerminal.setIdTerminal(10);
    mockTerminal.setCityName("Area18");
    when(terminalRepository.findUexTerminalRefs())
        .thenReturn(List.of(ref(10, mockTerminal.getId())));
    when(materialPriceRepository.findPriceKeyRefs()).thenReturn(List.of());
    stubPriceSaveAssignsId();

    priceSync.syncCommodityPrices();

    ArgumentCaptor<MaterialPrice> priceCaptor = ArgumentCaptor.forClass(MaterialPrice.class);
    verify(materialPriceRepository).save(priceCaptor.capture());

    MaterialPrice savedPrice = priceCaptor.getValue();
    assertEquals(BigDecimal.valueOf(25.5), savedPrice.getPriceBuy());
    assertEquals(BigDecimal.valueOf(30.0), savedPrice.getPriceSell());
  }

  @Test
  void
      aMergedListingsPrice_goesToTheMaterialItWasMergedInto_unlessItsOwnListingPricesTheTerminal() {
    UUID fireworks = UUID.randomUUID();
    UUID shared = UUID.randomUUID();
    UUID twinOnly = UUID.randomUUID();
    List<UexCommodityPriceDto> prices =
        List.of(price(30, 10, "1"), price(54, 10, "4761"), price(54, 11, "4900"));
    when(uexClient.getCommoditiesPricesAll()).thenReturn(fetched(prices));
    when(materialRepository.findUexCommodityRefs()).thenReturn(List.of(ref(30, fireworks)));
    when(redirects.findMergedUexCommodityRefs()).thenReturn(List.of(ref(54, fireworks)));
    when(terminalRepository.findUexTerminalRefs())
        .thenReturn(List.of(ref(10, shared), ref(11, twinOnly)));
    when(materialPriceRepository.findPriceKeyRefs()).thenReturn(List.of());
    stubPriceSaveAssignsId();

    priceSync.syncCommodityPrices();

    ArgumentCaptor<MaterialPrice> saved = ArgumentCaptor.forClass(MaterialPrice.class);
    verify(materialPriceRepository, times(2)).save(saved.capture());
    assertEquals(
        List.of(new BigDecimal("1"), new BigDecimal("4900")),
        saved.getAllValues().stream().map(MaterialPrice::getPriceSell).sorted().toList());
    verify(materialRepository, never()).findByIdCommodity(any());
  }

  @Test
  void priceSync_updatesExistingPriceRow_inPlace() {
    UUID materialId = UUID.randomUUID();
    UUID terminalId = UUID.randomUUID();
    UUID priceId = UUID.randomUUID();
    Material material = new Material();
    material.setId(materialId);
    material.setIdCommodity(1);
    Terminal terminal = new Terminal();
    terminal.setId(terminalId);
    terminal.setIdTerminal(42);

    MaterialPrice existing = new MaterialPrice();
    existing.setId(priceId);
    existing.setMaterial(material);
    existing.setTerminal(terminal);
    existing.setPriceBuy(new BigDecimal("10"));
    existing.setVersion(2L);

    UexCommodityPriceDto fresh =
        new UexCommodityPriceDto(
            1,
            "Gold",
            42,
            "term",
            new BigDecimal("99.00"),
            new BigDecimal("111.00"),
            100L,
            50L,
            0L,
            new BigDecimal("98.50"),
            new BigDecimal("110.25"),
            90L,
            45L,
            12L,
            "1,2,4,8",
            1,
            6,
            1700000100L);

    when(uexClient.getCommoditiesPricesAll()).thenReturn(fetched(List.of(fresh)));
    when(materialRepository.findUexCommodityRefs()).thenReturn(List.of(ref(1, materialId)));
    when(terminalRepository.findUexTerminalRefs()).thenReturn(List.of(ref(42, terminalId)));
    when(materialPriceRepository.findPriceKeyRefs())
        .thenReturn(List.of(pair(materialId, terminalId, priceId)));
    when(materialPriceRepository.lockForObservation(List.of(priceId)))
        .thenReturn(List.of(existing));
    when(materialPriceRepository.save(any(MaterialPrice.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    priceSync.syncCommodityPrices();

    ArgumentCaptor<MaterialPrice> cap = ArgumentCaptor.forClass(MaterialPrice.class);
    verify(materialPriceRepository).save(cap.capture());
    assertSame(existing, cap.getValue());
    assertEquals(priceId, cap.getValue().getId());
    assertEquals(
        2L, cap.getValue().getVersion(), "Version must remain — JPA owns optimistic locking");
    assertEquals(new BigDecimal("99.00"), cap.getValue().getPriceBuy());
    assertEquals(1, cap.getValue().getInventoryGradeBuy(), "out of stock stays grade 1");
    assertEquals(6, cap.getValue().getInventoryGradeSell(), "the sell grade is kept as reported");
    assertEquals(Instant.ofEpochSecond(1700000100L), cap.getValue().getDateModified());
    assertEquals(new BigDecimal("98.50"), cap.getValue().getPriceBuyAvg());
    assertEquals(new BigDecimal("110.25"), cap.getValue().getPriceSellAvg());
    assertEquals(90L, cap.getValue().getScuBuyAvg());
    assertEquals(45L, cap.getValue().getScuSellAvg());
    assertEquals(12L, cap.getValue().getScuSellStockAvg());
    assertEquals(List.of(1, 2, 4, 8), cap.getValue().getContainerSizes());
    verify(materialRepository, never()).findByIdCommodity(any());
    verify(terminalRepository, never()).findByIdTerminal(any());
    verify(materialPriceRepository, never()).findByMaterialIdAndTerminalId(any(), any());
  }

  @Test
  void priceSync_skipsRow_whenTerminalUnknown() {
    UexCommodityPriceDto orphan =
        new UexCommodityPriceDto(
            1,
            "X",
            9999,
            "Unknown",
            BigDecimal.ONE,
            BigDecimal.ONE,
            0L,
            0L,
            0L,
            null,
            null,
            null,
            null,
            null,
            null,
            0,
            0,
            1L);

    when(uexClient.getCommoditiesPricesAll()).thenReturn(fetched(List.of(orphan)));
    when(materialRepository.findUexCommodityRefs()).thenReturn(List.of(ref(1, UUID.randomUUID())));
    when(terminalRepository.findUexTerminalRefs()).thenReturn(List.of());
    when(materialPriceRepository.findPriceKeyRefs()).thenReturn(List.of());

    priceSync.syncCommodityPrices();

    verify(materialPriceRepository, never()).save(any());
  }

  @Test
  void priceSync_skipsRow_whenIdCommodityOrIdTerminalMissing() {
    UexCommodityPriceDto noCommodity =
        new UexCommodityPriceDto(
            null,
            "X",
            1,
            "T",
            BigDecimal.ONE,
            BigDecimal.ONE,
            0L,
            0L,
            0L,
            null,
            null,
            null,
            null,
            null,
            null,
            0,
            0,
            0L);
    UexCommodityPriceDto noTerminal =
        new UexCommodityPriceDto(
            1,
            "X",
            null,
            "T",
            BigDecimal.ONE,
            BigDecimal.ONE,
            0L,
            0L,
            0L,
            null,
            null,
            null,
            null,
            null,
            null,
            0,
            0,
            0L);
    when(uexClient.getCommoditiesPricesAll()).thenReturn(fetched(List.of(noCommodity, noTerminal)));

    priceSync.syncCommodityPrices();

    verify(materialPriceRepository, never()).save(any());
  }

  @Test
  void priceSync_createsPlaceholderMaterial_whenIdAndNameUnknown() {
    UUID terminalId = UUID.randomUUID();
    Terminal terminal = new Terminal();
    terminal.setId(terminalId);
    terminal.setIdTerminal(7);

    UexCommodityPriceDto payload =
        new UexCommodityPriceDto(
            123,
            "NewStuff",
            7,
            "Terminal",
            BigDecimal.TEN,
            BigDecimal.TEN,
            1L,
            1L,
            1L,
            null,
            null,
            null,
            null,
            null,
            null,
            1,
            1,
            1L);

    when(uexClient.getCommoditiesPricesAll()).thenReturn(fetched(List.of(payload)));
    when(materialRepository.findUexCommodityRefs()).thenReturn(List.of());
    when(terminalRepository.findUexTerminalRefs()).thenReturn(List.of(ref(7, terminalId)));
    when(materialPriceRepository.findPriceKeyRefs()).thenReturn(List.of());
    when(materialRepository.findByIdCommodity(123)).thenReturn(Optional.empty());
    when(materialRepository.findByName("NewStuff")).thenReturn(Optional.empty());
    when(materialRepository.save(any(Material.class)))
        .thenAnswer(invocation -> {
          Material m = invocation.getArgument(0);
          if (m.getId() == null) {
            m.setId(UUID.randomUUID());
          }
          return m;
        });
    stubPriceSaveAssignsId();

    priceSync.syncCommodityPrices();

    ArgumentCaptor<Material> matCap = ArgumentCaptor.forClass(Material.class);
    verify(materialRepository).save(matCap.capture());
    assertEquals(123, matCap.getValue().getIdCommodity());
    assertEquals("NewStuff", matCap.getValue().getName());
    assertEquals(
        MaterialType.NO_REFINE,
        matCap.getValue().getType(),
        "Placeholder materials default to NO_REFINE");

    verify(materialPriceRepository).save(any(MaterialPrice.class));
    verify(materialRepository).getReferenceById(matCap.getValue().getId());
  }

  @Test
  void priceSync_isolatesAFailingRow_andTheOtherRowStillCommits() {
    UexCommodityPriceDto bad =
        new UexCommodityPriceDto(
            1,
            "A",
            1,
            "T1",
            BigDecimal.ONE,
            BigDecimal.ONE,
            0L,
            0L,
            0L,
            null,
            null,
            null,
            null,
            null,
            null,
            0,
            0,
            1L);
    UexCommodityPriceDto good =
        new UexCommodityPriceDto(
            2,
            "B",
            2,
            "T2",
            BigDecimal.ONE,
            BigDecimal.ONE,
            0L,
            0L,
            0L,
            null,
            null,
            null,
            null,
            null,
            null,
            0,
            0,
            1L);
    UUID m1 = UUID.randomUUID();
    UUID m2 = UUID.randomUUID();
    Material badMaterial = new Material();
    badMaterial.setId(m1);

    when(uexClient.getCommoditiesPricesAll()).thenReturn(fetched(List.of(bad, good)));
    when(materialRepository.findUexCommodityRefs()).thenReturn(List.of(ref(1, m1), ref(2, m2)));
    when(terminalRepository.findUexTerminalRefs())
        .thenReturn(List.of(ref(1, UUID.randomUUID()), ref(2, UUID.randomUUID())));
    when(materialPriceRepository.findPriceKeyRefs()).thenReturn(List.of());
    when(materialRepository.getReferenceById(m1)).thenReturn(badMaterial);
    when(materialPriceRepository.save(any()))
        .thenAnswer(invocation -> {
          MaterialPrice mp = invocation.getArgument(0);
          if (mp.getMaterial() == badMaterial) {
            throw new RuntimeException("row refused");
          }
          mp.setId(UUID.randomUUID());
          return mp;
        });

    assertDoesNotThrow(() -> priceSync.syncCommodityPrices());

    verify(materialPriceRepository, times(3)).save(any());
    verify(materialPriceRepository, never()).findIdsWithLivePrices();
  }

  @Test
  void nonemptyPartialPriceFeed_doesNotClearUnseenPrices() {
    UexCommodityPriceDto dto =
        UexCommodityPriceDto.builder()
            .idCommodity(1)
            .idTerminal(1)
            .commodityName("Gold")
            .priceBuy(BigDecimal.ONE)
            .build();
    when(uexClient.getCommoditiesPricesAll())
        .thenReturn(UexClient.FetchResult.partial(List.of(dto)));
    when(materialRepository.findUexCommodityRefs()).thenReturn(List.of(ref(1, UUID.randomUUID())));
    when(terminalRepository.findUexTerminalRefs()).thenReturn(List.of(ref(1, UUID.randomUUID())));
    when(materialPriceRepository.findPriceKeyRefs()).thenReturn(List.of());
    stubPriceSaveAssignsId();

    priceSync.syncCommodityPrices();

    verify(materialPriceRepository).save(any());
    verify(materialPriceRepository, never()).findIdsWithLivePrices();
    verify(materialPriceRepository, never()).clearPricesByIds(any());
  }

  @Test
  void priceSync_clearsStaleRows_passingExactlyTheSeenIdsToTheRepository() {
    UUID materialId = UUID.randomUUID();
    UUID terminalId = UUID.randomUUID();
    UUID assignedPriceId = UUID.randomUUID();
    UUID stalePriceId = UUID.randomUUID();

    UexCommodityPriceDto dto =
        new UexCommodityPriceDto(
            1,
            "Gold",
            1,
            "T1",
            new BigDecimal("10"),
            new BigDecimal("20"),
            1L,
            1L,
            1L,
            null,
            null,
            null,
            null,
            null,
            null,
            1,
            1,
            1L);

    when(uexClient.getCommoditiesPricesAll()).thenReturn(fetched(List.of(dto)));
    when(materialRepository.findUexCommodityRefs()).thenReturn(List.of(ref(1, materialId)));
    when(terminalRepository.findUexTerminalRefs()).thenReturn(List.of(ref(1, terminalId)));
    when(materialPriceRepository.findPriceKeyRefs()).thenReturn(List.of());
    when(materialPriceRepository.save(any(MaterialPrice.class)))
        .thenAnswer(invocation -> {
          MaterialPrice mp = invocation.getArgument(0);
          mp.setId(assignedPriceId);
          return mp;
        });
    when(materialPriceRepository.findIdsWithLivePrices())
        .thenReturn(List.of(assignedPriceId, stalePriceId));

    priceSync.syncCommodityPrices();

    ArgumentCaptor<Collection<UUID>> idsCap = ArgumentCaptor.captor();
    verify(materialPriceRepository).clearPricesByIds(idsCap.capture());
    assertEquals(Set.of(stalePriceId), Set.copyOf(idsCap.getValue()));
  }

  @Test
  void aRowOfAnUnknownTerminal_isSkippedAndNamed_andTheVanishedPricesAreCleared() {
    UUID run = UUID.randomUUID();
    UUID stored = UUID.randomUUID();
    UUID vanished = UUID.randomUUID();
    when(uexClient.getCommoditiesPricesAll())
        .thenReturn(fetched(List.of(price(1, 10, "5"), price(1, 9999, "6"), price(2, 9999, "7"))));
    when(materialRepository.findUexCommodityRefs())
        .thenReturn(List.of(ref(1, UUID.randomUUID()), ref(2, UUID.randomUUID())));
    when(terminalRepository.findUexTerminalRefs()).thenReturn(List.of(ref(10, UUID.randomUUID())));
    when(materialPriceRepository.save(any(MaterialPrice.class)))
        .thenAnswer(invocation -> {
          MaterialPrice saved = invocation.getArgument(0);
          saved.setId(stored);
          return saved;
        });
    when(materialPriceRepository.findIdsWithLivePrices()).thenReturn(List.of(stored, vanished));
    when(reports.beginRun()).thenReturn(run);

    assertEquals(1, priceSync.syncCommodityPrices());

    ArgumentCaptor<Collection<UUID>> cleared = ArgumentCaptor.captor();
    verify(materialPriceRepository).clearPricesByIds(cleared.capture());
    assertEquals(Set.of(vanished), Set.copyOf(cleared.getValue()));
    verify(chunkWriter).recordSweep(true);
    verify(chunkWriter, never()).recordSweep(false);
    verify(reports)
        .replaceUexFindings(
            run,
            SyncEventType.UNKNOWN_TERMINAL,
            "commodity_price",
            List.of(new SyncFinding("Terminal 9999", "terminal=9999;prices=2")));
  }

  @Test
  void aRunThatKnowsEveryTerminal_dropsTheFindingsOfTheLastOne() {
    when(uexClient.getCommoditiesPricesAll()).thenReturn(fetched(List.of(price(1, 10, "5"))));
    when(materialRepository.findUexCommodityRefs()).thenReturn(List.of(ref(1, UUID.randomUUID())));
    when(terminalRepository.findUexTerminalRefs()).thenReturn(List.of(ref(10, UUID.randomUUID())));
    stubPriceSaveAssignsId();

    priceSync.syncCommodityPrices();

    verify(reports)
        .replaceUexFindings(
            any(), eq(SyncEventType.UNKNOWN_TERMINAL), eq("commodity_price"), eq(List.of()));
  }

  @Test
  void priceSync_skipsStaleCleanup_whenEveryRowFailsAndSeenSetIsEmpty() {
    UexCommodityPriceDto orphan =
        new UexCommodityPriceDto(
            1,
            "X",
            9999,
            "Unknown",
            BigDecimal.ONE,
            BigDecimal.ONE,
            0L,
            0L,
            0L,
            null,
            null,
            null,
            null,
            null,
            null,
            0,
            0,
            1L);

    when(uexClient.getCommoditiesPricesAll()).thenReturn(fetched(List.of(orphan)));
    when(materialRepository.findUexCommodityRefs()).thenReturn(List.of(ref(1, UUID.randomUUID())));
    when(terminalRepository.findUexTerminalRefs()).thenReturn(List.of());
    when(materialPriceRepository.findPriceKeyRefs()).thenReturn(List.of());

    priceSync.syncCommodityPrices();

    verify(materialPriceRepository, never()).findIdsWithLivePrices();
    verify(materialPriceRepository, never()).clearPricesByIds(any());
  }

  @Test
  void aRun_countsTheStoredRowsAndClearsTheMaterialCachesBeforeItAnnouncesThem() {
    when(uexClient.getCommoditiesPricesAll())
        .thenReturn(fetched(List.of(price(1, 10, "5"), price(1, 11, "6"))));
    when(materialRepository.findUexCommodityRefs()).thenReturn(List.of(ref(1, UUID.randomUUID())));
    when(terminalRepository.findUexTerminalRefs())
        .thenReturn(List.of(ref(10, UUID.randomUUID()), ref(11, UUID.randomUUID())));
    when(materialPriceRepository.findPriceKeyRefs()).thenReturn(List.of());
    stubPriceSaveAssignsId();

    assertEquals(2, priceSync.syncCommodityPrices());

    var order = inOrder(materialPriceRepository, events, caches);
    order.verify(materialPriceRepository, times(2)).save(any());
    order.verify(caches).evictUexPricedMasterData();
    order.verify(events).publishEvent(new TradeCatalogueChangedEvent());
  }

  @Test
  void anEmptyAnswer_keepsEveryStoredPrice() {
    when(uexClient.getCommoditiesPricesAll()).thenReturn(fetched(List.of()));

    assertEquals(0, priceSync.syncCommodityPrices());

    verify(chunkWriter).recordSweep(false);
    verifyNoInteractions(materialPriceRepository, materialRepository, terminalRepository, events);
  }

  @Test
  void aThrownFetch_keepsEveryStoredPrice() {
    when(uexClient.getCommoditiesPricesAll()).thenThrow(new IllegalStateException("UEX 500"));

    assertThrows(IllegalStateException.class, () -> priceSync.syncCommodityPrices());

    verify(caches).evictUexPricedMasterData();
    verifyNoInteractions(materialPriceRepository, materialRepository, terminalRepository, events);
  }

  /**
   * Stubs {@link MaterialPriceRepository#save} to assign a fresh UUID to any transient {@link
   * MaterialPrice}, as the price upsert reads the saved id.
   */
  private void stubPriceSaveAssignsId() {
    when(materialPriceRepository.save(any(MaterialPrice.class)))
        .thenAnswer(invocation -> {
          MaterialPrice mp = invocation.getArgument(0);
          if (mp.getId() == null) {
            mp.setId(UUID.randomUUID());
          }
          return mp;
        });
  }

  private static UexCommodityPriceDto price(int commodity, int terminal, String sell) {
    return UexCommodityPriceDto.builder()
        .idCommodity(commodity)
        .commodityName("Commodity " + commodity)
        .idTerminal(terminal)
        .terminalName("Terminal " + terminal)
        .priceSell(new BigDecimal(sell))
        .build();
  }
}
