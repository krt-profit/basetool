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

package de.greluc.krt.profit.basetool.backend.loadout.api;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/** Reads the counters of whole ships' loadouts, so that an undo can tell whose work they are. */
public interface StoredLoadoutReader {

  /**
   * Reads the loadouts of some of a member's ships inside the caller's transaction, with a number
   * of queries that does not depend on how many there are. Its caller tells nobody about the notes.
   *
   * @param memberId the member's {@code app_user.id}
   * @param shipIds the ships
   * @return the loadouts of every ship asked for; one that is not the member's has none
   */
  @NotNull
  @Unmodifiable
  Map<UUID, StoredShipLoadouts> onShips(@NotNull UUID memberId, @NotNull Collection<UUID> shipIds);
}
