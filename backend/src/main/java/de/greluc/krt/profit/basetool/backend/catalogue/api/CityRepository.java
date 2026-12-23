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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data repository for City. */
public interface CityRepository extends JpaRepository<City, UUID> {
  /** Derived Spring-Data query - returns entities matching {@code IdCity}. */
  Optional<City> findByIdCity(Integer id);

  /** Derived Spring-Data query - returns entities matching {@code Name}. */
  Optional<City> findByName(String name);

  /**
   * Reads the identities and name fallbacks needed by one UEX synchronization chunk.
   *
   * @param ids incoming UEX identifiers
   * @param names incoming display names
   * @return matching rows in stable local-id order
   */
  List<City> findByIdCityInOrNameInOrderByIdAsc(Collection<Integer> ids, Collection<String> names);

  /**
   * Reads since when the longest waiting of some rows is without a storage place (REQ-P4K-086).
   *
   * @param ids the rows; never empty
   * @return the earliest time, empty when no row has one of the ids
   */
  @Query("SELECT MIN(c.storagePlaceMissingSince) FROM City c WHERE c.id IN :ids")
  Optional<Instant> findEarliestStoragePlaceMissingSince(@Param("ids") Collection<UUID> ids);
}
