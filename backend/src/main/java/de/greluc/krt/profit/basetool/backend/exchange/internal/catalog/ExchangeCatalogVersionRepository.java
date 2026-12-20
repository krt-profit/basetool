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

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/** Spring Data repository for {@link ExchangeCatalogVersion}. */
public interface ExchangeCatalogVersionRepository
    extends JpaRepository<ExchangeCatalogVersion, UUID> {

  /**
   * Returns the current version of a domain and variant.
   *
   * @param domain the domain
   * @param variant the variant
   * @return the version without a successor, empty before the first build
   */
  Optional<ExchangeCatalogVersion> findByDomainAndVariantAndSupersededAtIsNull(
      ExchangeCatalogDomain domain, ExchangeCatalogVariant variant);

  /**
   * Returns one version of a domain and variant.
   *
   * @param domain the domain
   * @param variant the variant
   * @param version the snapshot version
   * @return the version, empty when it was never built or is purged
   */
  Optional<ExchangeCatalogVersion> findByDomainAndVariantAndVersion(
      ExchangeCatalogDomain domain, ExchangeCatalogVariant variant, long version);

  /**
   * Deletes the versions superseded before a cutoff; the database deletes their pages with them
   * (REQ-CATX-007).
   *
   * @param cutoff the oldest superseding time kept
   * @return the number of versions deleted
   */
  @Modifying
  @Transactional
  @Query("DELETE FROM ExchangeCatalogVersion v WHERE v.supersededAt < :cutoff")
  int deleteSupersededBefore(@Param("cutoff") Instant cutoff);
}
