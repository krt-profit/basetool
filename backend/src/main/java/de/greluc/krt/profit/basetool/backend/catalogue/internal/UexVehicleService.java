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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexVehicleDto;
import de.greluc.krt.profit.basetool.logging.LogSafe;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Syncs UEX vehicles into {@code ship_type}, writing the capability flags, dimensions, fuel and
 * URLs.
 *
 * <p>Resolution chain:
 *
 * <ol>
 *   <li>{@code findByUexVehicleId(dto.id)};
 *   <li>{@code findByExternalUuid(dto.uuid)}, only for an unambiguous UUID and an unclaimed row;
 *   <li>the class name the {@code ship_type_uex_alias} table ties {@code dto.id} to, when exactly
 *       one ship type carries it (REQ-DATA-026);
 *   <li>{@code findByNameIgnoreCase} of {@code dto.name}, then of {@code dto.name_full}, each only
 *       while no other UEX vehicle carries it; a hit backfills {@code external_uuid} and {@code
 *       uex_vehicle_id} (REQ-DATA-041);
 *   <li>the one ship type holding an RSI identity whose slug is the last path segment of {@code
 *       dto.url_store} (REQ-P4K-087);
 *   <li>a new row stamped {@link GameItemSourceSystem#UEX_ONLY}.
 * </ol>
 *
 * <p>A found row that holds another fetched UEX vehicle id belongs to one of the two listings
 * (REQ-DATA-043): the vehicle takes the row over when its game UUID alone confirms the row's P4K
 * GUID, or when its name is the row's name and the other listing's is not; otherwise it is a
 * secondary listing, which writes nothing and creates no row. So is a vehicle no step places whose
 * shared name is the name of a row holding another listing of that name, or whose id a ship-type
 * merge left behind (REQ-DATA-042). A found row that holds an unfetched UEX vehicle id of a partial
 * fetch, or another game UUID, is not written; a game UUID several UEX vehicles carry is no
 * evidence either way. A row whose game UUID is its P4K GUID keeps that UUID, and a differing UEX
 * one is reported as a disagreement (REQ-DATA-041), unless another fetched listing holds the row
 * and no merge into the row left this vehicle's id behind; then the differing UUID still blocks the
 * write. A row that takes a listing a merge left behind hands the merge the listing it gives up,
 * which is then that row's secondary listing (REQ-DATA-043).
 *
 * <p>On a row with a P4K GUID the manufacturer, cargo, maximum crew and mass are written only while
 * empty; a differing UEX value is reported as {@link SyncEventType#P4K_DISAGREEMENT} (REQ-P4K-031).
 * Descriptions are not written here, as UEX serves none. An empty response writes nothing; orphans
 * are marked via {@link ShipTypeRepository#markUexDeletedExcept(java.util.Collection, Instant)}
 * only for a complete pre-write source-id census with no rejected writes.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UexVehicleService {

  /**
   * Maximum length of the untrusted upstream vehicle name in log lines, which passes through {@link
   * LogSafe}.
   */
  private static final int MAX_NAME_LOG_LENGTH = 64;

  private final UexClient uexClient;
  private final ShipTypeRepository shipTypeRepository;

  /** Knows the UEX vehicle ids a ship-type merge left behind (REQ-DATA-043). */
  private final ShipTypeRedirectRepository shipTypeRedirects;

  /** Finds a ship type by the RSI slug of a vehicle's store URL (REQ-P4K-087). */
  private final ShipTypeRsiIdentityRepository rsiIdentities;

  private final ManufacturerRepository manufacturerRepository;
  private final ManufacturerUexCompanyRepository manufacturerAliasRepository;
  private final SyncReportService syncReportService;

  /** Writes the rows in short isolated transactions after the fetch. */
  private final SyncChunkWriter chunkWriter;

  /** Pulls the UEX vehicle catalogue and upserts each row. */
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public void syncVehicles() {
    log.info("Starting synchronization of UEX vehicles (ships)...");
    UexClient.FetchResult<UexVehicleDto> fetched = uexClient.getVehicles();
    List<UexVehicleDto> vehicles = fetched.data();
    if (vehicles.isEmpty()) {
      log.warn("No vehicles received from UEX API. Aborting synchronization.");
      return;
    }

    Instant now = Instant.now();
    UUID runId = syncReportService.beginRun();
    UexIdentityCensus census =
        UexIdentityCensus.of(
            vehicles,
            UexVehicleDto::id,
            UexVehicleDto::uuid,
            List.of(UexVehicleDto::name, UexVehicleDto::nameFull),
            fetched.complete());
    Set<Integer> seenUexVehicleIds = census.ids();
    UexVehicleListings listings = UexVehicleListings.of(vehicles, census);
    SyncChunkWriter.Outcome<VehicleOutcome> outcome =
        chunkWriter.write(
            vehicles,
            SyncChunkWriter.DEFAULT_CHUNK_SIZE,
            chunk ->
                chunk.stream()
                    .map(dto -> upsertVehicle(dto, now, census, listings, runId))
                    .filter(result -> result != VehicleOutcome.SKIPPED)
                    .toList(),
            "vehicle",
            dto ->
                "(id="
                    + dto.id()
                    + ", name='"
                    + LogSafe.text(dto.name(), MAX_NAME_LOG_LENGTH)
                    + "')");
    final long added = outcome.results().stream().filter(VehicleOutcome.CREATED::equals).count();
    final long updated = outcome.results().stream().filter(VehicleOutcome.UPDATED::equals).count();
    final long secondary =
        outcome.results().stream().filter(VehicleOutcome.SECONDARY::equals).count();
    long declined = (long) vehicles.size() - outcome.results().size() - outcome.failedRows();
    long skipped = outcome.failedRows() + declined;
    if (!census.complete() || declined > 0) {
      syncReportService.recordIncomplete();
    }

    boolean sweep = !seenUexVehicleIds.isEmpty() && census.complete() && skipped == 0;
    if (!sweep) {
      log.warn(
          "Skipping vehicle orphan sweep — upstream ids={}, complete census={}, skipped rows={}",
          seenUexVehicleIds.size(),
          census.complete(),
          skipped);
    } else {
      int marked =
          chunkWriter.inNewTransaction(
              () -> shipTypeRepository.markUexDeletedExcept(seenUexVehicleIds, now));
      if (marked > 0) {
        log.info("Marked {} ship_type row(s) uex_deleted (no longer in UEX feed)", marked);
      }
    }
    syncReportService.recordSweep(sweep);

    log.info(
        "Finished UEX vehicle sync: {} added, {} updated, {} secondary listings, {} skipped",
        added,
        updated,
        secondary,
        skipped);
  }

  /**
   * Upserts a single UEX vehicle DTO into {@code ship_type}.
   *
   * @param dto inbound UEX row
   * @param now timestamp to stamp on the row
   * @param census validated source identities and UUID claims
   * @param listings the fetched listings, which decide between two listings of one ship
   * @param runId current report run
   * @return whether the row was created, updated, left to another listing or rejected
   */
  private VehicleOutcome upsertVehicle(
      UexVehicleDto dto,
      Instant now,
      UexIdentityCensus census,
      UexVehicleListings listings,
      UUID runId) {
    if (dto.id() == null || dto.id() <= 0 || !StringUtils.hasText(dto.name())) {
      log.debug("Skipping UEX vehicle with missing name (id={}, uuid={})", dto.id(), dto.uuid());
      return VehicleOutcome.SKIPPED;
    }

    UUID externalUuid = UexValues.parseUuid(dto.uuid());

    Optional<ShipType> existingOpt = shipTypeRepository.findByUexVehicleId(dto.id());
    final boolean foundById = existingOpt.isPresent();
    if (existingOpt.isEmpty() && externalUuid != null && census.uniqueUuid(externalUuid)) {
      existingOpt =
          shipTypeRepository
              .findByExternalUuid(externalUuid)
              .filter(candidate ->
                  candidate.getUexVehicleId() == null
                      || !census.containsId(candidate.getUexVehicleId()));
    }
    if (existingOpt.isEmpty() && dto.id() != null) {
      List<ShipType> aliased = shipTypeRepository.findByUexAliasOfVehicleId(dto.id());
      if (aliased.size() == 1) {
        existingOpt = Optional.of(aliased.getFirst());
      }
    }
    if (existingOpt.isEmpty()) {
      existingOpt = findByUniqueName(dto, census);
    }
    if (existingOpt.isEmpty()) {
      existingOpt = findByRsiSlug(dto, listings);
    }
    if (existingOpt.isEmpty()
        && (listings.isSecondary(dto, shipTypeRepository::findByNameIgnoreCase)
            || shipTypeRepository.isMergedUexVehicleId(dto.id()))) {
      return VehicleOutcome.SECONDARY;
    }

    if (existingOpt.isPresent()) {
      ShipType candidate = existingOpt.orElseThrow();
      Integer held = candidate.getUexVehicleId();
      boolean heldByAnother = held != null && !dto.id().equals(held);
      boolean contested = heldByAnother && census.containsId(held);
      if (contested && !listings.takesOver(candidate, dto)) {
        return VehicleOutcome.SECONDARY;
      }
      boolean leftBehind =
          !foundById
              && shipTypeRedirects.existsByCanonicalShipTypeIdAndUexVehicleId(
                  candidate.getId(), dto.id());
      boolean sourceConflict = heldByAnother && !census.complete() && !census.containsId(held);
      boolean uuidConflict =
          candidate.getExternalUuid() != null
              && externalUuid != null
              && !census.sharedUuid(externalUuid)
              && !candidate.getExternalUuid().equals(externalUuid)
              && !((!contested || leftBehind) && isP4kConfirmed(candidate));
      if (sourceConflict || uuidConflict) {
        syncReportService.logUexEvent(
            runId,
            SyncEventType.SOURCE_IDENTITY_CONFLICT,
            "ship_type",
            externalUuid,
            dto.name(),
            "UEX vehicle " + dto.id() + " conflicts with an existing source id or game UUID.");
        return VehicleOutcome.SKIPPED;
      }
      if (leftBehind) {
        shipTypeRedirects.handOverUexVehicleId(candidate.getId(), dto.id(), held);
      }
    }

    ShipType shipType = existingOpt.orElseGet(ShipType::new);
    boolean isNew = existingOpt.isEmpty();
    if (isNew) {
      shipType.setName(dto.name());
      shipType.setSourceSystems(GameItemSourceSystem.UEX_ONLY);
    }

    if (externalUuid != null
        && shipType.getExternalUuid() == null
        && census.uniqueUuid(externalUuid)) {
      shipType.setExternalUuid(externalUuid);
    }
    if (dto.id() != null) {
      shipType.setUexVehicleId(dto.id());
    }

    P4kLedColumns led = new P4kLedColumns(shipType);
    if (isP4kConfirmed(shipType)) {
      led.write(
          "external_uuid", shipType.getExternalUuid(), externalUuid, shipType::setExternalUuid);
    }
    Manufacturer manufacturer = resolveManufacturer(dto);
    if (manufacturer != null) {
      led.write(
          "manufacturer_id",
          shipType.getManufacturer(),
          manufacturer,
          shipType::setManufacturer,
          Manufacturer::getName);
    }

    applyVehicleFields(shipType, dto, led);
    if (!led.disagreements().isEmpty()) {
      syncReportService.logUexEvent(
          runId,
          SyncEventType.P4K_DISAGREEMENT,
          "ship_type",
          shipType.getP4kUuid(),
          dto.name(),
          String.join(" | ", led.disagreements()));
    }

    shipType.setUexSyncedAt(now);
    shipType.setUexDeletedAt(null);
    if (shipType.getSourceSystems() == GameItemSourceSystem.WIKI_ONLY) {
      shipType.setSourceSystems(GameItemSourceSystem.BOTH);
    }

    shipTypeRepository.save(shipType);
    return isNew ? VehicleOutcome.CREATED : VehicleOutcome.UPDATED;
  }

  /**
   * Tells whether the row's game UUID is its P4K GUID, which makes it outrank a UEX game UUID
   * (REQ-DATA-041).
   *
   * @param shipType the stored row
   * @return whether {@code external_uuid} is set and equals {@code p4k_uuid}
   */
  private static boolean isP4kConfirmed(@NotNull ShipType shipType) {
    return shipType.getExternalUuid() != null
        && shipType.getExternalUuid().equals(shipType.getP4kUuid());
  }

  /**
   * Finds the ship type carrying the vehicle's name, else its full name, which matches the in-game
   * name the P4K import leads into {@code ship_type.name} (REQ-DATA-041); a name another UEX
   * vehicle also carries is skipped.
   *
   * @param dto inbound UEX row
   * @param census validated source identities and name claims
   * @return the ship type, or empty when no unique name of the vehicle is stored
   */
  private Optional<ShipType> findByUniqueName(UexVehicleDto dto, UexIdentityCensus census) {
    for (String name : Arrays.asList(dto.name(), dto.nameFull())) {
      if (census.uniqueName(name)) {
        Optional<ShipType> ship = shipTypeRepository.findByNameIgnoreCase(name);
        if (ship.isPresent()) {
          return ship;
        }
      }
    }
    return Optional.empty();
  }

  /**
   * Finds the one ship type holding an RSI identity whose slug is the vehicle's store slug
   * (REQ-P4K-087), unless another fetched listing's store URL ends in the same slug (REQ-DATA-026).
   *
   * @param dto inbound UEX row
   * @param listings the fetched listings
   * @return the ship type, or empty when no identity or several types carry the slug, or several
   *     listings do
   */
  private Optional<ShipType> findByRsiSlug(UexVehicleDto dto, UexVehicleListings listings) {
    String slug = P4kShipStoreSlugCheck.storeSlug(dto.urlStore());
    if (slug == null || listings.sharedStoreSlug(slug)) {
      return Optional.empty();
    }
    List<UUID> holders = rsiIdentities.findShipTypeIdsBySlug(slug);
    return holders.size() == 1 ? shipTypeRepository.findById(holders.getFirst()) : Optional.empty();
  }

  /** Persistence outcome of one UEX vehicle. */
  private enum VehicleOutcome {
    CREATED,
    UPDATED,
    SECONDARY,
    SKIPPED
  }

  /**
   * Copies every UEX-sourced column from the DTO onto the entity; a field missing upstream clears
   * the local value to {@code null}. Cargo, maximum crew and mass go through the P4K precedence
   * (REQ-P4K-031), where a cargo that is only the installed total counts as none, and the minimum
   * crew never stays above the kept maximum.
   *
   * @param shipType local row being updated
   * @param dto inbound DTO
   * @param led the row's P4K-led column writes
   */
  private static void applyVehicleFields(
      @NotNull ShipType shipType, @NotNull UexVehicleDto dto, @NotNull P4kLedColumns led) {
    shipType.setUexSlug(dto.slug());
    shipType.setNameFull(dto.nameFull());
    led.write("scu", shipType.cargoCapacityScu(), dto.scu(), shipType::setScu);
    UexValues.CrewRange crew = UexValues.parseCrew(dto.crew());
    shipType.setCrewMin(crew.min());
    led.write("crew_max", shipType.getCrewMax(), crew.max(), shipType::setCrewMax);
    shipType.capCrewMinAtCrewMax();
    led.write("mass", shipType.getMass(), dto.mass(), shipType::setMass);
    shipType.setWidth(dto.width());
    shipType.setHeight(dto.height());
    shipType.setLengthM(dto.length());
    shipType.setPadType(dto.padType());
    shipType.setContainerSizes(UexValues.parseContainerSizes(dto.containerSizes()));
    shipType.setUrlStore(dto.urlStore());
    shipType.setUrlBrochure(dto.urlBrochure());
    shipType.setUrlHotsite(dto.urlHotsite());
    shipType.setUrlPhoto(dto.urlPhoto());
    shipType.setUrlVideo(dto.urlVideo());

    shipType.setIsAddon(UexValues.asBooleanOrNull(dto.isAddon()));
    shipType.setIsBoarding(UexValues.asBooleanOrNull(dto.isBoarding()));
    shipType.setIsBomber(UexValues.asBooleanOrNull(dto.isBomber()));
    shipType.setIsCargo(UexValues.asBooleanOrNull(dto.isCargo()));
    shipType.setIsCarrier(UexValues.asBooleanOrNull(dto.isCarrier()));
    shipType.setIsCivilian(UexValues.asBooleanOrNull(dto.isCivilian()));
    shipType.setIsConcept(UexValues.asBooleanOrNull(dto.isConcept()));
    shipType.setIsConstruction(UexValues.asBooleanOrNull(dto.isConstruction()));
    shipType.setIsDatarunner(UexValues.asBooleanOrNull(dto.isDatarunner()));
    shipType.setIsDocking(UexValues.asBooleanOrNull(dto.isDocking()));
    shipType.setIsEmp(UexValues.asBooleanOrNull(dto.isEmp()));
    shipType.setIsExploration(UexValues.asBooleanOrNull(dto.isExploration()));
    shipType.setIsGroundVehicle(UexValues.asBooleanOrNull(dto.isGroundVehicle()));
    shipType.setIsHangar(UexValues.asBooleanOrNull(dto.isHangar()));
    shipType.setIsIndustrial(UexValues.asBooleanOrNull(dto.isIndustrial()));
    shipType.setIsInterdiction(UexValues.asBooleanOrNull(dto.isInterdiction()));
    shipType.setIsLoadingDock(UexValues.asBooleanOrNull(dto.isLoadingDock()));
    shipType.setIsMedical(UexValues.asBooleanOrNull(dto.isMedical()));
    shipType.setIsMilitary(UexValues.asBooleanOrNull(dto.isMilitary()));
    shipType.setIsMining(UexValues.asBooleanOrNull(dto.isMining()));
    shipType.setIsPassenger(UexValues.asBooleanOrNull(dto.isPassenger()));
    shipType.setIsQed(UexValues.asBooleanOrNull(dto.isQed()));
    shipType.setIsQuantumCapable(UexValues.asBooleanOrNull(dto.isQuantumCapable()));
    shipType.setIsRacing(UexValues.asBooleanOrNull(dto.isRacing()));
    shipType.setIsRefinery(UexValues.asBooleanOrNull(dto.isRefinery()));
    shipType.setIsRefuel(UexValues.asBooleanOrNull(dto.isRefuel()));
    shipType.setIsRepair(UexValues.asBooleanOrNull(dto.isRepair()));
    shipType.setIsResearch(UexValues.asBooleanOrNull(dto.isResearch()));
    shipType.setIsSalvage(UexValues.asBooleanOrNull(dto.isSalvage()));
    shipType.setIsScanning(UexValues.asBooleanOrNull(dto.isScanning()));
    shipType.setIsScience(UexValues.asBooleanOrNull(dto.isScience()));
    shipType.setIsShowdownWinner(UexValues.asBooleanOrNull(dto.isShowdownWinner()));
    shipType.setIsSpaceship(UexValues.asBooleanOrNull(dto.isSpaceship()));
    shipType.setIsStarter(UexValues.asBooleanOrNull(dto.isStarter()));
    shipType.setIsStealth(UexValues.asBooleanOrNull(dto.isStealth()));
    shipType.setIsTractorBeam(UexValues.asBooleanOrNull(dto.isTractorBeam()));
  }

  /**
   * Resolves the vehicle's local manufacturer: by UEX {@code id_company} via the {@code
   * manufacturer_uex_company} alias table (ADR-0023), else by case-insensitive {@code
   * company_name}.
   *
   * @param dto inbound vehicle row
   * @return resolved manufacturer, or {@code null}, leaving the linked manufacturer unchanged
   */
  @Nullable
  private Manufacturer resolveManufacturer(UexVehicleDto dto) {
    if (dto.idCompany() != null && dto.idCompany() != 0) {
      Optional<Manufacturer> byId =
          manufacturerAliasRepository.findManufacturerByUexCompanyId(dto.idCompany());
      if (byId.isPresent()) {
        return byId.orElseThrow();
      }
    }
    if (!StringUtils.hasText(dto.companyName())) {
      return null;
    }
    return manufacturerRepository.findByNameIgnoreCase(dto.companyName()).orElse(null);
  }
}
