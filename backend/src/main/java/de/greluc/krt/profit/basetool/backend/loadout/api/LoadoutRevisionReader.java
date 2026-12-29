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
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Reads the loadouts of whole ships, so that an undo can tell whose work they are and which ones a
 * ship takes along.
 */
public interface LoadoutRevisionReader {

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
  Map<UUID, ShipLoadoutRevisions> onShips(
      @NotNull UUID memberId, @NotNull Collection<UUID> shipIds);

  /**
   * Reads what the loadouts of some of a member's ships are called, inside the caller's transaction
   * and with one query.
   *
   * @param memberId the member's {@code app_user.id}
   * @param shipIds the ships
   * @return the names, member free text, of every ship of the member that has a loadout
   */
  @NotNull
  @Unmodifiable
  Map<UUID, List<String>> namesOnShips(@NotNull UUID memberId, @NotNull Collection<UUID> shipIds);
}
