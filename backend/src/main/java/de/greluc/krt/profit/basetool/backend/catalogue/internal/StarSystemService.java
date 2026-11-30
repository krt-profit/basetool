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

import de.greluc.krt.profit.basetool.backend.audit.api.AuditChangedFields;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.StarSystemDto;
import de.greluc.krt.profit.basetool.backend.kernel.DuplicateEntityException;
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
 * Cached CRUD service for the {@code star_system} table; UEX owns most rows, admins may manage
 * systems UEX does not know.
 *
 * <p>Case-insensitive name uniqueness is checked explicitly so a clash surfaces as 409.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StarSystemService {

  private final StarSystemRepository starSystemRepository;
  private final StarSystemMapper starSystemMapper;
  private final AuditRecorder auditRecorder;

  /**
   * Returns cached page of star systems.
   *
   * @param pageable page request
   * @return cached page of star systems
   */
  @Cacheable(cacheNames = CacheConfig.STAR_SYSTEMS_CACHE)
  public Page<StarSystemDto> getAllStarSystems(@NotNull Pageable pageable) {
    return starSystemRepository.findAll(pageable).map(starSystemMapper::toDto);
  }

  /**
   * Returns the star system.
   *
   * @param id star system primary key
   * @return the star system
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when no match
   */
  @Cacheable(cacheNames = CacheConfig.STAR_SYSTEMS_CACHE)
  public StarSystemDto getStarSystem(@NotNull UUID id) {
    return starSystemMapper.toDto(requireStarSystem(id));
  }

  /**
   * Loads the managed star system entity a mutator edits; it never comes from the cache.
   *
   * @param id star system primary key
   * @return the managed entity
   */
  private StarSystem requireStarSystem(UUID id) {
    return Entities.require(starSystemRepository.findById(id), "StarSystem not found");
  }

  /**
   * Persists a new star system. Case-insensitive duplicate name throws {@link
   * DuplicateEntityException} → 409 before the DB unique-constraint would.
   *
   * @param starSystem transient entity
   * @return the persisted star system
   */
  @Transactional
  @CacheEvict(cacheNames = CacheConfig.STAR_SYSTEMS_CACHE, allEntries = true)
  public StarSystem createStarSystem(@NotNull StarSystem starSystem) {
    if (starSystemRepository.existsByNameIgnoreCase(starSystem.getName())) {
      throw new DuplicateEntityException(
          "A Star System with the name '" + starSystem.getName() + "' already exists.");
    }
    StarSystem saved = starSystemRepository.save(starSystem);
    auditRecorder.record(
        CatalogueAuditEventType.CATALOGUE_STAR_SYSTEM_CREATED,
        saved.getId(),
        saved.getName(),
        null,
        null);
    return saved;
  }

  /**
   * Updates name and description of an existing star system. Other fields (UEX flags, jurisdiction,
   * faction) come from UEX and are not mutable here.
   *
   * @param id star system primary key
   * @param starSystemDetails transient entity carrying the new values
   * @return the persisted star system
   * @throws DuplicateEntityException when the new name collides with a different system
   */
  @Transactional
  @CacheEvict(cacheNames = CacheConfig.STAR_SYSTEMS_CACHE, allEntries = true)
  public StarSystem updateStarSystem(@NotNull UUID id, @NotNull StarSystem starSystemDetails) {
    if (starSystemRepository.existsByNameIgnoreCaseAndIdNot(starSystemDetails.getName(), id)) {
      throw new DuplicateEntityException(
          "A Star System with the name '" + starSystemDetails.getName() + "' already exists.");
    }
    StarSystem starSystem = requireStarSystem(id);

    AuditChangedFields changed =
        AuditChangedFields.create()
            .compare("name", starSystem.getName(), starSystemDetails.getName())
            .compare(
                "description", starSystem.getDescription(), starSystemDetails.getDescription());
    starSystem.setName(starSystemDetails.getName());
    starSystem.setDescription(starSystemDetails.getDescription());
    if (!changed.isEmpty()) {
      auditRecorder.record(
          CatalogueAuditEventType.CATALOGUE_STAR_SYSTEM_UPDATED,
          id,
          starSystem.getName(),
          null,
          changed.toDetails());
    }

    return starSystemRepository.save(starSystem);
  }

  /**
   * Deletes a star system. Rejected when any location still references the system.
   *
   * @param id star system primary key
   */
  @Transactional
  @CacheEvict(cacheNames = CacheConfig.STAR_SYSTEMS_CACHE, allEntries = true)
  public void deleteStarSystem(@NotNull UUID id) {
    StarSystem starSystem = requireStarSystem(id);
    starSystemRepository.delete(starSystem);
    auditRecorder.record(
        CatalogueAuditEventType.CATALOGUE_STAR_SYSTEM_DELETED,
        id,
        starSystem.getName(),
        null,
        null);
  }
}
