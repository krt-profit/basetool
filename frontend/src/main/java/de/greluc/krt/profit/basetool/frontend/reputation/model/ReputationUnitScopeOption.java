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
 * One choice of the scope filter of the unit reputation overview, with the ladder the minimum
 * standing is picked from (REQ-REP-007).
 *
 * @param id the {@code reputation_scope.id}
 * @param name the name the page shows
 * @param ladder the scope's standings, lowest first
 */
public record ReputationUnitScopeOption(
    @NotNull UUID id,
    @NotNull String name,
    @NotNull @Unmodifiable List<ReputationUnitOption> ladder) {

  /**
   * Copies the ladder.
   *
   * @param id the {@code reputation_scope.id}
   * @param name the name the page shows
   * @param ladder the scope's standings, lowest first
   */
  public ReputationUnitScopeOption {
    ladder = List.copyOf(ladder);
  }

  /**
   * Finds a standing's place on the ladder.
   *
   * @param standingId the {@code reputation_standing.id}
   * @return its index, lowest standing {@code 0}, or {@code -1} when the ladder lacks it
   */
  public int rankOf(@NotNull UUID standingId) {
    for (int i = 0; i < ladder.size(); i++) {
      if (ladder.get(i).id().equals(standingId)) {
        return i;
      }
    }
    return -1;
  }
}
