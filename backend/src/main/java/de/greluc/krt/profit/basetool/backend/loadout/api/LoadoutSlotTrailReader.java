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

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/** Tells where slots of a member's loadouts stand, so that a reader can name them. */
public interface LoadoutSlotTrailReader {

  /**
   * Lists the slots down to some slots of a member's loadouts inside the caller's transaction, its
   * own writes included, with a number of queries that does not depend on how many there are.
   *
   * @param memberId the member's {@code app_user.id}
   * @param paths the paths of the slots by loadout, at most {@link
   *     MemberLoadoutReader#MAX_LOADOUTS} loadouts
   * @return per loadout and path the slots from the topmost one down to the slot itself; a loadout
   *     the member does not have, a dormant one and a path without a listed slot are absent
   * @throws IllegalArgumentException when too many loadouts are asked for
   */
  @NotNull
  @Unmodifiable
  Map<UUID, Map<String, List<SlotStep>>> of(
      @NotNull UUID memberId, @NotNull Map<UUID, Set<String>> paths);
}
