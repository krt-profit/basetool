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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFactoryPart;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data repository for {@link LoadoutFactoryPartRow}. */
interface LoadoutFactoryPartRepository extends JpaRepository<LoadoutFactoryPartRow, UUID> {

  /**
   * Reads what is stated about some parts, without their values.
   *
   * @param guids the parts' GUIDs; never empty
   * @return the stored parts, in no particular order
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFactoryPart(
        p.itemGuid, p.defined, p.type, p.subType, p.size)
      FROM LoadoutFactoryPartRow p WHERE p.itemGuid IN :guids
      """)
  List<LoadoutFactoryPart> findParts(@Param("guids") Collection<UUID> guids);
}
