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
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One row of a reputation list: one scope of one faction, named in the page's language, with the
 * scope's ladder and the member's standing (REQ-REP-006).
 *
 * @param factionId the {@code faction_reputation.id}
 * @param faction the faction's shown name
 * @param scopeId the {@code reputation_scope.id}
 * @param scope the scope's shown name
 * @param standings the scope's ladder, lowest standing first
 * @param entry the member's standing, or {@code null} when the member recorded none
 */
public record ReputationRow(
    @NotNull UUID factionId,
    @NotNull String faction,
    @NotNull UUID scopeId,
    @NotNull String scope,
    @NotNull @Unmodifiable List<MemberReputationStandingDto> standings,
    @Nullable MemberReputationEntryDto entry) {

  /**
   * Copies the ladder.
   *
   * @param factionId the {@code faction_reputation.id}
   * @param faction the faction's shown name
   * @param scopeId the {@code reputation_scope.id}
   * @param scope the scope's shown name
   * @param standings the scope's ladder
   * @param entry the member's standing, or {@code null}
   */
  public ReputationRow {
    standings = List.copyOf(standings);
  }

  /**
   * Tells whether the member recorded a standing for this scope.
   *
   * @return {@code true} when {@link #entry} is present
   */
  public boolean recorded() {
    return entry != null;
  }

  /**
   * Tells whether a standing of the ladder is the one the member stored.
   *
   * @param standing a standing of {@link #standings}
   * @return {@code true} when the member's stored standing is {@code standing}
   */
  public boolean holds(@NotNull MemberReputationStandingDto standing) {
    return entry != null && entry.standingId().equals(standing.id());
  }

  /**
   * Returns the ladder step of the member's standing, for the step meter.
   *
   * @return the standing's position on {@link #standings}, {@code 1} for the lowest; {@code 0} when
   *     the member recorded none or the stored standing is not on the ladder
   */
  public int step() {
    for (int index = 0; index < standings.size(); index++) {
      if (holds(standings.get(index))) {
        return index + 1;
      }
    }
    return 0;
  }
}
