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
 * One scope of one faction in the unit reputation overview (REQ-REP-007): the standings somebody in
 * reach holds there, highest first.
 *
 * @param scopeId the {@code reputation_scope.id}
 * @param scope the scope's shown name
 * @param rows the standings the filters keep, highest first; never empty
 */
public record ReputationUnitScopeGroup(
    @NotNull UUID scopeId,
    @NotNull String scope,
    @NotNull @Unmodifiable List<ReputationUnitRow> rows) {

  /**
   * Copies the rows.
   *
   * @param scopeId the {@code reputation_scope.id}
   * @param scope the scope's shown name
   * @param rows the standings the filters keep
   */
  public ReputationUnitScopeGroup {
    rows = List.copyOf(rows);
  }
}
