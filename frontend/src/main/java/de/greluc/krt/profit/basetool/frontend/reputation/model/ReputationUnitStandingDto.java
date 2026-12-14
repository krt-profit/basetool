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

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Frontend mirror of the backend {@code ReputationUnitStandingDto}: one step of a scope's ladder
 * with the members who hold it (REQ-REP-007).
 *
 * @param standing the step
 * @param holders the holders, sorted by name; empty when nobody holds the step
 */
@DtoMirror
public record ReputationUnitStandingDto(
    @NotNull MemberReputationStandingDto standing,
    @NotNull @Unmodifiable List<ReputationUnitHolderDto> holders) {

  /**
   * Copies the holders, reading absent ones as none.
   *
   * @param standing the step
   * @param holders the holders, or {@code null}
   */
  public ReputationUnitStandingDto {
    holders = List.copyOf(Objects.requireNonNullElse(holders, List.of()));
  }
}
