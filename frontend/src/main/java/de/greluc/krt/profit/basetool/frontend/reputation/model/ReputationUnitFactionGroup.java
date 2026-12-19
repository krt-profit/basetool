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
 * One faction of the unit reputation overview (REQ-REP-007): its scopes in which somebody in reach
 * holds a standing the filters keep.
 *
 * @param factionId the {@code faction_reputation.id}
 * @param faction the faction's shown name
 * @param scopes the scopes, in the backend's order; never empty
 */
public record ReputationUnitFactionGroup(
    @NotNull UUID factionId,
    @NotNull String faction,
    @NotNull @Unmodifiable List<ReputationUnitScopeGroup> scopes) {

  /**
   * Copies the scopes.
   *
   * @param factionId the {@code faction_reputation.id}
   * @param faction the faction's shown name
   * @param scopes the scopes
   */
  public ReputationUnitFactionGroup {
    scopes = List.copyOf(scopes);
  }
}
