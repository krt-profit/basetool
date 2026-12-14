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

import de.greluc.krt.profit.basetool.backend.catalogue.api.ReputationLadderStep;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Read DTO of one standing a member may pick, from the catalogue (REQ-REP-001).
 *
 * @param id the {@code reputation_standing.id}
 * @param name the English rank name, a game text
 * @param nameDe the German rank name, or {@code null} while the game localises none
 * @param gated whether a gate mission is needed to pass beyond the standing
 */
public record MemberReputationStandingDto(
    @NotNull UUID id, @NotNull String name, @Nullable String nameDe, boolean gated) {

  /**
   * Maps a ladder step.
   *
   * @param step the catalogue's standing
   * @return the DTO
   */
  static @NotNull MemberReputationStandingDto of(@NotNull ReputationLadderStep step) {
    return new MemberReputationStandingDto(step.id(), step.name(), step.nameDe(), step.gated());
  }
}
