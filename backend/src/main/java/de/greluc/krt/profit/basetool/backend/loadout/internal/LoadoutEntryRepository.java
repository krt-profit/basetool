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
import org.springframework.stereotype.Repository;

/** Spring Data repository for the slots members set in their loadouts (REQ-LOADOUT-003). */
@Repository
public interface LoadoutEntryRepository extends JpaRepository<LoadoutEntry, UUID> {

  /**
   * Lists the entries of some loadouts.
   *
   * @param loadoutIds the loadouts
   * @return the entries, by slot path
   */
  List<LoadoutEntry> findByLoadoutIdInOrderBySlotPath(Collection<UUID> loadoutIds);

  /**
   * Counts the entries of a loadout.
   *
   * @param loadoutId the loadout
   * @return the number of slots the member set
   */
  long countByLoadoutId(UUID loadoutId);
}
