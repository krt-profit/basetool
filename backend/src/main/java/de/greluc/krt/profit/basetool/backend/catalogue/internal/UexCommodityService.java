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
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MaterialType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexCommodityDto;
import de.greluc.krt.profit.basetool.logging.LogSafe;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Imports the UEX commodity catalogue into {@code material} (REQ-DATA-005).
 *
 * <p>Materials match by UEX {@code id_commodity}, then by name. Rows are written through {@link
 * SyncChunkWriter} with no transaction held across the HTTP call; an empty feed leaves local data
 * untouched. A non-empty catalogue also replaces each listed material's locations through {@link
 * UexCommodityOccurrenceSync} (REQ-DATA-031). UEX never renames a material: a UEX name that differs
 * from the name of a row the P4K matched is reported to {@code external_sync_report} (REQ-P4K-024).
 * After a complete catalogue write the materials second UEX listings keep are merged into the
 * materials of their commodities ({@link UexCommodityTwinMerger}); a listing a merge left behind
 * writes nothing (REQ-DATA-046).
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UexCommodityService {

  /** Maximum length of an upstream commodity name in log lines, logged through {@link LogSafe}. */
  private static final int MAX_NAME_LOG_LENGTH = 64;

  private final UexClient uexClient;
  private final MaterialRepository materialRepository;

  /** Replaces each material's UEX location set after the catalogue upsert (REQ-DATA-031). */
  private final UexCommodityOccurrenceSync occurrenceSync;

  /** Writes the rows in short isolated transactions after the fetch. */
  private final SyncChunkWriter chunkWriter;

  /** Records the name disagreements with the P4K. */
  private final SyncReportService syncReportService;

  /** Knows the UEX commodity ids a material merge left behind (REQ-DATA-046). */
  private final MaterialRedirectRepository redirects;

  /** Merges the materials second UEX listings keep after a complete fetch (REQ-DATA-046). */
  private final UexCommodityTwinMerger twinMerger;

  /**
   * Fetches the catalogue and stores it. Deliberately holds no transaction: the fetch runs with
   * none open, and each chunk of rows commits on its own.
   */
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public void fetchAndProcessCommodities() {
    log.info("Starting synchronization of UEX commodities...");
    UexClient.FetchResult<UexCommodityDto> commodityFetch = uexClient.getCommodities();
    List<UexCommodityDto> commodities = commodityFetch.data();

    if (!commodities.isEmpty()) {
      UUID runId = syncReportService.beginRun();
      SyncChunkWriter.Outcome<Integer> outcome =
          chunkWriter.write(
              commodities,
              SyncChunkWriter.DEFAULT_CHUNK_SIZE,
              chunk ->
                  chunk.stream()
                      .map(dto -> upsertCommodity(dto, runId))
                      .filter(id -> id != null)
                      .toList(),
              "commodity",
              dto ->
                  "(id="
                      + dto.id()
                      + ", name='"
                      + LogSafe.text(dto.name(), MAX_NAME_LOG_LENGTH)
                      + "')");
      log.info(
          "Finished commodities synchronization. Processed {} items ({} failed).",
          outcome.results().size(),
          outcome.failedRows());
      if (commodityFetch.complete()
          && outcome.failedRows() == 0
          && outcome.results().size() == commodities.size()) {
        twinMerger.mergeTwins(commodities, runId);
        occurrenceSync.replaceAll(commodities);
        chunkWriter.recordSweep(true);
      } else {
        chunkWriter.recordSweep(false);
        log.warn("Skipping commodity location replacement after an incomplete fetch or write");
      }
    } else {
      chunkWriter.recordSweep(false);
      log.warn("No commodities received from UEX API.");
    }
  }

  /**
   * Upserts one catalogue row inside the caller's chunk transaction: resolved by {@code
   * id_commodity}, then adopted by name (flipping a manual or Wiki-only row's provenance), else
   * created.
   *
   * @param dto the inbound UEX commodity row
   * @param runId the sync run, for the report of a name the P4K leads
   * @return the row's UEX commodity id once saved or, for a listing a material merge left behind
   *     (REQ-DATA-046), once skipped; {@code null} when the row lacks an id or a name
   */
  @Nullable
  private Integer upsertCommodity(@NotNull UexCommodityDto dto, @NotNull UUID runId) {
    if (dto.id() == null || dto.name() == null) {
      return null;
    }
    Optional<Material> held = materialRepository.findByIdCommodity(dto.id());
    if (held.isEmpty() && redirects.isMergedUexCommodityId(dto.id())) {
      return dto.id();
    }
    Material material =
        held.orElseGet(() ->
            materialRepository
                .findByName(dto.name())
                .map(m -> {
                  m.setIdCommodity(dto.id());
                  if (m.getSourceSystems() == MaterialSourceSystem.MANUAL) {
                    log.info(
                        "Manual material '{}' is now linked to UEX commodity id={}",
                        m.getName(),
                        dto.id());
                    m.setSourceSystems(MaterialSourceSystem.UEX_ONLY);
                  }
                  UexMaterialAdoption.promote(m);
                  return m;
                })
                .orElseGet(() -> {
                  Material newMaterial = new Material();
                  newMaterial.setIdCommodity(dto.id());
                  newMaterial.setName(dto.name());
                  return newMaterial;
                }));

    reportNameDisagreement(material, dto, runId);
    material.setType(determineMaterialType(dto));
    material.setCode(dto.code());
    material.setKind(dto.kind());
    material.setWeightScu(dto.weightScu());
    material.setPriceBuy(dto.priceBuy());
    material.setPriceSell(dto.priceSell());
    material.setIsAvailable(dto.isAvailable());
    material.setIsAvailableLive(dto.isAvailableLive());
    material.setIsExtractable(dto.isExtractable());
    material.setIsMineral(dto.isMineral());
    material.setIsRaw(dto.isRaw());
    material.setIsPure(dto.isPure());
    material.setIsRefined(dto.isRefined());
    material.setIsRefinable(dto.isRefinable());
    material.setIsHarvestable(dto.isHarvestable());
    material.setIsBuyable(dto.isBuyable());
    material.setIsSellable(dto.isSellable());
    material.setIsTemporary(dto.isTemporary());
    material.setIsIllegal(dto.isIllegal());
    material.setIsVolatileQt(dto.isVolatileQt());
    material.setIsVolatileTime(dto.isVolatileTime());
    material.setIsInert(dto.isInert());
    material.setIsExplosive(dto.isExplosive());
    material.setIsBuggy(dto.isBuggy());
    material.setIsFuel(dto.isFuel());
    materialRepository.save(material);
    return dto.id();
  }

  /**
   * Reports a UEX name that differs from the name of a row the P4K matched; the P4K name stays.
   *
   * @param material the resolved material
   * @param dto the inbound UEX commodity row
   * @param runId the sync run
   */
  private void reportNameDisagreement(
      @NotNull Material material, @NotNull UexCommodityDto dto, @NotNull UUID runId) {
    UUID p4kUuid = material.getP4kUuid();
    if (p4kUuid != null) {
      syncReportService.logP4kDisagreement(
          SyncSourceSystem.UEX,
          runId,
          "commodity",
          p4kUuid,
          "name",
          material.getName(),
          dto.name());
    }
  }

  @NotNull
  private MaterialType determineMaterialType(UexCommodityDto dto) {
    if (Integer.valueOf(1).equals(dto.isRefined())) {
      return MaterialType.REFINED;
    } else if (Integer.valueOf(1).equals(dto.isRefinable())) {
      return MaterialType.RAW;
    }
    return MaterialType.NO_REFINE;
  }
}
