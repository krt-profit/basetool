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

import de.greluc.krt.profit.basetool.backend.platform.api.ObserverSpi;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Moves a module's references to starmap objects whose ids stand for other objects of the game
 * after a storage place moved, inside the transaction of the move (REQ-P4K-116, REQ-P4K-117).
 */
@ObserverSpi
public interface StarmapObjectReassignmentParticipant {

  /**
   * Points the module's references at the new ids, all at once, so two objects can trade theirs. An
   * id that is no target afterwards may be deleted. The implementation must not clear the
   * persistence context.
   *
   * @param targets the new id of each id
   */
  void reassignStarmapObjects(@NotNull @Unmodifiable Map<UUID, UUID> targets);
}
