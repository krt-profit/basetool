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

package de.greluc.krt.profit.basetool.backend.hangar.api;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Tells other modules which ships they remember by id are still in the hangar. */
public interface ExistingShips extends Repository<Ship, UUID> {

  /**
   * Picks the ships that exist; nothing is locked.
   *
   * @param ids the ships asked for, not empty
   * @return the ids of those still in the hangar, hidden loaners and concept ships included
   */
  @Query("SELECT s.id FROM Ship s WHERE s.id IN :ids")
  Set<UUID> findExistingIds(@Param("ids") Collection<UUID> ids);
}
