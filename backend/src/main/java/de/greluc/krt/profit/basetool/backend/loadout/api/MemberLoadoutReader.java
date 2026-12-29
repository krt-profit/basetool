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
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Reads the loadouts on a member's ships and loaners, many at once, with a number of queries that
 * does not depend on how many there are (REQ-LXCH-003). Another member's loadout reads as missing.
 */
public interface MemberLoadoutReader {

  /** The most loadouts one read answers. */
  int MAX_LOADOUTS = 100;

  /**
   * Reads a member's loadouts in ascending order of their ids.
   *
   * @param memberId the member's {@code app_user.id}
   * @param after the id the page starts after, or {@code null} for the first page
   * @param size the most loadouts to answer, 1 to {@link #MAX_LOADOUTS}
   * @param notes whether the caller may know about the private notes
   * @return the page, and whether another loadout follows it
   * @throws IllegalArgumentException when the size is out of range
   */
  @NotNull
  MemberLoadoutPage page(
      @NotNull UUID memberId, @Nullable UUID after, int size, @NotNull NotesAccess notes);

  /**
   * Reads some of a member's loadouts.
   *
   * @param memberId the member's {@code app_user.id}
   * @param loadoutIds the loadouts, at most {@link #MAX_LOADOUTS}
   * @param notes whether the caller may know about the private notes
   * @return those the member has, in ascending order of their ids
   * @throws IllegalArgumentException when too many are asked for
   */
  @NotNull
  @Unmodifiable
  List<MemberLoadout> byIds(
      @NotNull UUID memberId, @NotNull Collection<UUID> loadoutIds, @NotNull NotesAccess notes);

  /**
   * Counts a member's loadouts, dormant ones included.
   *
   * @param memberId the member's {@code app_user.id}
   * @return the number of loadouts on the member's ships and loaners
   */
  long count(@NotNull UUID memberId);

  /**
   * Counts the private notes on a member's loadouts, for a caller with the right to them.
   *
   * @param memberId the member's {@code app_user.id}
   * @return the number of notes, those of dormant loadouts and gone slots included
   */
  long countNotes(@NotNull UUID memberId);
}
