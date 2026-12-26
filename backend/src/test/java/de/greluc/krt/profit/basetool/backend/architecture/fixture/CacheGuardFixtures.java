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

package de.greluc.krt.profit.basetool.backend.architecture.fixture;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.CatalogueAdminLiveSync;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.CatalogueLiveSync;
import de.greluc.krt.profit.basetool.backend.platform.api.CacheConfig;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.CachePut;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;

/** Planted cache annotations REQ-DATA-011 forbids. None of the types is a Spring bean. */
public final class CacheGuardFixtures {

  /** Not instantiable. */
  private CacheGuardFixtures() {}

  /** Stores values past the eviction guard. */
  public static class PlantedUnguardedStores {

    /**
     * A synchronized read.
     *
     * @return a value
     */
    @Cacheable(cacheNames = CacheConfig.CITIES_CACHE, key = "'planted-sync'", sync = true)
    public String readSynchronized() {
      return "value";
    }

    /**
     * A write that stores its result.
     *
     * @return a value
     */
    @CachePut(cacheNames = CacheConfig.CITIES_CACHE, key = "'planted-put'")
    public String put() {
      return "value";
    }

    /**
     * A synchronized read inside a composed annotation.
     *
     * @return a value
     */
    @Caching(
        cacheable =
            @Cacheable(
                cacheNames = CacheConfig.CITIES_CACHE,
                key = "'planted-composed-sync'",
                sync = true))
    public String readSynchronizedComposed() {
      return "value";
    }

    /**
     * A write that stores its result by a composed annotation.
     *
     * @return a value
     */
    @Caching(put = @CachePut(cacheNames = CacheConfig.CITIES_CACHE, key = "'planted-composed'"))
    public String putComposed() {
      return "value";
    }
  }

  /** Stores the result of each of its methods past the eviction guard. */
  @CachePut(cacheNames = CacheConfig.CITIES_CACHE, key = "'planted-type'")
  public static class PlantedPuttingType {

    /**
     * A write without an annotation of its own.
     *
     * @return a value
     */
    public String write() {
      return "value";
    }
  }

  /** Announces the catalogue from methods whose annotation evicts only after the commit. */
  public static class PlantedEarlyAnnouncer {

    private final CatalogueLiveSync catalogueLiveSync;

    /**
     * Creates the fixture.
     *
     * @param catalogueLiveSync announces the catalogue
     */
    public PlantedEarlyAnnouncer(CatalogueLiveSync catalogueLiveSync) {
      this.catalogueLiveSync = catalogueLiveSync;
    }

    /** Evicts by a plain annotation. */
    @CacheEvict(cacheNames = CacheConfig.CITIES_CACHE, allEntries = true)
    public void evictOne() {
      catalogueLiveSync.announceAfterCommit();
    }

    /** Evicts by a composed annotation. */
    @Caching(evict = @CacheEvict(cacheNames = CacheConfig.CITIES_CACHE, allEntries = true))
    public void evictSeveral() {
      catalogueLiveSync.announceAfterCommit();
    }

    /** Announces through a method reference. */
    @CacheEvict(cacheNames = CacheConfig.CITIES_CACHE, allEntries = true)
    public void announceByReference() {
      Runnable announcement = catalogueLiveSync::announceAfterCommit;
      announcement.run();
    }
  }

  /** Announces to the admin pages, of which some changes reach the catalogue room as well. */
  @RequiredArgsConstructor
  public static class PlantedAdminAnnouncer {

    private final CatalogueAdminLiveSync adminLiveSync;

    /** Announces the catalogue through the admin announcer. */
    @CacheEvict(cacheNames = CacheConfig.CITIES_CACHE, allEntries = true)
    public void changeLink() {
      adminLiveSync.starmapLinksChanged();
    }

    /** Announces the catalogue through a method of its own. */
    @CacheEvict(cacheNames = CacheConfig.CITIES_CACHE, allEntries = true)
    public void announceInPrivate() {
      announce();
    }

    /** Tells the admin pages alone, which is allowed. */
    @CacheEvict(cacheNames = CacheConfig.CITIES_CACHE, allEntries = true)
    public void dismissProposal() {
      adminLiveSync.storageProposalsChanged();
    }

    private void announce() {
      adminLiveSync.starmapChanged();
    }
  }

  /** Evicts on each of its methods and announces the catalogue from one. */
  @RequiredArgsConstructor
  @CacheEvict(cacheNames = CacheConfig.CITIES_CACHE, allEntries = true)
  public static class PlantedEvictingType {

    private final CatalogueLiveSync catalogueLiveSync;

    /** Announces without an annotation of its own. */
    public void announce() {
      catalogueLiveSync.announceAfterCommit();
    }
  }
}
