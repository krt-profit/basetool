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

import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TradeCatalogueChangedEvent;
import de.greluc.krt.profit.basetool.backend.platform.api.CacheConfig;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.cache.CacheManager;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Announces an administrator's change to a cached catalogue (REQ-DATA-011). A writer that announces
 * calls this and carries no {@code @CacheEvict}: the annotation evicts after the transaction, when
 * the announcement is already out and a reader it woke has been given the old catalogue.
 */
@Component
@RequiredArgsConstructor
public class CatalogueChange {

  private final CacheManager cacheManager;
  private final CatalogueLiveSync catalogueLiveSync;
  private final CatalogueAdminLiveSync adminLiveSync;
  private final ApplicationEventPublisher events;

  /**
   * Evicts a cache and announces the catalogue room. Inside a transaction the cache is emptied
   * again at the commit, ahead of the announcement; a rolled-back change announces nothing.
   *
   * @param cacheName the cache that holds the changed catalogue
   */
  public void evictAndAnnounce(@NotNull String cacheName) {
    evict(cacheName);
    catalogueLiveSync.announceAfterCommit();
  }

  /**
   * Evicts the storage places and announces a changed storage place or map object to the admin
   * starmap and to the open starmaps, in the order of {@link #evictAndAnnounce(String)}.
   */
  public void starmapChanged() {
    evict(CacheConfig.LOCATIONS_CACHE);
    adminLiveSync.starmapChanged();
  }

  /**
   * Evicts the storage places and announces a changed place link with its review proposals, in the
   * order of {@link #evictAndAnnounce(String)}.
   */
  public void starmapLinksChanged() {
    evict(CacheConfig.LOCATIONS_CACHE);
    adminLiveSync.starmapLinksChanged();
  }

  /**
   * Evicts the terminals and tells the trade routes about a changed one, in the order of {@link
   * #evictAndAnnounce(String)}.
   */
  public void terminalsChanged() {
    evict(CacheConfig.TERMINALS_CACHE);
    events.publishEvent(new TradeCatalogueChangedEvent());
  }

  private void evict(@NotNull String cacheName) {
    Objects.requireNonNull(cacheManager.getCache(cacheName), cacheName).clear();
  }
}
