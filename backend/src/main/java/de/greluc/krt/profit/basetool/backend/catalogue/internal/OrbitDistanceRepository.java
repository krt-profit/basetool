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

import de.greluc.krt.profit.basetool.backend.catalogue.api.OrbitDistanceFacts;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Spring Data repository for {@link OrbitDistance} (REQ-TRADE-010). */
public interface OrbitDistanceRepository extends JpaRepository<OrbitDistance, UUID> {

  /**
   * Reads every distance with the ids of its orbits.
   *
   * @return the distances, ordered by the origin and then the destination orbit
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.catalogue.api.OrbitDistanceFacts(
        d.originOrbit.id, d.destinationOrbit.id, d.distanceGm)
      FROM OrbitDistance d
      ORDER BY d.originOrbit.id, d.destinationOrbit.id
      """)
  List<OrbitDistanceFacts> findAllFacts();
}
