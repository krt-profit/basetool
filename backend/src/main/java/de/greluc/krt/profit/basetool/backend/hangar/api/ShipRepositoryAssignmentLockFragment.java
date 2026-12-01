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

import java.util.Optional;
import java.util.UUID;

/**
 * Custom-repository fragment giving {@link ShipRepository} the share lock a mission unit write
 * takes on the ship it assigns (REQ-HANGAR-006, REQ-P4K-080).
 */
public interface ShipRepositoryAssignmentLockFragment {

  /**
   * Locks a ship in share mode for a mission unit write that assigns it and returns the ship as the
   * lock read it: a retype or a concept mark that holds the row commits first, and a retype that
   * comes second waits for the write.
   *
   * <p>The lock compares no version of a ship the persistence context holds; a ship it held from
   * before the lock is reread, so its type, owner and origin are the committed ones. The reread
   * drops unsaved changes, so a caller must not have changed the ship in its transaction.
   *
   * @param id the ship's id
   * @return the ship, locked in share mode for this transaction, or empty when it does not exist
   */
  Optional<Ship> lockForAssignment(UUID id);
}
