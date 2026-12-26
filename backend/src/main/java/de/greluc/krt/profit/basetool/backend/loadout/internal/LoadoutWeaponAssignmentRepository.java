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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/** Spring Data repository for the weapon assignments of loadouts (REQ-LOADOUT-010). */
@Repository
public interface LoadoutWeaponAssignmentRepository
    extends JpaRepository<LoadoutWeaponAssignmentRow, UUID> {

  /**
   * Lists the assignments of a loadout.
   *
   * @param loadoutId the loadout
   * @return its assignments, by slot path
   */
  List<LoadoutWeaponAssignmentRow> findByLoadoutIdOrderBySlotPath(UUID loadoutId);

  /**
   * Reads the assignments of some loadouts without managing them.
   *
   * @param loadoutIds the loadouts
   * @return the rows, by slot path
   */
  @Query(
      """
      SELECT new de.greluc.krt.profit.basetool.backend.loadout.internal.StoredAssignment(
        a.loadoutId, a.slotPath, a.assignment)
      FROM LoadoutWeaponAssignmentRow a WHERE a.loadoutId IN :loadoutIds ORDER BY a.slotPath
      """)
  List<StoredAssignment> readByLoadoutIdIn(@Param("loadoutIds") Collection<UUID> loadoutIds);
}
