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
import de.greluc.krt.profit.basetool.frontend.kernel.model.LocalisedNames;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Frontend mirror of the backend {@code ReputationUnitScopeDto}: one scope in the unit overview
 * with its whole ladder and every step's holders (REQ-REP-007).
 *
 * @param id the {@code reputation_scope.id}
 * @param name the English name, a game text
 * @param nameDe the German name, or {@code null} while the game localises none
 * @param standings the ladder, lowest first; empty when the backend sent none
 */
@DtoMirror
public record ReputationUnitScopeDto(
    @NotNull UUID id,
    @NotNull String name,
    @Nullable String nameDe,
    @NotNull @Unmodifiable List<ReputationUnitStandingDto> standings) {

  /**
   * Copies the ladder, reading an absent one as empty.
   *
   * @param id the {@code reputation_scope.id}
   * @param name the English name
   * @param nameDe the German name, or {@code null}
   * @param standings the ladder, or {@code null}
   */
  public ReputationUnitScopeDto {
    standings = List.copyOf(Objects.requireNonNullElse(standings, List.of()));
  }

  /**
   * Returns the name the page shows (REQ-P4K-023).
   *
   * @param locale the page locale
   * @return the name {@link LocalisedNames#display(String, String, Locale)} picks
   */
  public @NotNull String displayName(@Nullable Locale locale) {
    return LocalisedNames.display(name, nameDe, locale);
  }
}
