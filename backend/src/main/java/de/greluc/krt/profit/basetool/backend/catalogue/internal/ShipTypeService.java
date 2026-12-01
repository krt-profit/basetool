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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeMapper;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.platform.api.CacheConfig;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read service plus visibility toggle for the ship-type catalog. Parallels {@link
 * ManufacturerService} — the underlying records are owned by {@link UexVehicleService}; this
 * exposes the cached read surface and the admin-only visibility flip.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ShipTypeService {

  private final ShipTypeRepository shipTypeRepository;
  private final ShipTypeMapper shipTypeMapper;
  private final AuditRecorder auditRecorder;
  private final CatalogueLiveSync catalogueLiveSync;

  /**
   * Pages the ship types of a listing (REQ-P4K-080); cached.
   *
   * @param pageable page request
   * @param listing every ship type, the holdable or the offered ones
   * @return cached page of ship type read models
   */
  @Cacheable(cacheNames = CacheConfig.SHIP_TYPES_CACHE)
  public Page<ShipTypeDto> getAllShipTypes(
      @NotNull Pageable pageable, @NotNull ShipTypeListing listing) {
    Page<ShipType> shipTypes =
        switch (listing) {
          case ALL -> shipTypeRepository.findAll(pageable);
          case HOLDABLE -> shipTypeRepository.findHoldable(pageable);
          case OFFERED -> shipTypeRepository.findOffered(pageable);
        };
    return shipTypes.map(shipTypeMapper::toDto);
  }

  /**
   * Pages the ship types of a listing whose name contains {@code query} case-insensitively; not
   * cached, because the search term would make the cache key unbounded.
   *
   * @param query the search fragment, already stripped and non-blank
   * @param listing every ship type, the holdable or the offered ones
   * @param pageable page request
   * @return paged matching ship type read models
   */
  public Page<ShipTypeDto> searchShipTypes(
      @NotNull String query, @NotNull ShipTypeListing listing, @NotNull Pageable pageable) {
    Page<ShipType> shipTypes =
        switch (listing) {
          case ALL -> shipTypeRepository.findByNameContainingIgnoreCase(query, pageable);
          case HOLDABLE -> shipTypeRepository.searchHoldableByName(query, pageable);
          case OFFERED -> shipTypeRepository.searchOfferedByName(query, pageable);
        };
    return shipTypes.map(shipTypeMapper::toDto);
  }

  /**
   * Returns the ship type with the given id (cached).
   *
   * @param id ship type primary key
   * @return the ship type read model
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when no ship type
   *     matches
   */
  @Cacheable(cacheNames = CacheConfig.SHIP_TYPES_CACHE)
  public ShipTypeDto getShipType(@NotNull UUID id) {
    return shipTypeMapper.toDto(requireShipType(id));
  }

  /**
   * Loads the managed ship type entity a mutator edits; it never comes from the cache.
   *
   * @param id ship type primary key
   * @return the managed entity
   */
  private ShipType requireShipType(UUID id) {
    return Entities.require(shipTypeRepository.findById(id), "ShipType not found");
  }

  /**
   * Flips the {@code hidden} flag on a ship type. Evicts the full ship-type cache so the next read
   * sees the new state immediately, and announces the global catalogue room after the commit so
   * every frontend instance drops its ship-type catalogues.
   *
   * @param id ship type primary key
   * @param hidden new flag value
   * @return the persisted ship type
   */
  @Transactional
  @CacheEvict(cacheNames = CacheConfig.SHIP_TYPES_CACHE, allEntries = true)
  public ShipType updateShipTypeVisibility(@NotNull UUID id, boolean hidden) {
    ShipType shipType = requireShipType(id);
    shipType.setHidden(hidden);
    auditRecorder.record(
        CatalogueAuditEventType.CATALOGUE_SHIP_TYPE_VISIBILITY_CHANGED,
        shipType.getId(),
        shipType.getName(),
        null,
        AuditDetails.of("hidden", hidden));
    ShipType saved = shipTypeRepository.save(shipType);
    catalogueLiveSync.announceAfterCommit();
    return saved;
  }
}
