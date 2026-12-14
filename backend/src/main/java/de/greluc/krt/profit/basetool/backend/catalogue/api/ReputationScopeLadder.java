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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A reputation scope with its ladder of standings, lowest first (REQ-REP-001).
 *
 * @param id the {@code reputation_scope.id}
 * @param p4kUuid the scope's P4K GUID
 * @param name the English display name, a game text
 * @param nameDe the German display name, a game text, or {@code null} while the game localises none
 * @param standings the ladder, lowest standing first
 */
public record ReputationScopeLadder(
    @NotNull UUID id,
    @NotNull UUID p4kUuid,
    @NotNull String name,
    @Nullable String nameDe,
    @NotNull @Unmodifiable List<ReputationLadderStep> standings) {

  /**
   * Copies the ladder.
   *
   * @param id the {@code reputation_scope.id}
   * @param p4kUuid the scope's P4K GUID
   * @param name the English display name
   * @param nameDe the German display name, or {@code null}
   * @param standings the ladder, lowest standing first
   */
  public ReputationScopeLadder {
    standings = List.copyOf(standings);
  }

  /**
   * Finds a standing on the ladder.
   *
   * @param standingId the {@code reputation_standing.id}
   * @return the standing, or empty when the ladder does not hold it
   */
  public @NotNull Optional<ReputationLadderStep> standing(@NotNull UUID standingId) {
    return standings.stream().filter(step -> step.id().equals(standingId)).findFirst();
  }
}
