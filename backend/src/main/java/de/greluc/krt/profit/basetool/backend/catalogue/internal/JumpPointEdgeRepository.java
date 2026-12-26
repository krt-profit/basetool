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

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Spring Data repository for {@link JumpPointEdge} (REQ-TRADE-028). */
public interface JumpPointEdgeRepository extends JpaRepository<JumpPointEdge, UUID> {

  /**
   * Reads every edge with its gateway orbits and star systems in one query.
   *
   * @return the edges, ordered by the names of the systems they lead from and to, then by id
   */
  @Query(
      """
      SELECT e FROM JumpPointEdge e
      JOIN FETCH e.originStarSystem origin
      JOIN FETCH e.originOrbit
      JOIN FETCH e.destinationStarSystem destination
      JOIN FETCH e.destinationOrbit
      ORDER BY origin.name, destination.name, e.id
      """)
  List<JumpPointEdge> findAllWithGateways();
}
