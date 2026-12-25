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
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/** Reads the stored state of loadouts around a write, for a journal that can undo it. */
public interface LoadoutStateReader {

  /**
   * Reads the state of some of a member's loadouts inside the caller's transaction, its own writes
   * included, with a number of queries that does not depend on how many there are.
   *
   * @param memberId the member's {@code app_user.id}
   * @param loadoutIds the loadouts, at most {@link MemberLoadoutReader#MAX_LOADOUTS}
   * @return the states by loadout; one the member does not have is absent
   * @throws IllegalArgumentException when too many are asked for
   */
  @NotNull
  @Unmodifiable
  Map<UUID, LoadoutState> of(@NotNull UUID memberId, @NotNull Collection<UUID> loadoutIds);

  /**
   * Reads which loadout of one of a member's ships is active, inside the caller's transaction.
   *
   * @param memberId the member's {@code app_user.id}
   * @param shipId the ship
   * @return the mark; none and counter 0 for a ship that never had one or is not the member's
   */
  @NotNull
  ActiveLoadoutDto activeOf(@NotNull UUID memberId, @NotNull UUID shipId);

  /**
   * Finds the loadout that takes a name on one of a member's ships, inside the caller's
   * transaction.
   *
   * @param memberId the member's {@code app_user.id}
   * @param shipId the ship
   * @param name the name, compared ignoring case
   * @return the loadout, or empty when the name is free or the ship is not the member's
   */
  @NotNull
  Optional<UUID> idNamed(@NotNull UUID memberId, @NotNull UUID shipId, @NotNull String name);
}
