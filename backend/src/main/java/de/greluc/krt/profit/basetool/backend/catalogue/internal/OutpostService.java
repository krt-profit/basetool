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
import de.greluc.krt.profit.basetool.backend.catalogue.api.OutpostDto;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.platform.api.CacheConfig;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read API and admin {@code hasLoadingDock} overrides for the outpost catalogue, whose records are
 * owned by {@link UexUniverseSyncService}. Reads are cached in {@link CacheConfig#OUTPOSTS_CACHE},
 * which the override mutators and each completed UEX sync evict.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OutpostService {

  private final OutpostRepository outpostRepository;
  private final OutpostMapper outpostMapper;
  private final AuditRecorder auditRecorder;

  /**
   * Returns the paged outpost catalogue.
   *
   * @param pageable page request
   * @return one page of outposts, sorted by the pageable's sort
   */
  @Cacheable(cacheNames = CacheConfig.OUTPOSTS_CACHE)
  public Page<OutpostDto> getAllOutposts(Pageable pageable) {
    return outpostRepository.findAll(pageable).map(outpostMapper::toDto);
  }

  /**
   * Returns a single outpost by primary key.
   *
   * @param id outpost primary key
   * @return the outpost read model
   * @throws NotFoundException when no outpost matches the id
   */
  @Cacheable(cacheNames = CacheConfig.OUTPOSTS_CACHE)
  public OutpostDto getOutpost(UUID id) {
    return outpostMapper.toDto(requireOutpost(id));
  }

  /**
   * Loads the managed Outpost entity a mutator edits; it never comes from the cache.
   *
   * @param id Outpost primary key
   * @return the managed entity
   */
  private Outpost requireOutpost(UUID id) {
    return Entities.require(outpostRepository.findById(id), "Outpost not found");
  }

  /**
   * Pins {@code hasLoadingDock} to the supplied value and marks the row as admin-overridden so the
   * next UEX sweep leaves the value column untouched.
   *
   * @param id outpost primary key
   * @param value desired {@code hasLoadingDock} value
   * @return the persisted outpost
   */
  @Transactional
  @CacheEvict(cacheNames = CacheConfig.OUTPOSTS_CACHE, allEntries = true)
  public Outpost setLoadingDockOverride(UUID id, boolean value) {
    Outpost outpost = requireOutpost(id);
    outpost.setHasLoadingDock(value);
    outpost.setHasLoadingDockOverridden(true);
    auditRecorder.record(
        CatalogueAuditEventType.CATALOGUE_OUTPOST_LOADING_DOCK_OVERRIDDEN,
        outpost.getId(),
        outpost.getName(),
        null,
        AuditDetails.of("hasLoadingDock", value));
    return outpostRepository.save(outpost);
  }

  /**
   * Releases the admin pin on {@code hasLoadingDock}. The value column stays at its last value
   * until the next UEX sweep overwrites it from the upstream feed.
   *
   * @param id outpost primary key
   * @return the persisted outpost
   */
  @Transactional
  @CacheEvict(cacheNames = CacheConfig.OUTPOSTS_CACHE, allEntries = true)
  public Outpost clearLoadingDockOverride(UUID id) {
    Outpost outpost = requireOutpost(id);
    outpost.setHasLoadingDockOverridden(false);
    auditRecorder.record(
        CatalogueAuditEventType.CATALOGUE_OUTPOST_LOADING_DOCK_OVERRIDE_CLEARED,
        outpost.getId(),
        outpost.getName(),
        null,
        null);
    return outpostRepository.save(outpost);
  }
}
