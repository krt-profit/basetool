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
 * Frontend mirror of the backend {@code MemberReputationFactionDto}: one faction with the scopes it
 * shows and the member's standings (REQ-REP-001).
 *
 * @param id the {@code faction_reputation.id}
 * @param name the English name, a game text
 * @param nameDe the German name, or {@code null} while the game localises none
 * @param scopes the scopes, context scopes first; empty when the backend sent none
 */
@DtoMirror
public record MemberReputationFactionDto(
    @NotNull UUID id,
    @NotNull String name,
    @Nullable String nameDe,
    @NotNull @Unmodifiable List<MemberReputationScopeDto> scopes) {

  /**
   * Copies the scopes, reading absent ones as empty.
   *
   * @param id the {@code faction_reputation.id}
   * @param name the English name
   * @param nameDe the German name, or {@code null}
   * @param scopes the scopes, or {@code null}
   */
  public MemberReputationFactionDto {
    scopes = List.copyOf(Objects.requireNonNullElse(scopes, List.of()));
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
