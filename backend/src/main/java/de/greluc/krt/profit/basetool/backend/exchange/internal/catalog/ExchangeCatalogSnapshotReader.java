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

package de.greluc.krt.profit.basetool.backend.exchange.internal.catalog;

import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeProblemException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Serves the stored catalogue snapshots of one variant (REQ-CATX-004, REQ-CATX-005, REQ-CATX-007).
 */
@Service
@RequiredArgsConstructor
public class ExchangeCatalogSnapshotReader {

  private static final String UNKNOWN_PAGE = "Unknown catalogue page";

  private final ExchangeCatalogVersionRepository versions;
  private final ExchangeCatalogPageRepository pages;
  private final Clock clock;

  /**
   * Returns the entry point of a domain's current version.
   *
   * @param domain the domain
   * @param variant the variant
   * @return the entry point document as stored
   * @throws ExchangeProblemException {@code 503 CATALOG_NOT_READY} before the first build
   */
  @NotNull
  @Transactional(readOnly = true)
  public String entry(
      @NotNull ExchangeCatalogDomain domain, @NotNull ExchangeCatalogVariant variant) {
    return current(domain, variant).getEntry();
  }

  /**
   * Returns one page of a version that is current or superseded less than seven days ago.
   *
   * @param domain the domain
   * @param variant the variant
   * @param version the snapshot version
   * @param page the page number, from 1
   * @return the page body as stored, UTF-8 JSON
   * @throws NotFoundException for a version below 1 or ahead of the current one, or a page outside
   *     the version
   * @throws ExchangeProblemException {@code 503 CATALOG_NOT_READY} before the first build, {@code
   *     410 CATALOG_VERSION_EXPIRED} for an expired or purged older version
   */
  @NotNull
  @Transactional(readOnly = true)
  public byte[] page(
      @NotNull ExchangeCatalogDomain domain,
      @NotNull ExchangeCatalogVariant variant,
      long version,
      int page) {
    ExchangeCatalogVersion current = current(domain, variant);
    Instant now = clock.instant();
    if (version < 1 || version > current.getVersion()) {
      throw new NotFoundException(UNKNOWN_PAGE);
    }
    ExchangeCatalogVersion requested =
        versions
            .findByDomainAndVariantAndVersion(domain, variant, version)
            .filter(found -> !ExchangeCatalogRetention.expired(found.getSupersededAt(), now))
            .orElseThrow(ExchangeProblemException::catalogVersionExpired);
    if (page < 1 || page > requested.getPageCount()) {
      throw new NotFoundException(UNKNOWN_PAGE);
    }
    return Entities.require(
            pages.findById(new ExchangeCatalogPage.Key(requested.getId(), page)), UNKNOWN_PAGE)
        .getBody();
  }

  /**
   * Returns the current version of a domain and variant.
   *
   * @param domain the domain
   * @param variant the variant
   * @return the current version
   * @throws ExchangeProblemException {@code 503 CATALOG_NOT_READY} before the first build
   */
  @NotNull
  private ExchangeCatalogVersion current(
      @NotNull ExchangeCatalogDomain domain, @NotNull ExchangeCatalogVariant variant) {
    return versions
        .findByDomainAndVariantAndSupersededAtIsNull(domain, variant)
        .orElseThrow(ExchangeProblemException::catalogNotReady);
  }
}
