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

import de.greluc.krt.profit.basetool.backend.catalogue.api.Material;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialPrice;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TradeCatalogueChangedEvent;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexCommodityPriceDto;
import de.greluc.krt.profit.basetool.logging.LogSafe;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores the prices of UEX's commodity-price matrix in {@code material_price} (REQ-TRADE-002).
 *
 * <p>Materials the matrix names but the catalogue lacks are created. A row of an unknown terminal
 * matches no stored price: it is skipped, named in the sync report and leaves the run complete.
 * Rows are written through {@link SyncChunkWriter} with no transaction held across the HTTP call.
 * Rows UEX no longer lists are cleared via {@link MaterialPriceRepository#clearPricesByIds} unless
 * the run was incomplete; an empty feed leaves the stored prices untouched. The prices of a listing
 * a material merge left behind go to the material it was merged into unless that material's own
 * listing prices the same terminal (REQ-DATA-046).
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UexCommodityPriceSyncService {

  /** Maximum length of an upstream commodity name in log lines, logged through {@link LogSafe}. */
  private static final int MAX_NAME_LOG_LENGTH = 64;

  /** The sync report's aggregate of the price run's findings. */
  private static final String REPORT_AGGREGATE = "commodity_price";

  private final UexClient uexClient;
  private final MaterialRepository materialRepository;
  private final MaterialPriceRepository materialPriceRepository;
  private final TerminalRepository terminalRepository;

  /** Writes the rows in short isolated transactions after the fetch. */
  private final SyncChunkWriter chunkWriter;

  /** Knows the UEX commodity ids a material merge left behind (REQ-DATA-046). */
  private final MaterialRedirectRepository redirects;

  private final SyncReportService reports;
  private final MasterDataCacheEvictionService caches;
  private final TradePriceReports priceReports;
  private final LiveGameVersionCheck versionCheck;
  private final LiveGameVersions liveVersions;

  /** Tells the route engine's data about stored prices. */
  private final ApplicationEventPublisher events;

  /**
   * Asks for the live game version, fetches the price matrix and stores it, drops the cached
   * materials and announces stored prices. Belongs into a recorded attempt, which keeps the
   * version; without one the prices are stored all the same. Deliberately holds no transaction: the
   * fetch runs with none open, and each chunk of rows commits on its own.
   *
   * @return the number of price rows stored
   */
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public int syncCommodityPrices() {
    versionCheck.check();
    int stored;
    try {
      stored = storeListedPrices();
    } finally {
      caches.evictUexPricedMasterData();
    }
    if (stored > 0) {
      events.publishEvent(new TradeCatalogueChangedEvent());
    }
    return stored;
  }

  private int storeListedPrices() {
    log.info("Starting synchronization of UEX commodity prices...");
    UexClient.FetchResult<UexCommodityPriceDto> priceFetch = uexClient.getCommoditiesPricesAll();
    List<UexCommodityPriceDto> dtos = priceFetch.data();

    if (dtos.isEmpty()) {
      chunkWriter.recordSweep(false);
      log.warn("No commodity prices received from UEX API; the stored prices stay.");
      return 0;
    }

    List<UexCommodityPriceDto> usable = new ArrayList<>();
    for (UexCommodityPriceDto dto : dtos) {
      if (dto.idCommodity() == null || dto.idTerminal() == null) {
        log.warn(
            "Missing commodity or terminal ID in price DTO (idCommodity={}, idTerminal={},"
                + " name='{}')",
            dto.idCommodity(),
            dto.idTerminal(),
            LogSafe.text(dto.commodityName(), MAX_NAME_LOG_LENGTH));
      } else {
        usable.add(dto);
      }
    }
    chunkWriter.recordSkipped(dtos.size() - usable.size());

    UexMergedListings loaded = chunkWriter.inNewTransaction(this::loadPriceLookups);
    UexMatrixLookups lookups = loaded.lookups();
    createMissingMaterials(usable, lookups);
    reportUnknownTerminals(usable, lookups);
    List<UexCommodityPriceDto> written =
        loaded.withoutListedTwinPrices(
            usable, UexCommodityPriceDto::idCommodity, UexCommodityPriceDto::idTerminal);

    LiveGameVersion live = liveVersions.current();
    SyncChunkWriter.Outcome<UUID> outcome =
        chunkWriter.write(
            written,
            SyncChunkWriter.DEFAULT_CHUNK_SIZE,
            chunk -> writePriceChunk(chunk, lookups, live),
            "commodity price",
            dto ->
                "(idCommodity="
                    + dto.idCommodity()
                    + ", idTerminal="
                    + dto.idTerminal()
                    + ", name='"
                    + LogSafe.text(dto.commodityName(), MAX_NAME_LOG_LENGTH)
                    + "')");
    Set<UUID> seenPriceIds = new HashSet<>(outcome.results());

    boolean cleanupAllowed =
        priceFetch.complete()
            && outcome.failedRows() == 0
            && usable.size() == dtos.size()
            && everyMaterialResolves(usable, lookups);
    if (seenPriceIds.isEmpty() || !cleanupAllowed) {
      chunkWriter.recordSweep(false);
      log.warn(
          "Skipping stale-row cleanup because the commodity-price census or its application"
              + " is incomplete ({} dto(s) received).",
          dtos.size());
    } else {
      int cleared =
          chunkWriter.inNewTransaction(() ->
              StalePriceSweep.clearStale(
                  materialPriceRepository.findIdsWithLivePrices(),
                  seenPriceIds,
                  materialPriceRepository::clearPricesByIds));
      chunkWriter.recordApplied(cleared);
      chunkWriter.recordSweep(true);
      if (cleared > 0) {
        log.info("Cleared prices on {} material_price row(s) no longer returned by UEX.", cleared);
      }
    }

    log.info(
        "Finished synchronization. Processed {} items ({} failed).",
        outcome.results().size(),
        outcome.failedRows());
    return outcome.results().size();
  }

  private static boolean everyMaterialResolves(
      @NotNull List<UexCommodityPriceDto> rows, @NotNull UexMatrixLookups lookups) {
    return rows.stream().allMatch(row -> lookups.parentId(row.idCommodity()) != null);
  }

  /** Names each terminal the catalogue lacks once, in place of those the last run named. */
  private void reportUnknownTerminals(
      @NotNull List<UexCommodityPriceDto> rows, @NotNull UexMatrixLookups lookups) {
    Map<Integer, List<UexCommodityPriceDto>> unknown =
        rows.stream()
            .filter(row -> lookups.terminalId(row.idTerminal()) == null)
            .collect(
                Collectors.groupingBy(
                    UexCommodityPriceDto::idTerminal, TreeMap::new, Collectors.toList()));
    List<SyncFinding> findings =
        unknown.entrySet().stream()
            .map(terminal ->
                new SyncFinding(
                    LogSafe.text(
                        terminal.getValue().getFirst().terminalName(), MAX_NAME_LOG_LENGTH),
                    SyncReportDetails.of("terminal", terminal.getKey())
                        .with("prices", terminal.getValue().size())
                        .toString()))
            .toList();
    reports.replaceUexFindings(
        reports.beginRun(), SyncEventType.UNKNOWN_TERMINAL, REPORT_AGGREGATE, findings);
    if (!findings.isEmpty()) {
      log.info("Skipped the prices of {} terminal(s) the catalogue lacks.", findings.size());
    }
  }

  /**
   * Reads the id maps the price phase resolves every row against: material id by {@code
   * id_commodity}, a merged listing no material holds resolving to the material it was merged into
   * (REQ-DATA-046), terminal id by {@code id_terminal}, and existing price id by (material,
   * terminal).
   *
   * @return the lookups, holding ids only, and the merged listings they resolve
   */
  @NotNull
  private UexMergedListings loadPriceLookups() {
    return UexMergedListings.of(
        materialRepository.findUexCommodityRefs(),
        redirects.findMergedUexCommodityRefs(),
        terminalRepository.findUexTerminalRefs(),
        materialPriceRepository.findPriceKeyRefs());
  }

  /**
   * Creates (or adopts by name) the materials the price matrix references but the catalogue does
   * not carry yet, so the price-matrix sync stays self-healing when UEX adds a commodity between
   * two runs. Each distinct unknown commodity is resolved in the writer's isolated transactions and
   * its id added to {@code lookups}.
   *
   * @param dtos the usable price rows
   * @param lookups the preloaded lookups, extended in place
   */
  private void createMissingMaterials(
      @NotNull List<UexCommodityPriceDto> dtos, @NotNull UexMatrixLookups lookups) {
    Map<Integer, UexCommodityPriceDto> missing = new LinkedHashMap<>();
    for (UexCommodityPriceDto dto : dtos) {
      if (lookups.parentId(dto.idCommodity()) == null) {
        missing.putIfAbsent(dto.idCommodity(), dto);
      }
    }
    if (missing.isEmpty()) {
      return;
    }
    SyncChunkWriter.Outcome<Map.Entry<Integer, UUID>> created =
        chunkWriter.write(
            List.copyOf(missing.values()),
            SyncChunkWriter.DEFAULT_CHUNK_SIZE,
            chunk ->
                chunk.stream()
                    .map(dto -> Map.entry(dto.idCommodity(), resolveOrCreateMaterial(dto)))
                    .toList(),
            "price-matrix material",
            dto -> "(idCommodity=" + dto.idCommodity() + ")");
    created.results().forEach(e -> lookups.rememberParent(e.getKey(), e.getValue()));
  }

  /**
   * Writes one chunk of price rows inside its transaction, updating existing rows and creating the
   * missing ones, and keeps their last reports (REQ-TRADE-199); rows with an unknown terminal or
   * material are skipped.
   *
   * <p>A row last reported before the live game version stores no average price, so its last
   * reported price is the expected one (REQ-DATA-030).
   *
   * <p>Created pairs are recorded in {@code lookups}, so later chunks and replays update them
   * instead of inserting duplicates.
   *
   * @param chunk the price rows of this chunk
   * @param lookups the preloaded id maps
   * @param live the live game version
   * @return the ids of the price rows written
   */
  @NotNull
  private List<UUID> writePriceChunk(
      @NotNull List<UexCommodityPriceDto> chunk,
      @NotNull UexMatrixLookups lookups,
      @NotNull LiveGameVersion live) {
    List<UUID> existingIds = new ArrayList<>();
    for (UexCommodityPriceDto dto : chunk) {
      UUID materialId = lookups.parentId(dto.idCommodity());
      UUID terminalId = lookups.terminalId(dto.idTerminal());
      UUID priceId =
          materialId == null || terminalId == null ? null : lookups.rowId(materialId, terminalId);
      if (priceId != null) {
        existingIds.add(priceId);
      }
    }
    Map<UUID, MaterialPrice> existing =
        existingIds.isEmpty()
            ? Map.of()
            : materialPriceRepository.lockForObservation(existingIds).stream()
                .collect(Collectors.toMap(MaterialPrice::getId, Function.identity()));
    Map<UexMatrixLookups.Pair, MaterialPrice> written = new LinkedHashMap<>();
    for (UexCommodityPriceDto dto : chunk) {
      UUID materialId = lookups.parentId(dto.idCommodity());
      UUID terminalId = lookups.terminalId(dto.idTerminal());
      if (materialId == null || terminalId == null) {
        continue;
      }
      UexMatrixLookups.Pair key = new UexMatrixLookups.Pair(materialId, terminalId);
      MaterialPrice price = written.get(key);
      if (price == null) {
        UUID priceId = lookups.rowId(materialId, terminalId);
        price = priceId == null ? null : existing.get(priceId);
      }
      if (price == null) {
        price = new MaterialPrice();
        price.setMaterial(materialRepository.getReferenceById(materialId));
        price.setTerminal(terminalRepository.getReferenceById(terminalId));
      }
      price.setPriceBuy(dto.priceBuy());
      price.setPriceSell(dto.priceSell());
      price.setScuBuy(dto.scuBuy());
      price.setScuSell(dto.scuSell());
      price.setScuSellStock(dto.scuSellStock());
      Instant reportedAt = dto.getParsedDateModified();
      boolean outdated = live.outdates(price.getGameVersion(), reportedAt);
      price.setPriceBuyAvg(outdated ? null : dto.priceBuyAvg());
      price.setPriceSellAvg(outdated ? null : dto.priceSellAvg());
      price.setScuBuyAvg(dto.scuBuyAvg());
      price.setScuSellAvg(dto.scuSellAvg());
      price.setScuSellStockAvg(dto.scuSellStockAvg());
      price.setContainerSizes(UexValues.parseContainerSizes(dto.containerSizes()));
      price.setInventoryGradeBuy(UexValues.parseInventoryGrade(dto.statusBuy()));
      price.setInventoryGradeSell(UexValues.parseInventoryGrade(dto.statusSell()));
      price.setDateModified(reportedAt);
      written.put(key, price);
    }
    List<UUID> ids = new ArrayList<>();
    for (Map.Entry<UexMatrixLookups.Pair, MaterialPrice> entry : written.entrySet()) {
      UUID id = materialPriceRepository.save(entry.getValue()).getId();
      lookups.rememberRow(entry.getKey().parentId(), entry.getKey().terminalId(), id);
      ids.add(id);
    }
    priceReports.keepLastReportsOf(ids, live);
    return ids;
  }

  /**
   * Resolves the material a price row names by {@code id_commodity}, adopts one by name, or creates
   * a placeholder with a fallback name — the price phase's self-healing path, run in the writer's
   * transaction.
   *
   * @param dto the price row naming the commodity
   * @return the resolved or created material's id
   */
  @NotNull
  private UUID resolveOrCreateMaterial(@NotNull UexCommodityPriceDto dto) {
    return materialRepository
        .findByIdCommodity(dto.idCommodity())
        .orElseGet(() ->
            materialRepository
                .findByName(dto.commodityName())
                .map(m -> {
                  m.setIdCommodity(dto.idCommodity());
                  UexMaterialAdoption.promote(m);
                  return materialRepository.save(m);
                })
                .orElseGet(() -> {
                  Material newMaterial = new Material();
                  newMaterial.setIdCommodity(dto.idCommodity());
                  newMaterial.setName(
                      dto.commodityName() != null
                          ? dto.commodityName()
                          : "Unknown-" + dto.idCommodity());
                  newMaterial.setType(MaterialType.NO_REFINE);
                  return materialRepository.save(newMaterial);
                }))
        .getId();
  }
}
