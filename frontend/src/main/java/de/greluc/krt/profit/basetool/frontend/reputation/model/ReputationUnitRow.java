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

package de.greluc.krt.profit.basetool.frontend.reputation.model;

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One row of the unit reputation overview: the members of the caller's org units who hold one
 * standing in one scope of one faction (REQ-REP-007).
 *
 * @param factionId the {@code faction_reputation.id}
 * @param faction the faction's shown name
 * @param scopeId the {@code reputation_scope.id}
 * @param scope the scope's shown name
 * @param standingId the {@code reputation_standing.id}
 * @param standing the standing's shown name
 * @param step the standing's position on the scope's ladder, {@code 1} for the lowest
 * @param steps how many standings the scope's ladder has
 * @param holders the holders, sorted by name; never empty
 */
public record ReputationUnitRow(
    @NotNull UUID factionId,
    @NotNull String faction,
    @NotNull UUID scopeId,
    @NotNull String scope,
    @NotNull UUID standingId,
    @NotNull String standing,
    int step,
    int steps,
    @NotNull @Unmodifiable List<ReputationUnitHolderDto> holders) {

  /** How many holders the row shows as chips before it folds the rest away. */
  public static final int SHOWN_HOLDERS = 4;

  /**
   * Copies the holders.
   *
   * @param factionId the {@code faction_reputation.id}
   * @param faction the faction's shown name
   * @param scopeId the {@code reputation_scope.id}
   * @param scope the scope's shown name
   * @param standingId the {@code reputation_standing.id}
   * @param standing the standing's shown name
   * @param step the standing's position on the scope's ladder
   * @param steps how many standings the scope's ladder has
   * @param holders the holders, sorted by name
   */
  public ReputationUnitRow {
    holders = List.copyOf(holders);
  }

  /**
   * Returns the holders the row shows at once.
   *
   * @return at most {@link #SHOWN_HOLDERS} holders
   */
  public @NotNull @Unmodifiable List<ReputationUnitHolderDto> shownHolders() {
    return holders.subList(0, Math.min(SHOWN_HOLDERS, holders.size()));
  }

  /**
   * Returns the holders the row folds away until „+ n weitere" opens them.
   *
   * @return the holders past {@link #SHOWN_HOLDERS}, empty when there are none
   */
  public @NotNull @Unmodifiable List<ReputationUnitHolderDto> moreHolders() {
    return holders.subList(Math.min(SHOWN_HOLDERS, holders.size()), holders.size());
  }
}
