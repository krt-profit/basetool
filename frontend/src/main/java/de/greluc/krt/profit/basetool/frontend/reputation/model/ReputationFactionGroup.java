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
 * One faction of a member's reputation list (REQ-REP-006): the faction's scopes the search and the
 * segment keep, and how many of all its scopes hold a standing.
 *
 * <p>{@link #recorded} and {@link #scopes} count every scope of the faction, so the faction's
 * progress reads the same whatever the search and the segment show.
 *
 * @param factionId the {@code faction_reputation.id}
 * @param faction the faction's shown name
 * @param rows the scopes shown, in the backend's order; never empty
 * @param recorded how many of the faction's scopes hold a standing
 * @param scopes how many scopes the faction has
 */
public record ReputationFactionGroup(
    @NotNull UUID factionId,
    @NotNull String faction,
    @NotNull @Unmodifiable List<ReputationRow> rows,
    int recorded,
    int scopes) {

  /**
   * Copies the rows.
   *
   * @param factionId the {@code faction_reputation.id}
   * @param faction the faction's shown name
   * @param rows the scopes shown
   * @param recorded how many of the faction's scopes hold a standing
   * @param scopes how many scopes the faction has
   */
  public ReputationFactionGroup {
    rows = List.copyOf(rows);
  }

  /**
   * Tells whether the member recorded a standing for every scope of the faction.
   *
   * @return {@code true} when {@link #recorded} reaches {@link #scopes}
   */
  public boolean complete() {
    return recorded == scopes;
  }
}
