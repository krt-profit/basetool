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

package de.greluc.krt.profit.basetool.backend.reputation.internal;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Read DTO of a member's reputation: every faction a member may record a standing for, with the
 * member's standings (REQ-REP-001, REQ-REP-002).
 *
 * @param factions the factions, ordered by English name
 */
public record MemberReputationResponse(
    @NotNull @Unmodifiable List<MemberReputationFactionDto> factions) {

  /**
   * Copies the factions.
   *
   * @param factions the factions, ordered by English name
   */
  public MemberReputationResponse {
    factions = List.copyOf(factions);
  }
}
